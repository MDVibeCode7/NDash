// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.json.JSONObject;
import one.ndash.CreatorArtJson.Obj;
import one.ndash.PerformanceTelemetry.Metric;
import static one.ndash.CreatorArtJson.check;

/** Verified, data-only Studio artwork. No preferences, executable content or telemetry. */
final class CreatorTheme {
    private static final String[] PAGES = {"street", "track", "my"};
    private static final String[] META = {"name", "by", "desc", "tone"};
    static final Pattern URL = Pattern.compile(
            "(?i)(?:[a-z][a-z0-9+.\\-]*://|\\b(?:https?|data|file|javascript|mailto):|www\\.|"
            + "//[a-z0-9-]+[./:]|[a-z0-9-]+\\.(?:org|com|net|io|dev|app|co|xyz|info|me|ca|uk)\\b)");
    final String name, by, desc, tone;
    final Freeform freeform; // null for legacy V2. Never reinterpret a failing design as the other format.
    private final String encoded;
    private final Map<String,List<Layer>> pages = new HashMap<>();

    static CreatorTheme parse(String json) {
        Obj envelope = object(CreatorArtJson.read(json,Freeform.BYTES));
        check(envelope.size() == 3 && "NDashStudio".equals(envelope.get("format")));
        int version = integer(envelope.get("version"),2,3);
        if (version == 2) CreatorArtJson.bytes(json); // Original limit includes whitespace.
        return new CreatorTheme(object(envelope.get("design")), null, version);
    }

    static CreatorTheme fromWire(JSONObject wire) {
        check(wire != null);
        Object version = wire.opt("version");
        boolean v3 = Integer.valueOf(3).equals(version) || Long.valueOf(3).equals(version);
        check(wire.length() == (v3 ? 9 : 8));
        check(v3 || Integer.valueOf(2).equals(version) || Long.valueOf(2).equals(version));
        Obj design = new Obj(), pages = new Obj();
        for (String key : META) design.put(key, wire.opt(key));
        int size = 0;
        for (String page : PAGES) {
            Object field = wire.opt(page);
            if (v3) {
                pages.put(page,Freeform.fromWire(field));
                continue;
            }
            check(field instanceof String);
            String raw = (String) field;
            size += CreatorArtJson.bytes(raw);
            check(size <= CreatorArtJson.LIMIT);
            // Each page must independently parse, not merely concatenate into a file.
            pages.put(page, CreatorArtJson.read(raw));
        }
        design.put("pages", pages);
        if (v3) {
            Object assets = wire.opt("assets");
            check(assets instanceof String);
            design.put("assets",CreatorArtJson.read((String)assets,Freeform.ASSETS_BYTES));
        }
        return new CreatorTheme(design, wire, v3 ? 3 : 2);
    }

    private CreatorTheme(Obj design, JSONObject wire, int version) {
        check(design.size() == (version == 3 ? 6 : 5));
        name = metadata(design,"name",36,false);
        by = metadata(design,"by",26,false);
        check(by.indexOf('@') < 0);
        desc = metadata(design,"desc",220,true);
        tone = string(design,"tone");
        int accent = color(tone);
        Obj input = object(design.get("pages"));
        check(input.size() == PAGES.length);
        Obj envelope = new Obj(), canonical = new Obj();
        for (String key : META) canonical.put(key, design.get(key));
        if (version == 3) {
            check(desc.indexOf('\n') < 0); // V2 permitted multiline descriptions; V3 admits no controls.
            check(!URL.matcher(name).find() && !URL.matcher(by).find() && !URL.matcher(desc).find());
            freeform = new Freeform(PAGES,input,array(design.get("assets")),wire,canonical);
        } else {
            freeform = null;
            canonical.put("pages",v2Pages(input,wire,accent));
        }
        envelope.put("format", "NDashStudio");
        envelope.put("version", version);
        envelope.put("design", canonical);
        encoded = CreatorArtJson.encode(envelope);
        CreatorArtJson.bytes(encoded,version == 3 ? Freeform.BYTES : CreatorArtJson.LIMIT);
    }

    // Use the same automatic panels and contrast correction as Custom Look, without
    // saving a look or using the currently previewed page as a colour source.
    DashboardPalette menuPalette() {
        check(freeform != null);
        return CustomLook.defaults(DashboardTheme.CARBON)
                .with(CustomLook.Channel.BACKGROUND, freeform.page("street").background & CustomLook.RGB)
                .with(CustomLook.Channel.ACCENT, color(tone) & CustomLook.RGB).palette();
    }

    private Obj v2Pages(Obj input, JSONObject wire, int accent) {
        Obj output = new Obj();
        for (String key : PAGES) {
            List<?> array = array(input.get(key));
            check(array.size() <= 64);
            List<Layer> layers = new ArrayList<>(array.size());
            List<Obj> ordered = new ArrayList<>(array.size());
            int instruments = 0;
            boolean value = false;
            for (Object item : array) {
                Obj fields = object(item);
                Layer layer = new Layer(fields, accent);
                if (layer.instrument()) check(++instruments <= 8);
                if (layer.type.equals("value")) value = true;
                layers.add(layer);
                ordered.add(fields);
            }
            check(value); // A private editor draft is never an applicable dashboard.
            if (wire != null) check(CreatorArtJson.encode(ordered).equals(wire.opt(key)));
            pages.put(key, Collections.unmodifiableList(layers));
            output.put(key, ordered);
        }
        return output;
    }

