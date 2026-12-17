package io.fin1k0.curvemeow.mcp.operations;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.geometry.V;
import io.fin1k0.curvemeow.mcp.model.*;

public final class Operations {
    private final OperationCatalog catalog = new OperationCatalog();

    public Operations() {
        catalog.add(
                "workspace.create",
                "origin? size grid?",
                "New draft. Integer world origin defaults near player. Integer block size. Grid 1,"
                        + " 0.5 (default), 0.25, 0.125 or 0.0625.",
                null);
        catalog.add(
                "workspace.preview",
                "",
                "Revalidate the current draft and refresh preview.",
                (w, a) -> {});
        catalog.add(
                "workspace.save",
                "name",
                "Standalone. Save or replace this draft in the current dimension, lowercase project"
                        + " name.",
                (w, a) -> {
                    throw new IllegalArgumentException("Save must be a separate batch");
                });
        catalog.add(
                "workspace.open",
                "name",
                "Standalone. Load a saved draft without changing the world.",
                (w, a) -> {
                    throw new IllegalArgumentException("Open must be a separate batch");
                });
        catalog.add(
                "workspace.group",
                "",
                "Track the entire draft as one group. Recommits remove only listed obsolete"
                        + " members. Save again after commit.",
                (w, a) -> {
                    w.group();
                });
        catalog.add(
                "workspace.ungroup",
                "",
                "Detach the unchanged group on commit, preserving every block and shape.",
                (w, a) -> {
                    w.ungroup();
                });
        VoxelOps.register(catalog);
        MeshOps.register(catalog);
        SolidOps.register(catalog);
        DecalOps.register(catalog);
    }

    public JsonObject voxels(Workspace w, JsonObject args) {
        check(w != null, "Create a workspace first");
        catalog.validate("voxel.list", args);
        return VoxelOps.list(w, args);
    }

    public JsonObject decals(Workspace w, JsonObject args) {
        check(w != null, "Create a workspace first");
        catalog.validate("decal.list", args);
        return DecalOps.list(w, args);
    }

    public JsonObject catalog(String prefix) {
        return catalog.describe(prefix);
    }

    public void validate(JsonObject a) {
        catalog.validate(str(a, "op", null), a);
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
                var action = catalog.validate(op, a);
                if (op.equals("workspace.create")) {
                    check(index == 0, "workspace.create must be first");
                    w =
                            new Workspace(
                                    a.has("origin") ? vec(a, "origin") : defaultOrigin,
                                    vec(a, "size"),
                                    a.has("grid") ? num(a.get("grid")) : .5);
                } else {
                    check(w != null, "Create a workspace first");
                    action.accept(w, a);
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
