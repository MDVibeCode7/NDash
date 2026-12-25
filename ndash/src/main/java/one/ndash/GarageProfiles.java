// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Named snapshots of NDash display settings, separate from recordings and units. */
final class GarageProfiles {
    static final String PREF = "garage.profiles.v1";
    static final int MAX_PROFILES = 5;
    static final int MAX_NAME_LENGTH = 32;
    private static final String VERSION = "v1";
    private static final int HEADER = 3, FIELDS_PER_PROFILE = 7;
    private static final int MAX_LAYOUT_LENGTH = 256, MAX_SAVED_LENGTH = 4096;
    private static final int UNASSIGNED = -1;
    private static final GarageProfiles EMPTY = new GarageProfiles(Collections.<Profile>emptyList(), UNASSIGNED, UNASSIGNED);

    static final class Setup {
        final DashboardTheme theme;
        final CustomLook customLook;
        final boolean customActive;
        final String layout;
        final int redline;
        final ShiftLab shiftLab;

        Setup(DashboardTheme theme, CustomLook customLook, boolean customActive, String layout, int redline, ShiftLab shiftLab) {
            if (theme == null || (customLook != null && customLook.preset == null)
                    || (customActive && (customLook == null || !customLook.hasOverrides()))) {
                throw new IllegalArgumentException("Invalid dashboard theme or custom look");
            }
            if (layout == null || layout.length() > MAX_LAYOUT_LENGTH || !layout.equals(DashboardLayout.restore(layout).save())) {
                throw new IllegalArgumentException("Expected a layout from DashboardLayout.save()");
            }
            if (RpmRedline.restore(redline) != redline) throw new IllegalArgumentException("Invalid display redline");
            if (shiftLab == null || shiftLab.placement == null || shiftLab.mode == null || shiftLab.level == null
                    || shiftLab.readyInk == null || shiftLab.shiftInk == null) {
                throw new IllegalArgumentException("Invalid Shift Lab setup");
            }
            this.theme = theme;
            this.customLook = customLook;
            this.customActive = customActive;
            this.layout = layout;
            this.redline = redline;
            this.shiftLab = shiftLab;
        }
    }

    static final class Profile {
        final String name;
        final Setup setup;

        private Profile(String name, Setup setup) {
            this.name = name;
            this.setup = setup;
        }
    }

    private final List<Profile> entries;
    // Bindings point to slots in this immutable snapshot, not to names (which can change).
    private final int street, track;

    private GarageProfiles(List<Profile> entries, int street, int track) {
        this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
        this.street = street;
        this.track = track;
    }

    static GarageProfiles restore(String saved) {
        if (saved == null || saved.length() > MAX_SAVED_LENGTH) return EMPTY;
        String[] fields = saved.split("\n", -1);
        if (fields.length < HEADER || fields.length > HEADER + MAX_PROFILES * FIELDS_PER_PROFILE
                || (fields.length - HEADER) % FIELDS_PER_PROFILE != 0 || !VERSION.equals(fields[0])) {
            return EMPTY;
        }
        try {
            GarageProfiles decoded = EMPTY;
            for (int i = HEADER; i < fields.length; i += FIELDS_PER_PROFILE) {
                Setup setup = new Setup(DashboardTheme.valueOf(fields[i + 1]), CustomLook.restore(fields[i + 2]),
                        "1".equals(fields[i + 3]), fields[i + 4], Integer.parseInt(fields[i + 5]),
                        ShiftLab.restore(fields[i + 6], null, null));
                decoded = decoded.add(fields[i], setup);
            }
            decoded = new GarageProfiles(decoded.entries, readBinding(fields[1], decoded.entries.size()),
                    readBinding(fields[2], decoded.entries.size()));
            // Existing settings readers can fall back to defaults. A profile must not silently do that.
            return saved.equals(decoded.save()) ? decoded : EMPTY;
        } catch (IllegalArgumentException invalid) {
            return EMPTY;
        }
    }

    String save() {
        // A line for each field; names cannot contain line breaks. The first two values are tab slots.
        StringBuilder saved = new StringBuilder(VERSION).append('\n').append(street).append('\n').append(track);
        for (Profile entry : entries) {
            Setup setup = entry.setup;
            saved.append('\n').append(entry.name).append('\n').append(setup.theme.name())
                    .append('\n').append(setup.customLook == null ? "" : setup.customLook.encode())
                    .append('\n').append(setup.customActive ? '1' : '0').append('\n').append(setup.layout)
                    .append('\n').append(setup.redline).append('\n').append(setup.shiftLab.save());
        }
        return saved.toString();
    }

