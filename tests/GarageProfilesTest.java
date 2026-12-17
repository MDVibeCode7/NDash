package one.ndash;

public final class GarageProfilesTest {
    private static final String NAME = "Café | A&B 🏁";
    private static final String GAUGES = "v2,OIL,BOOST,PEAK_RPM,STEERING,ACCELERATOR,BRAKE,POWER,TORQUE,WARMUP,SIGNALS";
    private static final String SHIFT = "v1,on,5550,6350,HALO,ONE,DIM,ICE,VIOLET";

    public static void main(String[] args) {
        exactSetupRoundTrip();
        inactiveAndAbsentLookRoundTrip();
        malformedV1RestoresEmpty();
        invalidSetupCannotBeStored();
        namesAreTrimmedAndUnique();
        namesAndCapacityAreBounded();
        manualLoadIsIndependentOfTabAssignments();
        invalidAssignmentsRestoreEmpty();
        replacementKeepsAssignments();
        removingOnlyClearsRelatedBindings();
        profilesListIsReadOnly();
        System.out.println("PASS: Garage profiles round-trip, malformed data, names/bounds, tab assignments, load, replace and remove.");
    }

    private static void exactSetupRoundTrip() {
        GarageProfiles.Setup model = nondefault();
        GarageProfiles empty = GarageProfiles.restore(null);
        GarageProfiles saved = empty.add(NAME, model);
        String data = saved.save();
        GarageProfiles restored = GarageProfiles.restore(data);
        GarageProfiles.Setup copy = restored.get(NAME);
        need(empty.get(NAME) == null, "saving a profile leaves the original snapshot untouched");
        need(copy != null, "a named setup with punctuation and Unicode is restored");
        need(copy.theme == DashboardTheme.ARCTIC, "preset theme is independent of the custom look base");
        need(copy.customActive && model.customLook.encode().equals(copy.customLook.encode()), "active custom colors are exact");
        need(GAUGES.equals(copy.layout), "nondefault gauge slots and focus tiles are exact");
        need(copy.redline == 7200, "display redline is independent of the shift cue");
        need(SHIFT.equals(copy.shiftLab.save()), "nondefault Shift Lab points, placement, pulse, brightness and colors are exact");
        need(data.equals(restored.save()), "save/restore is deterministic");
    }

    private static void inactiveAndAbsentLookRoundTrip() {
        CustomLook parkedLook = nondefault().customLook;
        CustomLook allAuto = CustomLook.defaults(DashboardTheme.ICE);
        GarageProfiles restored = GarageProfiles.restore(GarageProfiles.restore(null)
                .add("Inactive", plain(DashboardTheme.CARBON, parkedLook))
                .add("Reset colors", plain(DashboardTheme.ICE, allAuto))
                .add("Preset only", plain(DashboardTheme.ICE, null)).save());
        GarageProfiles.Setup inactive = restored.get("Inactive"), absent = restored.get("Preset only");
        need(!inactive.customActive && parkedLook.encode().equals(inactive.customLook.encode()),
                "preserve saved custom colors even when a preset is active");
        GarageProfiles.Setup reset = restored.get("Reset colors");
        need(reset != null && !reset.customActive && allAuto.encode().equals(reset.customLook.encode()),
                "an inactive all-Auto palette survives the editor's reset-and-save workflow");
        need(!absent.customActive && absent.customLook == null, "no custom look remains absent");
    }

