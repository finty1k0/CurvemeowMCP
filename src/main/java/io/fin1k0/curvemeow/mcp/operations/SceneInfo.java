package io.fin1k0.curvemeow.mcp.operations;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.geometry.V;
import io.fin1k0.curvemeow.mcp.model.*;
import io.fin1k0.curvemeow.modeling.Facet;

import java.util.*;

public final class SceneInfo {
    private SceneInfo() {}

    private static JsonObject info(Facet f, int id) {
        return obj(
                "id",
                id,
                "normal",
                xyz(along(f.axis(), f.sign())),
                "min",
                xyz(f.lo()),
                "max",
                xyz(f.hi()));
    }

    public static JsonObject describe(Workspace w, JsonObject args) {
        var objects = w.objects();
        double grid = w.grid;
        var binding = w.binding();
        String query = str(args, "query", "").toLowerCase(Locale.ROOT);
        int limit = integer(args, "limit", 20, 1, 128);
        JsonArray items = new JsonArray();
        for (var entry : objects.entrySet()) {
            if (!entry.getKey().toLowerCase(Locale.ROOT).contains(query) || items.size() == limit)
                continue;
            Model m = entry.getValue();
            var data =
                    obj(
                            "name",
                            entry.getKey(),
                            "voxels",
                            m.voxels().size(),
                            "material",
                            m.material(),
                            "mode",
                            m.mesh() ? "mesh" : "voxel");
            if (!m.voxels().isEmpty()) {
                V lo = min(m.voxels());
                data.add("location", obj("v", xyz(lo)).get("v"));
                data.add(
                        "size",
                        obj("v", xyz(max(m.voxels()).plus(V.ONE.mul(grid)).minus(lo))).get("v"));
            }
            if (args.has("fields")
                    && args.getAsJsonArray("fields").contains(new JsonPrimitive("voxels")))
                data.add(
                        "voxel_locations",
                        new Gson()
                                .toJsonTree(
                                        VoxelOps.locations(
                                                m,
                                                integer(args, "voxel_offset", 0, 0, 8192),
                                                limit)));
            data.addProperty("steps", m.steps().size());
            data.addProperty("decal_count", m.decals().size());
            if (args.has("fields")
                    && args.getAsJsonArray("fields").contains(new JsonPrimitive("decals")))
                data.add(
                        "decals",
                        DecalOps.describe(
                                        entry.getKey(),
                                        m,
                                        "",
                                        integer(args, "decal_offset", 0, 0, 128),
                                        limit)
                                .get("decals"));
            if (!m.steps().isEmpty()) {
                var body = Objects.requireNonNull(m.body());
                var vertices = body.triangles().stream().flatMap(t -> t.points().stream()).toList();
                V low = min(vertices);
                data.add("location", new Gson().toJsonTree(xyz(low)));
                data.add("size", new Gson().toJsonTree(xyz(max(vertices).minus(low))));
                data.addProperty("volume", body.volume());
                data.addProperty("triangles", body.triangles().size());
                if (args.has("fields")
                        && args.getAsJsonArray("fields").contains(new JsonPrimitive("faces"))) {
                    JsonArray faces = new JsonArray();
                    int offset = integer(args, "face_offset", 0, 0, 32768);
                    for (int i = offset; i < Math.min(offset + limit, body.triangles().size()); i++)
                        faces.add(
                                obj(
                                        "triangle",
                                        i,
                                        "points",
                                        body.triangles().get(i).points().stream()
                                                .map(Space::xyz)
                                                .toList()));
                    data.add("faces", faces);
                    data.addProperty("total_faces", body.triangles().size());
                }
            } else if (m.mesh()
                    && args.has("fields")
                    && args.getAsJsonArray("fields").contains(new JsonPrimitive("faces"))) {
                var shell = Facet.shell(m.voxels(), grid);
                JsonArray faces = new JsonArray();
                int offset = integer(args, "face_offset", 0, 0, 32768);
                for (int i = offset; i < Math.min(offset + limit, shell.size()); i++)
                    faces.add(info(shell.get(i), i));
                data.add("faces", faces);
                data.addProperty("total_faces", shell.size());
            }
            if (m.selection() != null)
                data.add(
                        "selected",
                        info(m.selection(), Facet.shell(m.voxels(), grid).indexOf(m.selection())));
            if (m.profile() != null) data.add("profile", new Gson().toJsonTree(m.profile()));
            if (m.sheet() != null) {
                var nodes = new JsonArray();
                for (int i = 0; i < m.sheet().nodes().size(); i++)
                    nodes.add(new Gson().toJsonTree(xyz(m.sheet().point(i))));
                data.add("sheet_nodes", nodes);
            }
            items.add(data);
        }
        return obj(
                "origin",
                xyz(w.origin),
                "size",
                xyz(w.size),
                "grid",
                grid,
                "group_id",
                w.grouped() ? binding.id() : null,
                "tracked_members",
                binding == null ? 0 : binding.members().size(),
                "active",
                w.activeName(),
                "objects",
                items,
                "total",
                objects.size());
    }
}
