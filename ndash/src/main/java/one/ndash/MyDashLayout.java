package one.ndash;

import java.util.Arrays;

/** Immutable, ordered dashboard layout; no Android or telemetry dependency. */
final class MyDashLayout {
    static final int COLUMNS = 6;
    static final int ROWS = 4;
    static final int MAX_TILES = 8;
    private static final int MIN_COLUMNS = 2;
    private static final int MAX_ENCODED_LENGTH = 512;
    private static final String VERSION = "v1";
    static final MyDashLayout EMPTY = new MyDashLayout(new Tile[0]);

    enum Gauge {
        RPM("RPM"), SPEED("Speed"), BOOST("Boost", "Scale unverified"), OIL("Oil temperature"),
        COOLANT("Coolant temperature"), LONG_G("Longitudinal G"), LAT_G("Lateral G"),
        STEERING("Steering angle"), PEDAL("Accelerator (raw)", "Not a percentage"), BRAKE("Brake (raw)", "Scale unverified"),
        CHARGE("12V charge"), POWER("Power estimate"), TORQUE("Torque estimate");

        final String label, qualifier;
        Gauge(String label) { this(label, ""); }
        Gauge(String label, String qualifier) {
            this.label = label;
            this.qualifier = qualifier;
        }
    }

    enum Face {
        DIGITAL("Digital tile", 1), RETRO("Retro round", 2), MOTORSPORT("Motorsport bar", 1),
        SWEEP("Arc sweep", 2), SEGMENTS("Segment strip", 1), STEERING_ROAD("Steering road", 3, 2),
        LED("LED digits", 1), CHEVRONS("Rally chevrons", 1), RULER("HUD ruler", 1),
        DOTS("Dot matrix", 1), WEDGE("Rising wedge", 1), TWIN("Twin stacks", 1),
        HALO("Halo ring", 2), NEEDLE("Club needle", 2), TURBINE("Turbine dial", 2),
        TOWER("Vertical column", 2), HEX("Hex frame", 2), POD("Side pod", 2);

        final String label;
        final int minColumns, minRows;
        Face(String label, int minRows) { this(label, MIN_COLUMNS, minRows); }
        Face(String label, int minColumns, int minRows) {
            this.label = label;
            this.minColumns = minColumns;
            this.minRows = minRows;
        }

        boolean supports(Gauge gauge) {
            if (this == STEERING_ROAD) return gauge == Gauge.STEERING;
            return gauge != null && (gauge != Gauge.BRAKE || this == DIGITAL);
        }

        boolean acceptsSpan(int width, int height) { return width >= minColumns && height >= minRows; }
    }

    static final class Slot {
        final int x, y, width, height;

        private Slot(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        private boolean overlaps(int x, int y, int width, int height) {
            return this.x < x + width && x < this.x + this.width
                    && this.y < y + height && y < this.y + this.height;
        }
    }

    static final class Tile {
        final Gauge gauge;
        final Face face;
        final Slot slot;

        private Tile(Gauge gauge, Face face, Slot slot) {
            this.gauge = gauge;
            this.face = face;
            this.slot = slot;
        }
    }

    /** Shared pixel edges (no independently rounded spans) and symmetric signed drag snapping. */
    static final class Grid {
        private final int width, height;

        Grid(int width, int height) {
            this.width = width;
            this.height = height;
        }

        static int idealHeight(int width, int minRow, int maxRow) {
            return ROWS * Math.max(minRow, Math.min(maxRow, width / 10));
        }

        int columnEdge(int column) { return (int) ((long) column * width / COLUMNS); }
        int rowEdge(int row) { return (int) ((long) row * height / ROWS); }
        int snapColumns(float dx) { return snap(dx, width, COLUMNS); }
        int snapRows(float dy) { return snap(dy, height, ROWS); }

        private static int snap(float displacement, int extent, int divisions) {
            if (extent <= 0) return 0;
            int magnitude = Math.round(Math.abs(displacement) * divisions / extent);
            return displacement < 0 ? -magnitude : magnitude;
        }
    }

    private final Tile[] tiles;

    private MyDashLayout(Tile[] tiles) { this.tiles = tiles; }

    int size() { return tiles.length; }
    Tile tileAt(int index) { return tiles[index]; }

    /** Version followed by ordered gauge, face and one-digit lattice coordinates/spans. */
    String encode() {
        StringBuilder wire = new StringBuilder(VERSION);
        for (Tile tile : tiles) {
            Slot slot = tile.slot;
            wire.append(';').append(tile.gauge.name()).append(',').append(tile.face.name())
                    .append(',').append(slot.x).append(',').append(slot.y)
                    .append(',').append(slot.width).append(',').append(slot.height);
        }
        return wire.toString();
    }