    private static void malformedV1RestoresEmpty() {
        String valid = GarageProfiles.restore(null).add(NAME, nondefault())
                .add("Keep nothing on corrupt save", plain(DashboardTheme.CARBON, null)).save();
        need(valid.startsWith("v1\n"), "fixture covers Garage v1");
        emptyRestore(valid.replace(SHIFT, "v1,on,6350,6350,HALO,ONE,DIM,ICE,VIOLET"), "invalid Shift Lab gap");
        emptyRestore(valid.replace("\nARCTIC\n", "\nBAD_THEME\n"), "unknown theme");
        emptyRestore(valid.replace(nondefault().customLook.encode(), "v1:ICE:000:00CCFF:112233"), "invalid custom color");
        emptyRestore(valid.replace(nondefault().customLook.encode(), ""), "active custom look without colors");
        emptyRestore(valid.replace(nondefault().customLook.encode(), "v1:ICE:-:-:-"), "active custom look with all channels Auto");
        emptyRestore(valid.replace("\n1\n", "\ntrue\n"), "invalid custom-active flag");
        emptyRestore(valid.replace(",OIL,BOOST,", ",OIL,OIL,"), "invalid gauge slots");
        emptyRestore(valid.replace(GAUGES, GAUGES.replace("v2,", "v1,").replace("PEAK_RPM", "CHARGE")), "noncanonical layout");
        emptyRestore(valid.replace("\n7200\n", "\n7250\n"), "invalid display redline");
        emptyRestore(valid.replace("\n7200\n", "\n07200\n"), "noncanonical redline");
        emptyRestore(valid.substring(0, valid.lastIndexOf('\n')), "truncated record");
        emptyRestore(valid + "\n", "trailing field");
        emptyRestore("v2" + valid.substring(2), "unknown version");
        emptyRestore("", "empty preference");
    }

    private static void invalidSetupCannotBeStored() {
        reject(() -> new GarageProfiles.Setup(DashboardTheme.CARBON, null, false, "garbage", 6700, ShiftLab.defaults()),
                "only canonical DashboardLayout.save() encodings are accepted");
        reject(() -> new GarageProfiles.Setup(DashboardTheme.CARBON, null, false, GAUGES, 0, ShiftLab.defaults()),
                "only valid display redlines are accepted");
        reject(() -> new GarageProfiles.Setup(DashboardTheme.CARBON, null, true, GAUGES, 6700, ShiftLab.defaults()),
                "a custom look cannot be active when absent");
        reject(() -> new GarageProfiles.Setup(DashboardTheme.CARBON, CustomLook.defaults(DashboardTheme.ICE), true,
                GAUGES, 6700, ShiftLab.defaults()), "a nonnull palette without overrides cannot be active");
        reject(() -> new GarageProfiles.Setup(null, null, false, GAUGES, 6700, ShiftLab.defaults()), "theme is required");
        reject(() -> new GarageProfiles.Setup(DashboardTheme.CARBON, null, false, GAUGES, 6700, null), "Shift Lab is required");
        reject(() -> GarageProfiles.restore(null).add("Missing", null), "a profile needs a setup");
    }

    private static void namesAreTrimmedAndUnique() {
        GarageProfiles.Setup setup = nondefault();
        GarageProfiles garage = GarageProfiles.restore(null).add(" Daily ", setup).add(NAME, setup);
        need(garage.get("daily") == setup, "trim typed names and look up names case-insensitively");
        reject(() -> garage.add(" DAilY ", setup), "reject a duplicate regardless of case or padding");
        reject(() -> garage.add("CAFÉ | A&B 🏁", setup), "case-insensitive uniqueness includes accented names");
        emptyRestore(garage.save().replace(NAME, "DAILY"), "duplicate names in stored data");
        emptyRestore(garage.save().replace(NAME, " " + NAME), "noncanonical padded name");
    }

