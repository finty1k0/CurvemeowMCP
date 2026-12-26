package io.finty.curvemeow.mcp.operations;

import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.*;
import io.finty.curvemeow.mcp.model.*;
import io.finty.curvemeow.modeling.*;

import java.util.*;

public final class SceneInfo {
    private SceneInfo() {}

    public static JsonObject describe(Workspace w) {
        var items = new JsonArray();
        w.objects()
                .forEach(
                        (name, m) -> {
                            var o = node(w, name, m);
                            o.addProperty("voxels", m.voxels().size());
                            o.addProperty("steps", m.steps().size());
                            o.addProperty("decal_count", m.decals().size());
                            items.add(o);
                        });
        return obj(
                "origin",
                xyz(w.origin),
                "size",
                xyz(w.size),
                "grid",
                w.grid,
                "group_id",
                w.grouped() ? w.binding().id() : null,
                "tracked_members",
                w.binding() == null ? 0 : w.binding().members().size(),
                "active",
                w.activeName(),
                "objects",
                items,
                "total",
                items.size());
    }

    static JsonObject node(Workspace w, String name, Model m) {
        String kind = m.kind(w.grid);
        var o =
                obj(
                        "uuid",
                        m.id(),
                        "name",
                        name,
                        "type",
                        m.mesh() ? "mesh" : "cube",
                        "mode",
                        m.mesh() ? "mesh" : "voxel",
                        "geometry_kind",
                        kind,
                        "material",
                        m.material(),
                        "can_modify_cube",
                        kind.equals("box"));
        if (!m.mesh()) {
            o.add("from", new Gson().toJsonTree(xyz(min(m.voxels()))));
            o.add("to", new Gson().toJsonTree(xyz(max(m.voxels()).plus(V.ONE.mul(w.grid)))));
        }
        return o;
    }

    private static JsonObject counts(Workspace w) {
        long total = w == null ? 0 : w.objects().size();
        long meshes = w == null ? 0 : w.objects().values().stream().filter(Model::mesh).count();
        return obj(
                "cubes",
                total - meshes,
                "meshes",
                meshes,
                "groups",
                0,
                "textures",
                0,
                "outliner_elements",
                total);
    }

    public static JsonObject outline(Workspace w, JsonObject a) {
        var roots = new JsonArray();
        w.objects()
                .forEach(
                        (k, m) -> {
                            if (flag(a, m.mesh() ? "include_meshes" : "include_cubes", true))
                                roots.add(node(w, k, m));
                        });
        return obj("counts", counts(w), "roots", roots);
    }

    public static JsonObject selection(Workspace w) {
        var cubes = new JsonArray();
        var meshes = new JsonArray();
        String face = null;
        if (!w.activeName().isEmpty()) {
            Model m = w.active();
            (m.mesh() ? meshes : cubes).add(node(w, w.activeName(), m));
            if (m.selection() != null && m.sheet() == null) face = MeshInfo.selected(w, m);
        }
        return obj(
                "counts",
                obj("cubes", cubes.size(), "meshes", meshes.size(), "groups", 0),
                "cubes",
                cubes,
                "meshes",
                meshes,
                "groups",
                List.of(),
                "active_texture",
                null,
                "selected_face",
                face);
    }

    public static JsonObject project(Workspace w, JsonObject preview) {
        return obj(
                "project",
                w == null ? null : obj("name", w.title, "uuid", w.id(), "save_path", null),
                "format",
                obj("id", "curvemeow", "name", "Curvemeow"),
                "resolution",
                obj("texture_width", null, "texture_height", null),
                "counts",
                counts(w),
                "root_groups",
                List.of(),
                "workspace",
                w == null ? null : describe(w),
                "preview",
                preview);
    }

    public static JsonObject capabilities(
            Workspace w, JsonObject a, String game, String forge, String core) {
        var features =
                obj(
                        "worldedit",
                        Tools.worldTool("execute_worldedit"),
                        "voxel_union",
                        true,
                        "quadratic_profile",
                        true,
                        "solid_steps",
                        true,
                        "surface_decals",
                        true,
                        "world_groups",
                        true,
                        "outliner_groups",
                        false,
                        "uv_editing",
                        false,
                        "arbitrary_rotation",
                        false);
        var format = obj("id", "curvemeow", "name", "Curvemeow", "features", features);
        var data =
                obj(
                        "plugin",
                        obj(
                                "version",
                                CurvemeowMCP.VERSION,
                                "minecraft",
                                game,
                                "forge",
                                forge,
                                "curvemeow",
                                core),
                        "project",
                        w == null
                                ? null
                                : obj(
                                        "uuid",
                                        w.id(),
                                        "name",
                                        w.title,
                                        "format_id",
                                        "curvemeow",
                                        "counts",
                                        counts(w)),
                        "format",
                        format,
                        "formats",
                        List.of(format),
                        "units",
                        "Local blocks [x,y,z], Y up. World origin in integer blocks.",
                        "limits",
                        obj(
                                "objects",
                                32,
                                "voxels",
                                8192,
                                "cells",
                                128,
                                "workspace_blocks",
                                512,
                                "diagonal",
                                32,
                                "operations",
                                128,
                                "request_bytes",
                                262144,
                                "grid",
                                List.of(1, .5, .25, .125, .0625),
                                "draft_undo",
                                12,
                                "world_undo",
                                8),
                        "notes",
                        List.of(
                                "One shared creative draft. Reopen projects by file name. Object"
                                        + " UUIDs are temporary.",
                                "Use merge_into for a continuous object. Distinct objects cannot"
                                        + " share a block."));
        if (Tools.worldTool("execute_worldedit")) {
            data.add(
                    "worldedit",
                    obj(
                            "batch",
                            "execute_worldedit",
                            "coordinates",
                            "absolute, inclusive",
                            "max_blocks",
                            WorldTools.MAX_BLOCKS,
                            "shared_history",
                            true,
                            "history_limit",
                            64,
                            "history_note",
                            "Engine histories may expire earlier."));
        }
        if (flag(a, "include_tools", false))
            data.add("tools", new Gson().toJsonTree(Tools.summary()));
        return data;
    }
}