    String encode() { return encoded; }

    List<Layer> page(String key) {
        List<Layer> result = pages.get(key);
        check(result != null);
        return result;
    }

    enum Source {
        SPEED("speed", "SPEED", Metric.SPEED, 270), RPM("rpm", "ENGINE", Metric.RPM, 8000),
        BOOST("boost", "BOOST", Metric.BOOST, 30), OIL("oil", "OIL", Metric.OIL_TEMP, 150),
        COOLANT("coolant", "COOLANT", Metric.COOLANT_TEMP, 130),
        ANGLE("angle", "STEERING", Metric.STEERING_ANGLE, 540),
        ACCEL("accel", "ACCELERATOR", Metric.PEDAL_INPUT, 100), BRAKE("brake", "BRAKE", Metric.BRAKE_INPUT, 100),
        POWER("power", "POWER", Metric.POWER, 350), TORQUE("torque", "TORQUE", Metric.TORQUE, 360),
        PEAK("peak", "ENGINE", Metric.RPM, 8000), PSPEED("pspeed", "SPEED", Metric.SPEED, 270),
        PBOOST("pboost", "BOOST", Metric.BOOST, 30), X("x", "LATERAL", Metric.G_LATERAL, 1),
        Y("y", "LONGITUDINAL", Metric.G_LONGITUDINAL, 1), GEAR("gear", "GEAR", Metric.GEAR_SELECTOR, 1);

        final String id, title;
        final Metric metric;
        final float max;
        Source(String id, String title, Metric metric, float max) {
            this.id = id;
            this.title = title;
            this.metric = metric;
            this.max = max;
        }
        boolean peak() { return this == PEAK || this == PSPEED || this == PBOOST; }
        static Source parse(String id) {
            for (Source source : values()) if (source.id.equals(id)) return source;
            throw new IllegalArgumentException("Unknown Studio source");
        }
    }

    /** Fractions are fixed names, never expressions or designer-supplied numbers. */
    enum Mark {
        UNIT("unit",0), ZERO("0",0), EIGHTH("1/8",1f/8), QUARTER("1/4",1f/4),
        THIRD("1/3",1f/3), THREE_EIGHTHS("3/8",3f/8), HALF("1/2",1f/2),
        FIVE_EIGHTHS("5/8",5f/8), TWO_THIRDS("2/3",2f/3), THREE_QUARTERS("3/4",3f/4),
        SEVEN_EIGHTHS("7/8",7f/8), FULL("1",1);

        private final String id;
        final float fraction;
        Mark(String id, float fraction) { this.id = id; this.fraction = fraction; }
        static Mark parse(String id) {
            for (Mark mark : values()) if (mark.id.equals(id)) return mark;
            throw new IllegalArgumentException("Unknown V2 scale mark");
        }
    }

    /** Resolve defaults once. Optional keys remain absent in the encoded file. */
    static final class Layer {
        final String type, texture, text, font, align, layout, needle, style;
        final Source source;
        final Mark mark;
        final int x, y, w, h, color, alpha, end, radius, size, accent, stroke;
        final int start, sweep, ticks, needleColor, rail, segments, grid;
        final boolean numbers, glow;
        private final int[] points;

