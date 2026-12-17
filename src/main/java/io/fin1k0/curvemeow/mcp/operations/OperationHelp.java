package io.fin1k0.curvemeow.mcp.operations;

import static io.fin1k0.curvemeow.mcp.InputSchema.*;
import static io.fin1k0.curvemeow.mcp.Json.*;

import com.google.gson.*;

import java.util.*;

/** Machine-readable command signatures and a single call example for each catalog entry. */
final class OperationHelp {
    static JsonObject describe(String op, String args, String doc) {
        JsonObject props = obj("op", obj("type", "string", "const", op));
        JsonObject example = obj("op", op);
        List<String> required = new ArrayList<>(List.of("op"));
        for (String arg : args.split(" ")) {
            if (arg.isEmpty()) continue;
            String key = arg.replace("?", "");
            if (!arg.endsWith("?")) required.add(key);
            var param = parameter(op, key);
            props.add(key, param.schema);
            example.add(key, new Gson().toJsonTree(param.example));
        }
        if (op.equals("voxel.add") || op.equals("voxel.remove")) example.remove("locations");
        if (op.startsWith("decal.")) {
            example.addProperty("name", "stripe");
            example.remove("object");
            example.remove("layer_index");
            example.remove("face_index");
            example.remove("material");
            if (example.has("location"))
                example.add("location", JsonParser.parseString("[0.5,1,0.5]"));
        }
        return obj("description", doc, "inputSchema", object(props, required), "example", example);
    }

    private record Parameter(JsonObject schema, Object example) {}

    private static Parameter parameter(String op, String key) {
        boolean create = op.equals("workspace.create");
        var vector = array(3, 3, obj("type", create ? "integer" : "number"));
        return switch (key) {
            case "locations" -> new Parameter(array(1, 8192, vector), List.of(List.of(0, 0, 0)));
            case "voxel_offset" -> new Parameter(range(0, 8192), 0);
            case "normal" -> new Parameter(vector, new int[] {0, 1, 0});
            case "object" -> new Parameter(text(), "Body");
            case "material" ->
                    new Parameter(
                            obj(
                                    "type",
                                    "string",
                                    "maxLength",
                                    128,
                                    "pattern",
                                    "^(#[0-9A-Fa-f]{6}|[a-z0-9_.-]+:[a-z0-9_./-]+)$"),
                            "#FFFFFF");
            case "color" ->
                    new Parameter(
                            array(3, 4, obj("type", "number", "minimum", 0, "maximum", 1)),
                            new double[] {1, .8, 0, 1});
            case "vertices" ->
                    new Parameter(
                            array(0, 32, vector),
                            JsonParser.parseString("[[0,1,0.4],[1,1,0.4],[1,1,0.6],[0,1,0.6]]"));
            case "face_index" -> new Parameter(range(0, 32767), 0);
            case "layer_index" -> new Parameter(range(0, 127), 0);
            case "offset_index" -> new Parameter(range(0, 128), 0);
            case "limit" -> new Parameter(range(1, 128), 20);
            case "origin" -> new Parameter(vector, new int[] {0, 64, 0});
            case "location" -> new Parameter(vector, new int[] {0, 0, 0});
            case "size" ->
                    new Parameter(vector, create ? new int[] {8, 4, 4} : new int[] {4, 1, 2});
            case "seed" -> new Parameter(vector, new double[] {.125, .125, .125});
            case "point" -> new Parameter(vector, new double[] {2, 1, 1});
            case "offset" -> new Parameter(vector, new int[] {4, 0, 0});
            case "offsets" -> new Parameter(vector, new double[] {0, .5, 0});
            case "faces" ->
                    new Parameter(
                            faces(),
                            JsonParser.parseString(
                                    op.equals("mesh.cut")
                                            ? "[[[1,0,0],[0,1,0],[0,0,1]]]"
                                            : "[[[0,0,0],[1,0,0],[0,1,0]],[[0,0,0],[0,1,0],[0,0,1]],[[0,0,0],[0,0,1],[1,0,0]]]"));
            case "axis" -> new Parameter(text("X", "Y", "Z", "x", "y", "z"), "X");
            case "type" -> new Parameter(text("QUAD9", "TRI6"), "QUAD9");
            case "name" -> {
                var t = text();
                t.addProperty("maxLength", 48);
                if (op.equals("workspace.save") || op.equals("workspace.open"))
                    t.addProperty("pattern", "^[a-z0-9_-]{1,48}$");
                yield new Parameter(t, op.equals("object.duplicate") ? "copy" : "body");
            }
            case "block" -> {
                var t = text();
                t.addProperty("pattern", "^[a-z0-9_.-]+:[a-z0-9_./-]+$");
                yield new Parameter(t, "minecraft:stone");
            }
            case "id" -> new Parameter(obj("type", "integer", "minimum", 0), 3);
            case "index" -> new Parameter(range(0, 8), 8);
            case "grid" ->
                    new Parameter(
                            obj("type", "number", "enum", List.of(1, .5, .25, .125, .0625)), .5);
            case "height", "distance", "depth" -> new Parameter(obj("type", "number"), .5);
            default -> throw new IllegalStateException("Unknown argument " + key);
        };
    }

    private static JsonObject faces() {
        var point = array(3, 3, obj("type", "number"));
        var optional = obj("anyOf", List.of(point, obj("type", "null")));
        var variants = new JsonArray();
        for (int n : new int[] {3, 4, 6, 9}) {
            int corners = n == 3 || n == 6 ? 3 : 4;
            var face = array(n, n, n == corners ? point : optional);
            var prefix = new JsonArray();
            for (int i = 0; i < corners; i++) prefix.add(point);
            face.add("prefixItems", prefix);
            variants.add(face);
        }
        return array(1, 64, obj("oneOf", variants));
    }
}
