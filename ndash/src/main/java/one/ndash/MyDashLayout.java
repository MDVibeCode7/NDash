// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.Arrays;

/** Immutable, ordered dashboard layout; no Android or telemetry dependency. */
final class MyDashLayout {
    static final int COLUMNS = 12;
    static final int ROWS = 8;
    static final int MAX_TILES = 16;
    // Includes room for every v2 field at its longest spelling, not arbitrary input.
    static final int MAX_ENCODED_LENGTH = 1024;
    private static final int V1_MAX_LENGTH = 512, V1_MAX_TILES = 8;
    private static final int SCALE = 2; // v1 coordinates are on the original 6 by 4 lattice.
    static final MyDashLayout EMPTY = new MyDashLayout(new Tile[0]);

    enum Gauge {
        RPM("RPM"), SPEED("Speed"), BOOST("Boost"), OIL("Oil temperature"),
        COOLANT("Coolant temperature"), LONG_G("Longitudinal G"), LAT_G("Lateral G"),
        STEERING("Steering angle"), PEDAL("Accelerator (raw)"), BRAKE("Brake (raw)"),
        CHARGE("12V charge"), POWER("Power estimate"), TORQUE("Torque estimate"),
        DCT("DCT selector / target"), COMBINED_G("Combined G"), TEMP_DELTA("Oil − coolant"),
        LAST_100("Last 0–100 km/h"), BEST_100("Best 0–100 km/h"), LAST_60("Last 0–60 mph"), BEST_60("Best 0–60 mph"),
        LAST_60FT("Last 60 ft split"), LAST_EIGHTH("Last ⅛ mile"), LAST_QUARTER("Last ¼ mile"),
        BEST_QUARTER("Best ¼ mile"), FINISH_QUARTER("Last ¼ mile finish speed");

        final String label;
        Gauge(String label) { this.label = label; }

        boolean saved() { return ordinal() >= LAST_100.ordinal() && ordinal() <= FINISH_QUARTER.ordinal(); }
        boolean numeric() { return this != DCT && !saved(); }
    }

    enum Face {
        DIGITAL("Digital tile"), RETRO("Retro round", 3, 4), MOTORSPORT("Motorsport bar"),
        SWEEP("Arc sweep", 3, 4), SEGMENTS("Segment strip"), STEERING_ROAD("Steering road", 6, 4),
        LED("LED digits"), CHEVRONS("Rally chevrons"), RULER("HUD ruler"),
        DOTS("Dot matrix"), WEDGE("Rising wedge"), TWIN("Twin stacks"),
        HALO("Halo ring", 3, 4), NEEDLE("Club needle", 3, 4), TURBINE("Turbine dial", 3, 4),
        TOWER("Vertical column", 3, 4), HEX("Hex frame", 3, 4), POD("Side pod", 3, 4),
        AUTO("Auto"), PIT_BOARD("Pit board"), PEAK_BAR("Peak bar"), TRACE("Mini trace"), BALANCE("Centre bar"),
        RACE_TACH("Race tach", 5, 2), REV_LAMPS("Rev lamps", 3, 2), G_TRACE("G trace", 3, 4);

        final String label;
        final int minColumns, minRows;
        Face(String label) { this(label, 2, 2); }
        Face(String label, int minColumns, int minRows) {
            this.label = label;
            this.minColumns = minColumns;
            this.minRows = minRows;
        }

        boolean supports(Gauge gauge) {
            if (gauge == null) return false;
            if (gauge == Gauge.BRAKE) return this == DIGITAL;
            if (!gauge.numeric()) return this == DIGITAL || this == PIT_BOARD;
            if (this == STEERING_ROAD) return gauge == Gauge.STEERING;
            if (this == RACE_TACH || this == REV_LAMPS) return gauge == Gauge.RPM;
            if (this == G_TRACE) return gauge == Gauge.COMBINED_G;
            if (this == BALANCE) return gauge == Gauge.LONG_G || gauge == Gauge.LAT_G
                    || gauge == Gauge.STEERING || gauge == Gauge.TEMP_DELTA;
            return true;
        }

