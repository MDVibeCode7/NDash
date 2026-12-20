package one.ndash;

import one.ndash.MyDashLayout.Face;
import one.ndash.MyDashLayout.Gauge;
import one.ndash.MyDashLayout.Grid;
import one.ndash.MyDashLayout.Slot;

/** Host-side checks for the same lattice and serialization used by the native canvas. */
public final class MyDashLayoutTest {
    public static void main(String[] args) {
        faceLibrary();
        emptyLayout();
        addFindsFirstOpenSpace();
        gridRejectsCollisionsAndBoundsViolations();
        capsTheNumberOfWidgets();
        roundFaceNeedsTwoRows();
        removePreservesOrderAndFreesTheSlot();
        moveRejectsCollisionsAndPreservesOrder();
        resizeAndEditHonorBoundsAndMinimum();
        serializationPreservesOrderAndStyle();
        newGaugeIdsRoundTripWithoutChangingLegacyOrdinals();
        rawBrakeCannotUseUnverifiedScales();
        arcSweepRequiresTwoRows();
        segmentStripFitsOneRowWithoutReorderingLegacyFaces();
        steeringRoadFitsOnlySteeringAndNeedsThreeByTwo();
        parserRejectsCorruptionAndOutOfBoundsData();
        responsiveProjectionPreservesSlotsAndSharedEdges();
        dragSnapsByLogicalCellAtEitherSize();
        System.out.println("PASS: MyDashLayoutTest");
    }

    private static void faceLibrary() {
        String[] ids = {"DIGITAL", "RETRO", "MOTORSPORT", "SWEEP", "SEGMENTS", "STEERING_ROAD",
                "LED", "CHEVRONS", "RULER", "DOTS", "WEDGE", "TWIN",
                "HALO", "NEEDLE", "TURBINE", "TOWER", "HEX", "POD"};
        Face[] choices = Face.values();
        require(choices.length >= ids.length, "missing expanded My Dash gauge library");
        java.util.Set<String> labels = new java.util.HashSet<>();
        for (int i = 0; i < ids.length; i++) {
            Face face = choices[i];
            require(face.name().equals(ids[i]) && labels.add(face.label), "stable order and distinct name: " + ids[i]);
            if (i < 6) continue;
            int rows = i < 12 ? 1 : 2;
            slot(MyDashLayout.EMPTY.findSpace(face), 0, 0, 2, rows);
            for (Gauge gauge : Gauge.values()) {
                if (gauge == Gauge.BRAKE) continue; // Covered by rawBrakeCannotUseUnverifiedScales.
                String wire = "v1;" + gauge + "," + face + ",0,0,2," + rows;
                MyDashLayout draft = MyDashLayout.EMPTY.add(gauge, face);
                require(draft != null && wire.equals(draft.encode()), wire);
                require(wire.equals(MyDashLayout.parse(wire).encode()), "restore " + wire);
                require((twoTiles().edit(0, gauge, face) != null) == (rows == 1), "short edit " + wire);
                if (rows == 2) require(draft.resize(0, 2, 1) == null, "no squashed dial " + wire);
                String code = LookCode.encode(DashboardTheme.CARBON, null, new DashboardLayout(), wire);
                LookCode.Look look = LookCode.decode(code, value -> MyDashLayout.parse(value) != null);
                require(look != null && wire.equals(look.canvas), "look code round trip: " + wire);
                DashPreset preset = DashPreset.read(DashPreset.Kind.CANVAS, DashPreset.fromCanvas(draft).bytes());
                require(preset != null && wire.equals(preset.canvas.encode()), "USB preset round trip: " + wire);
            }
        }
    }

    private static void emptyLayout() {
        equal(0, MyDashLayout.EMPTY.size(), "empty layout has no tiles");
    }

