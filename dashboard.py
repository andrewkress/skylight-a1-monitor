"""A1 mini monitor. All printer I/O stays in the local server."""
import argparse
import getpass
import hashlib
import ipaddress
import json
import os
from pathlib import Path
import re
import socket
import ssl
import struct
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT / '.lab/dashboard/usr/lib/python3/dist-packages'))
CONFIG = ROOT / 'private/printer.json'
FIELDS = set('gcode_state subtask_name gcode_file mc_percent mc_remaining_time layer_num total_layer_num spd_mag nozzle_temper nozzle_target_temper bed_temper bed_target_temper print_error'.split())


class Monitor:
    def __init__(self):
        self.lock = threading.Lock()
        self.fields = {}
        self.frame = None
        self.error = 'Waiting for printer reports'
        self.last_report = self.updated = self.captured = 0

    def disconnect(self, reason):
        with self.lock:
            self.fields.clear()
            self.updated = 0
            self.error = reason

    def report(self, payload):
        try:
            report = json.loads(payload)['print']
        except (KeyError, TypeError, ValueError):
            return
        if not isinstance(report, dict):
            return
        data = {k: v for k, v in report.items() if k in FIELDS and isinstance(v, (str, int, float))}
        if isinstance(report.get('hms'), list):
            data['hms'] = [
                {k: row[k] & 0xffffffff for k in ('attr', 'code')}
                for row in report['hms'] if isinstance(row, dict)
                and all(type(row.get(k)) is int and row[k] for k in ('attr', 'code'))
            ]
        if not data:
            return
        with self.lock:
            if time.monotonic() - self.updated > 45 or (
                data.get('subtask_name') and data['subtask_name'] != self.fields.get('subtask_name')
                and self.fields.get('subtask_name')):
                self.fields.clear()
            self.fields.update(data)
            self.last_report = self.updated = time.monotonic()

    def snapshot(self):
        with self.lock:
            now = time.monotonic()
            frame = self.frame if now - self.captured < 10 else None
            if not self.updated or now - self.updated > 45:
                data = dict(gcode_state='OFFLINE', message='No recent reports' if self.updated else self.error)
            else:
                data = self.fields.copy()
            if self.last_report:
                data['reportAge'] = int(now - self.last_report)
            if self.captured:
                data['frameAge'] = int(now - self.captured)
            return dict(data, camera=bool(frame)), frame


def fingerprint(sock):
    return hashlib.sha256(sock.getpeercert(binary_form=True)).hexdigest()


def tls(pin=None):
    # Bambu LAN devices can use self-signed certificates. Check the paired
    # leaf fingerprint during the TLS handshake, before sending credentials.
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE
    if pin is not None:
        class PairedSocket(ssl.SSLSocket):
            def do_handshake(self, *args, **kwargs):
                super().do_handshake(*args, **kwargs)
                if fingerprint(self) != pin:
                    self.close()
                    raise ssl.SSLError('Printer certificate changed')
        ctx.sslsocket_class = PairedSocket
    return ctx


def connect(host, port, pin=None):
    raw = socket.create_connection((host, port), timeout=8)
    return tls(pin).wrap_socket(raw, server_hostname=host)


def pair():
    host = ipaddress.IPv4Address(input('Printer LAN IPv4 address: ').strip())
    if not host.is_private or host.is_loopback or host.is_unspecified or host.is_multicast:
        raise SystemExit('Use the printer’s local network address.')
    serial = input('Printer serial number: ').strip()
    if not re.fullmatch('[a-zA-Z0-9]{6,32}', serial):
        raise SystemExit('Invalid serial number.')
    settings = dict(host=str(host), serial=serial)
    for port, key in [(8883, 'mqtt'), (6000, 'camera')]:
        try:
            with connect(str(host), port) as sock:
                settings[key] = fingerprint(sock)
                print(key, 'certificate SHA-256:', settings[key])
        except OSError:
            if key == 'mqtt':
                raise SystemExit('Telemetry unavailable. Check the printer IP and LAN settings.')
            print('Camera unavailable. Pair again later to enable it.')
    if input('Confirm the IP on your printer and trust this first connection? [y/N] ').lower() != 'y':
        return
    settings['code'] = getpass.getpass('LAN access code (hidden): ').strip()
    if not 1 <= len(settings['code']) <= 32 or not settings['code'].isascii():
        raise SystemExit('Invalid access code.')
    CONFIG.parent.mkdir(mode=0o700, exist_ok=True)
    tmp = CONFIG.with_suffix('.tmp')
    with os.fdopen(os.open(tmp, os.O_CREAT | os.O_WRONLY | os.O_EXCL, 0o600), 'w') as f:
        json.dump(settings, f)
    tmp.replace(CONFIG)
    print('Saved locally. Start with python3 dashboard.py --live')


