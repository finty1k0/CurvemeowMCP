package io.finty.curvemeow.mcp.operations;

import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.*;
import io.finty.curvemeow.mcp.model.*;
import io.finty.curvemeow.modeling.*;

import java.util.*;

final class ElementOps {
    static void apply(Workspace w, String name, JsonObject a, JsonObject result) {
        if (name.equals("flip_in_place")) {
            Set<String> targets = new LinkedHashSet<>();
            if (a.has("ids")) {
                for (var id : a.getAsJsonArray("ids"))
                    check(
                            targets.add(w.resolve(id.getAsString(), "ids[" + targets.size() + "]")),
                            "Duplicate target");
            } else targets.add(w.activeName());
            for (String target : targets) {
                w.select(target);
                Model m = w.active();
                requireVoxels(m);
                int axis = axis(a, "axis");
                double sum = min(m.voxels()).get(axis) + max(m.voxels()).get(axis);
                m.transform(p -> put(p, axis, sum - p.get(axis)));
            }
            return;
        }
        String target = w.resolve(str(a, "id", w.activeName()));
        Model m = w.model(target);
        switch (name) {
            case "select_element" -> {
                w.select(target);
                result.add("selection", SceneInfo.selection(w));
            }
            case "remove_element" -> w.remove(target);
            case "rename_element" -> w.rename(target, str(a, "new_name", null));
            case "duplicate_element" -> {
                String previous = w.activeName();
                String next = a.has("newName") ? str(a, "newName", null) : suggest(w, target);
                if (Workspace.uuidLike(next))
                    throw ToolFailure.invalid("newName", "Choose a non-UUID name");
                Model copy = m.duplicate();
                if (a.has("offset")) copy.move(vec(a, "offset"), w.size, w.grid);
                w.add(next, copy);
                w.select(previous);
            }
            case "transform_element" -> {
                if (!a.has("rotation") && !a.has("offset"))
                    throw ToolFailure.invalid("offset", "Supply offset or rotation");
                if (a.has("rotation")) rotate(m, vec(a, "rotation"));
                if (a.has("offset")) {
                    V d = vec(a, "offset");
                    if (!d.equals(V.ZERO)) {
                        m.move(d, w.size, w.grid);
                        m.invalidate();
                    }
                }
            }
            case "apply_texture" -> {
                String apply = str(a, "applyTo", "blank");
                if (apply.equals("all") || apply.equals("blank") && m.material().isBlank())
                    m.assign(str(a, "texture", null));
            }
            case "modify_cube" -> {
                if (!m.kind(w.grid).equals("box"))
                    throw new ToolFailure(
                                    "NOT_EDITABLE_CUBE",
                                    "id",
                                    "Target is " + m.kind(w.grid),
                                    "Use transform_element, edit_voxels or mesh editing.")
                            .target(target);
                if (!a.has("from") && !a.has("to") && !a.has("name"))
                    throw ToolFailure.invalid("", "Supply name, from or to");
                V lo = min(m.voxels()), hi = max(m.voxels()).plus(V.ONE.mul(w.grid));
                V start = a.has("from") ? vec(a, "from") : lo,
                        end = a.has("to") ? vec(a, "to") : hi;
                if (!lo.equals(start) || !hi.equals(end)) {
                    for (V p : List.copyOf(m.voxels())) m.voxel(p, false);
                    VoxelOps.fill(w, m, start, end, true);
                    m.invalidate();
                }
                if (a.has("name")) w.rename(target, str(a, "name", null));
            }
            case "set_geometry_mode" -> {
                w.select(target);
                if (str(a, "mode", null).equals("mesh")) {
                    if (!m.mesh()) {
                        Facet.shell(m.voxels(), w.grid);
                        m.toMesh();
                    }
                } else if (m.mesh()) {
                    boolean details =
                            m.profile() != null
                                    || m.sheet() != null
                                    || !m.steps().isEmpty()
                                    || !m.decals().isEmpty();
                    if (details && !flag(a, "discard_details", false))
                        throw new ToolFailure(
                                "REPLACE_REQUIRED",
                                "discard_details",
                                "Existing details would be lost",
                                "Set discard_details=true only to clear refinements and decals.");
                    result.add(
                            "discarded",
                            obj(
                                    "profile",
                                    m.profile() != null,
                                    "sheet",
                                    m.sheet() != null,
                                    "steps",
                                    m.steps().size(),
                                    "decals",
                                    m.decals().size()));
                    m.toVoxels();
                    if (details) m.invalidate();
                }
            }
            default -> throw ToolFailure.invalid("name", "Unknown edit " + name);
        }
    }

    static void requireVoxels(Model m) {
        if (m.mesh()) throw ToolFailure.mode("Requires voxel mode");
    }

    private static String suggest(Workspace w, String base) {
        for (int i = 2; ; i++) {
            String suffix = "_" + i;
            int n = Math.min(48 - suffix.length(), base.length());
            if (n > 0 && Character.isHighSurrogate(base.charAt(n - 1))) n--;
            String candidate = base.substring(0, n) + suffix;
            if (!w.objects().containsKey(candidate)) return candidate;
        }
    }

    private static void rotate(Model m, V degrees) {
        requireVoxels(m);
        boolean rotated = false;
        for (int axis = 0; axis < 3; axis++) {
            double value = degrees.get(axis);
            if (value == 0) continue;
            if (rotated || value % 90 != 0)
                throw ToolFailure.invalid(
                        "rotation", "Use multiples of 90 degrees on only one axis");
            rotated = true;
            int u = (axis + 1) % 3, v = (axis + 2) % 3;
            for (int i = 0; i < Math.floorMod((int) ((value % 360) / 90), 4); i++) {
                V lo = min(m.voxels()), hi = max(m.voxels());
                m.transform(
                        p ->
                                put(
                                        put(p, u, lo.get(u) + hi.get(v) - p.get(v)),
                                        v,
                                        lo.get(v) + p.get(u) - lo.get(u)));
            }
        }
    }
}