    private static void addFindsFirstOpenSpace() {
        MyDashLayout empty = MyDashLayout.EMPTY;
        slot(empty.findSpace(Face.DIGITAL), 0, 0, 2, 1);
        MyDashLayout one = empty.add(Gauge.RPM, Face.DIGITAL);
        MyDashLayout two = one.add(Gauge.SPEED, Face.MOTORSPORT);
        MyDashLayout three = two.add(Gauge.BOOST, Face.DIGITAL);
        MyDashLayout four = three.add(Gauge.OIL, Face.DIGITAL);
        equal(0, empty.size(), "empty snapshot is unchanged");
        equal(1, one.size(), "previous snapshot is unchanged");
        require(two.tileAt(0).gauge == Gauge.RPM && two.tileAt(1).gauge == Gauge.SPEED, "insert order");
        slot(two.tileAt(1).slot, 2, 0, 2, 1);
        slot(three.tileAt(2).slot, 4, 0, 2, 1);
        slot(four.tileAt(3).slot, 0, 1, 2, 1);
    }

    private static void gridRejectsCollisionsAndBoundsViolations() {
        MyDashLayout base = MyDashLayout.EMPTY.add(Gauge.RPM, Face.DIGITAL, 2, 1, 2, 2);
        require(base != null, "valid explicit placement");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 1, 2, 2, 1) == null, "partial overlap");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 2, 1, 2, 2) == null, "same rectangle");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 4, 1, 2, 2) != null, "touching edges do not overlap");
        require(base.add(Gauge.BOOST, Face.DIGITAL, -1, 0, 2, 1) == null, "negative column");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 0, -1, 2, 1) == null, "negative row");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 5, 0, 2, 1) == null, "past right edge");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 0, 3, 2, 2) == null, "past bottom edge");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 0, 0, 1, 1) == null, "too narrow");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 0, 0, 2, 0) == null, "zero height");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 0, 0, Integer.MAX_VALUE, 1) == null, "overflowing width");
        require(base.add(Gauge.BOOST, Face.DIGITAL, Integer.MAX_VALUE, 0, 2, 1) == null, "overflowing position");
    }

    private static void capsTheNumberOfWidgets() {
        MyDashLayout full = MyDashLayout.EMPTY;
        for (int i = 0; i < 8; i++) {
            full = full.add(Gauge.RPM, Face.DIGITAL);
            require(full != null, "fits eight small tiles even with repeated gauge types");
        }
        equal(8, full.size(), "eight widgets");
        require(full.findSpace(Face.DIGITAL) == null, "at the tile cap even though space remains");
        require(full.add(Gauge.RPM, Face.DIGITAL, 0, 3, 2, 1) == null, "explicit add also respects cap");
    }

    private static void roundFaceNeedsTwoRows() {
        MyDashLayout empty = MyDashLayout.EMPTY;
        slot(empty.findSpace(Face.RETRO), 0, 0, 2, 2);
        require(empty.add(Gauge.RPM, Face.RETRO, 0, 0, 1, 2) == null, "round face needs two columns");
        require(empty.add(Gauge.RPM, Face.RETRO, 0, 0, 2, 1) == null, "round face needs two rows");
        MyDashLayout oneRowFree = empty.add(Gauge.SPEED, Face.DIGITAL, 0, 0, 6, 3);
        require(oneRowFree.findSpace(Face.RETRO) == null, "can't pack a round gauge into one empty row");
        slot(oneRowFree.findSpace(Face.MOTORSPORT), 0, 3, 2, 1);
    }

    private static void removePreservesOrderAndFreesTheSlot() {
        MyDashLayout base = MyDashLayout.EMPTY.add(Gauge.SPEED, Face.DIGITAL).add(Gauge.OIL, Face.DIGITAL)
                .add(Gauge.RPM, Face.DIGITAL);
        MyDashLayout reduced = base.remove(1);
        equal(3, base.size(), "remove cannot change the existing canvas");
        equal(2, reduced.size(), "one widget removed");
        require(reduced.tileAt(0).gauge == Gauge.SPEED && reduced.tileAt(1).gauge == Gauge.RPM, "survivor order");
        slot(reduced.tileAt(1).slot, 4, 0, 2, 1);
        slot(reduced.findSpace(Face.DIGITAL), 2, 0, 2, 1);
        require(reduced.remove(0).remove(0) == MyDashLayout.EMPTY, "removing the last widget yields empty");
        require(reduced.remove(-1) == null && reduced.remove(2) == null, "invalid indices rejected");
    }

    private static void moveRejectsCollisionsAndPreservesOrder() {
        MyDashLayout base = twoTiles();
        require(base.move(0, 2, 0) == null, "cannot move into another gauge");
        require(base.move(0, 5, 0) == null, "cannot move off-grid");
        require(base.move(0, 0, -1) == null, "cannot move above the grid");
        require(base.move(-1, 0, 0) == null && base.move(2, 0, 0) == null, "invalid move indices");
        require(base.move(0, 0, 0) == base, "snapping in place creates no change");
        MyDashLayout moved = base.move(0, 0, 1);
        slot(moved.tileAt(0).slot, 0, 1, 2, 1);
        slot(base.tileAt(0).slot, 0, 0, 2, 1);
        require(moved.tileAt(0).gauge == Gauge.RPM && moved.tileAt(1).gauge == Gauge.SPEED, "move keeps order");
    }

    private static void resizeAndEditHonorBoundsAndMinimum() {
        MyDashLayout base = twoTiles();
        require(base.resize(0, 3, 1) == null, "resize into a neighbor rejected");
        require(base.resize(0, 2, 5) == null, "resize past bottom rejected");
        require(base.resize(2, 2, 2) == null, "invalid resize index");
        require(base.resize(0, 2, 1) == base, "unchanged span creates no change");
        require(base.edit(0, Gauge.OIL, Face.RETRO) == null, "short slot cannot switch to round");
        MyDashLayout larger = base.resize(0, 2, 2);
        slot(larger.tileAt(0).slot, 0, 0, 2, 2);
        require(larger.edit(0, Gauge.RPM, Face.DIGITAL) == larger, "unchanged appearance creates no change");
        MyDashLayout retro = larger.edit(0, Gauge.OIL, Face.RETRO);
        require(retro.tileAt(0).gauge == Gauge.OIL && retro.tileAt(0).face == Face.RETRO, "edit gauge in place");
        require(retro.resize(0, 2, 1) == null, "round gauge cannot shrink to one row");
        slot(base.tileAt(0).slot, 0, 0, 2, 1);
    }

    private static MyDashLayout twoTiles() {
        return MyDashLayout.EMPTY.add(Gauge.RPM, Face.DIGITAL).add(Gauge.SPEED, Face.MOTORSPORT);
    }

    private static void serializationPreservesOrderAndStyle() {
        require("v1".equals(MyDashLayout.EMPTY.encode()), "versioned empty value");
        require(MyDashLayout.parse("v1") == MyDashLayout.EMPTY, "empty value round-trips");
        MyDashLayout layout = MyDashLayout.EMPTY.add(Gauge.LAT_G, Face.RETRO, 4, 2, 2, 2)
                .add(Gauge.COOLANT, Face.MOTORSPORT, 0, 0, 3, 1).add(Gauge.LAT_G, Face.DIGITAL, 0, 3, 2, 1);
        String wire = layout.encode();
        require(wire.equals("v1;LAT_G,RETRO,4,2,2,2;COOLANT,MOTORSPORT,0,0,3,1;LAT_G,DIGITAL,0,3,2,1"),
                "canonical data in insertion order");
        require(wire.length() <= 512, "bounded preference");
        for (int i = 0; i < wire.length(); i++) {
            char c = wire.charAt(i);
            require(c >= 32 && c < 127 && c != '|', "safe printable, single-line ASCII preference");
        }
        MyDashLayout read = MyDashLayout.parse(wire);
        require(read != null && read.encode().equals(wire), "encode-parse-encode is stable");
        equal(3, read.size(), "round-trip tile count");
        require(read.tileAt(0).gauge == Gauge.LAT_G && read.tileAt(0).face == Face.RETRO, "first tile intact");
        require(read.tileAt(1).gauge == Gauge.COOLANT && read.tileAt(1).face == Face.MOTORSPORT, "second tile intact");
        slot(read.tileAt(0).slot, 4, 2, 2, 2);
        slot(read.tileAt(1).slot, 0, 0, 3, 1);
        slot(read.tileAt(2).slot, 0, 3, 2, 1);
    }

    private static void newGaugeIdsRoundTripWithoutChangingLegacyOrdinals() {
        String[] oldIds = {"RPM", "SPEED", "BOOST", "OIL", "COOLANT", "LONG_G", "LAT_G"};
        for (int i = 0; i < oldIds.length; i++) {
            require(Gauge.values()[i].name().equals(oldIds[i]), "legacy gauge keeps its ordinal: " + oldIds[i]);
        }
        String wire = "v1;STEERING,DIGITAL,0,0,2,1;PEDAL,DIGITAL,2,0,2,1;BRAKE,DIGITAL,4,0,2,1"
                + ";CHARGE,DIGITAL,0,1,2,1;POWER,DIGITAL,2,1,2,1;TORQUE,DIGITAL,4,1,2,1";
        MyDashLayout layout = MyDashLayout.parse(wire);
        require(layout != null && layout.encode().equals(wire), "new gauge IDs round-trip in v1");
        require(layout.tileAt(1).gauge.label.contains("raw") && layout.tileAt(2).gauge.label.contains("raw"),
                "chooser distinguishes both raw inputs");
        require(layout.tileAt(3).gauge.label.equals("12V charge"), "12V charge is not labeled voltage");
        require(layout.tileAt(4).gauge.label.contains("estimate") && layout.tileAt(5).gauge.label.contains("estimate"),
                "chooser qualifies both engine-output estimates");
    }

    private static void rawBrakeCannotUseUnverifiedScales() {
        MyDashLayout empty = MyDashLayout.EMPTY;
        MyDashLayout digital = empty.add(Gauge.BRAKE, Face.DIGITAL, 0, 0, 3, 2);
        require(digital != null, "raw brake is available as a digital number");
        for (Face face : Face.values()) {
            if (face == Face.DIGITAL) continue;
            require(empty.add(Gauge.BRAKE, face) == null, "automatic placement rejects brake " + face);
            require(empty.add(Gauge.BRAKE, face, 0, 0, 3, 2) == null, "explicit placement rejects brake " + face);
            require(digital.edit(0, Gauge.BRAKE, face) == null, "edit rejects brake " + face);
            require(MyDashLayout.parse("v1;BRAKE," + face + ",0,0,3,2") == null, "parser rejects brake " + face);
        }
    }

    private static void arcSweepRequiresTwoRows() {
        String wire = "v1;LAT_G,SWEEP,0,0,2,2";
        MyDashLayout sweep = MyDashLayout.parse(wire);
        require(sweep != null && wire.equals(sweep.encode()), "Arc sweep round-trips in a two-row tile");
        Face face = sweep.tileAt(0).face;
        require(face.label.equals("Arc sweep"), "Arc sweep chooser label");
        slot(MyDashLayout.EMPTY.findSpace(face), 0, 0, 2, 2);
        require(sweep.resize(0, 2, 1) == null, "Arc sweep cannot resize to one row");
        require(twoTiles().edit(0, Gauge.RPM, face) == null, "one row can't switch to Arc sweep");
        require(MyDashLayout.parse("v1;RPM,SWEEP,0,0,2,1") == null, "parser also rejects a short sweep");
    }

    private static void segmentStripFitsOneRowWithoutReorderingLegacyFaces() {
        String[] oldIds = {"DIGITAL", "RETRO", "MOTORSPORT"};
        for (int i = 0; i < oldIds.length; i++) {
            require(Face.values()[i].name().equals(oldIds[i]), "legacy face keeps its ordinal: " + oldIds[i]);
        }
        String wire = "v1;RPM,SEGMENTS,0,0,2,1";
        MyDashLayout segments = MyDashLayout.parse(wire);
        require(segments != null && wire.equals(segments.encode()), "Segment strip round-trips in one row");
        Face face = segments.tileAt(0).face;
        require(face.label.equals("Segment strip"), "Segment strip chooser label");
        slot(MyDashLayout.EMPTY.findSpace(face), 0, 0, 2, 1);
        require(twoTiles().edit(0, Gauge.BOOST, face) != null, "one-row edit can select Segment strip");
        require(segments.resize(0, 1, 1) == null, "Segment strip retains the two-column floor");
    }

    private static void steeringRoadFitsOnlySteeringAndNeedsThreeByTwo() {
        String wire = "v1;STEERING,STEERING_ROAD,0,0,3,2";
        MyDashLayout road = MyDashLayout.parse(wire);
        require(road != null && wire.equals(road.encode()), "Steering road uses the same v1 lattice");
        Face face = road.tileAt(0).face;
        require(face.label.equals("Steering road"), "Steering road chooser label");
        MyDashLayout empty = MyDashLayout.EMPTY;
        slot(empty.findSpace(face), 0, 0, 3, 2);
        slot(empty.add(Gauge.STEERING, face).tileAt(0).slot, 0, 0, 3, 2);
        MyDashLayout split = empty.add(Gauge.SPEED, Face.DIGITAL, 2, 0, 2, 4);
        require(split.add(Gauge.STEERING, face) == null, "two narrow strips don't make a wide slot");
        require(road.resize(0, 2, 2) == null && road.resize(0, 3, 1) == null, "neither span may shrink below its minimum");
        require(MyDashLayout.parse("v1;STEERING,STEERING_ROAD,0,0,2,2") == null, "parser rejects a narrow road");
        require(MyDashLayout.parse("v1;STEERING,STEERING_ROAD,0,0,3,1") == null, "parser rejects a short road");
        MyDashLayout digital = empty.add(Gauge.STEERING, Face.DIGITAL, 0, 0, 3, 2);
        require(digital.edit(0, Gauge.STEERING, face) != null, "editor can switch steering into a fitting road tile");
        require(digital.resize(0, 2, 2).edit(0, Gauge.STEERING, face) == null, "edit cannot force a narrow road");
        for (Gauge gauge : Gauge.values()) {
            if (gauge == Gauge.STEERING) continue;
            require(empty.add(gauge, face) == null, "add rejects Steering road for " + gauge);
            require(digital.edit(0, gauge, face) == null, "edit rejects Steering road for " + gauge);
            require(MyDashLayout.parse("v1;" + gauge + ",STEERING_ROAD,0,0,3,2") == null,
                    "parser rejects Steering road for " + gauge);
        }
    }

    private static void parserRejectsCorruptionAndOutOfBoundsData() {
        String[] invalid = {null, "", "v2", "v1;", " v1", "v1\n", "v1|RPM,DIGITAL,0,0,2,1",
                "v1;RPM,DIGITAL,0,0,2", "v1;RPM,DIGITAL,0,0,2,1,0", "v1;;RPM,DIGITAL,0,0,2,1",
                "v1;RPM,DIGITAL,0,0,2,1;", "v1;RPM,DIGITAL,0,0,2,1\r\n", "v1;Unknown,DIGITAL,0,0,2,1",
                "v1;RPM,unknown,0,0,2,1", "v1;RPM,RETRO,0,0,2,1", "v1;RPM,DIGITAL,5,0,2,1",
                "v1;RPM,DIGITAL,0,4,2,1", "v1;RPM,DIGITAL,-1,0,2,1", "v1;RPM,DIGITAL,00,0,2,1",
                "v1;RPM,DIGITAL,\uff10,0,2,1", "v1;RPM,DIGITAL,0,0,2,2147483647", "v1;RPM,DIGITAL,0,0,0,1",
                "v1;RPM,DIGITAL,2,0,2,1;SPEED,MOTORSPORT,3,0,2,1"};
        for (String wire : invalid) require(MyDashLayout.parse(wire) == null, "must reject: " + wire);
        MyDashLayout full = MyDashLayout.EMPTY;
        for (int i = 0; i < 8; i++) full = full.add(Gauge.LONG_G, Face.DIGITAL);
        require(MyDashLayout.parse(full.encode()).size() == 8, "valid eight-tile encoding");
        require(MyDashLayout.parse(full.encode() + ";RPM,DIGITAL,0,3,2,1") == null, "reject ninth tile");
        StringBuilder tooLong = new StringBuilder(full.encode());
        while (tooLong.length() <= 512) tooLong.append(";RPM,DIGITAL,0,3,2,1");
        require(MyDashLayout.parse(tooLong.toString()) == null, "reject oversized preference");
    }

    private static void responsiveProjectionPreservesSlotsAndSharedEdges() {
        // Actual canvas width after the two body insets at 240 dpi; the grid grows only to 80 dp per row.
        Grid wide = new Grid(1854, Grid.idealHeight(1854, 96, 120));
        Grid compact = new Grid(1020, Grid.idealHeight(1020, 96, 120));
        equal(480, wide.rowEdge(4), "wide canvas height is capped");
        equal(408, compact.rowEdge(4), "compact canvas is shorter without reflow");
        Slot first = twoTiles().tileAt(0).slot;
        Slot second = twoTiles().tileAt(1).slot;
        for (Grid grid : new Grid[]{wide, compact, new Grid(1001, 391)}) {
            equal(0, grid.columnEdge(first.x), "first left edge");
            equal(grid.columnEdge(second.x), grid.columnEdge(first.x + first.width), "neighbors share one edge");
            for (int i = 0; i < MyDashLayout.COLUMNS; i++) {
                require(grid.columnEdge(i + 1) > grid.columnEdge(i), "ordered columns including at odd widths");
            }
        }
        Grid odd = new Grid(1001, 391);
        equal(1001, odd.columnEdge(6), "no leftover pixels at right edge");
        equal(391, odd.rowEdge(4), "no leftover pixels at bottom edge");
        equal(384, Grid.idealHeight(18, 96, 120), "short widths keep a scrollable minimum");
    }

    private static void dragSnapsByLogicalCellAtEitherSize() {
        for (Grid grid : new Grid[]{new Grid(1854, 480), new Grid(1020, 408)}) {
            float dx = grid.columnEdge(1), dy = grid.rowEdge(1);
            equal(0, grid.snapColumns(.49f * dx), "dead zone before half a cell");
            equal(1, grid.snapColumns(.5f * dx), "right snaps at half a cell");
            equal(-1, grid.snapColumns(-.5f * dx), "left snaps at half a cell");
            equal(2, grid.snapColumns(1.8f * dx), "multiple columns snap together");
            equal(1, grid.snapRows(.75f * dy), "down one logical row");
            equal(-2, grid.snapRows(-1.7f * dy), "up two logical rows");
        }
        equal(0, new Grid(0, 0).snapRows(40), "unmeasured canvas cannot snap");
    }

    private static void slot(Slot slot, int x, int y, int width, int height) {
        require(slot != null, "expected a slot");
        equal(x, slot.x, "column");
        equal(y, slot.y, "row");
        equal(width, slot.width, "column span");
        equal(height, slot.height, "row span");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void equal(int expected, int actual, String message) {
        if (expected != actual) throw new AssertionError(message + ": expected " + expected + ", got " + actual);
    }
}
