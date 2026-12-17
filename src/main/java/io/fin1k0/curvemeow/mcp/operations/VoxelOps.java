package io.fin1k0.curvemeow.mcp.operations;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.geometry.V;
import io.fin1k0.curvemeow.mcp.model.*;

import java.util.*;

final class VoxelOps {
    static void register(OperationCatalog ops) {
        for (boolean add : new boolean[] {true, false})
            ops.add(
                    add ? "voxel.add" : "voxel.remove",
                    "location? locations? name?",
                    (add ? "Fill" : "Clear")
                            + " one cell at location or a batch at locations. Provide exactly one."
                            + " Coordinates are minimum corners in workspace block units, aligned"
                            + " to grid. Name selects the voxel object.",
                    (w, a) -> points(w, a, add));
        ops.add(
                "voxel.list",
                "name? voxel_offset? limit?",
                "Standalone read only. List base voxel minima in workspace coordinates. Returns"
                    + " grid, total and locations.",
                (w, a) -> {
                    throw new IllegalArgumentException("Use voxel.list as a separate batch");
                });
        ops.add(
                "voxel.box_add",
                "location size name?",
                "Union a box at its minimum corner. Name selects or creates an object.",
                (w, a) -> boxEdit(w, a, true));
        ops.add(
                "voxel.box_remove",
                "location size name?",
                "Subtract from the draft object only. Does not clear world blocks.",
                (w, a) -> boxEdit(w, a, false));
        ops.add(
                "object.select",
                "name",
                "Activate an existing object.",
                (w, a) -> {
                    w.select(str(a, "name", null));
                });
        ops.add(
                "object.delete",
                "",
                "Delete active object from draft.",
                (w, a) -> {
                    w.deleteActive();
                });
        ops.add(
                "object.duplicate",
                "name offset",
                "Duplicate object at relative offset.",
                (w, a) -> {
                    w.add(str(a, "name", null), w.active().copy());
                    move(w, a);
                });
        ops.add(
                "object.move",
                "offset",
                "Translate object by a grid-aligned vector.",
                VoxelOps::move);
        ops.add(
                "object.mirror",
                "axis",
                "Reflect voxel object in its bounding box. Axis X, Y or Z.",
                (w, a) -> {
                    Model m = w.active();

                    int axis = axis(a, "axis");
                    double sum = min(m.voxels()).get(axis) + max(m.voxels()).get(axis);
                    m.transform(p -> put(p, axis, sum - p.get(axis)));
                });
        ops.add(
                "object.rotate",
                "axis",
                "Rotate voxel object +90 degrees around axis, keeping its minimum corner.",
                (w, a) -> {
                    Model m = w.active();

                    int axis = axis(a, "axis"), u = (axis + 1) % 3, v = (axis + 2) % 3;
                    V lo = min(m.voxels()), hi = max(m.voxels());
                    m.transform(
                            p ->
                                    put(
                                            put(p, u, lo.get(u) + hi.get(v) - p.get(v)),
                                            v,
                                            lo.get(v) + p.get(u) - lo.get(u)));
                });
        ops.add(
                "material.assign",
                "block",
                "Set object material, e.g. minecraft:stone or minecraft:oak_planks.",
                (w, a) -> {
                    w.active().assign(str(a, "block", null));
                });
    }

    static JsonObject list(Workspace w, JsonObject a) {
        String name = str(a, "name", w.activeName());
        var m = w.objects().get(name);
        check(m != null, "Unknown voxel object " + name);
        int offset = integer(a, "voxel_offset", 0, 0, 8192),
                limit = integer(a, "limit", 128, 1, 128);
        return obj(
                "name",
                name,
                "grid",
                w.grid,
                "total",
                m.voxels().size(),
                "locations",
                locations(m, offset, limit));
    }

    static List<double[]> locations(Model m, int offset, int limit) {
        return m.voxels().stream().skip(offset).limit(limit).map(Space::xyz).toList();
    }

    private static Model target(Workspace w, JsonObject a, boolean add) {
        String name = str(a, "name", w.activeName().isEmpty() ? "Body" : w.activeName());
        if (add && !w.objects().containsKey(name)) w.add(name, new Model());
        w.select(name);
        return w.active();
    }

    private static void points(Workspace w, JsonObject a, boolean add) {
        check(a.has("location") != a.has("locations"), "Supply location or locations");
        var m = target(w, a, add);
        List<V> points = new ArrayList<>();
        if (a.has("location")) points.add(vec(a, "location"));
        else for (var value : a.getAsJsonArray("locations")) points.add(vector(value, "locations"));
        for (V p : points) {
            w.bounds(p, p.plus(V.ONE.mul(w.grid)));
            m.voxel(p, add);
        }
        if (m.voxels().isEmpty()) w.deleteActive();
    }

    private static void boxEdit(Workspace w, JsonObject a, boolean add) {
        var m = target(w, a, add);
        V lo = vec(a, "location"), hi = lo.plus(vec(a, "size"));
        w.bounds(lo, hi);
        V count = hi.minus(lo).mul(1.0 / w.grid);
        if (add) check(count.x() * count.y() * count.z() <= 8192, "8192 voxel budget exceeded");
        if (!add && count.x() * count.y() * count.z() > 8192) {
            for (V p : List.copyOf(m.voxels()))
                if (p.min(lo).equals(lo) && positive(hi.minus(p))) m.voxel(p, false);
        } else box(lo, hi, w.grid, p -> m.voxel(p, add));
        check(!m.voxels().isEmpty(), "Use object.delete to remove an entire object");
    }

    private static void move(Workspace w, JsonObject a) {
        w.active().move(vec(a, "offset"), w.size, w.grid);
    }
}
