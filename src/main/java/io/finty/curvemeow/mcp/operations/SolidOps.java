package io.finty.curvemeow.mcp.operations;

import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.finty.curvemeow.geometry.*;

import java.util.*;

final class SolidOps {
    static List<Face> faces(JsonObject a) {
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
