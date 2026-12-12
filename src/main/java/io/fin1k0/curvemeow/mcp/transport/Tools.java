package io.fin1k0.curvemeow.mcp.transport;

import static io.fin1k0.curvemeow.mcp.Json.*;

import com.google.gson.*;

import java.util.*;

public final class Tools {
    private static final Map<String, JsonObject> ALL = new LinkedHashMap<>();

    static {
        add("get_addon_status", "Check server and world availability.", true, "");
        add(
                "get_scene_info",
                "Read local player, workspace and objects. Use fields=[faces] for selectable base"
                        + " face ids or current solid triangles after cut/add, fields=[world] for"
                        + " non-air cells inside the workspace.",
                true,
                "query:string fields:strings limit:integer face_offset:integer");
        add(
                "get_operations",
                "List modeling operations and arguments. Filter by prefix such as voxel.",
                true,
                "prefix:string");
        add(
                "execute_operations",
                "Apply an ordered batch to a draft only. Start with workspace.create. Returns"
                        + " preview_id. Block units, Y up. Query get_operations first.",
                false,
                "operations:objects!");
        add(
                "look",
                "Return a PNG. viewport captures Minecraft. angles renders the draft from"
                    + " front/right/top/three_quarter. angles supports shading material, solid or"
                    + " wireframe.",
                true,
                "mode:string views:strings shading:string max_size:integer");
        add(
                "commit",
                "Apply exactly the previewed cells to the current single-player world. Requires the"
                    + " latest preview_id. Replaces matching material shapes and their edit"
                    + " history. Only grouped edits can remove old cells listed in remove_world.",
                false,
                "preview_id:string!");
        add(
                "undo",
                "Undo latest draft batch or world commit. scope is draft (default) or world.",
                false,
                "scope:string");
    }

    private static void add(String name, String description, boolean readOnly, String spec) {
        JsonObject props = obj();
        List<String> required = new ArrayList<>();
        for (String field : spec.split(" ")) {
            if (field.isEmpty()) continue;
            String[] pair = field.replace("!", "").split(":");
            if (field.endsWith("!")) required.add(pair[0]);
            props.add(
                    pair[0],
                    switch (pair[1]) {
                        case "objects" ->
                                obj(
                                        "type",
                                        "array",
                                        "minItems",
                                        1,
                                        "maxItems",
                                        128,
                                        "items",
                                        obj(
                                                "type",
                                                "object",
                                                "properties",
                                                obj("op", obj("type", "string")),
                                                "required",
                                                List.of("op")));
                        case "strings" -> obj("type", "array", "items", obj("type", "string"));
                        default -> obj("type", pair[1]);
                    });
        }
        ALL.put(
                name,
                obj(
                        "name",
                        name,
                        "description",
                        description,
                        "annotations",
                        obj("readOnlyHint", readOnly),
                        "inputSchema",
                        obj(
                                "type",
                                "object",
                                "properties",
                                props,
                                "required",
                                required,
                                "additionalProperties",
                                false)));
    }

    static Collection<JsonObject> list() {
        return ALL.values();
    }

    static void validate(String name, JsonObject args) {
        check(ALL.containsKey(name), "Unknown tool " + name);
        var schema = ALL.get(name).getAsJsonObject("inputSchema");
        for (var k : schema.getAsJsonArray("required"))
            check(args.has(k.getAsString()), "Missing " + k);
        for (String k : args.keySet()) {
            var def = schema.getAsJsonObject("properties").getAsJsonObject(k);
            check(def != null, "Unknown argument " + k);
            var value = args.get(k);
            switch (def.get("type").getAsString()) {
                case "string" -> str(args, k, null);
                case "array" -> {
                    check(value.isJsonArray(), "Expected array: " + k);
                    if (!k.equals("operations"))
                        for (var e : value.getAsJsonArray())
                            check(
                                    e instanceof JsonPrimitive p && p.isString(),
                                    "Expected string array");
                }
                case "integer" -> integer(args, k, 0, 0, 32768);
            }
        }
    }
}