        boolean acceptsSpan(int width, int height) { return width >= minColumns && height >= minRows; }
    }

    enum Mode {
        LIVE("Live only"), BOTH("Live + peak"), PEAK("Peak only"), RANGE("Low + high");
        final String label;
        Mode(String label) { this.label = label; }
    }

    enum Digits {
        AUTO("Auto"), SMALL("Small"), MEDIUM("Medium"), LARGE("Large");
        final String label;
        Digits(String label) { this.label = label; }
    }

    enum Accent {
        THEME("Theme"), RED("Red"), ICE("Ice"), AMBER("Amber"), WHITE("White");
        final String label;
        Accent(String label) { this.label = label; }
    }

    enum Preset {
        DAILY("Daily"), TRACK("Track"), PIT_WALL("Pit wall");
        final String label;
        Preset(String label) { this.label = label; }
    }

    static MyDashLayout preset(Preset preset) {
        if (preset == null) return null;
        switch (preset) {
            case DAILY:
                return EMPTY
                        .put(Gauge.RPM, Face.NEEDLE, 0, 0, 4, 5)
                        .put(Gauge.SPEED, Face.HALO, 4, 0, 4, 5, Mode.BOTH, Accent.RED, Digits.LARGE)
                        .put(Gauge.BOOST, Face.TOWER, 8, 0, 4, 5)
                        .put(Gauge.OIL, Face.TRACE, 0, 5, 3, 3)
                        .put(Gauge.COOLANT, Face.TRACE, 3, 5, 3, 3)
                        .put(Gauge.POWER, Face.SEGMENTS, 6, 5, 3, 3)
                        .put(Gauge.TORQUE, Face.PEAK_BAR, 9, 5, 3, 3);
            case TRACK:
                return EMPTY
                        .put(Gauge.RPM, Face.RACE_TACH, 0, 0, 12, 2)
                        .put(Gauge.COMBINED_G, Face.G_TRACE, 0, 2, 3, 6)
                        .put(Gauge.SPEED, Face.DIGITAL, 3, 2, 4, 4, Mode.BOTH, Accent.WHITE, Digits.LARGE)
                        .put(Gauge.DCT, Face.DIGITAL, 7, 2, 2, 4, Mode.LIVE, Accent.RED, Digits.LARGE)
                        .put(Gauge.BOOST, Face.TRACE, 9, 2, 3, 4)
                        .put(Gauge.OIL, Face.PEAK_BAR, 3, 6, 3, 2)
                        .put(Gauge.COOLANT, Face.SEGMENTS, 6, 6, 3, 2)
                        .put(Gauge.POWER, Face.PEAK_BAR, 9, 6, 3, 2);
            case PIT_WALL:
                return EMPTY
                        .put(Gauge.SPEED, Face.DIGITAL, 0, 0, 3, 2)
                        .put(Gauge.RPM, Face.SEGMENTS, 3, 0, 4, 2)
                        .put(Gauge.BOOST, Face.PEAK_BAR, 7, 0, 3, 2)
                        .put(Gauge.DCT, Face.DIGITAL, 10, 0, 2, 2, Mode.LIVE, Accent.RED, Digits.MEDIUM)
                        .put(Gauge.POWER, Face.TRACE, 0, 2, 3, 2)
                        .put(Gauge.TORQUE, Face.TRACE, 3, 2, 3, 2)
                        .put(Gauge.OIL, Face.PEAK_BAR, 6, 2, 3, 2)
                        .put(Gauge.COOLANT, Face.PEAK_BAR, 9, 2, 3, 2)
                        .put(Gauge.LAT_G, Face.BALANCE, 0, 4, 3, 2, Mode.RANGE, Accent.ICE, Digits.MEDIUM)
                        .put(Gauge.LONG_G, Face.BALANCE, 3, 4, 3, 2, Mode.RANGE, Accent.ICE, Digits.MEDIUM)
                        .put(Gauge.STEERING, Face.BALANCE, 6, 4, 3, 2, Mode.RANGE, Accent.ICE, Digits.MEDIUM)
                        .put(Gauge.CHARGE, Face.SEGMENTS, 9, 4, 3, 2, Mode.LIVE, Accent.ICE, Digits.MEDIUM)
                        .put(Gauge.PEDAL, Face.DIGITAL, 0, 6, 3, 2, Mode.LIVE, Accent.RED, Digits.MEDIUM)
                        .put(Gauge.BRAKE, Face.DIGITAL, 3, 6, 3, 2, Mode.LIVE, Accent.RED, Digits.MEDIUM)
                        .put(Gauge.LAST_100, Face.DIGITAL, 6, 6, 3, 2, Mode.LIVE, Accent.WHITE, Digits.MEDIUM)
                        .put(Gauge.BEST_100, Face.DIGITAL, 9, 6, 3, 2, Mode.LIVE, Accent.AMBER, Digits.MEDIUM);
            default: throw new AssertionError(preset);
        }
    }