def telemetry(settings, monitor):
    import paho.mqtt.client as mqtt
    client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, protocol=mqtt.MQTTv311)
    client.username_pw_set('bblp', settings['code'])
    client.tls_set_context(tls(settings['mqtt']))
    client.reconnect_delay_set(min_delay=3, max_delay=45)

    def connected(c, userdata, flags, reason, properties):
        if reason.is_failure:
            monitor.disconnect('Printer rejected login')
        else:
            c.subscribe('device/' + settings['serial'] + '/report')
    client.on_connect = connected
    client.on_message = lambda c, u, m: monitor.report(m.payload)
    client.on_disconnect = lambda *args: monitor.disconnect('Reconnecting to printer')
    client.on_connect_fail = lambda *args: monitor.disconnect('Check LAN address and paired certificate')
    client.connect_async(settings['host'], 8883, keepalive=30)
    client.loop_start()
    return client


def read_frame(stream):
    header = stream.read(16)
    if len(header) != 16:
        raise EOFError
    size = struct.unpack_from('<I', header)[0]
    if not 4 <= size <= 5_000_000:
        raise ValueError
    jpeg = stream.read(size)
    if len(jpeg) != size or not jpeg.startswith(b'\xff\xd8') or not jpeg.endswith(b'\xff\xd9'):
        raise ValueError
    return jpeg


def camera(settings, monitor):
    login = struct.pack('<IIII32s32s', 64, 0x3000, 0, 0, b'bblp', settings['code'].encode())
    while True:
        try:
            with connect(settings['host'], 6000, settings['camera']) as sock:
                sock.sendall(login)
                with sock.makefile('rb') as stream:
                    while True:
                        frame = read_frame(stream)
                        with monitor.lock:
                            monitor.frame = frame
                            monitor.captured = time.monotonic()
        except (OSError, EOFError, ValueError):
            with monitor.lock:
                monitor.frame = None
            time.sleep(10)


def server(monitor=None, port=8765):
    html = (ROOT / 'sample.html').read_bytes()
    if monitor:
        html = html.replace(b'const live=false;', b'const live=true;')

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass

        def do_GET(self):
            if self.headers.get('Host') not in {f'{name}:{self.server.server_port}' for name in ('localhost', '127.0.0.1')}:
                return self.send_error(403)
            path = urlsplit(self.path).path
            if path == '/':
                mime, content = 'text/html; charset=utf-8', html
            elif path == '/demo.png' and not monitor:
                mime, content = 'image/png', (ROOT / 'demo.png').read_bytes()
            elif path == '/status' and monitor:
                mime, content = 'application/json', json.dumps(monitor.snapshot()[0]).encode()
            elif path == '/camera' and monitor:
                mime, content = 'image/jpeg', monitor.snapshot()[1]
                if not content:
                    return self.send_error(503)
            else:
                return self.send_error(404)
            self.send_response(200)
            self.send_header('Content-Type', mime)
            self.send_header('Cache-Control', 'no-store')
            self.send_header('Cross-Origin-Resource-Policy', 'same-origin')
            self.send_header('X-Frame-Options', 'DENY')
            self.send_header('Content-Length', str(len(content)))
            self.end_headers()
            self.wfile.write(content)

    return ThreadingHTTPServer(('127.0.0.1', port), Handler)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--pair', action='store_true')
    mode.add_argument('--live', action='store_true')
    args = parser.parse_args()
    if args.pair:
        pair()
        sys.exit()
    state = None
    if args.live:
        if not CONFIG.exists():
            raise SystemExit('Run python3 dashboard.py --pair first.')
        settings = json.loads(CONFIG.read_text())
        state = Monitor()
        mqtt_client = telemetry(settings, state)
        if 'camera' in settings:
            threading.Thread(target=camera, args=(settings, state), daemon=True).start()
    with server(state, 8766 if state else 8765) as http:
        print('Live' if state else 'Demo', f'http://127.0.0.1:{http.server_port}', flush=True)
        try:
            http.serve_forever()
        except KeyboardInterrupt:
            pass
