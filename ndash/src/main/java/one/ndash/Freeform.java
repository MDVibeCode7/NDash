// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONObject;
import one.ndash.CreatorArtJson.Obj;
import static one.ndash.CreatorArtJson.check;
import static one.ndash.CreatorTheme.*;

/** V3 is a closed drawing vocabulary. A mandatory position is the only input
 * concerning Settings: never a supplied image, action, visibility or style. */
final class Freeform {
    static final int BYTES = 786432, ASSETS_BYTES = 650000, LAYER_BYTES = 131072;
    static final int COG = 96, WIDTH = 1920, HEIGHT = 720;
    private static final String[] FIELDS = ("key x y w h color font size alpha locked hidden style text "
            + "asset fill stroke points").split(" ");
    private final Map<String,Page> pages = new HashMap<>();

    static Obj fromWire(Object value) {
        check(value instanceof JSONObject);
        JSONObject page = (JSONObject)value;
        JSONObject pos = page.optJSONObject("settings");
        Object raw = page.opt("layers");
        check(page.length() == 3 && pos != null && pos.length() == 2 && raw instanceof String);
        Obj input = new Obj(), position = new Obj();
        for (String key : new String[]{"x","y"}) {
            Object n = pos.opt(key);
            check(n instanceof Integer || n instanceof Long);
            long v = ((Number)n).longValue();
            check(v >= 0 && v <= WIDTH);
            position.put(key,(int)v);
        }
        input.put("bg",page.opt("bg"));
        input.put("settings",position);
        input.put("layers",CreatorArtJson.read((String)raw,LAYER_BYTES));
        return input;
    }

    Freeform(String[] names, Obj input, List<?> assets, JSONObject wire, Obj canonical) {
        check(assets.size() <= 16);
        Map<String,FreeformAsset> directory = new HashMap<>();
        List<Obj> records = new ArrayList<>();
        int pixels = 0;
        for (Object value : assets) {
            Obj record = ordered(object(value),"id","kind","name","w","h","data");
            FreeformAsset asset = new FreeformAsset(record);
            pixels += asset.w * asset.h;
            check(pixels <= 2400000 && directory.put(asset.id,asset) == null);
            records.add(record);
        }
        String packets = CreatorArtJson.encode(records);
        CreatorArtJson.bytes(packets,ASSETS_BYTES);
        if (wire != null) check(packets.equals(wire.opt("assets")));
        Obj output = new Obj();
        int size = 0;
        for (String key : names) {
            Obj page = ordered(object(input.get(key)),"bg","settings","layers");
            List<?> list = array(page.get("layers"));
            check(list.size() <= 64);
            List<Obj> layers = new ArrayList<>();
            for (Object item : list) layers.add(ordered(object(item),FIELDS));
            page.put("layers",layers);
            pages.put(key,new Page(page,layers,directory));
            String raw = CreatorArtJson.encode(layers);
            size += CreatorArtJson.bytes(raw,LAYER_BYTES);
            check(size <= LAYER_BYTES);
            if (wire != null) check(raw.equals(wire.optJSONObject(key).opt("layers")));
            output.put(key,page);
        }
        canonical.put("pages",output);
        for (FreeformAsset asset : directory.values()) check(asset.used);
        canonical.put("assets",records);
    }

    Page page(String name) {
        Page page = pages.get(name);
        check(page != null);
        return page;
    }

    static Obj ordered(Obj obj, String... names) {
        check(obj.size() == names.length);
        Obj ordered = new Obj();
        for (String key : names) {
            check(obj.containsKey(key));
            ordered.put(key,obj.get(key));
        }
        return ordered;
    }

    static final class Page {
        final int background, settingsX, settingsY;
        final List<Layer> layers;

        Page(Obj obj, List<Obj> items, Map<String,FreeformAsset> directory) {
            background = color(string(obj,"bg"));
            Obj position = ordered(object(obj.get("settings")),"x","y");
            obj.put("settings",position);
            settingsX = integer(position.get("x"),0,WIDTH-COG);
            settingsY = integer(position.get("y"),0,HEIGHT-COG);
            List<Layer> visible = new ArrayList<>();
            Set<String> unique = new HashSet<>();
            boolean numeric = false;
            for (Obj fields : items) {
                Layer layer = new Layer(fields,unique,directory);
                if (!flag(fields,"hidden")) {
                    visible.add(layer);
                    if (layer.source != null && layer.source != Source.GEAR) numeric = true;
                }
            }
            check(numeric);
            layers = Collections.unmodifiableList(visible);
        }
    }

    static final class Layer {
        final int x, y, w, h, color, alpha, size, stroke;
        final String key, style, font, text;
        final Source source;
        final boolean fill;
        final int[] points;

        final FreeformAsset atlas, image;

        Layer(Obj o, Set<String> unique, Map<String,FreeformAsset> directory) {
            x = integer(o.get("x"),0,WIDTH-3);
            y = integer(o.get("y"),0,HEIGHT-3);
            w = integer(o.get("w"),3,WIDTH-x);
            h = integer(o.get("h"),3,HEIGHT-y);
            color = color(string(o,"color"));
            size = integer(o.get("size"),8,640);
            alpha = Math.round(integer(o.get("alpha"),1,100) * 2.55f);
            stroke = integer(o.get("stroke"),1,84);
            fill = flag(o,"fill");
            flag(o,"locked"); // Editor-only marker. No effect on native taps.
            text = metadata(o,"text",72,true);
            for (int i = 0; i < text.length(); i++) check("\n<>&`\\\"".indexOf(text.charAt(i)) < 0);
            check(!URL.matcher(text).find());
            key = string(o,"key");
            style = string(o,"style");
            font = string(o,"font");
            boolean plain = style.equals("value");
            switch (key) {
                case "bar": case "mode": case "gear": case "park": case "clock":
                    check(unique.add(key));
                    check(key.equals("clock") ? (style.equals("12h") || style.equals("24h")) : plain);
                    source = key.equals("gear") ? Source.GEAR : null;
                    break;
                case "image":
                    check(plain || style.equals("cover"));
                    source = null;
                    break;
                case "box": case "ellipse": case "path": case "text":
                    check(plain);
                    source = null;
                    break;
                default:
                    source = Source.parse(key);
                    check(plain || style.equals("meter") || style.equals("short") ||
                            (source == Source.RPM && (style.equals("dial") || style.equals("ribbon"))));
            }
            if (font.equals("Ox") || font.equals("Mono") || font.equals("Cond") || font.equals("UI") || font.equals("Sport")) {
                atlas = null;
            } else {
                check(source != null || key.equals("text") || key.equals("clock") || key.equals("mode"));
                atlas = directory.get(font);
                check(atlas != null && atlas.font);
                atlas.used = true;
            }
            String asset = string(o,"asset");
            if (key.equals("image")) {
                image = directory.get(asset);
                check(image != null && !image.font);
                image.used = true;
            } else {
                check(asset.isEmpty());
                image = null;
            }
            List<?> coords = array(o.get("points"));
            int count = coords.size();
            check(key.equals("path") ? count >= 4 && count <= 2048 && count % 2 == 0 : count == 0);
            points = new int[count];
            for (int i = 0; i < count; i++) points[i] = integer(coords.get(i),0,1000);
        }
    }
}
