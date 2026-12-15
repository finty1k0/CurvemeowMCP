package io.fin1k0.curvemeow.mcp.model;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.geometry.V;
import io.fin1k0.curvemeow.modeling.Facet;

import java.util.*;

public final class Workspace {
    public final V origin, size;
    public final double grid;
    public String active = "";
    public Footprint binding;
    public boolean grouped;
    public final Map<String, Model> objects = new LinkedHashMap<>();

    public Workspace(V origin, V size, double grid) {
        check(aligned(origin, 1) && origin.len() < 43000000, "Expected integer world origin");
        check(
                positive(size)
                        && aligned(size, 1)
                        && size.len() <= 32
                        && size.x() * size.y() * size.z() <= 512,
                "Workspace: 1..512 whole blocks, diagonal <=32");
        check(grid == 1 || grid == .5 || grid == .25, "grid must be 1, 0.5 or 0.25");
        this.origin = origin;
        this.size = size;
        this.grid = grid;
    }

    public Workspace copy() {
        Workspace next = new Workspace(origin, size, grid);
        next.active = active;
        next.binding = binding;
        next.grouped = grouped;
        objects.forEach((n, o) -> next.objects.put(n, o.copy()));
        return next;
    }

    public Model active() {
        var model = objects.get(active);
        check(model != null, "No active object");
        return model;
    }

    public void add(String name, Model m) {
        check(
                name.length() <= 48 && objects.size() < 32 && !objects.containsKey(name),
                "Expected a unique name (1..48), maximum 32 objects");
        objects.put(name, m);
        active = name;
    }

    public void bounds(V lo, V hi) {
        check(
                aligned(lo, grid)
                        && aligned(hi, grid)
                        && positive(hi.minus(lo))
                        && lo.min(V.ZERO).equals(V.ZERO)
                        && hi.max(size).equals(size),
                "Box off grid or outside workspace");
    }

    public void validate() {
        int total = 0;
        for (var o : objects.values()) {
            total += o.voxels.size();
            check(total <= 8192, "8192 voxel budget exceeded");
            if (!o.voxels.isEmpty()) bounds(min(o.voxels), max(o.voxels).plus(V.ONE.mul(grid)));
        }
    }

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

    public JsonObject scene(JsonObject args) {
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
                            m.voxels.size(),
                            "material",
                            m.material,
                            "mode",
                            m.mesh ? "mesh" : "voxel");
            if (!m.voxels.isEmpty()) {
                V lo = min(m.voxels);
                data.add("location", obj("v", xyz(lo)).get("v"));
                data.add(
                        "size",
                        obj("v", xyz(max(m.voxels).plus(V.ONE.mul(grid)).minus(lo))).get("v"));
            }
            data.addProperty("steps", m.steps.size());
            if (!m.steps.isEmpty()) {
                var body = Objects.requireNonNull(m.body);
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
            } else if (m.mesh
                    && args.has("fields")
                    && args.getAsJsonArray("fields").contains(new JsonPrimitive("faces"))) {
                var shell = Facet.shell(m.voxels, grid);
                JsonArray faces = new JsonArray();
                int offset = integer(args, "face_offset", 0, 0, 32768);
                for (int i = offset; i < Math.min(offset + limit, shell.size()); i++)
                    faces.add(info(shell.get(i), i));
                data.add("faces", faces);
                data.addProperty("total_faces", shell.size());
            }
            if (m.selection != null)
                data.add(
                        "selected",
                        info(m.selection, Facet.shell(m.voxels, grid).indexOf(m.selection)));
            if (m.profile != null) data.add("profile", new Gson().toJsonTree(m.profile));
            if (m.sheet != null) {
                var nodes = new JsonArray();
                for (int i = 0; i < m.sheet.nodes().size(); i++)
                    nodes.add(new Gson().toJsonTree(xyz(m.sheet.point(i))));
                data.add("sheet_nodes", nodes);
            }
            items.add(data);
        }
        return obj(
                "origin",
                xyz(origin),
                "size",
                xyz(size),
                "grid",
                grid,
                "group_id",
                grouped ? binding.id() : null,
                "tracked_members",
                binding == null ? 0 : binding.members().size(),
                "active",
                active,
                "objects",
                items,
                "total",
                objects.size());
    }
}
