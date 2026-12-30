package local.andy.printmonitor;

final class Filament {
    private final String[] materials = new String[4], colors = new String[4];
    int active = -1;

    void slot(int id, String material, String color) {
        if (id < 0 || id >= 4) return;
        materials[id] = material.length() <= 32 ? material.trim() : "";
        colors[id] = color.matches("(?i)[0-9a-f]{6}([0-9a-f]{2})?") ? color.substring(0,6) : "";
    }

    String material() { return valid() ? materials[active] : ""; }
    String color() { return valid() ? colors[active] : ""; }
    boolean valid() {
        return active >= 0 && active < 4 && materials[active] != null
            && (!materials[active].isEmpty() || !colors[active].isEmpty());
    }
}
