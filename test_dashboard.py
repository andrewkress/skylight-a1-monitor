import io
import ssl
import struct
import subprocess
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request
from unittest.mock import patch
import dashboard as app


class Tests(unittest.TestCase):
    def test_delta_and_expiry(self):
        m = app.Monitor()
        m.report(b'{"print":{"subtask_name":"A","mc_percent":34,"gcode_state":"RUNNING","private":"secret"}}')
        m.report(b'{"print":{"bed_temper":59}}')
        m.report(b'bad')
        data, _ = m.snapshot()
        self.assertEqual(data['mc_percent'], 34)
        self.assertEqual(data['bed_temper'], 59)
        self.assertNotIn('private', data)
        m.report(b'{"print":{"subtask_name":"B"}}')
        self.assertNotIn('mc_percent', m.snapshot()[0])
        m.updated -= 50
        self.assertEqual(m.snapshot()[0]['gcode_state'], 'OFFLINE')

    def test_independent_freshness(self):
        m = app.Monitor()
        with patch('dashboard.time.monotonic', return_value=100):
            m.report(b'{"print":{"gcode_state":"RUNNING"}}')
            m.frame, m.captured = b'frame', 79
            status, frame = m.snapshot()
            self.assertEqual((status['reportAge'], status['frameAge'], frame), (0, 21, None))
        with patch('dashboard.time.monotonic', return_value=165):
            m.captured = 164
            status, frame = m.snapshot()
            self.assertEqual((status['gcode_state'], status['reportAge'], frame), ('OFFLINE', 65, b'frame'))
            m.disconnect('Lost')
            self.assertEqual(m.snapshot()[0]['reportAge'], 65)
            m.report(b'{"print":{"gcode_state":"IDLE"}}')
            self.assertEqual(m.snapshot()[0]['reportAge'], 0)

    def test_hms_delta_and_clear(self):
        m = app.Monitor()
        m.report(b'{"print":{"hms":[{"attr":123,"code":456,"extra":"hidden"},null,{}]}}')
        m.report(b'{"print":{"gcode_state":"PAUSE"}}')
        self.assertEqual(m.snapshot()[0]['hms'], [{'attr':123,'code':456}])
        m.report(b'{"print":{"hms":[]}}')
        self.assertEqual(m.snapshot()[0]['hms'], [])

    def test_jpeg(self):
        jpeg = b'\xff\xd8test\xff\xd9'
        packet = struct.pack('<I12x', len(jpeg)) + jpeg
        self.assertEqual(app.read_frame(io.BytesIO(packet)), jpeg)
        for bad in (packet[:5], packet[:-1], b'\xff'*16):
            with self.assertRaises((EOFError, ValueError)):
                app.read_frame(io.BytesIO(bad))

    def test_http(self):
        m = app.Monitor()
        with app.server(m, 0) as http:
            threading.Thread(target=http.serve_forever, daemon=True).start()
            def get(path):
                with urllib.request.urlopen('http://127.0.0.1:%d/' % http.server_port + path, timeout=3) as r:
                    return r.read()
            try:
                self.assertIn(b'const live=true;', get(''))
                self.assertIn(b'OFFLINE', get('status'))
                for path in ('private/printer.json', 'demo.png', 'camera'):
                    with self.assertRaises(urllib.error.HTTPError):
                        get(path)
                m.frame, m.captured = b'jpeg', time.monotonic()
                self.assertEqual(get('camera?t=1'), b'jpeg')
                m.captured -= 12
                self.assertFalse(m.snapshot()[0]['camera'])
            finally:
                http.shutdown()

    def test_local_tls_printer(self):
        import paho.mqtt.client as mqtt
        with tempfile.TemporaryDirectory() as tmp, app.socket.socket() as listener:
            cert, key = tmp+'/cert.pem', tmp+'/key.pem'
            subprocess.run(['openssl','req','-new','-x509','-newkey','rsa:2048','-nodes',
                '-subj','/CN=fixture','-keyout',key,'-out',cert,'-days','1'],check=True,stderr=subprocess.DEVNULL)
            ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            ctx.load_cert_chain(cert,key)
            listener.bind(('127.0.0.1',0))
            listener.listen()
            listener.settimeout(6)
            host, port = listener.getsockname()
            def serve():
                for attempt in range(3):
                    with ctx.wrap_socket(listener.accept()[0],server_side=True) as s:
                        s.settimeout(4)
                        if attempt < 2:
                            continue
                        with s.makefile('rb') as f:
                            if f.read(1) != b'\x10':
                                continue
                            f.read(f.read(1)[0])
                            s.sendall(b'\x20\x02\x00\x00')
                            if f.read(1)!=b'\x82':
                                return
                            sub=f.read(f.read(1)[0])
                            if b'device/TEST123/report' not in sub:
                                return
                            s.sendall(b'\x90\x03'+sub[:2]+b'\x00')
                            topic=b'device/TEST123/report'
                            pkt=struct.pack('>H',len(topic))+topic+b'{"print":{"mc_percent":57}}'
                            s.sendall(bytes([48,len(pkt)])+pkt)
                            f.read(1)
            worker=threading.Thread(target=serve,daemon=True)
            worker.start()
            with app.connect(host,port) as s:
                pin=app.fingerprint(s)
            with self.assertRaises(ssl.SSLError):
                app.connect(host,port,'wrong')
            m=app.Monitor()
            original=mqtt.Client.connect_async
            with patch.object(mqtt.Client,'connect_async',lambda self,h,p,**kw: original(self,h,port,**kw)):
                client=app.telemetry(dict(host=host,serial='TEST123',code='dummy',mqtt=pin),m)
                try:
                    for _ in range(50):
                        if m.snapshot()[0].get('mc_percent')==57:
                            break
                        time.sleep(.05)
                    self.assertEqual(m.snapshot()[0].get('mc_percent'),57)
                finally:
                    client.disconnect()
                    client.loop_stop()
            worker.join(2)


if __name__ == '__main__':
    unittest.main()
