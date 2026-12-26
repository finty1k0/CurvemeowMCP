package io.finty.curvemeow.mcp.operations;

import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.*;
import io.finty.curvemeow.mcp.model.*;
import io.finty.curvemeow.modeling.*;

import java.util.*;

final class VoxelOps {
    static Model create(Workspace w, String name) {
        if (Workspace.uuidLike(name))
            throw ToolFailure.invalid("name", "New object names cannot look like a UUID");
        Model m = new Model();
        w.add(name, m);
        return m;
    }

    static Model target(Workspace w, String name, boolean add, String field) {
        if (add && !w.objects().containsKey(name) && !Workspace.uuidLike(name))
            return create(w, name);
        w.select(w.resolve(name, field));
        return w.active();
    }

    static void boxes(Workspace w, JsonObject a, boolean add, JsonObject result) {
        boolean merge = a.has("merge_into");
        Model shared =
                add && !merge
                        ? null
                        : target(
                                w,
                                str(a, add ? "merge_into" : "id", null),
                                add,
                                add ? "merge_into" : "id");
        String texture = str(a, "texture", "minecraft:stone");
        if (shared != null && add && a.has("texture")) {
            if (!shared.voxels().isEmpty() && !shared.material().equals(texture))
                throw ToolFailure.invalid(
                        "texture", "Use apply_texture to replace existing material");
            shared.assign(texture);
        }
        if (shared != null && shared.mesh()) throw ToolFailure.mode("Boxes require a voxel object");
        var mappings = new JsonArray();
        var names = new HashSet<String>();
        int count = 0;
        for (JsonElement entry : a.getAsJsonArray("elements")) {
            var e = entry.getAsJsonObject();
            try {
                String label = e.has("name") ? str(e, "name", null) : null;
                if (label != null && !names.add(label))
                    throw new ToolFailure(
                            "NAME_CONFLICT",
                            "name",
                            "Duplicate element label",
                            "Choose unique labels.");
                Model m = shared;
                if (m == null) {
                    m = create(w, label);
                    m.assign(texture);
                }
                V from = e.has("from") ? vec(e, "from") : V.ZERO,
                        to = e.has("to") ? vec(e, "to") : V.ONE;
                var size = m.voxels().size();
                fill(w, m, from, to, add);
                int difference = Math.abs(size - m.voxels().size());
                if (difference != 0) m.invalidate();
                count += difference;
                mappings.add(obj("index", mappings.size(), "name", label, "target_uuid", m.id()));
            } catch (RuntimeException ex) {
                throw ToolFailure.wrap(ex).at("elements[" + mappings.size() + "]");
            }
        }
        check(
                shared == null || !shared.voxels().isEmpty(),
                "Use remove_element to delete an object");
        result.add("elements", mappings);
        result.addProperty(add ? "added" : "removed", count);
    }

    static void points(Workspace w, JsonObject a, JsonObject result) {
        boolean add = str(a, "action", null).equals("add");
        Model m = target(w, str(a, "id", null), add, "id");
        ElementOps.requireVoxels(m);
        int before = m.voxels().size(), index = 0;
        for (var v : a.getAsJsonArray("locations")) {
            V point = vector(v, "location");
            try {
                w.bounds(point, point.plus(V.ONE.mul(w.grid)));
            } catch (RuntimeException ex) {
                throw ToolFailure.wrap(ex).at("locations[" + index + "]");
            }
            m.voxel(point, add);
            index++;
        }
        int count = Math.abs(before - m.voxels().size());
        result.addProperty(add ? "added" : "removed", count);
        if (count != 0) m.invalidate();
        if (m.voxels().isEmpty()) {
            result.addProperty("removed_element", w.activeName());
            w.deleteActive();
        }
    }

    static void fill(Workspace w, Model m, V from, V to, boolean add) {
        w.bounds(from, to);
        V d = to.minus(from).mul(1 / w.grid);
        if (d.x() * d.y() * d.z() > 8192) {
            check(!add, "8192 voxel budget exceeded");
            for (V p : List.copyOf(m.voxels()))
                if (p.min(from).equals(from) && positive(to.minus(p))) m.voxel(p, false);
        } else box(from, to, w.grid, p -> m.voxel(p, add));
        check(m.voxels().size() <= 8192, "8192 voxel budget exceeded");
    }
}