        Layer(Obj obj, int tone) {
            type = string(obj,"type");
            String extras;
            switch (type) {
                case "panel": extras = "end radius texture"; break;
                case "ellipse": extras = "end stroke"; break;
                case "polygon": extras = "points end"; break;
                case "label": extras = "text font size align"; break;
                case "scale": extras = "source mark font size align"; break;
                case "value": extras = "source font size align layout accent"; break;
                case "radial": extras = "source start sweep stroke ticks needle needleColor rail numbers glow"; break;
                case "bar": extras = "source segments style rail"; break;
                case "graph": extras = "source stroke grid"; break;
                case "force": extras = "grid"; break;
                default: throw new IllegalArgumentException("Unknown V2 layer");
            }
            Obj ordered = new Obj();
            for (String key : ("type x y w h color opacity " + extras).split(" "))
                if (obj.containsKey(key)) ordered.put(key, obj.get(key));
            check(obj.size() == ordered.size());
            obj.clear();
            obj.putAll(ordered);

            boolean value = type.equals("value"), radial = type.equals("radial"), force = type.equals("force");
            x = integer(obj.get("x"),0,1919);
            y = integer(obj.get("y"),0,719);
            w = integer(obj.get("w"),value ? 96 : radial ? 100 : force ? 80 : 1,1920-x);
            h = integer(obj.get("h"),value ? 56 : radial ? 100 : force ? 80 : 1,720-y);
            color = color(string(obj,"color"));
            alpha = Math.round(number(obj,"opacity",1,100,100) * 2.55f);
            end = paint(obj,"end",color);
            radius = number(obj,"radius",0,360,0);
            texture = choice(obj,"texture","solid","carbon","scan");
            if (type.equals("polygon")) {
                List<?> coords = array(obj.get("points"));
                check(coords.size() >= 6 && coords.size() <= 32 && coords.size() % 2 == 0);
                points = new int[coords.size()];
                for (int i = 0; i < points.length; i++) points[i] = integer(coords.get(i),0,1000);
            } else points = null;
            text = type.equals("label") ? label(string(obj,"text")) : null;
            font = value ? choice(obj,"font","ox","ui","cond","mono","sport","segment")
                    : choice(obj,"font","ui","ox","cond","mono","sport");
            size = number(obj,"size",12,value ? 300 : 240,value ? 64 : 28);
            align = choice(obj,"align","center","left","right");
            layout = choice(obj,"layout","tile","stack","inline");
            accent = paint(obj,"accent",tone);
            mark = type.equals("scale") ? Mark.parse(string(obj,"mark")) : null;
            source = value || mark != null || (instrument() && !force) ? Source.parse(string(obj,"source")) : null;
            if (mark != null) check(source == Source.RPM || source == Source.PEAK
                    || source == Source.BOOST || source == Source.PBOOST);
            check(value || source != Source.GEAR);
            start = number(obj,"start",-360,359,-128);
            sweep = number(obj,"sweep",1,360,256);
            stroke = radial ? number(obj,"stroke",2,48,18) : type.equals("graph")
                    ? number(obj,"stroke",1,12,3) : number(obj,"stroke",0,40,0);
            ticks = number(obj,"ticks",0,100,80);
            needle = choice(obj,"needle","blade","line","none");
            needleColor = paint(obj,"needleColor",0xffffffff);
            rail = paint(obj,"rail",0xff233348);
            numbers = flag(obj,"numbers");
            glow = flag(obj,"glow");
            segments = number(obj,"segments",1,80,1);
            style = choice(obj,"style","flat","ramp","vertical");
            grid = paint(obj,"grid",force ? 0xff59809f : 0xff233348);
        }

        boolean instrument() {
            return type.equals("radial") || type.equals("bar") || type.equals("graph") || type.equals("force");
        }
        int pointCount() { return points.length / 2; }
        float px(int i) { return points[2*i] * w / 1000f; }
        float py(int i) { return points[2*i+1] * h / 1000f; }
    }

    static Obj object(Object value) {
        check(value instanceof Obj);
        return (Obj) value;
    }

    static List<?> array(Object value) {
        check(value instanceof List);
        return (List<?>) value;
    }

    static String string(Obj obj, String key) {
        Object value = obj.get(key);
        check(value instanceof String);
        return (String) value;
    }

    static String metadata(Obj obj, String key, int limit, boolean description) {
        String s = string(obj,key);
        check(s.length() <= limit);
        boolean visible = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n' && description) continue;
            check(!Character.isISOControl(c) && !(c >= '\u2028' && c <= '\u202e')
                    && !(c >= '\u2066' && c <= '\u2069'));
            if (Character.isHighSurrogate(c)) {
                check(++i < s.length() && Character.isLowSurrogate(s.charAt(i)));
            } else check(!Character.isLowSurrogate(c));
            if (!Character.isWhitespace(c) && !Character.isSpaceChar(c) && c != '\ufeff') visible = true;
        }
        check(description || visible);
        return s;
    }

    private static String label(String s) {
        check(!s.isEmpty() && s.length() <= 32);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            check(c >= 32 && c <= 126 && "<>&`\\\"".indexOf(c) < 0);
        }
        check(!URL.matcher(s).find());
        return s;
    }

    static int integer(Object n, int min, int max) {
        check(n instanceof Integer && (Integer) n >= min && (Integer) n <= max);
        return (Integer) n;
    }

    private static int number(Obj obj, String key, int min, int max, int fallback) {
        return obj.containsKey(key) ? integer(obj.get(key),min,max) : fallback;
    }

    static boolean flag(Obj obj, String key) {
        if (!obj.containsKey(key)) return false;
        Object value = obj.get(key);
        check(value instanceof Boolean);
        return (Boolean) value;
    }

    private static String choice(Obj obj, String key, String... options) {
        if (!obj.containsKey(key)) return options[0];
        String input = string(obj,key);
        for (String option : options) if (option.equals(input)) return option;
        throw new IllegalArgumentException("Invalid V2 option");
    }

    private static int paint(Obj obj, String key, int fallback) {
        return obj.containsKey(key) ? color(string(obj,key)) : fallback;
    }

    static int color(String value) {
        check(value.length() == 7 && value.charAt(0) == '#');
        int rgb = 0;
        for (int i = 1; i < 7; i++) {
            char c = value.charAt(i);
            int digit = Character.digit(c,16);
            check(c <= 127 && digit >= 0);
            rgb = rgb * 16 + digit;
        }
        return 0xff000000 | rgb;
    }
}