    private static void namesAndCapacityAreBounded() {
        GarageProfiles empty = GarageProfiles.restore(null);
        GarageProfiles.Setup setup = nondefault();
        reject(() -> empty.add(null, setup), "require a name");
        reject(() -> empty.add("   ", setup), "reject blank names");
        reject(() -> empty.add("\u00a0\u2002", setup), "reject names that are only Unicode spaces");
        reject(() -> empty.add("Two\nLines", setup), "reject separators in names");
        reject(() -> empty.add("Two\u2028Lines", setup), "reject Unicode line breaks in names");
        reject(() -> empty.add("Bad\ud800", setup), "reject unpaired surrogates in names");
        String maxName = repeat('n', 32);
        GarageProfiles full = empty.add(maxName, setup);
        for (int i = 1; i < 5; i++) full = full.add("Setup " + i, setup);
        need(GarageProfiles.restore(full.save()).get(maxName) != null, "five profiles and a 32-unit name round-trip");
        reject(() -> empty.add(maxName + "x", setup), "reject a 33-unit name");
        GarageProfiles atCapacity = full;
        reject(() -> atCapacity.add("Sixth", setup), "reject a sixth profile");
        need(atCapacity.replace(maxName, "Renamed at capacity", setup).get("Renamed at capacity") == setup,
                "updates do not need a free profile slot");
        String extra = empty.add("Sixth", setup).save().substring(empty.save().length());
        emptyRestore(full.save() + extra, "more than five profiles on disk");
        emptyRestore(full.save().replace(maxName, maxName + "x"), "overlong stored name");
        emptyRestore(full.save().replace(maxName, repeat('n', 10000)), "oversize saved payload");
    }

    private static void manualLoadIsIndependentOfTabAssignments() {
        GarageProfiles.Setup street = plain(DashboardTheme.ORIGINAL, null), track = nondefault();
        GarageProfiles garage = GarageProfiles.restore(null).add("Daily", street).add("Circuit", track);
        need(garage.assigned(false) == null && garage.assigned(true) == null, "tab assignments are opt-in");
        need(garage.get("Circuit") == track, "an unassigned profile can still be used manually");
        GarageProfiles both = garage.assign(false, "daily").assign(true, "Circuit");
        need(both.assigned(false) == street && both.assigned(true) == track, "Street and Track have independent assignments");
        need(both.get("Daily") == street && "Circuit".equals(both.assignedName(true)), "looking up for Load now does not change a binding");
        need(garage.assignedName(false) == null, "assigning leaves the old snapshot alone");
        GarageProfiles restored = GarageProfiles.restore(both.save());
        need(restored.assigned(false) == restored.get("Daily") && restored.assigned(true) == restored.get("Circuit"),
                "reloaded tab bindings point at the exact named setups");
        need(both.save().equals(restored.save()), "bindings round-trip in their respective tabs");
        need(both.assign(false, "DAILY") == both, "assigning a tab the same profile is a no-op");
        GarageProfiles stillTrack = both.assign(false, null);
        need(stillTrack.assigned(false) == null && stillTrack.assigned(true) == track, "clear only the chosen tab binding");
        need(stillTrack.assign(true, null).assigned(true) == null, "Track can be cleared too");
        reject(() -> both.assign(false, "Missing"), "a misspelling does not clear the binding");
        GarageProfiles sameOnBoth = both.assign(false, "Circuit");
        need(sameOnBoth.assigned(false) == track && sameOnBoth.assigned(true) == track, "one profile can be assigned to both tabs");
    }

    private static void invalidAssignmentsRestoreEmpty() {
        String valid = GarageProfiles.restore(null).add("Daily", nondefault()).assign(false, "Daily").save();
        String profiles = valid.substring("v1\n0\n-1".length());
        emptyRestore("v1\n1\n-1" + profiles, "Street binding is out of range");
        emptyRestore("v1\n0\n-2" + profiles, "Track binding is out of range");
        emptyRestore("v1\n0\nnone" + profiles, "Track binding is not a number");
        emptyRestore("v1\n0\n-1", "binding with no profiles");
    }