    /** Reject the entire preference on invalid data; never silently drop or move a widget. */
    static MyDashLayout parse(String wire) {
        if (wire == null || wire.length() > MAX_ENCODED_LENGTH) return null;
        String[] pieces = wire.split(";", -1);
        if (!VERSION.equals(pieces[0]) || pieces.length > MAX_TILES + 1) return null;
        MyDashLayout layout = EMPTY;
        for (int i = 1; i < pieces.length; i++) {
            String[] fields = pieces[i].split(",", -1);
            if (fields.length != 6) return null;
            try {
                layout = layout.add(Gauge.valueOf(fields[0]), Face.valueOf(fields[1]),
                        digit(fields[2]), digit(fields[3]), digit(fields[4]), digit(fields[5]));
            } catch (IllegalArgumentException unknownId) {
                return null;
            }
            if (layout == null) return null;
        }
        return layout;
    }

    private static int digit(String text) {
        if (text.length() != 1) return -1;
        char c = text.charAt(0);
        return c >= '0' && c <= '9' ? c - '0' : -1;
    }

    /** The first minimum-size rectangle that fits, scanning left to right then top to bottom. */
    Slot findSpace(Face face) {
        if (face == null || size() >= MAX_TILES) return null;
        for (int y = 0; y <= ROWS - face.minRows; y++) {
            for (int x = 0; x <= COLUMNS - face.minColumns; x++) {
                if (fits(face, x, y, face.minColumns, face.minRows, -1)) {
                    return new Slot(x, y, face.minColumns, face.minRows);
                }
            }
        }
        return null;
    }

    MyDashLayout add(Gauge gauge, Face face) {
        if (face == null || !face.supports(gauge)) return null;
        Slot slot = findSpace(face);
        return slot == null ? null : append(new Tile(gauge, face, slot));
    }

    MyDashLayout add(Gauge gauge, Face face, int x, int y, int width, int height) {
        if (face == null || !face.supports(gauge) || size() >= MAX_TILES || !fits(face, x, y, width, height, -1)) return null;
        return append(new Tile(gauge, face, new Slot(x, y, width, height)));
    }

    /** Edit operations return null for rejection, or this if nothing would change. */
    MyDashLayout move(int index, int x, int y) {
        if (!hasIndex(index)) return null;
        Tile tile = tiles[index];
        Slot slot = tile.slot;
        return replace(index, tile.gauge, tile.face, x, y, slot.width, slot.height);
    }

    MyDashLayout resize(int index, int width, int height) {
        if (!hasIndex(index)) return null;
        Tile tile = tiles[index];
        return replace(index, tile.gauge, tile.face, tile.slot.x, tile.slot.y, width, height);
    }

    MyDashLayout edit(int index, Gauge gauge, Face face) {
        if (!hasIndex(index) || gauge == null || face == null) return null;
        Slot slot = tiles[index].slot;
        return replace(index, gauge, face, slot.x, slot.y, slot.width, slot.height);
    }

    MyDashLayout remove(int index) {
        if (!hasIndex(index)) return null;
        if (size() == 1) return EMPTY;
        Tile[] result = new Tile[size() - 1];
        System.arraycopy(tiles, 0, result, 0, index);
        System.arraycopy(tiles, index + 1, result, index, size() - index - 1);
        return new MyDashLayout(result);
    }

    private boolean hasIndex(int index) { return index >= 0 && index < size(); }

    private MyDashLayout replace(int index, Gauge gauge, Face face, int x, int y, int width, int height) {
        if (!face.supports(gauge)) return null;
        Tile old = tiles[index];
        Slot slot = old.slot;
        if (x == slot.x && y == slot.y && width == slot.width && height == slot.height
                && gauge == old.gauge && face == old.face) return this;
        if (!fits(face, x, y, width, height, index)) return null;
        Tile[] result = tiles.clone();
        result[index] = new Tile(gauge, face, new Slot(x, y, width, height));
        return new MyDashLayout(result);
    }

    private MyDashLayout append(Tile tile) {
        Tile[] result = Arrays.copyOf(tiles, size() + 1);
        result[size()] = tile;
        return new MyDashLayout(result);
    }

    private boolean fits(Face face, int x, int y, int width, int height, int except) {
        // Subtraction avoids accepting wrapped sums on untrusted coordinates/spans.
        if (!face.acceptsSpan(width, height) || x < 0 || y < 0
                || x > COLUMNS - width || y > ROWS - height) return false;
        for (int i = 0; i < size(); i++) {
            if (i != except && tiles[i].slot.overlaps(x, y, width, height)) return false;
        }
        return true;
    }
}
