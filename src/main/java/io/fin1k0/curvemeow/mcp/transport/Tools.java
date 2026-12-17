package io.fin1k0.curvemeow.mcp.transport;

import static io.fin1k0.curvemeow.mcp.InputSchema.*;
import static io.fin1k0.curvemeow.mcp.Json.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.mcp.InputSchema;

import java.util.*;

public final class Tools {
    private static final Map<String, JsonObject> ALL = new LinkedHashMap<>();

    static {
        add("get_addon_status", "Check server and world availability.", true, "");
        add(
                "get_scene_info",
                "Read local player, workspace and objects. Use fields=[faces] for selectable base"
                    + " face ids or current solid triangles after cut/add, fields=[world] for"
                    + " non-air cells inside the workspace. Use fields=[decals] with query and"
                    + " decal_offset to inspect named strokes. fields=[voxels] and voxel_offset"
                    + " page through base cells.",
                true,
                "query fields limit face_offset decal_offset voxel_offset");
        add(
                "get_operations",
                "List modeling operations and arguments. Filter by prefix such as voxel.",
                true,
                "prefix");
        add(
                "execute_operations",
                "Apply an ordered batch to a draft only. Start with workspace.create. Returns"
                    + " preview_id. Use voxel.add/remove, standalone voxel.list,"
                    + " decal.add/update/remove and standalone decal.list. Block units, Y up. Query"
                    + " get_operations first.",
                false,
                "operations!");
        add(
                "look",
                "Return a PNG. viewport captures Minecraft. angles renders the draft from"
                    + " front/right/top/three_quarter. angles supports shading material, solid or"
                    + " wireframe.",
                true,
                "mode views shading max_size");
        add(
                "commit",
                "Apply exactly the previewed cells to the current single-player world. Requires the"
                    + " latest preview_id. Replaces matching material shapes and their edit"
                    + " history. Only grouped edits can remove old cells listed in remove_world.",
                false,
                "preview_id!");
        add(
                "undo",
                "Undo latest draft batch or world commit. scope is draft (default) or world.",
                false,
                "scope");
    }

    private static void add(String name, String description, boolean readOnly, String spec) {
        JsonObject props = obj();
        List<String> required = new ArrayList<>();
        for (String field : spec.split(" ")) {
            if (field.isEmpty()) continue;
            String key = field.replace("!", "");
            if (field.endsWith("!")) required.add(key);
            props.add(
                    key,
                    switch (key) {
                        case "operations" ->
                                array(
                                        1,
                                        128,
                                        obj(
                                                "type",
                                                "object",
                                                "properties",
                                                obj("op", text()),
                                                "required",
                                                List.of("op")));
                        case "fields" -> array(0, 128, text());
                        case "views" -> array(1, 4, text("front", "right", "top", "three_quarter"));
                        case "scope" -> text("draft", "world");
                        case "mode" -> text("viewport", "angles");
                        case "shading" -> text("material", "solid", "wireframe");
                        case "limit" -> range(1, 128);
                        case "voxel_offset" -> range(0, 8192);
                        case "decal_offset" -> range(0, 128);
                        case "face_offset" -> range(0, 32768);
                        case "max_size" -> range(128, 1536);
                        case "preview_id", "query", "prefix" -> text();
                        default ->
                                throw new IllegalStateException("Undefined tool argument " + key);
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
                        object(props, required)));
    }

    static Collection<JsonObject> list() {
        return ALL.values();
    }

    static void validate(String name, JsonObject args) {
        check(ALL.containsKey(name), "Unknown tool " + name);
        InputSchema.validate(ALL.get(name).getAsJsonObject("inputSchema"), args);
    }
}