    private static void replacementKeepsAssignments() {
        GarageProfiles.Setup street = plain(DashboardTheme.ORIGINAL, null), track = nondefault();
        GarageProfiles initial = GarageProfiles.restore(null).add("Daily", street).add("Circuit", track)
                .assign(false, "Daily").assign(true, "Circuit");
        GarageProfiles renamed = initial.replace("circuit", "CIRCUIT", track);
        need("CIRCUIT".equals(renamed.assignedName(true)) && renamed.get("circuit") == track,
                "case-only rename updates the label without moving the assignment");
        GarageProfiles.Setup update = plain(DashboardTheme.PURE, null);
        GarageProfiles updated = renamed.replace("Circuit", "Autocross", update);
        need(updated.assigned(false) == street && updated.assigned(true) == update, "replacement changes only that tab's assigned setup");
        need(updated.get("Circuit") == null && updated.get("Autocross") == update && updated.profiles().size() == 2,
                "replacement is in-place, not another profile");
        need(initial.assigned(true) == track && "Circuit".equals(initial.assignedName(true)), "the original stored setup and name are immutable");
        reject(() -> updated.replace("Autocross", "daiLY", update), "cannot rename over another profile");
        reject(() -> updated.replace("Ghost", "New", update), "cannot replace a missing profile");
        reject(() -> updated.replace("Autocross", "New", null), "cannot replace a setup with null");
        GarageProfiles restored = GarageProfiles.restore(updated.save());
        need("Autocross".equals(restored.assignedName(true)) && restored.assigned(true).theme == DashboardTheme.PURE,
                "new assignment name and setup survive restore");
    }

    private static void removingOnlyClearsRelatedBindings() {
        GarageProfiles.Setup street = plain(DashboardTheme.ORIGINAL, null), track = nondefault();
        GarageProfiles garage = GarageProfiles.restore(null).add("Unused", track).add("Daily", street).add("Circuit", track)
                .assign(false, "Daily").assign(true, "Circuit");
        GarageProfiles reordered = garage.remove("Unused");
        need(reordered.assigned(false) == street && reordered.assigned(true) == track, "removing an earlier profile does not shift the binding target");
        GarageProfiles removed = reordered.remove("DAILY");
        need(removed.get("Daily") == null && removed.assigned(false) == null, "removing a bound profile clears its Street binding");
        need(removed.assigned(true) == track && "Circuit".equals(removed.assignedName(true)), "unrelated Track binding survives removal");
        need(removed.add("Daily", street).assigned(false) == null, "adding the same name again never recreates the old binding");
        GarageProfiles same = removed.assign(false, "Circuit").remove("Circuit");
        need(same.profiles().isEmpty() && same.assigned(false) == null && same.assigned(true) == null,
                "deleting a profile used by both tabs clears both bindings");
        need(removed.remove("Already missing") == removed && garage.get("Daily") == street, "removal is idempotent and leaves earlier snapshots alone");
    }

    private static void profilesListIsReadOnly() {
        GarageProfiles garage = GarageProfiles.restore(null).add("Daily", nondefault());
        need("Daily".equals(garage.profiles().get(0).name), "the panel receives the stored name");
        try { garage.profiles().clear(); }
        catch (UnsupportedOperationException expected) { return; }
        throw new AssertionError("the list of profiles must be immutable");
    }

    private static String repeat(char character, int count) {
        StringBuilder out = new StringBuilder(count);
        for (int i = 0; i < count; i++) out.append(character);
        return out.toString();
    }

    private static void emptyRestore(String payload, String reason) {
        need(GarageProfiles.restore(null).save().equals(GarageProfiles.restore(payload).save()),
                "restore must fail closed: " + reason);
    }

    private static GarageProfiles.Setup plain(DashboardTheme theme, CustomLook look) {
        return new GarageProfiles.Setup(theme, look, false, new DashboardLayout().save(), RpmRedline.DEFAULT_RPM, ShiftLab.defaults());
    }

    private static void reject(Runnable action, String message) {
        try { action.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError(message);
    }

    private static GarageProfiles.Setup nondefault() {
        CustomLook look = CustomLook.defaults(DashboardTheme.ICE).with(CustomLook.Channel.BACKGROUND, 0x000000)
                .with(CustomLook.Channel.ACCENT, 0x00ccff).with(CustomLook.Channel.PANEL, 0x112233);
        return new GarageProfiles.Setup(DashboardTheme.ARCTIC, look, true, GAUGES, 7200,
                ShiftLab.restore(SHIFT, null, null));
    }

    private static void need(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
}
