package io.finty.curvemeow.mcp.operations;

import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.ToolFailure;
import io.finty.curvemeow.mcp.model.Workspace;
import io.finty.curvemeow.modeling.Step;

import java.util.*;

final class SolidOps {
    static void edit(Workspace w, JsonObject args, boolean add) {
        var m = MeshOps.activate(w, args);
        if (m.sheet() != null)
            throw ToolFailure.mode("Open sheets cannot be cut or extended as solids");
        m.append(w.size, w.grid, new Step(add, faces(args), vec(args, "seed").snap()));
        m.invalidate();
    }

    private static List<Face> faces(JsonObject a) {
        JsonArray rows = a.getAsJsonArray("faces");
        List<Face> out = new ArrayList<>();
        for (var row : rows) {
            var nodes = row.getAsJsonArray();
            List<V> points = new ArrayList<>();
            for (var p : nodes) points.add(p.isJsonNull() ? null : vector(p, "face node").snap());
            out.add(new Face(points, points.size() > 4 ? 2 : 1));
        }
        return out;
    }
}