    private static int readBinding(String value, int count) {
        int index = Integer.parseInt(value);
        if (index < UNASSIGNED || index >= count) throw new IllegalArgumentException("Invalid tab assignment");
        return index;
    }

    Setup get(String name) {
        int i = find(name);
        return i < 0 ? null : entries.get(i).setup;
    }

    List<Profile> profiles() { return entries; }

    /** Only for Street (false) and Track (true); other tabs must not call this. */
    Setup assigned(boolean track) {
        Profile profile = assignedProfile(track);
        return profile == null ? null : profile.setup;
    }

    String assignedName(boolean track) {
        Profile profile = assignedProfile(track);
        return profile == null ? null : profile.name;
    }

    private Profile assignedProfile(boolean track) {
        int i = track ? this.track : street;
        return i == UNASSIGNED ? null : entries.get(i);
    }

    GarageProfiles assign(boolean track, String name) {
        int i = name == null ? UNASSIGNED : requireProfile(name);
        if ((track ? this.track : street) == i) return this;
        return new GarageProfiles(entries, track ? street : i, track ? i : this.track);
    }

    GarageProfiles add(String name, Setup setup) {
        if (entries.size() == MAX_PROFILES) throw new IllegalArgumentException("Garage holds up to " + MAX_PROFILES + " profiles.");
        Profile added = checkedProfile(name, setup, UNASSIGNED);
        List<Profile> next = new ArrayList<>(entries);
        next.add(added);
        return new GarageProfiles(next, street, track);
    }

    GarageProfiles replace(String oldName, String newName, Setup setup) {
        int i = requireProfile(oldName);
        Profile replacement = checkedProfile(newName, setup, i);
        Profile previous = entries.get(i);
        if (previous.name.equals(replacement.name) && previous.setup == setup) return this;
        List<Profile> next = new ArrayList<>(entries);
        next.set(i, replacement);
        return new GarageProfiles(next, street, track);
    }

    GarageProfiles remove(String name) {
        int i = find(name);
        if (i < 0) return this;
        List<Profile> next = new ArrayList<>(entries);
        next.remove(i);
        return new GarageProfiles(next, afterRemoval(street, i), afterRemoval(track, i));
    }

    private static int afterRemoval(int binding, int removed) {
        if (binding == removed) return UNASSIGNED;
        return binding > removed ? binding - 1 : binding;
    }

    private Profile checkedProfile(String name, Setup setup, int editing) {
        String label = cleanName(name);
        int existing = find(label);
        if (existing >= 0 && existing != editing) throw new IllegalArgumentException("That profile name is already used.");
        if (setup == null) throw new IllegalArgumentException("Missing dashboard setup");
        return new Profile(label, setup);
    }

    private int requireProfile(String name) {
        int i = find(name);
        if (i < 0) throw new IllegalArgumentException("Profile not found.");
        return i;
    }

    private int find(String name) {
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).name.equalsIgnoreCase(name)) return i;
        return -1;
    }

    private static String cleanName(String name) {
        if (name == null) throw new IllegalArgumentException("Enter a profile name.");
        if (name.length() > MAX_NAME_LENGTH) throw new IllegalArgumentException("Use up to " + MAX_NAME_LENGTH + " characters.");
        // Names are one line of well-formed text, safe to store in the preferences XML.
        for (int i = 0; i < name.length();) {
            int cp = name.codePointAt(i);
            int type = Character.getType(cp);
            if (Character.isISOControl(cp) || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR
                    || type == Character.SURROGATE || cp == 0xfffe || cp == 0xffff) {
                throw new IllegalArgumentException("Use a single line of text for the profile name.");
            }
            i += Character.charCount(cp);
        }
        int start = 0, end = name.length();
        while (start < end && Character.isSpaceChar(name.charAt(start))) start++;
        while (start < end && Character.isSpaceChar(name.charAt(end - 1))) end--;
        if (start == end) throw new IllegalArgumentException("Enter a profile name.");
        return name.substring(start, end);
    }
}
