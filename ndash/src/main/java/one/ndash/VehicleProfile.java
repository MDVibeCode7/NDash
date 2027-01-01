// SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.util.regex.Pattern;

/** Optional, user-entered descriptors. Never a source for factory data or consent. */
final class VehicleProfile {
    static final int MAX_LABEL = 40;
    static final String HEADER = "# Owner-reported vehicle details\n";
    static final int REPORT_LINES = 6;
    private static final Pattern LABEL = Pattern.compile("[\\p{L}\\p{M}\\p{N} .+&'()/\\-]{1," + MAX_LABEL + "}");
    private static final Pattern VIN_LIKE = Pattern.compile("(?i)(?<![A-Z0-9])[A-HJ-NPR-Z0-9]{17}(?![A-Z0-9])");
    private static final String[] KEYS = {
            "owner_vehicle_year=", "owner_vehicle_make=", "owner_vehicle_model=",
            "owner_vehicle_transmission=", "owner_vehicle_engine="
    };
    static final VehicleProfile EMPTY = new VehicleProfile("", "", "", "", "");

    enum Transmission {
        NOT_SET("", "Not specified"), DCT("dct", "Dual-clutch (DCT)"),
        MANUAL("manual", "Manual"), AUTOMATIC("automatic", "Other automatic"),
        CVT("cvt", "CVT"), OTHER("other", "Other"), UNKNOWN("unknown", "Not sure");
        final String id, label;
        Transmission(String id, String label) { this.id=id;this.label=label; }
        static Transmission from(String id) {
            for (Transmission v : values()) if (v.id.equals(id)) return v;
            throw new IllegalArgumentException("Choose a transmission from the list or leave it blank.");
        }
        @Override public String toString() { return label; }
    }

    final String year, make, model, engine;
    final Transmission transmission;

    VehicleProfile(String year, String make, String model, String transmission, String engine) {
        this.year = year(year);
        this.make = label(make, "make");
        this.model = label(model, "model / trim");
        this.transmission = Transmission.from(transmission);
        this.engine = label(engine, "engine");
    }

    private static String year(String raw) {
        String s = raw.trim();
        if (!raw.matches("[0-9 ]*") || (!s.isEmpty() && !s.matches("(?:19|20)[0-9]{2}"))) {
            throw new IllegalArgumentException("Enter a four-digit model year or leave it blank.");
        }
        return s;
    }

    private static String label(String raw, String field) {
        String s = raw.trim();
        // Validate the original so trimming cannot hide a control character.
        if (!raw.isEmpty() && (!LABEL.matcher(raw).matches() || VIN_LIKE.matcher(s).find())) {
            throw new IllegalArgumentException("Enter only the vehicle " + field + " (up to " + MAX_LABEL + " characters). No VIN or personal details.");
        }
        return s;
    }

    boolean isEmpty() {
        return year.isEmpty() && make.isEmpty() && model.isEmpty() && transmission==Transmission.NOT_SET && engine.isEmpty();
    }

    String description() {
        StringBuilder b = new StringBuilder();
        append(b,year," ");append(b,make," ");append(b,model," ");
        if (transmission != Transmission.NOT_SET) append(b,transmission.label,"  ·  ");
        append(b,engine,"  ·  ");
        return b.toString();
    }

    private static void append(StringBuilder b, String value, String separator) {
        if (value.isEmpty()) return;
        if (b.length() != 0) b.append(separator);
        b.append(value);
    }

    String reportBlock() {
        if (isEmpty()) return "";
        StringBuilder b = new StringBuilder(HEADER);
        String[] values = {year,make,model,transmission.id,engine};
        for (int i=0;i<KEYS.length;i++) b.append(KEYS[i]).append(values[i]).append('\n');
        return b.toString();
    }

    static VehicleProfile fromReportBlock(String block) {
        if (block.isEmpty()) return EMPTY;
        if (block.length()>350 || !block.startsWith(HEADER)) throw new IllegalArgumentException("Invalid owner vehicle details");
        String[] lines=block.split("\n",-1);
        if (lines.length!=REPORT_LINES+1 || !lines[REPORT_LINES].isEmpty()) throw new IllegalArgumentException("Incomplete owner vehicle details");
        String[] values = new String[KEYS.length];
        for (int i=0;i<KEYS.length;i++) {
            if (!lines[i+1].startsWith(KEYS[i])) throw new IllegalArgumentException("Unexpected owner vehicle field");
            values[i]=lines[i+1].substring(KEYS[i].length());
        }
        VehicleProfile result=new VehicleProfile(values[0],values[1],values[2],values[3],values[4]);
        if (!result.reportBlock().equals(block)) throw new IllegalArgumentException("Non-canonical owner vehicle details");
        return result;
    }
}
