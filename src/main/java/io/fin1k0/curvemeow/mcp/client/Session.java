package io.fin1k0.curvemeow.mcp.client;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.forge.Coordinates;
import io.fin1k0.curvemeow.geometry.*;
import io.fin1k0.curvemeow.mcp.*;
import io.fin1k0.curvemeow.mcp.compiler.*;
import io.fin1k0.curvemeow.mcp.integration.*;
import io.fin1k0.curvemeow.mcp.model.*;
import io.fin1k0.curvemeow.mcp.operations.*;
import io.fin1k0.curvemeow.mcp.storage.Projects;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelResource;

import java.util.*;

/**
 * One HTTP worker owns the draft. Server owns undo and world state. Render reads immutable pieces.
 */
final class Session {
    private final Operations operations = new Operations();
    private final Drafts drafts = new Drafts();
    private final GameThread game;
    private final Projects projects;
    private final WorldEdits edits = new WorldEdits();
    private WorldEdits.Plan plan;

    volatile Drawing overlay;
    private Drawing latest;
    private volatile boolean closed;

    Session(Minecraft mc) {
        game = new GameThread(mc);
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

    JsonObject call(String tool, JsonObject args) {
        check(!closed, "Session ended");
        return switch (tool) {
            case "get_addon_status" ->
                    obj(
                            "version",
                            CurvemeowMCP.VERSION,
                            "mode",
                            "private creative",
                            "dimension",
                            game.dimension(),
                            "workspace",
                            drafts.current() != null);
            case "get_operations" -> operations.catalog(str(args, "prefix", ""));
            case "get_scene_info" -> scene(args);
            case "execute_operations" -> edit(args.getAsJsonArray("operations"));
            case "commit" -> {
                String id = str(args, "preview_id", null);
                var committed = game.run(p -> edits.commit(p, plan, id));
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
                if (scope.equals("world")) {
                    var restored = game.run(edits::undo);
                    drafts.rebind(restored.binding());
                    plan = null;
                    overlay = null;
                    yield obj("restored", restored.count());
                }
                check(scope.equals("draft"), "scope must be draft or world");
                var prior = drafts.previous();
                var result = preview(prior);
                drafts.undo();
                yield result;
            }
            case "look" ->
                    Views.look(args, latest, () -> !closed && matches(Minecraft.getInstance()));
            default -> throw new IllegalArgumentException("Unknown tool");
        };
    }

    private JsonObject scene(JsonObject args) {
        JsonObject info =
                game.run(
                        p ->
                                obj(
                                        "dimension",
                                        game.dimension(),
                                        "player",
                                        xyz(Coordinates.v(p.position())),
                                        "look",
                                        xyz(Coordinates.v(p.getLookAngle()))));
        Workspace w = drafts.current();
        if (w != null) {
            info.add("workspace", SceneInfo.describe(w, args));
            if (args.has("fields")
                    && args.getAsJsonArray("fields").contains(new JsonPrimitive("world")))
                info.add("world", game.run(p -> Area.read(p, w.origin, w.size)));
        }
        if (plan != null) info.add("preview", summary(plan, latest));
        return info;
    }

    private JsonObject edit(JsonArray batch) {
        check(
                batch != null && !batch.isEmpty() && batch.size() <= 128,
                "Expected 1..128 operations");
        if (batch.size() == 1 && batch.get(0).isJsonObject()) {
            var item = batch.get(0).getAsJsonObject();
            String op = str(item, "op", null);
            if (op.equals("voxel.list")) return operations.voxels(drafts.current(), item);
            if (op.equals("decal.list")) return operations.decals(drafts.current(), item);
            if (op.equals("workspace.save") || op.equals("workspace.open")) {
                String name = str(item, "name", null);
                operations.validate(item);
                game.run(p -> true);
                if (op.equals("workspace.save")) {
                    projects.save(name, drafts.current());
                    return obj("saved", name);
                }
                var w = projects.load(name);
                var result = preview(w);
                drafts.accept(w);
                return result;
            }
        }
        V origin = game.run(p -> Coordinates.v(p.blockPosition().relative(p.getDirection(), 3)));
        Workspace next = operations.apply(drafts.current(), batch, origin);
        var result = preview(next);
        if (!(batch.size() == 1
                && "workspace.preview"
                        .equals(batch.get(0).getAsJsonObject().get("op").getAsString())))
            drafts.accept(next);
        return result;
    }

    private JsonObject preview(Workspace w) {
        if (w == null) {
            latest = null;
            overlay = null;
            plan = null;
            return obj("workspace", null);
        }
        var parts = Partition.compile(w);
        var next = game.run(player -> edits.preview(player, w, parts));
        Drawing drawing = new Drawing(w.origin, parts, !next.conflicts().isEmpty());
        var result = summary(next, drawing);
        result.add("workspace", SceneInfo.describe(w, obj()));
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
                p.removals().stream().map(io.fin1k0.curvemeow.mcp.model.Space::xyz).toList(),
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
