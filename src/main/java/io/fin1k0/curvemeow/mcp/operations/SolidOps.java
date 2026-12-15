package io.fin1k0.curvemeow.mcp.operations;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.geometry.*;
import io.fin1k0.curvemeow.modeling.Step;

import java.util.*;

final class SolidOps {
    static void register(Operations ops) {
        for (boolean add : new boolean[] {false, true}) {
            ops.add(
                    add ? "mesh.add" : "mesh.cut",
                    "faces seed",
                    (add
                                    ? "Join an outward patch. Seed inside the added volume."
                                    : "Cut along an inward patch. Seed inside the volume to"
                                            + " discard.")
                            + " After voxel.to_mesh, repeat on the current solid. Local block"
                            + " units. Supply 1..64 faces as arrays of 3/4 corners or 6/9 nodes"
                            + " (corners, cyclic edge midpoints, optional quad center). null for"
                            + " automatic non-corners. Rim must meet the old surface.",
                    (w, a) ->
                            w.active()
                                    .append(
                                            w.size,
                                            w.grid,
                                            new Step(add, faces(a), vec(a, "seed").snap())));
        }
    }

    private static List<Face> faces(JsonObject a) {
        check(a.get("faces") instanceof JsonArray, "Expected faces array");
        JsonArray rows = a.getAsJsonArray("faces");
        check(rows.size() > 0 && rows.size() <= 64, "Expected 1..64 faces");
        List<Face> out = new ArrayList<>();
        for (var row : rows) {
            var nodes = row.getAsJsonArray();
            check(
                    List.of(3, 4, 6, 9).contains(nodes.size()),
                    "Expected TRI3, QUAD4, TRI6 or QUAD9");
            List<V> points = new ArrayList<>();
            for (var p : nodes) points.add(p.isJsonNull() ? null : vector(p, "face node").snap());
            out.add(new Face(points, points.size() > 4 ? 2 : 1));
        }
        return out;
    }
}
