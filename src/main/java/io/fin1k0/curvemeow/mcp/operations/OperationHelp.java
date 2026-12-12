package io.fin1k0.curvemeow.mcp.operations;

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
            Object value =
                    switch (key) {
                        case "origin" -> new int[] {0, 64, 0};
                        case "location" -> new int[] {0, 0, 0};
                        case "size" ->
                                op.equals("workspace.create")
                                        ? new int[] {8, 4, 4}
                                        : new int[] {4, 1, 2};
                        case "seed" -> new double[] {.125, .125, .125};
                        case "faces" ->
                                JsonParser.parseString(
                                        op.equals("mesh.cut")
                                                ? "[[[1,0,0],[0,1,0],[0,0,1]]]"
                                                : "[[[0,0,0],[1,0,0],[0,1,0]],[[0,0,0],[0,1,0],[0,0,1]],[[0,0,0],[0,0,1],[1,0,0]]]");
                        case "point" -> new double[] {2, 1, 1};
                        case "offset" -> new int[] {4, 0, 0};
                        case "offsets" -> new double[] {0, .5, 0};
                        case "axis" -> "X";
                        case "name" -> op.equals("object.duplicate") ? "copy" : "body";
                        case "type" -> "QUAD9";
                        case "block" -> "minecraft:stone";
                        case "id" -> 3;
                        case "index" -> 8;
                        case "height", "distance", "grid", "depth" -> .5;
                        default -> throw new IllegalStateException("Undocumented argument " + key);
                    };
            JsonObject schema;
            if (key.equals("faces")) {
                var vector =
                        obj(
                                "type",
                                "array",
                                "minItems",
                                3,
                                "maxItems",
                                3,
                                "items",
                                obj("type", "number"));
                var lengths = new JsonArray();
                for (int n : new int[] {3, 4, 6, 9})
                    lengths.add(
                            obj(
                                    "type",
                                    "array",
                                    "minItems",
                                    n,
                                    "maxItems",
                                    n,
                                    "items",
                                    obj("anyOf", List.of(vector, obj("type", "null")))));
                schema =
                        obj(
                                "type",
                                "array",
                                "minItems",
                                1,
                                "maxItems",
                                64,
                                "items",
                                obj("oneOf", lengths));
            } else if (value.getClass().isArray())
                schema =
                        obj(
                                "type",
                                "array",
                                "minItems",
                                3,
                                "maxItems",
                                3,
                                "items",
                                obj(
                                        "type",
                                        value instanceof int[] && op.equals("workspace.create")
                                                ? "integer"
                                                : "number"));
            else
                schema =
                        obj(
                                "type",
                                value instanceof Integer
                                        ? "integer"
                                        : value instanceof Number ? "number" : "string");
            if (key.equals("grid")) schema.add("enum", JsonParser.parseString("[1,0.5,0.25]"));
            if (key.equals("axis"))
                schema.add("enum", JsonParser.parseString("[\"X\",\"Y\",\"Z\"]"));
            props.add(key, schema);
            example.add(key, new Gson().toJsonTree(value));
        }
        return obj(
                "description",
                doc,
                "inputSchema",
                obj(
                        "type",
                        "object",
                        "properties",
                        props,
                        "required",
                        required,
                        "additionalProperties",
                        false),
                "example",
                example);
    }
}
