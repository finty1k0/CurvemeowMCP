package io.finty.curvemeow.mcp.operations;

import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.*;
import io.finty.curvemeow.mcp.model.*;
import io.finty.curvemeow.modeling.*;

import java.util.*;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

/** The index belongs to the object's current unpartitioned geometry, never to a page. */
public final class MeshInfo {
    private MeshInfo() {}

    private static String space(Model m) {
        return m.sheet() != null ? "sheet" : m.body() != null ? "solid" : "base";
    }

    static String key(Model m, String type, int index) {
        String digits = Integer.toString(index);
        return m.geometry()
                + "-"
                + space(m)
                + "-"
                + type
                + "-"
                + "0".repeat(Math.max(0, 8 - digits.length()))
                + digits;
    }

    static int faceIndex(Model m, String value, int count, String field) {
        try {
            int index = Integer.parseInt(value.substring(value.lastIndexOf('-') + 1));
            if (index >= 0 && index < count && value.equals(key(m, "f", index))) return index;
        } catch (NumberFormatException ignored) {
        }
        throw new ToolFailure(
                "STALE_FACE_KEY",
                field,
                "Face is not in the current geometry",
                "Run get_mesh_info and use a current face key.");
    }

    static String selected(Workspace w, Model m) {
        int index = Facet.shell(m.voxels(), w.grid).indexOf(m.selection());
        return index < 0 ? null : key(m, "f", index);
    }

    static List<V> corners(Facet f) {
        int u = (f.axis() + (f.sign() > 0 ? 1 : 2)) % 3;
        return List.of(
                f.lo(), put(f.lo(), u, f.hi().get(u)), f.hi(), put(f.hi(), u, f.lo().get(u)));
    }

    private static JsonObject page(int total, int offset, int limit, IntFunction<?> read) {
        var items = new JsonArray();
        var gson = new Gson();
        for (int i = offset; i < total && items.size() < limit; i++)
            items.add(gson.toJsonTree(read.apply(i)));
        int end = offset + items.size();
        boolean more = end < total;
        return obj(
                "total",
                total,
                "limit",
                limit,
                "offset",
                offset,
                "next_offset",
                more ? end : null,
                "truncated",
                more,
                "items",
                items);
    }

    private record Polygon(List<V> points, V normal, Facet base) {}

    private static List<Polygon> polygons(Workspace w, Model m) {
        if (m.body() == null && m.sheet() == null)
            return Facet.shell(m.voxels(), w.grid).stream()
                    .map(f -> new Polygon(corners(f), along(f.axis(), f.sign()), f))
                    .toList();
        var triangles =
                m.body() != null
                        ? m.body().triangles()
                        : m.sheet().tessellate(m.sheet().divisions());
        return triangles.stream().map(t -> new Polygon(t.points(), t.normal(), null)).toList();
    }

    private static List<String> actions(Model m) {
        var names =
                new ArrayList<>(
                        List.of(
                                "transform_element",
                                "duplicate_element",
                                "set_geometry_mode",
                                "add_decal"));
        if (m.sheet() != null) names.add("set_surface_nodes");
        else {
            names.addAll(List.of("cut_mesh", "add_mesh"));
            if (m.steps().isEmpty())
                names.addAll(
                        List.of(
                                "create_arch",
                                "set_profile",
                                "extrude_mesh",
                                "select_mesh_elements",
                                "set_surface_nodes"));
            if (!m.mesh()) names.addAll(List.of("edit_voxels", "subtract_cube", "flip_in_place"));
        }
        return names;
    }

    public static JsonObject read(Workspace w, JsonObject a) {
        String name = w.resolve(str(a, "mesh_id", w.activeName()), "mesh_id");
        Model m = w.model(name);
        boolean vertices = flag(a, "include_vertices", true),
                faces = flag(a, "include_faces", true),
                voxels = flag(a, "include_voxels", false);
        int limit = integer(a, "limit", 100, 1, 500);
        var sheet = m.sheet();
        var profile = m.profile();
        var out =
                obj(
                        "uuid",
                        m.id(),
                        "name",
                        name,
                        "origin",
                        xyz(V.ZERO),
                        "rotation",
                        xyz(V.ZERO),
                        "parent",
                        null,
                        "geometry_id",
                        m.geometry(),
                        "geometry_kind",
                        m.kind(w.grid),
                        "face_space",
                        space(m),
                        "grid",
                        w.grid,
                        "steps",
                        m.steps().size(),
                        "allowed_actions",
                        actions(m),
                        "sheet_nodes",
                        sheet == null
                                ? null
                                : IntStream.range(0, sheet.nodes().size())
                                        .mapToObj(i -> xyz(sheet.point(i)))
                                        .toList(),
                        "profile",
                        profile == null
                                ? null
                                : obj(
                                        "axis",
                                        "xyz".substring(profile.axis(), profile.axis() + 1),
                                        "offsets",
                                        List.of(profile.start(), profile.middle(), profile.end()),
                                        "min",
                                        xyz(profile.face().lo()),
                                        "max",
                                        xyz(profile.face().hi())));
        if (voxels) {
            var ordered = List.copyOf(m.voxels());
            out.add(
                    "voxels",
                    page(
                            ordered.size(),
                            integer(a, "voxel_offset", 0, 0, 8192),
                            limit,
                            i -> xyz(ordered.get(i))));
            if (!vertices && !faces) return out;
        }
        var polygons = polygons(w, m);
        var points = polygons.stream().flatMap(p -> p.points.stream()).distinct().sorted().toList();
        var numbers = new HashMap<V, Integer>();
        for (int i = 0; i < points.size(); i++) numbers.put(points.get(i), i);
        boolean active = w.activeName().equals(name);
        out.add("totals", obj("vertices", points.size(), "faces", polygons.size()));
        out.add("bounds", obj("local", obj("min", xyz(min(points)), "max", xyz(max(points)))));
        out.add(
                "selection",
                obj(
                        "object",
                        active,
                        "vertices",
                        0,
                        "edges",
                        0,
                        "faces",
                        active && m.selection() != null && sheet == null ? 1 : 0));
        if (vertices)
            out.add(
                    "vertices",
                    page(
                            points.size(),
                            integer(a, "vertex_offset", 0, 0, Integer.MAX_VALUE),
                            limit,
                            i ->
                                    obj(
                                            "key",
                                            key(m, "v", i),
                                            "position",
                                            xyz(points.get(i)),
                                            "selected",
                                            false)));
        if (faces)
            out.add(
                    "faces",
                    page(
                            polygons.size(),
                            integer(a, "face_offset", 0, 0, Integer.MAX_VALUE),
                            limit,
                            i -> {
                                Polygon p = polygons.get(i);
                                Facet f = p.base;
                                var face =
                                        obj(
                                                "key",
                                                key(m, "f", i),
                                                "vertices",
                                                p.points.stream()
                                                        .map(pt -> key(m, "v", numbers.get(pt)))
                                                        .toList(),
                                                "normal",
                                                xyz(p.normal),
                                                "selected",
                                                active && f != null && f.equals(m.selection()),
                                                "texture",
                                                obj(
                                                        "reference",
                                                        m.material(),
                                                        "status",
                                                        "resolved"));
                                if (f != null) {
                                    var gson = new Gson();
                                    face.add("min", gson.toJsonTree(xyz(f.lo())));
                                    face.add("max", gson.toJsonTree(xyz(f.hi())));
                                    face.add(
                                            "center",
                                            gson.toJsonTree(xyz(f.lo().plus(f.hi()).mul(.5))));
                                }
                                return face;
                            }));
        return out;
    }
}
