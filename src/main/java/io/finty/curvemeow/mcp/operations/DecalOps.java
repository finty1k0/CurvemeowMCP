package io.finty.curvemeow.mcp.operations;

import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.model.*;
import io.finty.curvemeow.modeling.Facet;

import java.util.*;

final class DecalOps {
    private static Model target(Workspace w, JsonObject a) {
        String name = str(a, "object", w.activeName());
        Model m = w.objects().get(name);
        check(m != null, "No object named " + name);
        return m;
    }

    private record Pick(V location, V normal) {}

    private static Pick pick(Workspace w, Model m, JsonObject a, DecalLayer old) {
        if (a.has("face_index")) {
            check(!a.has("location") && !a.has("normal"), "Choose face_index or location/normal");
            if (m.body() != null) {
                var ts = m.body().triangles();
                var t = ts.get(integer(a, "face_index", -1, 0, ts.size() - 1));
                return new Pick(t.center(), t.normal());
            }
        } else if (old != null || a.has("location")) {
            V location = a.has("location") ? vec(a, "location") : old.location();
            V normal = a.has("normal") ? vec(a, "normal") : old == null ? V.Y : old.normal();
            return new Pick(location, normal);
        }
        check(!a.has("normal"), "Supply location with normal");
        Facet f = m.selection();
        if (a.has("face_index")) {
            var shell = Facet.shell(m.voxels(), w.grid);
            f = shell.get(integer(a, "face_index", -1, 0, shell.size() - 1));
        }
        check(f != null, "Select a face or provide location and normal");
        if (m.sheet() != null) {
            check(f.equals(m.selection()), "Use location and normal for the current sheet");
            var ts = m.sheet().tessellate(m.sheet().divisions());
            Tri t = ts.get(ts.size() / 2);
            return new Pick(t.center(), t.normal());
        }
        V center = f.lo().plus(f.hi()).mul(.5);
        var profile = m.profile();
        if (profile != null && f.equals(profile.face()))
            center = put(center, f.axis(), profile.height(center.get(profile.axis())));
        return new Pick(center, along(f.axis(), f.sign()));
    }

    private static String material(JsonObject a, DecalLayer old) {
        if (a.has("color")) {
            check(!a.has("material"), "Use color or material, not both");
            var rgba = a.getAsJsonArray("color");
            check(rgba.size() == 3 || num(rgba.get(3)) == 1, "Decals must be opaque");
            int rgb = 0;
            for (int i = 0; i < 3; i++) rgb = (rgb << 8) | (int) Math.round(255 * num(rgba.get(i)));
            return String.format(Locale.ROOT, "#%06X", rgb);
        }
        check(old != null || a.has("material"), "Supply material or color");
        return str(a, "material", old == null ? null : old.material());
    }

    private static void write(Workspace w, JsonObject a, boolean update) {
        var m = target(w, a);
        String name = str(a, "name", null);
        int index = update ? m.decalIndex(name) : m.decals().size();
        DecalLayer old = update ? m.removeDecal(name) : null;
        check(
                !update
                        || a.keySet().stream()
                                .anyMatch(k -> !Set.of("name", "object", "op").contains(k)),
                "No decal changes supplied");
        var pick = pick(w, m, a, old);
        List<V> points = old == null ? List.of() : old.vertices();
        if (a.has("vertices")) {
            var values = new ArrayList<V>();
            for (var v : a.getAsJsonArray("vertices")) values.add(vector(v, "vertices"));
            points = values;
        }
        m.insertDecal(
                integer(a, "layer_index", index, 0, m.decals().size()),
                new DecalLayer(name, pick.location, pick.normal, material(a, old), points));
    }

    static JsonObject list(Workspace w, JsonObject args) {
        return describe(
                str(args, "object", w.activeName()),
                target(w, args),
                str(args, "name", ""),
                integer(args, "offset_index", 0, 0, 128),
                integer(args, "limit", 20, 1, 128));
    }

    static JsonObject describe(String object, Model m, String name, int offset, int limit) {
        JsonArray items = new JsonArray();
        int count = 0;
        for (int i = 0; i < m.decals().size(); i++) {
            var d = m.decals().get(i);
            if (!name.isEmpty() && !d.name().equals(name)) continue;
            if (count++ < offset || items.size() >= limit) continue;
            items.add(
                    obj(
                            "object",
                            object,
                            "name",
                            d.name(),
                            "layer_index",
                            i,
                            "location",
                            xyz(d.location()),
                            "normal",
                            xyz(d.normal()),
                            "material",
                            d.material(),
                            "vertices",
                            d.vertices().stream().map(Space::xyz).toList()));
        }
        return obj("object", object, "total", count, "decals", items);
    }
}
