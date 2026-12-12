package io.fin1k0.curvemeow.mcp.operations;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.geometry.V;
import io.fin1k0.curvemeow.mcp.model.*;

import java.util.*;
import java.util.function.*;

public final class Operations {
    private record Spec(
            String args, String description, BiConsumer<Workspace, JsonObject> action) {}

    private final Map<String, Spec> specs = new LinkedHashMap<>();

    void add(String op, String args, String doc, BiConsumer<Workspace, JsonObject> action) {
        if (specs.put(op, new Spec(args, doc, action)) != null) throw new IllegalStateException(op);
    }

    public Operations() {
        add(
                "workspace.create",
                "origin? size grid?",
                "New draft. Integer world origin defaults near player. Integer block size. Grid 1,"
                        + " 0.5 (default) or 0.25.",
                null);
        add(
                "workspace.preview",
                "",
                "Revalidate the current draft and refresh preview.",
                (w, a) -> {});
        add(
                "workspace.save",
                "name",
                "Standalone. Save or replace this draft in the current dimension, lowercase project"
                        + " name.",
                (w, a) -> {
                    throw new IllegalArgumentException("Save must be a separate batch");
                });
        add(
                "workspace.open",
                "name",
                "Standalone. Load a saved draft without changing the world.",
                (w, a) -> {
                    throw new IllegalArgumentException("Open must be a separate batch");
                });
        add(
                "workspace.group",
                "",
                "Track the entire draft as one group. Recommits remove only listed obsolete"
                    + " members. Save again after commit.",
                (w, a) -> {
                    if (w.binding == null)
                        w.binding =
                                new io.fin1k0.curvemeow.mcp.model.Footprint(
                                        UUID.randomUUID(), List.of());
                    w.grouped = true;
                });
        add(
                "workspace.ungroup",
                "",
                "Detach the unchanged group on commit, preserving every block and shape.",
                (w, a) -> {
                    check(w.grouped, "No active group");
                    w.grouped = false;
                });
        VoxelOps.register(this);
        MeshOps.register(this);
        SolidOps.register(this);
    }

    public JsonObject catalog(String prefix) {
        JsonObject out = obj();
        specs.forEach(
                (k, v) -> {
                    if (k.startsWith(prefix))
                        out.add(k, OperationHelp.describe(k, v.args, v.description));
                });
        return obj(
                "units",
                "Block units, Y up, vectors [x,y,z]. ? optional. Ops use active object. Batch is"
                        + " atomic.",
                "operations",
                out);
    }

    public Workspace apply(Workspace current, JsonArray batch, V defaultOrigin) {
        check(
                batch != null && batch.size() > 0 && batch.size() <= 128,
                "Expected 1..128 operations");
        Workspace w = current == null ? null : current.copy();
        int index = 0;
        for (JsonElement item : batch) {
            String op = "?";
            try {
                JsonObject a = item.getAsJsonObject();
                op = str(a, "op", null);
                Spec spec = specs.get(op);
                check(spec != null, "Unknown op. See get_operations");
                Set<String> keys = new HashSet<>(List.of(spec.args.replace("?", "").split(" ")));
                keys.add("op");
                for (String key : a.keySet()) check(keys.contains(key), "Unknown parameter " + key);
                if (op.equals("workspace.create")) {
                    check(index == 0, "workspace.create must be first");
                    w =
                            new Workspace(
                                    a.has("origin") ? vec(a, "origin") : defaultOrigin,
                                    vec(a, "size"),
                                    a.has("grid") ? num(a.get("grid")) : .5);
                } else {
                    check(w != null, "Create a workspace first");
                    spec.action.accept(w, a);
                }
                w.validate();
            } catch (RuntimeException e) {
                throw new IllegalArgumentException(
                        "operations[" + index + "] " + op + " / " + error(e));
            }
            index++;
        }
        return w;
    }
}