    private MyDashLayout put(Gauge gauge, Face face, int x, int y, int width, int height) {
        return put(gauge, face, x, y, width, height, Mode.BOTH, Accent.RED, Digits.MEDIUM);
    }

    private MyDashLayout put(Gauge gauge, Face face, int x, int y, int width, int height,
                             Mode mode, Accent accent, Digits digits) {
        return add(new Tile(gauge, face, new Slot(x, y, width, height), mode, digits, accent, true, mode != Mode.LIVE));
    }

    static boolean supports(Gauge gauge, Face face, Mode mode) {
        if (mode == null || face == null || !face.supports(gauge)) return false;
        if (!gauge.numeric() || face == Face.STEERING_ROAD) return mode == Mode.LIVE;
        return mode != Mode.PEAK || (face != Face.TRACE && face != Face.G_TRACE);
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
        final Mode mode;
        final Digits digits;
        final Accent accent;
        final boolean label, marker;

        private Tile(Gauge gauge, Face face, Slot slot) {
            this(gauge, face, slot, Mode.LIVE, Digits.AUTO, Accent.THEME, true, false);
        }

        private Tile(Gauge gauge, Face face, Slot slot, Mode mode, Digits digits, Accent accent,
                     boolean label, boolean marker) {
            this.gauge = gauge;
            this.face = face;
            this.slot = slot;
            this.mode = mode;
            this.digits = digits;
            this.accent = accent;
            this.label = label;
            this.marker = marker;
        }

        Face effectiveFace() {
            if (face != Face.AUTO) return face;
            if (gauge == Gauge.RPM) {
                if (slot.width >= 4 && slot.height >= 5) return Face.NEEDLE;
                return Face.SWEEP.acceptsSpan(slot.width, slot.height) ? Face.SWEEP : Face.MOTORSPORT;
            }
            if (Face.BALANCE.supports(gauge)) return Face.BALANCE;
            if (gauge == Gauge.SPEED || gauge == Gauge.PEDAL) return Face.DIGITAL;
            if (slot.height > slot.width && Face.TOWER.acceptsSpan(slot.width, slot.height)) return Face.TOWER;
            return Face.PEAK_BAR;
        }

        // DCT and saved runs always need their titles, regardless of the stored label flag.
        boolean canToggleLabel() { return gauge.numeric(); }

        boolean canToggleMarker() {
            // Both and Range have a caption dot. Peak only needs a mark on the scale itself.
            if (mode != Mode.PEAK) return mode == Mode.BOTH || mode == Mode.RANGE;
            Face rendered = effectiveFace();
            return rendered != Face.DIGITAL && rendered != Face.LED && rendered != Face.PIT_BOARD;
        }

        private Tile at(Slot next) {
            return new Tile(gauge, face, next, mode, digits, accent, label, marker);
        }

        private boolean legacy() {
            // v1 never allowed a single-column tile, even for a compact digital reading.
            return gauge.ordinal() <= Gauge.TORQUE.ordinal() && face.ordinal() <= Face.POD.ordinal()
                    && mode == Mode.LIVE && digits == Digits.AUTO && accent == Accent.THEME && label && !marker
                    && slot.width >= 2 * SCALE && slot.x % SCALE == 0 && slot.y % SCALE == 0
                    && slot.width % SCALE == 0 && slot.height % SCALE == 0;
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
            return (ROWS / SCALE) * Math.max(minRow, Math.min(maxRow, width / 10));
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

    /** Use the oldest lossless representation, even after editing or undoing an import. */
    private boolean legacy() {
        if (size() > V1_MAX_TILES) return false;
        for (Tile tile : tiles) if (!tile.legacy()) return false;
        return true;
    }

    String encode() {
        boolean old = legacy();
        int scale = old ? SCALE : 1;
        StringBuilder wire = new StringBuilder(old ? "v1" : "v2");
        for (Tile tile : tiles) {
            Slot slot = tile.slot;
            wire.append(';').append(tile.gauge.name()).append(',').append(tile.face.name())
                    .append(',').append(slot.x / scale).append(',').append(slot.y / scale)
                    .append(',').append(slot.width / scale).append(',').append(slot.height / scale);
            if (!old) wire.append(',').append(tile.mode.name()).append(',').append(tile.digits.name())
                    .append(',').append(tile.accent.name()).append(',').append(tile.label ? '1' : '0')
                    .append(',').append(tile.marker ? '1' : '0');
        }
        return wire.toString();
    }

    /** Imports never invoke auto-placement or collision resolution. Reject the whole malformed layout. */
    static MyDashLayout parse(String wire) {
        if (wire == null || wire.length() > MAX_ENCODED_LENGTH) return null;
        String[] pieces = wire.split(";", MAX_TILES + 2);
        boolean old = "v1".equals(pieces[0]);
        if (old) {
            if (wire.length() > V1_MAX_LENGTH || pieces.length > V1_MAX_TILES + 1) return null;
        } else if (!"v2".equals(pieces[0]) || pieces.length > MAX_TILES + 1) return null;
        int scale = old ? SCALE : 1;
        MyDashLayout layout = EMPTY;
        for (int i = 1; i < pieces.length; i++) {
            String[] f = pieces[i].split(",", 12);
            if (f.length != (old ? 6 : 11)) return null;
            try {
                Gauge gauge = Gauge.valueOf(f[0]);
                Face face = Face.valueOf(f[1]);
                Slot slot = new Slot(number(f[2]) * scale, number(f[3]) * scale,
                        number(f[4]) * scale, number(f[5]) * scale);
                Tile tile = old ? new Tile(gauge, face, slot) : new Tile(gauge, face, slot,
                        Mode.valueOf(f[6]), Digits.valueOf(f[7]), Accent.valueOf(f[8]), bit(f[9]), bit(f[10]));
                if (old && !tile.legacy()) return null;
                layout = layout.add(tile);
            } catch (IllegalArgumentException malformed) {
                return null;
            }
            if (layout == null) return null;
        }
        if (!old && layout.legacy()) return null; // No alternate spellings, including an empty v2.
        return layout;
    }

    private static boolean bit(String text) {
        if ("1".equals(text)) return true;
        if ("0".equals(text)) return false;
        throw new IllegalArgumentException("Invalid flag");
    }

    private static int number(String text) {
        int length = text.length();
        if (length == 0 || length > 2 || length == 2 && text.charAt(0) == '0') return -1;
        int value = 0;
        for (int i = 0; i < length; i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') return -1;
            value = value * 10 + (c - '0');
        }
        return value;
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
        return add(new Tile(gauge, face, new Slot(x, y, width, height)));
    }

    private MyDashLayout add(Tile tile) {
        Slot s = tile.slot;
        if (size() >= MAX_TILES || !supports(tile.gauge, tile.face, tile.mode)
                || !fits(tile.face, s.x, s.y, s.width, s.height, -1)) return null;
        return append(tile);
    }

    /** Edit operations return null for rejection, or this if nothing would change. */
    MyDashLayout move(int index, int x, int y) {
        if (!hasIndex(index)) return null;
        Slot slot = tiles[index].slot;
        return place(index, x, y, slot.width, slot.height);
    }

    MyDashLayout resize(int index, int width, int height) {
        if (!hasIndex(index)) return null;
        Slot slot = tiles[index].slot;
        return place(index, slot.x, slot.y, width, height);
    }

    /** An exact drop on another origin exchanges slots. Merely crossing an edge is not a swap. */
    MyDashLayout smartMove(int index, int x, int y) {
        MyDashLayout placed = move(index, x, y);
        if (placed != null || !hasIndex(index)) return placed;
        for (int i = 0; i < size(); i++) {
            Slot s = tiles[i].slot;
            if (s.x == x && s.y == y) return swap(index, i);
        }
        return null;
    }

    MyDashLayout swap(int i, int j) {
        if (!hasIndex(i) || !hasIndex(j)) return null;
        if (i == j) return this;
        Tile a = tiles[i], b = tiles[j];
        if (!a.face.acceptsSpan(b.slot.width, b.slot.height) || !b.face.acceptsSpan(a.slot.width, a.slot.height)) return null;
        Tile[] result = tiles.clone();
        result[i] = a.at(b.slot);
        result[j] = b.at(a.slot);
        return new MyDashLayout(result);
    }

    /** Borrow only from the touched edge. Work on a private copy so even a late refusal is atomic. */
    MyDashLayout smartResize(int index, int width, int height) {
        if (!hasIndex(index)) return null;
        Tile tile = tiles[index];
        Slot s = tile.slot;
        if (!inBounds(tile.face, s.x, s.y, width, height)) return null;
        MyDashLayout strict = resize(index, width, height);
        if (strict != null) return strict;
        // Shrink before growing. When both edges grow, the corner can yield on either axis.
        MyDashLayout result = stretch(index, width, height, height >= s.height);
        if (result != null || width <= s.width || height <= s.height) return result;
        result = stretch(index, width, height, false);
        if (result != null) return result;

        int dw = width - s.width, dh = height - s.height;
        if (dw == 1 && dh == 1) return null; // Both possible paths already failed.
        // Pushes never move a far edge left or up. Any crossed tile must fit to the
        // right or below, and even neighbors outside the drop need their minimum area.
        int free = COLUMNS * ROWS - width * height;
        for (int i = 0; i < size(); i++) {
            if (i == index) continue;
            Face face = tiles[i].face;
            free -= face.minColumns * face.minRows;
            if (free < 0) return null;
            if (s.x + width + face.minColumns > COLUMNS && s.y + height + face.minRows > ROWS
                    && tiles[i].slot.overlaps(s.x, s.y, width, height)) return null;
        }

        // Reuse one scratch layout per depth (at most 16 steps) and remember one failed
        // geometry per span. Neither table grows with the number of paths.
        int[][] path = new int[dw + dh + 1][];
        path[0] = resizeBounds();
        int[][] failed = new int[(dw + 1) * (dh + 1)][];
        return interleave(index, width, height, path, failed, 0);
    }

    // Each scratch rectangle is [left, top, right, bottom]. Only materialize immutable
    // slots and tiles once a complete resize succeeds, never for speculative pushes.
    private static final int EDGES = 4;

    private int[] resizeBounds() {
        int[] bounds = new int[EDGES * size()];
        for (int i = 0; i < size(); i++) {
            Slot s = tiles[i].slot;
            int p = EDGES * i;
            bounds[p] = s.x;
            bounds[p + 1] = s.y;
            bounds[p + 2] = s.x + s.width;
            bounds[p + 3] = s.y + s.height;
        }
        return bounds;
    }

    private MyDashLayout resized(int[] bounds) {
        Tile[] result = tiles.clone();
        for (int i = 0; i < size(); i++) {
            int p = EDGES * i, x = bounds[p], y = bounds[p + 1];
            int w = bounds[p + 2] - x, h = bounds[p + 3] - y;
            Slot s = tiles[i].slot;
            if (s.x != x || s.y != y || s.width != w || s.height != h) {
                result[i] = tiles[i].at(new Slot(x, y, w, h));
            }
        }
        return new MyDashLayout(result);
    }

    private MyDashLayout stretch(int index, int width, int height, boolean acrossFirst) {
        int[] work = resizeBounds();
        Slot s = tiles[index].slot;
        int w = s.width, h = s.height;
        // Shrink directly, but grow one cell per push so a nearer tile cannot jump past a farther one.
        while (w != width || h != height) {
            boolean across = w != width && (acrossFirst || h == height);
            if (across) w = Math.min(w + 1, width);
            else h = Math.min(h + 1, height);
            if (!push(work, index, s.x, s.y, s.x + w, s.y + h, across)) return null;
        }
        return resized(work);
    }

    private MyDashLayout interleave(int index, int width, int height, int[][] path, int[][] failed, int depth) {
        int[] work = path[depth];
        if (depth == path.length - 1) return resized(work);
        Slot s = tiles[index].slot;
        int w = work[EDGES * index + 2] - s.x, h = work[EDGES * index + 3] - s.y;
        int key = (w - s.width) * (height - s.height + 1) + h - s.height;
        // Different paths to the same span can move neighbors differently. Only skip an
        // exact match; replacing a previous failure can cost a retry, never a legal path.
        if (Arrays.equals(work, failed[key])) return null;
        if (path[depth + 1] == null) path[depth + 1] = new int[work.length];
        int[] next = path[depth + 1];
        for (int axis = 0; axis < 2; axis++) {
            int nextW = axis == 0 ? w + 1 : w;
            int nextH = axis == 0 ? h : h + 1;
            if (nextW > width || nextH > height) continue;
            System.arraycopy(work, 0, next, 0, work.length);
            if (!push(next, index, s.x, s.y, s.x + nextW, s.y + nextH, axis == 0)) continue;
            MyDashLayout result = interleave(index, width, height, path, failed, depth + 1);
            if (result != null) return result;
        }
        if (failed[key] == null) failed[key] = new int[work.length];
        System.arraycopy(work, 0, failed[key], 0, work.length);
        return null;
    }

    /** Trim the near side of each neighbor, keeping its far edge until the fixed face minimum.
     * Then propagate only the remaining displacement. Each step advances at least two cells
     * along a single axis, so recursion is bounded by the length of that axis. */
    private boolean push(int[] work, int index, int x, int y, int right, int bottom, boolean across) {
        if (!inBounds(tiles[index].face, x, y, right - x, bottom - y)) return false;
        int p = EDGES * index;
        work[p] = x;
        work[p + 1] = y;
        work[p + 2] = right;
        work[p + 3] = bottom;
        for (int i = 0; i < size(); i++) {
            if (i == index) continue;
            int q = EDGES * i, nx = work[q], ny = work[q + 1], nr = work[q + 2], nb = work[q + 3];
            if (nx >= right || ny >= bottom || nr <= x || nb <= y) continue;
            Face face = tiles[i].face;
            if (across) {
                if (!push(work, i, right, ny, Math.max(nr, right + face.minColumns), nb, true)) return false;
            } else if (!push(work, i, nx, bottom, nr, Math.max(nb, bottom + face.minRows), false)) return false;
        }
        return true;
    }

    MyDashLayout edit(int index, Gauge gauge, Face face) {
        if (!hasIndex(index)) return null;
        Tile t = tiles[index];
        Mode mode = supports(gauge, face, t.mode) ? t.mode : Mode.LIVE;
        return configure(index, gauge, face, mode, t.digits, t.accent, t.label, t.marker);
    }

    MyDashLayout configure(int index, Gauge gauge, Face face, Mode mode, Digits digits, Accent accent,
                           boolean label, boolean marker) {
        if (!hasIndex(index) || !supports(gauge, face, mode) || digits == null || accent == null) return null;
        Tile t = tiles[index];
        if (!face.acceptsSpan(t.slot.width, t.slot.height)) return null;
        if (t.gauge == gauge && t.face == face && t.mode == mode && t.digits == digits
                && t.accent == accent && t.label == label && t.marker == marker) return this;
        return replace(index, new Tile(gauge, face, t.slot, mode, digits, accent, label, marker));
    }

    /** Split only inside the selected rectangle. Keep its face, favoring the longer usable axis. */
    MyDashLayout split(int index, boolean peak) {
        if (!hasIndex(index) || size() >= MAX_TILES) return null;
        Tile t = tiles[index];
        if (peak && !t.gauge.numeric()) return null;
        Slot s = t.slot;
        boolean wide = s.width >= t.face.minColumns + Face.DIGITAL.minColumns;
        boolean tall = s.height >= t.face.minRows + Face.DIGITAL.minRows;
        if (!wide && !tall) return null;
        Slot first, second;
        if (wide && (!tall || s.width >= s.height)) {
            int w = Math.max(t.face.minColumns, (s.width + 1) / 2);
            first = new Slot(s.x, s.y, w, s.height);
            second = new Slot(s.x + w, s.y, s.width - w, s.height);
        } else {
            int h = Math.max(t.face.minRows, (s.height + 1) / 2);
            first = new Slot(s.x, s.y, s.width, h);
            second = new Slot(s.x, s.y + h, s.width, s.height - h);
        }
        Tile kept = peak ? new Tile(t.gauge, t.face, first, Mode.LIVE, t.digits, t.accent, t.label, false) : t.at(first);
        Tile added = new Tile(peak ? t.gauge : otherReading(t.gauge), Face.DIGITAL, second,
                peak ? Mode.PEAK : Mode.LIVE, t.digits, t.accent, true, false);
        return replace(index, kept).add(added);
    }

    private Gauge otherReading(Gauge current) {
        for (Gauge gauge : Gauge.values()) {
            if (!gauge.numeric()) continue;
            boolean used = false;
            for (Tile tile : tiles) if (tile.gauge == gauge) { used = true; break; }
            if (!used) return gauge;
        }
        return current == Gauge.RPM ? Gauge.SPEED : Gauge.RPM;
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

    private MyDashLayout place(int index, int x, int y, int width, int height) {
        Tile old = tiles[index];
        Slot slot = old.slot;
        if (x == slot.x && y == slot.y && width == slot.width && height == slot.height) return this;
        if (!fits(old.face, x, y, width, height, index)) return null;
        return replace(index, old.at(new Slot(x, y, width, height)));
    }

    private MyDashLayout replace(int index, Tile tile) {
        Tile[] result = tiles.clone();
        result[index] = tile;
        return new MyDashLayout(result);
    }

    private MyDashLayout append(Tile tile) {
        Tile[] result = Arrays.copyOf(tiles, size() + 1);
        result[size()] = tile;
        return new MyDashLayout(result);
    }

    private static boolean inBounds(Face face, int x, int y, int width, int height) {
        // Subtraction avoids accepting wrapped sums on untrusted coordinates/spans.
        return face.acceptsSpan(width, height) && x >= 0 && y >= 0 && x <= COLUMNS - width && y <= ROWS - height;
    }

    private boolean fits(Face face, int x, int y, int width, int height, int except) {
        if (!inBounds(face, x, y, width, height)) return false;
        for (int i = 0; i < size(); i++) {
            if (i != except && tiles[i].slot.overlaps(x, y, width, height)) return false;
        }
        return true;
    }
}
