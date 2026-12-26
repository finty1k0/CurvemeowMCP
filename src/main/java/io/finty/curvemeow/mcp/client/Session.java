package io.finty.curvemeow.mcp.client;

import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.finty.curvemeow.forge.Coordinates;
import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.*;
import io.finty.curvemeow.mcp.compiler.*;
import io.finty.curvemeow.mcp.integration.*;
import io.finty.curvemeow.mcp.model.*;
import io.finty.curvemeow.mcp.operations.*;
import io.finty.curvemeow.mcp.storage.Projects;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelResource;

import java.util.*;

/**
 * One HTTP worker owns the draft. Server owns undo and world state. Render reads immutable pieces.
 */
final class Session {
    private final Operations operations;
    private final Drafts drafts = new Drafts();
    private final GameThread game;
    private final Projects projects;
    private final WorldEdits edits = new WorldEdits();
    private WorldEdits.Plan plan;
    private final WorldPort worldEdit = WorldPort.open();

    volatile Drawing overlay;
    private Drawing latest;
    private volatile boolean closed;

    Session(Minecraft mc) {
        game = new GameThread(mc);
        operations = new Operations(block -> game.run(p -> WorldEdits.allowed(block)));
        projects =
                new Projects(
                        mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT),
                        game.dimension());
    }

    boolean matches(Minecraft mc) {
        return mc.level != null
                && mc.player != null
                && mc.player.isCreative()
                && mc.getSingleplayerServer() != null
                && !mc.getSingleplayerServer().isPublished()
                && mc.level.dimension().location().toString().equals(game.dimension());
    }

    void close() {
        closed = true;
        game.close();
        overlay = null;
    }

    private Workspace project() {
        var w = drafts.current();
        check(w != null, "Create or open a project first");
        return w;
    }

    private static String version(String mod) {
        return net.minecraftforge.fml.ModList.get()
                .getModContainerById(mod)
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("unknown");
    }

    private JsonObject world(JsonObject args) {
        Workspace w = flag(args, "include_blocks", false) ? project() : null;
        return game.run(
                p -> {
                    var data =
                            obj(
                                    "dimension",
                                    game.dimension(),
                                    "player",
                                    xyz(Coordinates.v(p.position())),
                                    "look",
                                    xyz(Coordinates.v(p.getLookAngle())));
                    if (w != null) data.add("world", Area.read(p, w.origin, w.size));
                    return data;
                });
    }

    JsonObject call(String tool, JsonObject args) {
        check(!closed, "Session ended");
        if (worldEdit != null) {
            var updates = game.run(worldEdit::updates);
            if (updates != null) {
                for (var binding : updates) drafts.rebind(binding);
                plan = null;
                overlay = null;
                worldEdit.clear();
            }
        }
        if (worldEdit != null
                && (Tools.worldTool(tool)
                        || (tool.equals("commit")
                                && str(args, "preview_id", null).startsWith("we-")))) {
            var result = game.run(p -> worldEdit.call(p, tool, args));
            if (result.has("preview_id") || result.has("committed") || result.has("redone")) {
                plan = null;
                overlay = null;
            }
            return result;
        }
        if (Tools.batchable(tool) || tool.equals("execute_operations")) return edit(tool, args);
        return switch (tool) {
            case "get_capabilities" ->
                    SceneInfo.capabilities(
                            drafts.current(),
                            args,
                            version("minecraft"),
                            version("forge"),
                            version("curvemeow"));
            case "get_project_info" ->
                    SceneInfo.project(
                            drafts.current(), plan == null ? null : summary(plan, latest));
            case "get_world_info" -> world(args);
            case "list_outline" -> SceneInfo.outline(project(), args);
            case "get_selection" -> SceneInfo.selection(project());
            case "get_mesh_info" -> MeshInfo.read(project(), args);
            case "list_decals" -> DecalOps.list(project(), args);
            case "capture_screenshot" -> {
                if (args.has("project")) {
                    var w = project();
                    String requested = str(args, "project", null);
                    check(
                            requested.equals(w.title) || requested.equals(w.id().toString()),
                            "Project is not active");
                }
                yield Views.capture(
                        args,
                        latest,
                        plan == null ? null : plan.id(),
                        () -> !closed && matches(Minecraft.getInstance()));
            }
            case "save_project" -> {
                String name = str(args, "name", null);
                game.run(p -> true);
                projects.save(name, project());
                yield obj("saved", name);
            }
            case "open_project" -> {
                String name = str(args, "name", null);
                game.run(p -> true);
                var w = projects.load(name);
                w.title = name;
                var result = preview(w);
                drafts.accept(w);
                result.addProperty("changed", true);
                yield result;
            }
            case "refresh_preview" -> {
                check(drafts.current() != null, "No project");
                yield preview(drafts.current());
            }
            case "commit" -> {
                String id = str(args, "preview_id", null);
                if (plan == null || !plan.id().equals(id))
                    throw new ToolFailure(
                                    "PREVIEW_EXPIRED",
                                    "preview_id",
                                    "Not the current preview",
                                    "Use refresh_preview and inspect the new plan.")
                            .phase("commit");
                if (!plan.conflicts().isEmpty() || plan.batch().after().isEmpty())
                    throw new ToolFailure(
                                    "WORLD_CONFLICT",
                                    "preview_id",
                                    plan.conflicts().isEmpty()
                                            ? "No world changes"
                                            : plan.conflicts().get(0),
                                    "Inspect conflicts and refresh_preview before committing.")
                            .phase("commit");
                WorldEdits.Result committed;
                try {
                    committed = game.run(p -> edits.commit(p, plan, id));
                } catch (RuntimeException ex) {
                    throw new ToolFailure(
                                    "WORLD_CONFLICT",
                                    "preview_id",
                                    error(ex),
                                    "Refresh and inspect conflicts before committing.")
                            .phase("commit");
                }
                drafts.rebind(committed.binding());
                overlay = null;
                plan = null;
                yield obj(
                        "committed",
                        committed.count(),
                        "world_saved",
                        false,
                        "note",
                        "Accepted by server. Normal world saving applies.");
            }
            case "undo" -> {
                String scope = str(args, "scope", "draft");
                int steps = integer(args, "steps", 1, 1, 12);
                if (scope.equals("world")) {
                    if (steps != 1)
                        throw ToolFailure.invalid(
                                "steps", "Only one world transaction can be undone at a time");
                    if (worldEdit != null) {
                        var result = game.run(p -> worldEdit.call(p, tool, args));
                        plan = null;
                        overlay = null;
                        yield result;
                    }
                    var restored = game.run(edits::undo);
                    drafts.rebind(restored.binding());
                    plan = null;
                    overlay = null;
                    yield obj("restored", restored.count());
                }
                check(scope.equals("draft"), "scope must be draft or world");
                check(!args.has("transaction_id"), "transaction_id requires scope=world");
                var prior = drafts.previous(steps);
                var result = preview(prior);
                drafts.undo(steps);
                result.addProperty("undone", steps);
                result.addProperty("changed", true);
                yield result;
            }
            default -> throw new IllegalArgumentException("Unknown tool");
        };
    }

    private JsonObject edit(String tool, JsonObject args) {
        V origin = game.run(p -> Coordinates.v(p.blockPosition().relative(p.getDirection(), 3)));
        var edited = operations.apply(drafts.current(), tool, args, origin);
        JsonObject result;
        if (edited.changed()) {
            result = preview(edited.draft());
            drafts.accept(edited.draft());
        } else
            result =
                    plan == null
                            ? obj("preview_id", null, "can_commit", false)
                            : summary(plan, latest);
        if (!edited.changed()) result.add("workspace", SceneInfo.describe(edited.draft()));
        edited.describe(result, tool.equals("execute_operations"));
        return result;
    }

    private JsonObject preview(Workspace w) {
        if (w == null) {
            if (worldEdit != null) worldEdit.clear();
            latest = null;
            overlay = null;
            plan = null;
            return obj("workspace", null);
        }
        Map<V, Partition.Piece> parts;
        try {
            parts = Partition.compile(w);
        } catch (RuntimeException ex) {
            throw ToolFailure.wrap(ex).phase("compile");
        }
        var next = game.run(player -> edits.preview(player, w, parts));
        Drawing drawing = new Drawing(w.origin, parts, !next.conflicts().isEmpty());
        var result = summary(next, drawing);
        result.add("workspace", SceneInfo.describe(w));
        if (worldEdit != null) worldEdit.clear();
        plan = next;
        latest = drawing;
        overlay = drawing;
        return result;
    }

    private JsonObject summary(WorldEdits.Plan p, Drawing drawing) {
        var pieces = drawing.parts().values();
        return obj(
                "preview_id",
                p.id(),
                "cells",
                pieces.size(),
                "changes",
                p.batch().after().size(),
                "remove_world",
                p.removals().stream().map(io.finty.curvemeow.mcp.model.Space::xyz).toList(),
                "full_blocks",
                pieces.stream().filter(x -> x.mesh() == Mesh.CUBE).count(),
                "decal_placements",
                pieces.stream().mapToInt(x -> x.decals().size()).sum(),
                "preview_triangles",
                pieces.stream().mapToInt(x -> x.preview().size()).sum(),
                "triangles",
                pieces.stream().mapToInt(x -> x.mesh().triangles().size()).sum(),
                "conflicts",
                p.conflicts(),
                "can_commit",
                p.conflicts().isEmpty() && !p.batch().after().isEmpty());
    }
}
