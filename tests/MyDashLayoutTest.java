package one.ndash;

import one.ndash.MyDashLayout.Accent;
import one.ndash.MyDashLayout.Digits;
import one.ndash.MyDashLayout.Face;
import one.ndash.MyDashLayout.Gauge;
import one.ndash.MyDashLayout.Grid;
import one.ndash.MyDashLayout.Mode;
import one.ndash.MyDashLayout.Preset;
import one.ndash.MyDashLayout.Slot;
import one.ndash.MyDashLayout.Tile;

/** Host-side checks for the same lattice and serialization used by the native canvas. */
public final class MyDashLayoutTest {
    public static void main(String[] args) {
        equal(12, MyDashLayout.COLUMNS, "half-column grid");
        equal(8, MyDashLayout.ROWS, "half-row grid");
        equal(16, MyDashLayout.MAX_TILES, "dense tile cap");
        slot(MyDashLayout.parse("v1;STEERING,STEERING_ROAD,3,2,3,2").tileAt(0).slot, 6, 4, 6, 4);
        faceLibrary();
        emptyLayout();
        addFindsFirstOpenSpace();
        gridRejectsCollisionsAndBoundsViolations();
        capsTheNumberOfWidgets();
        roundFaceNeedsTwoRows();
        removePreservesOrderAndFreesTheSlot();
        moveRejectsCollisionsAndPreservesOrder();
        resizeAndEditHonorBoundsAndMinimum();
        namedSettings();
        halfGridCanonicalWire();
        serializationPreservesOrderAndStyle();
        newGaugeIdsRoundTripWithoutChangingLegacyOrdinals();
        rawBrakeCannotUseUnverifiedScales();
        arcSweepRequiresTwoRows();
        segmentStripFitsOneRowWithoutReorderingLegacyFaces();
        steeringRoadFitsOnlySteeringAndNeedsThreeByTwo();
        parserRejectsCorruptionAndOutOfBoundsData();
        responsiveProjectionPreservesSlotsAndSharedEdges();
        dragSnapsByLogicalCellAtEitherSize();
        configurationMatrix();
        autoAndFixedFaces();
        builtInPresets();
        smartResizePreservesNeighbors();
        largeResizePreservesNeighborOrder();
        mixedResizeFollowsUnitSteps();
        sameSpanDifferentNeighbors();
        mixedResizeCanTurnMoreThanTwice();
        smartMoveAndSwap();
        splitWithinOriginalSlot();
        legacyGeometryMatrix();
        denseEditsRemainAtomic();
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
            slot(MyDashLayout.EMPTY.findSpace(face), 0, 0, rows == 1 ? 2 : 3, rows * 2);
            for (Gauge gauge : Gauge.values()) {
                if (gauge.ordinal() > Gauge.TORQUE.ordinal()) continue; // v1 library only.
                if (gauge == Gauge.BRAKE) continue; // Covered by rawBrakeCannotUseUnverifiedScales.
                String wire = "v1;" + gauge + "," + face + ",0,0,2," + rows;
                MyDashLayout first = MyDashLayout.EMPTY.add(gauge, face);
                slot(first.tileAt(0).slot, 0, 0, rows == 1 ? 2 : 3, rows * 2);
                MyDashLayout draft = MyDashLayout.EMPTY.add(gauge, face, 0, 0, 4, rows * 2);
                require(draft != null && wire.equals(draft.encode()), wire);
                require(wire.equals(MyDashLayout.parse(wire).encode()), "restore " + wire);
                require((twoTiles().edit(0, gauge, face) != null) == (rows == 1), "short edit " + wire);
                if (rows == 2) require(draft.resize(0, 4, 2) == null, "no squashed dial " + wire);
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
        slot(empty.findSpace(Face.DIGITAL), 0, 0, 2, 2);
        MyDashLayout one = empty.add(Gauge.RPM, Face.DIGITAL);
        MyDashLayout two = one.add(Gauge.SPEED, Face.MOTORSPORT);
        MyDashLayout three = two.add(Gauge.BOOST, Face.DIGITAL);
        MyDashLayout four = three.add(Gauge.OIL, Face.DIGITAL);
        equal(0, empty.size(), "empty snapshot is unchanged");
        equal(1, one.size(), "previous snapshot is unchanged");
        require(two.tileAt(0).gauge == Gauge.RPM && two.tileAt(1).gauge == Gauge.SPEED, "insert order");
        slot(two.tileAt(1).slot, 2, 0, 2, 2);
        slot(three.tileAt(2).slot, 4, 0, 2, 2);
        slot(four.tileAt(3).slot, 6, 0, 2, 2);
        MyDashLayout seven = four.add(Gauge.RPM, Face.DIGITAL).add(Gauge.OIL, Face.DIGITAL).add(Gauge.OIL, Face.DIGITAL);
        slot(seven.tileAt(6).slot, 0, 2, 2, 2);
        MyDashLayout odd = empty.add(Gauge.SPEED, Face.DIGITAL, 0, 0, 3, 3);
        slot(odd.findSpace(Face.DIGITAL), 3, 0, 2, 2);
        slot(odd.resize(0, 12, 3).findSpace(Face.DIGITAL), 0, 3, 2, 2);
    }

    private static void gridRejectsCollisionsAndBoundsViolations() {
        MyDashLayout base = MyDashLayout.EMPTY.add(Gauge.RPM, Face.DIGITAL, 2, 1, 2, 2);
        require(base != null, "valid explicit placement");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 1, 2, 2, 2) == null, "partial overlap");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 2, 1, 2, 2) == null, "same rectangle");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 4, 1, 2, 2) != null, "touching edges do not overlap");
        require(base.add(Gauge.BOOST, Face.DIGITAL, -1, 0, 2, 2) == null, "negative column");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 0, -1, 2, 2) == null, "negative row");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 11, 0, 2, 2) == null, "past right edge");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 0, 7, 2, 2) == null, "past bottom edge");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 0, 0, 1, 2) == null, "too narrow");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 0, 0, 2, 0) == null, "zero height");
        require(base.add(Gauge.BOOST, Face.DIGITAL, 0, 0, Integer.MAX_VALUE, 2) == null, "overflowing width");
        require(base.add(Gauge.BOOST, Face.DIGITAL, Integer.MAX_VALUE, 0, 2, 2) == null, "overflowing position");
    }

    private static void capsTheNumberOfWidgets() {
        MyDashLayout full = MyDashLayout.EMPTY;
        for (int i = 0; i < 8; i++) {
            full = full.add(Gauge.RPM, Face.DIGITAL);
            require(full != null, "fits eight small tiles even with repeated gauge types");
        }
        equal(8, full.size(), "eight widgets");
        for (int i = 8; i < 16; i++) {
            full = full.add(Gauge.RPM, Face.DIGITAL);
            require(full != null, "fits sixteen small tiles");
        }
        equal(16, full.size(), "sixteen widgets");
        require(MyDashLayout.parse(full.encode()).size() == 16, "v2 accepts sixteen actual tiles");
        require(MyDashLayout.parse(full.encode() + ";RPM,DIGITAL,0,6,2,2,LIVE,AUTO,THEME,1,0") == null,
                "v2 rejects a seventeenth non-overlapping tile");
        require(full.findSpace(Face.DIGITAL) == null, "at the tile cap even though space remains");
        require(full.add(Gauge.RPM, Face.DIGITAL, 0, 6, 2, 2) == null, "explicit add also respects cap");
    }

    private static void roundFaceNeedsTwoRows() {
        MyDashLayout empty = MyDashLayout.EMPTY;
        slot(empty.findSpace(Face.RETRO), 0, 0, 3, 4);
        require(empty.add(Gauge.RPM, Face.RETRO, 0, 0, 2, 4) == null, "round face needs three half-columns");
        require(empty.add(Gauge.RPM, Face.RETRO, 0, 0, 3, 3) == null, "round face needs two rows");
        MyDashLayout oneRowFree = empty.add(Gauge.SPEED, Face.DIGITAL, 0, 0, 12, 6);
        require(oneRowFree.findSpace(Face.RETRO) == null, "can't pack a round gauge into one empty row");
        slot(oneRowFree.findSpace(Face.MOTORSPORT), 0, 6, 2, 2);
    }

    private static void removePreservesOrderAndFreesTheSlot() {
        MyDashLayout base = MyDashLayout.EMPTY.add(Gauge.SPEED, Face.DIGITAL).add(Gauge.OIL, Face.DIGITAL)
                .add(Gauge.RPM, Face.DIGITAL);
        MyDashLayout reduced = base.remove(1);
        equal(3, base.size(), "remove cannot change the existing canvas");
        equal(2, reduced.size(), "one widget removed");
        require(reduced.tileAt(0).gauge == Gauge.SPEED && reduced.tileAt(1).gauge == Gauge.RPM, "survivor order");
        slot(reduced.tileAt(1).slot, 4, 0, 2, 2);
        slot(reduced.findSpace(Face.DIGITAL), 2, 0, 2, 2);
        require(reduced.remove(0).remove(0) == MyDashLayout.EMPTY, "removing the last widget yields empty");
        require(reduced.remove(-1) == null && reduced.remove(2) == null, "invalid indices rejected");
    }

    private static void moveRejectsCollisionsAndPreservesOrder() {
        MyDashLayout base = twoTiles();
        require(base.move(0, 4, 0) == null, "cannot move into another gauge");
        require(base.move(0, 9, 0) == null, "cannot move off-grid");
        require(base.move(0, 0, -1) == null, "cannot move above the grid");
        require(base.move(-1, 0, 0) == null && base.move(2, 0, 0) == null, "invalid move indices");
        require(base.move(0, 0, 0) == base, "snapping in place creates no change");
        MyDashLayout moved = base.move(0, 0, 1);
        slot(moved.tileAt(0).slot, 0, 1, 4, 2);
        slot(base.tileAt(0).slot, 0, 0, 4, 2);
        require(moved.tileAt(0).gauge == Gauge.RPM && moved.tileAt(1).gauge == Gauge.SPEED, "move keeps order");
    }

    private static void resizeAndEditHonorBoundsAndMinimum() {
        MyDashLayout base = twoTiles();
        require(base.resize(0, 5, 2) == null, "resize into a neighbor rejected");
        require(base.resize(0, 4, 9) == null, "resize past bottom rejected");
        require(base.resize(2, 2, 2) == null, "invalid resize index");
        require(base.resize(0, 4, 2) == base, "unchanged span creates no change");
        require(base.edit(0, Gauge.OIL, Face.RETRO) == null, "short slot cannot switch to round");
        MyDashLayout larger = base.resize(0, 4, 4);
        slot(larger.tileAt(0).slot, 0, 0, 4, 4);
        require(larger.edit(0, Gauge.RPM, Face.DIGITAL) == larger, "unchanged appearance creates no change");
        MyDashLayout retro = larger.edit(0, Gauge.OIL, Face.RETRO);
        require(retro.tileAt(0).gauge == Gauge.OIL && retro.tileAt(0).face == Face.RETRO, "edit gauge in place");
        require(retro.resize(0, 4, 2) == null, "round gauge cannot shrink to one row");
        slot(base.tileAt(0).slot, 0, 0, 4, 2);
    }

    private static MyDashLayout twoTiles() {
        return MyDashLayout.EMPTY.add(Gauge.RPM, Face.DIGITAL, 0, 0, 4, 2)
                .add(Gauge.SPEED, Face.MOTORSPORT, 4, 0, 4, 2);
    }

    private static void namedSettings() {
        String expected = "v2;RPM,DIGITAL,0,2,4,2,BOTH,LARGE,AMBER,0,1";
        MyDashLayout imported = MyDashLayout.parse(expected);
        require(imported != null && expected.equals(imported.encode()), "configured geometry needs v2 even on whole cells");
        require(imported.move(0, 8, 3).resize(0, 3, 3).encode().equals(expected.replace(",0,2,4,2,", ",8,3,3,3,")),
                "a drag cannot discard the gauge appearance");
        for (String invalid : new String[]{expected.replace("BOTH", "both"), expected.replace("BOTH", ""),
                expected.replace("LARGE", "9"), expected.replace("AMBER", "TANGERINE"), expected.replace(",0,1", ",true,1"),
                expected.replace(",0,1", ",00,1"), expected.replace(",0,1", ",0,2"), expected.replace(",0,1", ",0,01"),
                expected.replace("RPM", "DCT"), expected.replace("RPM", "LAST_100"),
                expected.replace("DIGITAL", "TRACE").replace("BOTH", "PEAK"),
                "v1;RPM,AUTO,0,0,2,1", "v1;DCT,DIGITAL,0,0,2,1", "v1;COMBINED_G,DIGITAL,0,0,2,1"}) {
            require(MyDashLayout.parse(invalid) == null, "strict configuration: " + invalid);
        }
    }

    private static void halfGridCanonicalWire() {
        MyDashLayout old = MyDashLayout.parse("v1;RPM,DIGITAL,0,1,2,1");
        MyDashLayout half = old.move(0, 1, 3);
        slot(half.tileAt(0).slot, 1, 3, 4, 2);
        String expected = "v2;RPM,DIGITAL,1,3,4,2,LIVE,AUTO,THEME,1,0";
        require(expected.equals(half.encode()), "odd edges opt into v2");
        require(expected.equals(MyDashLayout.parse(expected).encode()), "half steps survive import");
        require(old.encode().equals(half.move(0, 0, 2).encode()), "reversing a half step restores the exact old representation");
        require("v1;RPM,DIGITAL,1,1,2,1".equals(half.move(0, 2, 2).encode()), "new but v1-representable design still exports v1");
        MyDashLayout compact = MyDashLayout.EMPTY.add(Gauge.RPM, Face.DIGITAL, 10, 6, 2, 2);
        require(compact.encode().startsWith("v2;"), "width one in legacy units was never valid v1");
        slot(MyDashLayout.parse(compact.encode()).tileAt(0).slot, 10, 6, 2, 2);
        require(MyDashLayout.parse("v1;RPM,DIGITAL,5,3,1,1") == null, "old minimum width has not changed");
        String fullWidth = "v2;RPM,DIGITAL,0,1,12,2,LIVE,AUTO,THEME,1,0";
        slot(MyDashLayout.parse(fullWidth).tileAt(0).slot, 0, 1, 12, 2);
        for (String invalid : new String[]{"v3", "v2;", "v2;RPM,DIGITAL,1,3,4,2", expected + ";", expected + ",",
                expected + "\n", expected + "|", expected.substring(0, expected.length() - 1),
                expected.replace(",1,3,", ",01,3,"), expected.replace(",1,3,", ",+1,3,"),
                expected.replace(",1,3,", ",\uff11,3,"), expected.replace(",1,3,", ",1,-1,"),
                expected.replace(",1,3,", ",2147483647,3,"), expected.replace(",4,2,", ",12,2,"),
                expected.replace(",4,2,", ",3,1,"), expected.replace(",1,3,", ",0,2,"),
                expected.replace("DIGITAL", "RETRO"), expected.replace("RPM", "rpm"),
                expected + expected.substring(2), new String(new char[1200]).replace('\0', ';')}) {
            require(MyDashLayout.parse(invalid) == null, "reject noncanonical, malformed or overlapping v2: " + invalid);
        }
    }

    private static void serializationPreservesOrderAndStyle() {
        require("v1".equals(MyDashLayout.EMPTY.encode()), "versioned empty value");
        require(MyDashLayout.parse("v1") == MyDashLayout.EMPTY, "empty value round-trips");
        MyDashLayout layout = MyDashLayout.EMPTY.add(Gauge.LAT_G, Face.RETRO, 8, 4, 4, 4)
                .add(Gauge.COOLANT, Face.MOTORSPORT, 0, 0, 6, 2).add(Gauge.LAT_G, Face.DIGITAL, 0, 6, 4, 2);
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
        slot(read.tileAt(0).slot, 8, 4, 4, 4);
        slot(read.tileAt(1).slot, 0, 0, 6, 2);
        slot(read.tileAt(2).slot, 0, 6, 4, 2);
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
        MyDashLayout digital = empty.add(Gauge.BRAKE, Face.DIGITAL, 0, 0, 6, 4);
        require(digital != null, "raw brake is available as a digital number");
        for (Face face : Face.values()) {
            if (face == Face.DIGITAL) continue;
            require(empty.add(Gauge.BRAKE, face) == null, "automatic placement rejects brake " + face);
            require(empty.add(Gauge.BRAKE, face, 0, 0, 6, 4) == null, "explicit placement rejects brake " + face);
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
        slot(MyDashLayout.EMPTY.findSpace(face), 0, 0, 3, 4);
        require(sweep.resize(0, 4, 2) == null, "Arc sweep cannot resize to one row");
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
        slot(MyDashLayout.EMPTY.findSpace(face), 0, 0, 2, 2);
        require(twoTiles().edit(0, Gauge.BOOST, face) != null, "one-row edit can select Segment strip");
        require(segments.resize(0, 1, 2) == null, "Segment strip retains the two-column floor");
    }

    private static void steeringRoadFitsOnlySteeringAndNeedsThreeByTwo() {
        String wire = "v1;STEERING,STEERING_ROAD,0,0,3,2";
        MyDashLayout road = MyDashLayout.parse(wire);
        require(road != null && wire.equals(road.encode()), "Steering road uses the same v1 lattice");
        Face face = road.tileAt(0).face;
        require(face.label.equals("Steering road"), "Steering road chooser label");
        MyDashLayout empty = MyDashLayout.EMPTY;
        slot(empty.findSpace(face), 0, 0, 6, 4);
        slot(empty.add(Gauge.STEERING, face).tileAt(0).slot, 0, 0, 6, 4);
        MyDashLayout split = empty.add(Gauge.SPEED, Face.DIGITAL, 4, 0, 4, 8);
        require(split.add(Gauge.STEERING, face) == null, "two narrow strips don't make a wide slot");
        require(road.resize(0, 5, 4) == null && road.resize(0, 6, 3) == null, "neither span may shrink below its minimum");
        require(MyDashLayout.parse("v1;STEERING,STEERING_ROAD,0,0,2,2") == null, "parser rejects a narrow road");
        require(MyDashLayout.parse("v1;STEERING,STEERING_ROAD,0,0,3,1") == null, "parser rejects a short road");
        MyDashLayout digital = empty.add(Gauge.STEERING, Face.DIGITAL, 0, 0, 6, 4);
        require(digital.edit(0, Gauge.STEERING, face) != null, "editor can switch steering into a fitting road tile");
        require(digital.resize(0, 4, 4).edit(0, Gauge.STEERING, face) == null, "edit cannot force a narrow road");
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
        for (int i = 0; i < 8; i++) full = full.add(Gauge.LONG_G, Face.DIGITAL, i % 3 * 4, i / 3 * 2, 4, 2);
        require(full.encode().startsWith("v1;"), "eight-tile corruption fixture must remain v1");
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
        equal(480, wide.rowEdge(8), "wide canvas height is capped");
        equal(408, compact.rowEdge(8), "compact canvas is shorter without reflow");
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
        equal(1001, odd.columnEdge(12), "no leftover pixels at right edge");
        equal(391, odd.rowEdge(8), "no leftover pixels at bottom edge");
        equal(384, Grid.idealHeight(18, 96, 120), "short widths keep a scrollable minimum");
    }

    private static void dragSnapsByLogicalCellAtEitherSize() {
        for (Grid grid : new Grid[]{new Grid(1854, 480), new Grid(1020, 408)}) {
            float dx = grid.columnEdge(12) / 12f, dy = grid.rowEdge(8) / 8f;
            equal(0, grid.snapColumns(.49f * dx), "dead zone before half a cell");
            equal(1, grid.snapColumns(.5f * dx), "right snaps at half a cell");
            equal(-1, grid.snapColumns(-.5f * dx), "left snaps at half a cell");
            equal(2, grid.snapColumns(1.8f * dx), "multiple columns snap together");
            equal(0, grid.snapRows(.49f * dy), "row dead zone");
            equal(1, grid.snapRows(.5f * dy), "down snaps at half a cell");
            equal(-1, grid.snapRows(-.5f * dy), "up snaps at half a cell");
            equal(1, grid.snapRows(.75f * dy), "down one logical row");
            equal(-2, grid.snapRows(-1.7f * dy), "up two logical rows");
        }
        equal(0, new Grid(0, 0).snapRows(40), "unmeasured canvas cannot snap");
    }

    private static void configurationMatrix() {
        String[] gaugeIds = {"RPM", "SPEED", "BOOST", "OIL", "COOLANT", "LONG_G", "LAT_G", "STEERING", "PEDAL", "BRAKE",
                "CHARGE", "POWER", "TORQUE", "DCT", "COMBINED_G", "TEMP_DELTA", "LAST_100", "BEST_100", "LAST_60", "BEST_60",
                "LAST_60FT", "LAST_EIGHTH", "LAST_QUARTER", "BEST_QUARTER", "FINISH_QUARTER"};
        String[] appended = {"AUTO", "PIT_BOARD", "PEAK_BAR", "TRACE", "BALANCE", "RACE_TACH", "REV_LAMPS", "G_TRACE"};
        for (int i = 0; i < appended.length; i++) require(Face.values()[18 + i].name().equals(appended[i]), "face order");
        for (int i = 0; i < gaugeIds.length; i++) {
            Gauge g = Gauge.values()[i];
            require(g.name().equals(gaugeIds[i]) && !g.label.trim().isEmpty() && g.label.indexOf('\n') < 0,
                    "gauge order and single-line title " + i);
            boolean saved = g.name().startsWith("LAST_") || g.name().startsWith("BEST_") || g == Gauge.FINISH_QUARTER;
            require(g.saved() == saved && g.numeric() == !(saved || g == Gauge.DCT), "reading type " + g);
        }
        require(Gauge.LAST_100.label.contains("km/h") && Gauge.BEST_60.label.contains("mph")
                && Gauge.FINISH_QUARTER.label.contains("finish"), "saved reading units and finish, not trap average");
        require("Boost".equals(Gauge.BOOST.label) && "Brake (raw)".equals(Gauge.BRAKE.label)
                && "Accelerator (raw)".equals(Gauge.PEDAL.label), "plain titles retain raw input identity");
        MyDashData data = new MyDashData(new DashboardUnits());
        require("raw".equals(data.unit(Gauge.BRAKE)) && "raw".equals(data.unit(Gauge.PEDAL))
                && "psi".equals(data.unit(Gauge.BOOST)), "raw channels never become pressure or percentages");
        MyDashLayout base = MyDashLayout.EMPTY.add(Gauge.RPM, Face.DIGITAL, 0, 0, 6, 4);
        require(base.configure(-1, Gauge.RPM, Face.AUTO, Mode.LIVE, Digits.AUTO, Accent.RED, true, false) == null
                && base.configure(1, Gauge.RPM, Face.AUTO, Mode.LIVE, Digits.AUTO, Accent.RED, true, false) == null,
                "invalid index");
        require(base.configure(0, null, Face.AUTO, Mode.LIVE, Digits.AUTO, Accent.RED, true, false) == null
                && base.configure(0, Gauge.RPM, null, Mode.LIVE, Digits.AUTO, Accent.RED, true, false) == null
                && base.configure(0, Gauge.RPM, Face.AUTO, null, Digits.AUTO, Accent.RED, true, false) == null
                && base.configure(0, Gauge.RPM, Face.AUTO, Mode.LIVE, null, Accent.RED, true, false) == null
                && base.configure(0, Gauge.RPM, Face.AUTO, Mode.LIVE, Digits.AUTO, null, true, false) == null,
                "null settings fail without mutating");
        require(base.configure(0, Gauge.RPM, Face.DIGITAL, Mode.LIVE, Digits.AUTO, Accent.THEME, true, false) == base,
                "default settings remain an identity operation");
        java.util.Set<String> names = new java.util.HashSet<>();
        for (Face f : Face.values()) {
            require(names.add(f.label) && !f.supports(null), "unique face, never supports null");
            require(f.minColumns >= 2 && f.minRows >= 2, "compact floor");
            for (Gauge g : Gauge.values()) {
                boolean signed = g == Gauge.LAT_G || g == Gauge.LONG_G || g == Gauge.STEERING || g == Gauge.TEMP_DELTA;
                boolean ok = g == Gauge.BRAKE ? f == Face.DIGITAL
                        : !g.numeric() ? f == Face.DIGITAL || f == Face.PIT_BOARD
                        : f == Face.STEERING_ROAD ? g == Gauge.STEERING
                        : f == Face.G_TRACE ? g == Gauge.COMBINED_G
                        : f == Face.REV_LAMPS || f == Face.RACE_TACH ? g == Gauge.RPM
                        : f != Face.BALANCE || signed;
                require(f.supports(g) == ok, "face restriction " + g + "/" + f);
                MyDashLayout minimum = MyDashLayout.EMPTY.add(g, f);
                require((minimum != null) == ok, "first fit respects face restriction " + g + "/" + f);
                if (ok) {
                    slot(minimum.tileAt(0).slot, 0, 0, f.minColumns, f.minRows);
                    require(minimum.resize(0, f.minColumns - 1, f.minRows) == null
                            && minimum.resize(0, f.minColumns, f.minRows - 1) == null, "both fixed face minima " + f);
                    if (f != Face.AUTO) require(minimum.tileAt(0).effectiveFace() == f, "do not override a fixed face " + f);
                }
                for (Mode m : Mode.values()) {
                    boolean compatible = ok && (m == Mode.LIVE || (g.numeric() && f != Face.STEERING_ROAD
                            && (m != Mode.PEAK || f != Face.TRACE && f != Face.G_TRACE)));
                    String description = g + "/" + f + "/" + m;
                    require(MyDashLayout.supports(g, f, m) == compatible, "mode support " + description);
                    MyDashLayout draft = base.configure(0, g, f, m, Digits.SMALL, Accent.ICE, false, false);
                    String wire = "v2;" + g + "," + f + ",0,0,6,4," + m + ",SMALL,ICE,0,0";
                    MyDashLayout read = MyDashLayout.parse(wire);
                    require((draft != null) == compatible && (read != null) == compatible, "editor/parser agree " + description);
                    if (compatible) {
                        require(wire.equals(draft.encode()) && wire.equals(read.encode()), "style survives " + description);
                        Tile t = read.tileAt(0);
                        require(t.canToggleLabel() == g.numeric(), "label control " + description);
                        boolean digitsOnly = f == Face.DIGITAL || f == Face.LED || f == Face.PIT_BOARD
                                || (f == Face.AUTO && (g == Gauge.SPEED || g == Gauge.PEDAL));
                        boolean marker = m == Mode.BOTH || m == Mode.RANGE || (m == Mode.PEAK && !digitsOnly);
                        require(t.canToggleMarker() == marker, "peak marker control " + description);
                    }
                }
            }
        }
        require("v1;RPM,DIGITAL,0,0,3,2".equals(base.encode()), "every configure leaves the original intact");
    }

    private static void autoAndFixedFaces() {
        slot(MyDashLayout.EMPTY.findSpace(Face.RACE_TACH), 0, 0, 5, 2);
        slot(MyDashLayout.EMPTY.findSpace(Face.REV_LAMPS), 0, 0, 3, 2);
        slot(MyDashLayout.EMPTY.findSpace(Face.G_TRACE), 0, 0, 3, 4);
        MyDashLayout rpm = MyDashLayout.EMPTY.add(Gauge.RPM, Face.AUTO);
        require(rpm.tileAt(0).effectiveFace() == Face.MOTORSPORT, "compact RPM bar");
        require(rpm.resize(0, 3, 4).tileAt(0).effectiveFace() == Face.SWEEP, "medium RPM arc");
        require(rpm.resize(0, 4, 5).tileAt(0).effectiveFace() == Face.NEEDLE, "large RPM analog");
        require(rpm.resize(0, 4, 5).resize(0, 2, 2).encode().equals(rpm.encode()), "AUTO survives size changes");
        for (Gauge g : Gauge.values()) {
            if (!Face.AUTO.supports(g)) continue;
            for (int w = 2; w <= 12; w++) for (int h = 2; h <= 8; h++) {
                Tile t = MyDashLayout.EMPTY.add(g, Face.AUTO, 0, 0, w, h).tileAt(0);
                Face face = t.effectiveFace();
                require(face != Face.AUTO && face.acceptsSpan(w, h) && MyDashLayout.supports(g, face, Mode.PEAK),
                        "auto always resolves to a fitting numeric face " + g + "/" + w + "/" + h);
            }
        }
        require(rpm.configure(0, Gauge.RPM, Face.RACE_TACH, Mode.BOTH, Digits.SMALL, Accent.ICE, false, true) == null,
                "a configured tach cannot be squeezed into a compact tile");
        MyDashLayout styled = rpm.configure(0, Gauge.RPM, Face.AUTO, Mode.PEAK, Digits.SMALL, Accent.ICE, false, true);
        require(styled.configure(0, Gauge.RPM, Face.AUTO, Mode.PEAK, Digits.SMALL, Accent.ICE, false, true) == styled,
                "a configured no-op cannot pollute undo");
        Tile changed = styled.edit(0, Gauge.OIL, Face.TRACE).tileAt(0);
        require(changed.mode == Mode.LIVE && changed.digits == Digits.SMALL && changed.accent == Accent.ICE
                && !changed.label && changed.marker, "simple edit preserves style and selects a compatible live mode");
        Tile stillPeak = styled.edit(0, Gauge.SPEED, Face.DIGITAL).tileAt(0);
        require(stillPeak.mode == Mode.PEAK && stillPeak.marker && !stillPeak.label, "keep compatible settings");
        MyDashLayout hidden = styled.edit(0, Gauge.DCT, Face.DIGITAL);
        MyDashLayout imported = DashPreset.read(DashPreset.Kind.CANVAS, DashPreset.fromCanvas(hidden).bytes()).canvas;
        Tile t = imported.tileAt(0);
        require(t.mode == Mode.LIVE && !t.canToggleLabel() && !t.canToggleMarker() && !t.label && t.marker,
                "hidden preferences survive live mode and canvas import");
        MyDashLayout resumed = imported.configure(0, Gauge.RPM, Face.AUTO, Mode.PEAK, t.digits, t.accent, t.label, t.marker);
        require(resumed.tileAt(0).canToggleMarker() && resumed.encode().equals(styled.encode()),
                "returning to the compact auto bar restores the original peak marker");
    }

    private static void builtInPresets() {
        require(MyDashLayout.preset(null) == null, "no implicit preset");
        assertPreset(Preset.DAILY, "Daily", new String[]{
                "RPM,NEEDLE,0,0,4,5,BOTH,MEDIUM,RED,1,1",
                "SPEED,HALO,4,0,4,5,BOTH,LARGE,RED,1,1",
                "BOOST,TOWER,8,0,4,5,BOTH,MEDIUM,RED,1,1",
                "OIL,TRACE,0,5,3,3,BOTH,MEDIUM,RED,1,1",
                "COOLANT,TRACE,3,5,3,3,BOTH,MEDIUM,RED,1,1",
                "POWER,SEGMENTS,6,5,3,3,BOTH,MEDIUM,RED,1,1",
                "TORQUE,PEAK_BAR,9,5,3,3,BOTH,MEDIUM,RED,1,1"});
        assertPreset(Preset.TRACK, "Track", new String[]{
                "RPM,RACE_TACH,0,0,12,2,BOTH,MEDIUM,RED,1,1",
                "COMBINED_G,G_TRACE,0,2,3,6,BOTH,MEDIUM,RED,1,1",
                "SPEED,DIGITAL,3,2,4,4,BOTH,LARGE,WHITE,1,1",
                "DCT,DIGITAL,7,2,2,4,LIVE,LARGE,RED,1,0",
                "BOOST,TRACE,9,2,3,4,BOTH,MEDIUM,RED,1,1",
                "OIL,PEAK_BAR,3,6,3,2,BOTH,MEDIUM,RED,1,1",
                "COOLANT,SEGMENTS,6,6,3,2,BOTH,MEDIUM,RED,1,1",
                "POWER,PEAK_BAR,9,6,3,2,BOTH,MEDIUM,RED,1,1"});
        assertPreset(Preset.PIT_WALL, "Pit wall", new String[]{
                "SPEED,DIGITAL,0,0,3,2,BOTH,MEDIUM,RED,1,1",
                "RPM,SEGMENTS,3,0,4,2,BOTH,MEDIUM,RED,1,1",
                "BOOST,PEAK_BAR,7,0,3,2,BOTH,MEDIUM,RED,1,1",
                "DCT,DIGITAL,10,0,2,2,LIVE,MEDIUM,RED,1,0",
                "POWER,TRACE,0,2,3,2,BOTH,MEDIUM,RED,1,1",
                "TORQUE,TRACE,3,2,3,2,BOTH,MEDIUM,RED,1,1",
                "OIL,PEAK_BAR,6,2,3,2,BOTH,MEDIUM,RED,1,1",
                "COOLANT,PEAK_BAR,9,2,3,2,BOTH,MEDIUM,RED,1,1",
                "LAT_G,BALANCE,0,4,3,2,RANGE,MEDIUM,ICE,1,1",
                "LONG_G,BALANCE,3,4,3,2,RANGE,MEDIUM,ICE,1,1",
                "STEERING,BALANCE,6,4,3,2,RANGE,MEDIUM,ICE,1,1",
                "CHARGE,SEGMENTS,9,4,3,2,LIVE,MEDIUM,ICE,1,0",
                "PEDAL,DIGITAL,0,6,3,2,LIVE,MEDIUM,RED,1,0",
                "BRAKE,DIGITAL,3,6,3,2,LIVE,MEDIUM,RED,1,0",
                "LAST_100,DIGITAL,6,6,3,2,LIVE,MEDIUM,WHITE,1,0",
                "BEST_100,DIGITAL,9,6,3,2,LIVE,MEDIUM,AMBER,1,0"});
        require(MyDashLayout.EMPTY.size() == 0, "presets do not change the blank default");
    }

    private static void assertPreset(Preset preset, String title, String[] tiles) {
        MyDashLayout draft = MyDashLayout.preset(preset);
        require(draft != null && draft.size() == tiles.length && preset.label.equals(title), "preset " + title);
        String wire = "v2;" + String.join(";", tiles);
        require(wire.equals(draft.encode()), "exact approved order, contents, colors and geometry " + title);
        require(MyDashLayout.parse(wire).encode().equals(wire), "preset round trip " + title);
        require(draft.findSpace(Face.DIGITAL) == null, "full grid " + title);
        int area = 0;
        for (int i = 0; i < draft.size(); i++) {
            Slot s = draft.tileAt(i).slot;
            area += s.width * s.height;
        }
        equal(96, area, "all half-cells used " + title);
        String code = LookCode.encode(DashboardTheme.CARBON, null, new DashboardLayout(), wire);
        require(DashPreset.fromLook(code).canvas.encode().equals(wire), "clipboard look " + title);
        require(DashPreset.read(DashPreset.Kind.CANVAS, DashPreset.fromCanvas(draft).bytes()).canvas.encode().equals(wire),
                "canvas USB " + title);
        require(DashPreset.read(DashPreset.Kind.LOOK, DashPreset.fromLook(code).bytes()).canvas.encode().equals(wire),
                "Garage look USB " + title);
    }

    private static void smartResizePreservesNeighbors() {
        MyDashLayout pit = MyDashLayout.preset(Preset.PIT_WALL);
        String snapshot = pit.encode();
        require(pit.resize(0, 4, 2) == null, "ordinary resize remains strict");
        MyDashLayout stretched = pit.smartResize(0, 4, 2);
        require(stretched != null && stretched != pit, "borrow a half column on a completely full Pit wall");
        slot(stretched.tileAt(0).slot, 0, 0, 4, 2);
        slot(stretched.tileAt(1).slot, 4, 0, 3, 2);
        for (int i = 2; i < pit.size(); i++) require(stretched.tileAt(i) == pit.tileAt(i), "no unrelated movement " + i);
        sameReadings(pit, stretched);
        require(pit.smartResize(0, 3, 2) == pit && pit.smartResize(0, 2, 2).tileAt(1) == pit.tileAt(1),
                "no-op and shrinking leave neighbors alone");
        require(pit.smartResize(0, 7, 2) == null, "cannot consume three neighbors below their minimum");
        require(pit.smartResize(0, 3, 3) == null, "cannot squeeze any of four minimum-height rows");
        require(pit.smartResize(-1, 2, 2) == null && pit.smartResize(16, 2, 2) == null, "bad resize indices");
        require(pit.smartResize(0, Integer.MAX_VALUE, 2) == null && pit.smartResize(0, 3, Integer.MIN_VALUE) == null
                && pit.smartResize(0, 3, 0) == null && pit.smartResize(3, 3, 2) == null, "bad sizes and overhangs");
        require(snapshot.equals(pit.encode()), "including after a failed push, undo starts from untouched source");

        MyDashLayout track = MyDashLayout.preset(Preset.TRACK);
        MyDashLayout speed = track.smartResize(2, 5, 4);
        require(speed != null, "push a minimum-width DCT only as far as needed");
        slot(speed.tileAt(2).slot, 3, 2, 5, 4);
        slot(speed.tileAt(3).slot, 8, 2, 2, 4);
        slot(speed.tileAt(4).slot, 10, 2, 2, 4);
        sameReadings(track, speed);
        require(track.smartResize(2, 6, 4) == null, "no width left to borrow");
        require(track.smartResize(0, 4, 2) == null && track.smartResize(1, 3, 3) == null,
                "never squash a fixed tach or G trace");
        MyDashLayout taller = track.smartResize(0, 12, 3);
        slot(taller.tileAt(0).slot, 0, 0, 12, 3);
        slot(taller.tileAt(1).slot, 0, 3, 3, 5);
        slot(taller.tileAt(2).slot, 3, 3, 4, 3);
        slot(taller.tileAt(3).slot, 7, 3, 2, 3);
        slot(taller.tileAt(4).slot, 9, 3, 3, 3);
        slot(taller.tileAt(5).slot, 3, 6, 3, 2);
        sameReadings(track, taller);

        // The lower-right neighbor cannot yield height at the bottom edge, but it can yield width.
        MyDashLayout diagonal = MyDashLayout.EMPTY.add(Gauge.BOOST, Face.TRACE, 2, 6, 3, 2)
                .add(Gauge.OIL, Face.DIGITAL, 0, 0, 2, 6);
        MyDashLayout corner = diagonal.smartResize(1, 3, 7);
        require(corner != null, "consider both axis orders when the new corner collides");
        slot(corner.tileAt(0).slot, 3, 6, 2, 2);
        slot(corner.tileAt(1).slot, 0, 0, 3, 7);
        sameReadings(diagonal, corner);
        MyDashLayout reverseOrder = MyDashLayout.EMPTY.add(Gauge.SPEED, Face.DIGITAL, 5, 0, 3, 2)
                .add(Gauge.OIL, Face.DIGITAL, 3, 0, 2, 2).add(Gauge.RPM, Face.AUTO, 0, 0, 3, 2);
        MyDashLayout shifted = reverseOrder.smartResize(2, 5, 2);
        slot(shifted.tileAt(0).slot, 7, 0, 2, 2);
        slot(shifted.tileAt(1).slot, 5, 0, 2, 2);
        sameReadings(reverseOrder, shifted);
    }

    private static void largeResizePreservesNeighborOrder() {
        for (Face oil : new Face[]{Face.RETRO, Face.DIGITAL}) {
            for (boolean reverse : new boolean[]{false, true}) {
                MyDashLayout row = MyDashLayout.EMPTY.add(Gauge.RPM, Face.DIGITAL, 0, 0, 2, 4);
                row = reverse
                        ? row.add(Gauge.BOOST, Face.DIGITAL, 4, 0, 2, 2).add(Gauge.SPEED, Face.DIGITAL, 2, 0, 2, 4)
                        : row.add(Gauge.SPEED, Face.DIGITAL, 2, 0, 2, 4).add(Gauge.BOOST, Face.DIGITAL, 4, 0, 2, 2);
                row = row.add(Gauge.OIL, oil, 8, 2, 4, 4);
                String original = row.encode();
                MyDashLayout drag = row.smartResize(0, 6, 4);
                require(drag != null, "four-column drag fits beside " + oil + ", reverse=" + reverse);
                slot(drag.tileAt(0).slot, 0, 0, 6, 4);
                slot(drag.tileAt(reverse ? 2 : 1).slot, 6, 0, 2, 4);
                slot(drag.tileAt(reverse ? 1 : 2).slot, 8, 0, 2, 2);
                require(drag.tileAt(3) == row.tileAt(3), "only the short Boost tile reaches Oil's column");
                sameReadings(row, drag);
                MyDashLayout steps = row;
                for (int w = 3; w <= 6; w++) {
                    steps = steps.smartResize(0, w, 4);
                    require(steps != null, "Wider to " + w);
                }
                require(steps.encode().equals(drag.encode()), "one corner drag matches four Wider taps");
                MyDashLayout wider = row.smartResize(0, 8, 4);
                if (oil == Face.RETRO) require(wider == null, "Retro Oil cannot yield two columns");
                else slot(wider.tileAt(3).slot, 10, 2, 2, 4);
                require(original.equals(row.encode()), "neither a drag nor a late refusal changes the source");
            }
        }

        MyDashLayout column = MyDashLayout.EMPTY.add(Gauge.BOOST, Face.DIGITAL, 0, 4, 2, 2)
                .add(Gauge.SPEED, Face.DIGITAL, 0, 2, 4, 2).add(Gauge.RPM, Face.DIGITAL, 0, 0, 6, 2)
                .add(Gauge.OIL, Face.RETRO, 4, 2, 4, 6);
        String original = column.encode();
        MyDashLayout taller = column.smartResize(2, 4, 4);
        require(taller != null, "grow down through two neighbors inserted bottom first");
        slot(taller.tileAt(2).slot, 0, 0, 4, 4);
        slot(taller.tileAt(1).slot, 0, 4, 4, 2);
        slot(taller.tileAt(0).slot, 0, 6, 2, 2);
        require(taller.tileAt(3) == column.tileAt(3), "shrink width before growing down past Oil");
        sameReadings(column, taller);
        require(column.smartResize(2, 4, 5) == null && original.equals(column.encode()), "no partial push off the bottom");
    }

    private static MyDashLayout growByTaps(MyDashLayout draft, int index, String taps) {
        for (int i = 0; i < taps.length() && draft != null; i++) {
            Slot s = draft.tileAt(index).slot;
            draft = taps.charAt(i) == 'W' ? draft.smartResize(index, s.width + 1, s.height)
                    : draft.smartResize(index, s.width, s.height + 1);
        }
        return draft;
    }

    private static void mixedResizeFollowsUnitSteps() {
        MyDashLayout choice = MyDashLayout.EMPTY.add(Gauge.SPEED, Face.DIGITAL, 0, 0, 2, 2)
                .add(Gauge.BOOST, Face.DIGITAL, 2, 2, 4, 4);
        slot(choice.smartResize(0, 3, 3).tileAt(1).slot, 2, 3, 4, 3); // Both work: width first still wins.

        for (int speed = 0; speed < 3; speed++) for (int rpm = 0; rpm < 3; rpm++) {
            if (speed == rpm) continue;
            int oil = 3 - speed - rpm;
            MyDashLayout base = MyDashLayout.EMPTY;
            for (int i = 0; i < 3; i++) {
                if (i == speed) base = base.add(Gauge.SPEED, Face.DIGITAL, 0, 0, 2, 2);
                else if (i == rpm) base = base.add(Gauge.RPM, Face.RACE_TACH, 2, 4, 5, 2);
                else base = base.add(Gauge.OIL, Face.RETRO, 7, 2, 3, 4);
            }
            String original = base.encode();
            require(growByTaps(base, speed, "WWWWWWTTT") == null && growByTaps(base, speed, "TTTWWWWWW") == null,
                    "neither straight order can make the tach yield down and Oil yield right");
            MyDashLayout taps = growByTaps(base, speed, "WWTWWTWWT");
            require(taps != null, "Wider, Wider, Taller three times fits");
            slot(taps.tileAt(speed).slot, 0, 0, 8, 5);
            slot(taps.tileAt(rpm).slot, 2, 5, 5, 2);
            slot(taps.tileAt(oil).slot, 8, 2, 3, 4);
            MyDashLayout drop = base.smartResize(speed, 8, 5);
            require(drop != null && taps.encode().equals(drop.encode()), "mixed corner must match the legal taps: " + original);
            sameReadings(base, drop);
            require(drop.encode().equals(base.smartResize(speed, 8, 5).encode()), "repeat previews agree");
            require(base.smartResize(speed, 10, 5) == null, "Retro Oil fits neither beside nor below the larger corner");
            require(original.equals(base.encode()), "successful and rejected corner drops leave the undo snapshot intact");
        }
    }

    private static void sameSpanDifferentNeighbors() {
        MyDashLayout base = MyDashLayout.EMPTY.add(Gauge.SPEED, Face.DIGITAL, 0, 0, 2, 2)
                .add(Gauge.OIL, Face.DIGITAL, 2, 2, 2, 2).add(Gauge.RPM, Face.RACE_TACH, 2, 4, 5, 2)
                .configure(2, Gauge.RPM, Face.RACE_TACH, Mode.BOTH, Digits.SMALL, Accent.ICE, false, true);
        String original = base.encode();
        // Both prefixes reach 3x3. Pushing Oil down traps the tach; pushing it right frees the tach.
        MyDashLayout down = growByTaps(base, 0, "WT"), right = growByTaps(base, 0, "TW");
        slot(down.tileAt(1).slot, 2, 3, 2, 2);
        slot(right.tileAt(1).slot, 3, 2, 2, 2);
        require(down.smartResize(0, 8, 5) == null, "no continuation from the blocked 3x3");
        MyDashLayout taps = growByTaps(right, 0, "WWWWWTT"), drop = base.smartResize(0, 8, 5);
        require(taps != null && drop != null && drop.encode().equals(taps.encode()), "retry 3x3 with different neighbors");
        slot(drop.tileAt(1).slot, 8, 2, 2, 2);
        slot(drop.tileAt(2).slot, 2, 5, 5, 2);
        sameReadings(base, drop);
        // At 7x5 height-first fits both on the right and must still win over a mixed route.
        slot(base.smartResize(0, 7, 5).tileAt(2).slot, 7, 4, 5, 2);
        require(base.smartResize(0, 11, 5) == null && original.equals(base.encode()),
                "too narrow beside and too short for both below: no partial reflow");
    }

    private static void mixedResizeCanTurnMoreThanTwice() {
        MyDashLayout base = MyDashLayout.EMPTY.add(Gauge.SPEED, Face.DIGITAL, 0, 0, 2, 2)
                .add(Gauge.OIL, Face.DIGITAL, 9, 5, 2, 3).add(Gauge.BOOST, Face.DIGITAL, 7, 5, 2, 3)
                .add(Gauge.POWER, Face.DIGITAL, 4, 2, 3, 2).add(Gauge.TORQUE, Face.DIGITAL, 7, 2, 3, 2);
        // The target has to pass Power from above, Torque from the left, and Boost from above.
        MyDashLayout taps = growByTaps(base, 0, "WWWWWTWWTTT"), drop = base.smartResize(0, 9, 6);
        require(taps != null && drop != null && drop.encode().equals(taps.encode()), "Wider, Taller, Wider, Taller runs");
        require(drop.tileAt(1) == base.tileAt(1), "Oil stays outside the reflow");
        sameReadings(base, drop);
    }

    private static void sameReadings(MyDashLayout before, MyDashLayout after) {
        equal(before.size(), after.size(), "never drop a neighbor");
        for (int i = 0; i < before.size(); i++) {
            Tile a = before.tileAt(i), b = after.tileAt(i);
            require(a.gauge == b.gauge && a.face == b.face && a.mode == b.mode && a.digits == b.digits
                    && a.accent == b.accent && a.label == b.label && a.marker == b.marker,
                    "keep reading, order and appearance at " + i);
        }
        require(MyDashLayout.parse(after.encode()) != null, "geometry passes strict import after neighbor adjustment");
    }

    private static void smartMoveAndSwap() {
        MyDashLayout pit = MyDashLayout.preset(Preset.PIT_WALL);
        String snapshot = pit.encode();
        require(pit.move(0, 3, 0) == null, "plain move never swaps");
        MyDashLayout moved = pit.smartMove(0, 3, 0);
        require(moved != null, "exact drop should exchange compatible slots on a full grid");
        slot(moved.tileAt(0).slot, 3, 0, 4, 2);
        slot(moved.tileAt(1).slot, 0, 0, 3, 2);
        sameReadings(pit, moved);
        require(moved.encode().equals(pit.swap(0, 1).encode()), "explicit and aligned swap agree");
        require(snapshot.equals(moved.swap(1, 0).encode()), "swap is reversible with different span sizes");
        require(pit.swap(2, 2) == pit && pit.smartMove(0, 0, 0) == pit, "no-op gestures preserve identity");
        require(pit.swap(-1, 0) == null && pit.swap(0, 16) == null && pit.smartMove(16, 0, 1) == null
                && pit.smartMove(0, Integer.MAX_VALUE, 0) == null && pit.smartMove(0, 0, -1) == null, "bad move arguments");
        require(pit.smartMove(0, 1, 0) == null && pit.smartMove(0, 2, 1) == null,
                "partial or ambiguous collisions cannot erase or shrink neighbors in a full row");
        MyDashLayout track = MyDashLayout.preset(Preset.TRACK);
        require(track.swap(0, 2) == null && track.swap(2, 0) == null && track.smartMove(0, 3, 2) == null,
                "both exchanged slots must fit the fixed faces");
        MyDashLayout free = track.remove(4);
        MyDashLayout opening = free.smartMove(3, 10, 2);
        slot(opening.tileAt(3).slot, 10, 2, 2, 4);
        sameReadings(free, opening);
        require(snapshot.equals(pit.encode()), "no movement mutates the source");
    }

    private static void splitWithinOriginalSlot() {
        MyDashLayout draft = MyDashLayout.EMPTY.add(Gauge.RPM, Face.RACE_TACH, 1, 1, 7, 2)
                .configure(0, Gauge.RPM, Face.RACE_TACH, Mode.BOTH, Digits.SMALL, Accent.ICE, false, true)
                .add(Gauge.BOOST, Face.DIGITAL, 8, 0, 4, 4);
        String old = draft.encode();
        MyDashLayout pair = draft.split(0, true);
        require(pair != null && pair.size() == 3, "split a tach and append its session high");
        Tile live = pair.tileAt(0), peak = pair.tileAt(2);
        slot(live.slot, 1, 1, 5, 2);
        slot(peak.slot, 6, 1, 2, 2);
        require(live.gauge == Gauge.RPM && live.face == Face.RACE_TACH && live.mode == Mode.LIVE
                && live.digits == Digits.SMALL && live.accent == Accent.ICE && !live.label, "keep live tach and style");
        require(peak.gauge == Gauge.RPM && peak.face == Face.DIGITAL && peak.mode == Mode.PEAK,
                "append a matching peak rather than another live tile");
        require(pair.tileAt(1) == draft.tileAt(1) && old.equals(draft.encode()), "split is local and immutable");
        require(MyDashLayout.parse(pair.encode()).encode().equals(pair.encode()), "split survives a restart");
        MyDashLayout tall = MyDashLayout.EMPTY.add(Gauge.SPEED, Face.DIGITAL, 0, 1, 3, 5)
                .add(Gauge.RPM, Face.MOTORSPORT, 3, 1, 3, 5);
        MyDashLayout another = tall.split(0, false);
        slot(another.tileAt(0).slot, 0, 1, 3, 3);
        slot(another.tileAt(2).slot, 0, 4, 3, 2);
        Tile extra = another.tileAt(2);
        require(extra.gauge != Gauge.SPEED && extra.gauge != Gauge.RPM && extra.mode == Mode.LIVE
                && MyDashLayout.supports(extra.gauge, extra.face, extra.mode), "another unused reading in a new live tile");
        MyDashLayout track = MyDashLayout.preset(Preset.TRACK);
        require(track.split(3, true) == null && track.split(3, false) != null, "DCT has no peak but can share its slot");
        require(track.split(1, true).tileAt(0) == track.tileAt(0), "G trace can share height with a digital peak");
        require(track.split(-1, false) == null && track.split(8, true) == null, "invalid split indices");
        require(MyDashLayout.EMPTY.add(Gauge.BEST_60, Face.PIT_BOARD, 0, 0, 6, 4).split(0, true) == null,
                "no made-up session peak for a saved result");
        require(MyDashLayout.EMPTY.add(Gauge.RPM, Face.NEEDLE, 0, 0, 4, 5).split(0, false) == null,
                "do not silently convert or squash a fixed face");
        require(MyDashLayout.EMPTY.add(Gauge.OIL, Face.AUTO).split(0, false) == null, "no room, no mutation");
        MyDashLayout pit = MyDashLayout.preset(Preset.PIT_WALL);
        require(pit.split(1, true) == null && pit.split(1, false) == null, "split must respect the cap even with room");
    }

    /** Independent 0.4.7 rules: check every legal one-tile rectangle, not only today's minima. */
    private static void legacyGeometryMatrix() {
        int checked = 0;
        for (Gauge gauge : Gauge.values()) for (Face face : Face.values()) {
            String prefix = "v1;" + gauge + "," + face + ',';
            int id = face.ordinal();
            if (gauge.ordinal() >= 13 || id >= 18 || (gauge == Gauge.BRAKE && face != Face.DIGITAL)
                    || (face == Face.STEERING_ROAD && gauge != Gauge.STEERING)) {
                require(MyDashLayout.parse(prefix + "0,0,6,4") == null, "v1 never had this pairing " + prefix);
                continue;
            }
            int minWidth = id == 5 ? 3 : 2;
            int minHeight = id == 1 || id == 3 || id == 5 || id >= 12 ? 2 : 1;
            require(MyDashLayout.parse(prefix + "0,0," + (minWidth - 1) + ",4") == null, "v1 width minimum " + prefix);
            require(MyDashLayout.parse(prefix + "0,0,6," + (minHeight - 1)) == null, "v1 height minimum " + prefix);
            for (int w = minWidth; w <= 6; w++) for (int h = minHeight; h <= 4; h++) {
                for (int x = 0; x + w <= 6; x++) for (int y = 0; y + h <= 4; y++) {
                    String wire = prefix + x + ',' + y + ',' + w + ',' + h;
                    MyDashLayout layout = MyDashLayout.parse(wire);
                    require(layout != null && layout.size() == 1 && layout.encode().equals(wire), "v1 bytes " + wire);
                    Tile t = layout.tileAt(0);
                    slot(t.slot, 2 * x, 2 * y, 2 * w, 2 * h);
                    require(t.gauge == gauge && t.effectiveFace() == face && t.mode == Mode.LIVE && t.label
                            && !t.marker && t.digits == Digits.AUTO && t.accent == Accent.THEME, "v1 styling " + wire);
                    checked++;
                }
            }
        }
        equal(25050, checked, "all legacy one-tile rectangles and readings");
        for (int w : new int[]{1001, 1020, 1854}) for (int h : new int[]{391, 408, 480}) {
            Grid grid = new Grid(w, h);
            for (int x = 0; x <= 6; x++) equal(x * w / 6, grid.columnEdge(2 * x), "legacy pixel x");
            for (int y = 0; y <= 4; y++) equal(y * h / 4, grid.rowEdge(2 * y), "legacy pixel y");
        }
        MyDashLayout nine = MyDashLayout.EMPTY;
        for (int i = 0; i < 9; i++) nine = nine.add(Gauge.RPM, Face.DIGITAL, i % 3 * 4, i / 3 * 2, 4, 2);
        require(nine.encode().startsWith("v2;") && MyDashLayout.parse(nine.encode()).size() == 9,
                "count alone can require v2");
        require(nine.remove(8).encode().startsWith("v1;"), "back under the v1 cap");
    }

    private static void denseEditsRemainAtomic() {
        for (Preset preset : Preset.values()) {
            MyDashLayout base = MyDashLayout.preset(preset);
            String source = base.encode();
            for (int i = 0; i < base.size(); i++) {
                Slot s = base.tileAt(i).slot;
                for (int x = -1; x <= 13; x++) for (int y = -1; y <= 9; y++) {
                    MyDashLayout moved = base.smartMove(i, x, y);
                    if (moved != null) {
                        sameReadings(base, moved);
                        equal(x, moved.tileAt(i).slot.x, "no silent horizontal drift");
                        equal(y, moved.tileAt(i).slot.y, "no silent vertical drift");
                    }
                    MyDashLayout resized = base.smartResize(i, x, y);
                    if (resized != null) {
                        sameReadings(base, resized);
                        slot(resized.tileAt(i).slot, s.x, s.y, x, y);
                    }
                }
                for (int j = 0; j < base.size(); j++) {
                    MyDashLayout swapped = base.swap(i, j);
                    if (swapped == null) continue;
                    sameReadings(base, swapped);
                    require(source.equals(swapped.swap(i, j).encode()), "swap twice across a dense layout");
                }
                require(source.equals(base.encode()), "all attempts leave the source unchanged");
            }
        }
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
