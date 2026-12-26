package io.finty.curvemeow.mcp.operations;

import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.*;
import io.finty.curvemeow.mcp.model.*;
import io.finty.curvemeow.modeling.*;

import java.util.*;

/** Always validate every call first. Mutations below this boundary only see a private copy. */
public final class Operations {
    private final java.util.function.Predicate<String> material;

    public Operations(java.util.function.Predicate<String> material) {
        this.material = material;
    }

    private record Call(String name, JsonObject args) {}

    public record Edit(Workspace draft, boolean changed, JsonArray results, JsonArray affected) {
        public void describe(JsonObject out, boolean batch) {
            out.addProperty("changed", changed);
            out.add("affected", affected);
            if (batch) out.add("results", results);
            else
                results.get(0)
                        .getAsJsonObject()
                        .entrySet()
                        .forEach(
                                e -> {
                                    if (!Set.of("name", "index", "changed", "targets")
                                            .contains(e.getKey()))
                                        out.add(e.getKey(), e.getValue());
                                });
        }
    }

    private static List<Call> parse(String tool, JsonObject args) {
        Tools.validate(tool, args);
        if (!tool.equals("execute_operations")) {
            check(Tools.batchable(tool), "Expected a draft tool");
            return List.of(new Call(tool, args));
        }
        List<Call> calls = new ArrayList<>();
        for (var entry : args.getAsJsonArray("operations")) {
            var item = entry.getAsJsonObject();
            String name = str(item, "name", null);
            int index = calls.size();
            if (!Tools.batchable(name)) {
                var problem =
                        new ToolFailure(
                                        "NOT_BATCHABLE",
                                        "",
                                        "Not a draft edit: " + name,
                                        "Check get_capabilities with include_tools=true.")
                                .phase("validate")
                                .item(index, name);
                problem.detail.addProperty("path", "operations[" + index + "].name");
                throw problem;
            }
            var input = item.getAsJsonObject("arguments");
            try {
                Tools.validate(name, input);
            } catch (RuntimeException ex) {
                String message = error(ex);
                int offset = message.indexOf("arguments.");
                String path = offset < 0 ? "" : message.substring(offset + 10);
                throw ToolFailure.invalid(path, message).phase("validate").item(index, name);
            }
            if (index != 0 && name.equals("create_project"))
                throw ToolFailure.invalid("", "Create a project only at index 0")
                        .phase("validate")
                        .item(index, name);
            calls.add(new Call(name, input));
        }
        return calls;
    }

    public Edit apply(Workspace current, String tool, JsonObject args, V origin) {
        var calls = parse(tool, args);
        Workspace w = current == null ? null : current.copy();
        var results = new JsonArray();
        var affected = new LinkedHashMap<UUID, JsonObject>();
        var initial = state(w);
        var before = initial;
        var verified = new HashSet<String>();
        for (Call call : calls) {
            int i = results.size();
            var response = obj("index", i, "name", call.name);
            try {
                JsonObject a = call.args;
                if (a.has("texture")) {
                    String block = str(a, "texture", null);
                    if (verified.add(block) && !material.test(block))
                        throw ToolFailure.invalid("texture", "Unsupported base block " + block);
                }
                if (call.name.equals("create_project")) {
                    w =
                            new Workspace(
                                    a.has("origin") ? vec(a, "origin") : origin,
                                    a.has("size") ? vec(a, "size") : new V(8, 4, 4),
                                    a.has("grid") ? num(a.get("grid")) : .5);
                    w.title = str(a, "name", null);
                } else {
                    check(w != null, "Create a project first");
                    execute(w, call.name, a, response);
                }
                w.validate();
                var after = state(w);
                var targets = new JsonArray();
                if (before != null && before.project.equals(after.project)) {
                    for (var e : before.objects.entrySet()) {
                        if (!after.objects.containsKey(e.getKey())) {
                            var info = e.getValue().identity(e.getKey());
                            info.addProperty("removed", true);
                            targets.add(info);
                            affected.put(e.getKey(), info);
                        }
                    }
                }
                for (var entry : after.objects.entrySet()) {
                    var id = entry.getKey();
                    var value = entry.getValue();
                    var old = before == null ? null : before.objects.get(id);
                    boolean activated =
                            before != null
                                    && !Objects.equals(before.active, after.active)
                                    && after.active.equals(value.name);
                    if (!value.equals(old) || activated) {
                        var info = value.identity(id);
                        targets.add(info);
                        affected.put(id, info);
                    }
                }
                response.add("targets", targets);
                response.addProperty("changed", !after.equals(before));
                results.add(response);
                before = after;
            } catch (RuntimeException ex) {
                var failure = ToolFailure.wrap(ex);
                if (tool.equals("execute_operations")) failure.item(i, call.name);
                else failure.at("arguments");
                throw failure;
            }
        }
        var items = new JsonArray();
        affected.values().forEach(items::add);
        boolean changed = !before.equals(initial);
        return new Edit(changed ? w : current, changed, results, items);
    }

    private record ObjectState(String name, Model.State data, String kind) {
        JsonObject identity(UUID uuid) {
            return obj(
                    "uuid",
                    uuid,
                    "name",
                    name,
                    "type",
                    data.mesh() ? "mesh" : "cube",
                    "geometry_kind",
                    kind);
        }
    }

    private record State(
            UUID project,
            String active,
            boolean grouped,
            Footprint binding,
            Map<UUID, ObjectState> objects) {}

    private static State state(Workspace w) {
        if (w == null) return null;
        var objects = new LinkedHashMap<UUID, ObjectState>();
        w.objects()
                .forEach(
                        (name, m) ->
                                objects.put(
                                        m.id(), new ObjectState(name, m.state(), m.kind(w.grid))));
        return new State(w.id(), w.activeName(), w.grouped(), w.binding(), objects);
    }

    private static void execute(Workspace w, String name, JsonObject args, JsonObject response) {
        switch (name) {
            case "set_world_group" -> {
                if (args.get("enabled").getAsBoolean() != w.grouped()) {
                    if (w.grouped()) w.ungroup();
                    else w.group();
                }
            }
            case "place_cube", "subtract_cube" ->
                    VoxelOps.boxes(w, args, name.equals("place_cube"), response);
            case "create_arch", "set_profile", "extrude_mesh" ->
                    MeshOps.profile(w, name, args, response);
            case "set_surface_nodes" -> MeshOps.nodes(w, args, response);
            case "cut_mesh", "add_mesh" -> SolidOps.edit(w, args, name.equals("add_mesh"));
            case "add_decal", "modify_decal", "remove_decal" -> DecalOps.apply(w, name, args);
            case "edit_voxels" -> VoxelOps.points(w, args, response);
            case "select_mesh_elements" -> MeshOps.select(w, args, response);
            default -> ElementOps.apply(w, name, args, response);
        }
    }
}
