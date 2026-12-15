package io.fin1k0.curvemeow.mcp.operations;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.geometry.V;
import io.fin1k0.curvemeow.mcp.compiler.Solids;
import io.fin1k0.curvemeow.mcp.model.*;
import io.fin1k0.curvemeow.modeling.Facet;
import io.fin1k0.curvemeow.modeling.Profile;

import java.util.*;

final class VoxelOps {
    static void register(Operations ops) {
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
                    w.active = str(a, "name", null);
                    w.active();
                });
        ops.add(
                "object.delete",
                "",
                "Delete active object from draft.",
                (w, a) -> {
                    w.active();
                    w.objects.remove(w.active);
                    w.active = w.objects.keySet().stream().findFirst().orElse("");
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
                    m.editable();
                    int axis = axis(a, "axis");
                    double sum = min(m.voxels).get(axis) + max(m.voxels).get(axis);
                    transform(m, p -> put(p, axis, sum - p.get(axis)));
                });
        ops.add(
                "object.rotate",
                "axis",
                "Rotate voxel object +90 degrees around axis, keeping its minimum corner.",
                (w, a) -> {
                    Model m = w.active();
                    m.editable();
                    int axis = axis(a, "axis"), u = (axis + 1) % 3, v = (axis + 2) % 3;
                    V lo = min(m.voxels), hi = max(m.voxels);
                    transform(
                            m,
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
                    String id = str(a, "block", null);
                    check(id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"), "Use namespace:block");
                    w.active().material = id;
                });
    }

    private static void boxEdit(Workspace w, JsonObject a, boolean add) {
        String name = str(a, "name", w.active.isEmpty() ? "Body" : w.active);
        if (add && !w.objects.containsKey(name)) w.add(name, new Model());
        w.active = name;
        Model m = w.active();
        m.editable();
        V lo = vec(a, "location"), hi = lo.plus(vec(a, "size"));
        w.bounds(lo, hi);
        box(
                lo,
                hi,
                w.grid,
                p -> {
                    if (add) m.voxels.add(p);
                    else m.voxels.remove(p);
                });
        check(!m.voxels.isEmpty(), "Use object.delete to remove an entire object");
    }

    private static void move(Workspace w, JsonObject a) {
        Model m = w.active();
        V d = vec(a, "offset");
        check(aligned(d, w.grid), "Off-grid offset");
        m.steps.replaceAll(step -> step.move(d));
        m.body = null;
        if (m.selection != null) m.selection = shift(m.selection, d);
        if (m.sheet != null) m.sheet = m.sheet.map(p -> p.plus(d));
        if (m.profile != null) {
            Profile f = m.profile;
            m.profile = new Profile(shift(f.face(), d), f.axis(), f.start(), f.middle(), f.end());
        }
        transform(m, p -> p.plus(d));
        if (!m.steps.isEmpty()) Solids.current(w, m);
    }

    private static Facet shift(Facet f, V d) {
        return new Facet(f.axis(), f.sign(), f.lo().plus(d), f.hi().plus(d));
    }

    private static void transform(Model m, java.util.function.UnaryOperator<V> op) {
        var updated = m.voxels.stream().map(op).toList();
        m.voxels.clear();
        m.voxels.addAll(updated);
    }
}
