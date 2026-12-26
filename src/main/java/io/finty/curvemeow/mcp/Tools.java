package io.finty.curvemeow.mcp;

import static io.finty.curvemeow.mcp.InputSchema.*;
import static io.finty.curvemeow.mcp.Json.*;

import com.google.gson.*;

import java.util.*;

/** One public contract for discovery, direct calls and ordered draft edits. */
public final class Tools {
    private Tools() {}

    enum Kind {
        READ,
        WORLD,
        EDIT,
        ACTION
    }

    private record Entry(Kind kind, String category, JsonObject definition) {}

    private static final Map<String, Entry> entries = new LinkedHashMap<>();
    private static final List<String> angles =
            List.of("front", "back", "left", "right", "top", "three_quarter");

    static {
        read(
                "project",
                "get_capabilities",
                "format_id include_tools",
                "Inspect formats, grid, limits and optionally batchable tool names. No project"
                        + " required.");
        edit(
                "project",
                "create_project",
                "name! format origin size grid",
                "Replace the draft. Integer world origin defaults three blocks ahead. Integer block"
                        + " size defaults to [8,4,4], grid 0.5. First in batch only.");
        read(
                "project",
                "get_project_info",
                "",
                "Read project identity, counts, workspace bounds, world binding and current"
                        + " preview.");
        action(
                "project",
                "save_project",
                "name!",
                "Save or overwrite a project in this world and dimension. Save again after a"
                        + " grouped commit.");
        action(
                "project",
                "open_project",
                "name!",
                "Load a saved project into the draft and preview it.");
        edit(
                "project",
                "set_world_group",
                "enabled!",
                "Track all draft cells as one world group on commit. Detach only an unchanged"
                        + " group.");
        read(
                "elements",
                "list_outline",
                "include_cubes include_meshes max_depth",
                "List root objects with UUID, name, mode, material and editable box bounds.");
        read("elements", "get_selection", "", "Inspect the active object and selected base face.");
        edit("elements", "select_element", "id!", "Activate one object by UUID or unique name.");
        edit(
                "elements",
                "rename_element",
                "id! new_name!",
                "Change the name without changing the object's identity.");
        edit(
                "elements",
                "duplicate_element",
                "id! offset newName",
                "Copy a complete object. Use a grid offset to avoid shared cells. Keeps"
                        + " selection.");
        edit(
                "elements",
                "remove_element",
                "id!",
                "Remove one draft object. Only tracked obsolete cells can be removed from the world"
                        + " on commit.");
        edit(
                "elements",
                "transform_element",
                "id! offset rotation",
                "Rotate voxels in single-axis quarter turns (degrees, minimum corner fixed), then"
                        + " translate any object by a grid-aligned offset.");
        edit(
                "elements",
                "flip_in_place",
                "ids axis!",
                "Mirror voxel objects about their own bounds. Omit ids for the active object.");
        edit(
                "elements",
                "apply_texture",
                "id! texture! applyTo",
                "Base block material. Use all to replace, blank only fills missing material, none"
                        + " only validates.");
        edit(
                "cubes",
                "place_cube",
                "elements! texture group faces merge_into",
                "Place named grid boxes in local block units. One object per element unless"
                    + " merge_into targets a single voxel union. Distinct objects cannot share a"
                    + " block.");
        edit(
                "cubes",
                "modify_cube",
                "id name from to origin rotation inflate",
                "Resize or rename one solid voxel box. Omitted corners stay unchanged. Use"
                        + " transform_element for rotation.");
        edit(
                "cubes",
                "subtract_cube",
                "id! elements!",
                "Subtract grid boxes from one voxel object. Use remove_element to delete it"
                        + " entirely.");
        edit(
                "cubes",
                "edit_voxels",
                "id! action! locations!",
                "Add or remove grid cells at local minimum corners. Adding can create an object."
                        + " Removing the last cell deletes the object.");
        edit(
                "mesh",
                "set_geometry_mode",
                "id! mode! discard_details",
                "Expose base faces or return to voxels. Returning clears refinements and decals and"
                        + " requires discard_details=true if present.");
        read(
                "mesh",
                "get_mesh_info",
                "mesh_id include_vertices include_faces include_uv vertex_offset face_offset limit"
                        + " include_voxels voxel_offset",
                "Inspect paginated base rectangles, solid or sheet triangles, and optionally base"
                        + " voxel positions. Requery keys after geometry changes.");
        edit(
                "mesh",
                "select_mesh_elements",
                "mesh_id! mode! elements action point",
                "Select a single base face by elements=[key] or interior point. Automatically"
                        + " converts voxels.");
        String target = "face point replace";
        edit(
                "mesh",
                "extrude_mesh",
                "mesh_id distance mode " + target,
                "Offset a single base face along its outward normal. Default distance is grid."
                        + " Replaces the base profile.");
        edit(
                "surface",
                "create_arch",
                "mesh_id! axis! height! " + target,
                "Arch a base face along a tangent axis. Signed height follows the positive face"
                        + " coordinate axis. Supply face key, interior point or use selection.");
        edit(
                "surface",
                "set_profile",
                "mesh_id! axis! offsets! " + target,
                "Set signed offsets [start,middle,end] along the positive face coordinate axis. One"
                        + " profile per object.");
        edit(
                "surface",
                "set_surface_nodes",
                "mesh_id! type nodes " + target,
                "With type and replace=true replace output by an open TRI6 or QUAD9. Omit type to"
                        + " update indexed sheet nodes.");
        for (String n : List.of("cut_mesh", "add_mesh"))
            edit(
                    "solid",
                    n,
                    "mesh_id! faces! seed!",
                    (n.equals("cut_mesh") ? "Cut away" : "Join")
                            + " a closed volume. Seed inside that volume. Each face has 3/4 corners"
                            + " or 6/9 nodes; null optional midpoints and center.");
        String decal = "mesh_id! name! face location normal vertices material color layer_index";
        edit(
                "decals",
                "add_decal",
                decal,
                "Add a named opaque surface decal. Supply material or color, face or"
                        + " location/normal or selection. Omit vertices for the connected face.");
        edit(
                "decals",
                "modify_decal",
                decal,
                "Patch a named decal. Omitted fields stay unchanged; vertices=[] covers a whole"
                        + " face.");
        edit(
                "decals",
                "remove_decal",
                "mesh_id! name!",
                "Remove one named stroke across all cells.");
        read(
                "decals",
                "list_decals",
                "mesh_id! name offset_index limit",
                "Page through named strokes from bottom to top.");
        read(
                "view",
                "capture_screenshot",
                "project view max_size format views shading",
                "PNG. active captures Minecraft including HUD and chat. Use a draft view or views"
                        + " for 1-4 projections without reading the screen.");
        action(
                "history",
                "undo",
                "steps scope",
                "Undo draft edits (default), or one world commit with scope=world. Separate"
                        + " histories.");
        read(
                "world",
                "get_world_info",
                "include_blocks",
                "Read dimension, player and look direction. Optionally inspect loaded cells within"
                        + " the current workspace.");
        action(
                "world",
                "refresh_preview",
                "",
                "Recheck current draft and replace preview_id without adding history.");
        action(
                "world",
                "commit",
                "preview_id!",
                "Write exactly the latest preview to Minecraft. Can replace existing shapes and"
                        + " decals or remove obsolete grouped cells in remove_world. Only when"
                        + " requested.");
        action(
                "batch",
                "execute_operations",
                "operations!",
                "One atomic draft edit. Each item is {name,arguments}, exactly like tools/call"
                        + " params. Use only batchable tools. No world or file writes.");
    }

    public static void enableWorldEdit() {
        var undo = entries.get("undo").definition();
        undo.getAsJsonObject("inputSchema")
                .getAsJsonObject("properties")
                .add("transaction_id", text());
        undo.addProperty(
                "description",
                "Undo draft edits by default, or the latest shared edit with scope=world. Optional"
                        + " transaction_id checks the expected entry.");
        WorldTools.register();
    }

    public static boolean worldTool(String name) {
        var entry = entries.get(name);
        return entry != null && entry.category.startsWith("worldedit");
    }

    public static boolean worldBatchable(String name) {
        var entry = entries.get(name);
        return entry != null && entry.kind == Kind.WORLD;
    }

    private static void read(String group, String name, String spec, String doc) {
        register(Kind.READ, group, name, spec, doc);
    }

    private static void edit(String group, String name, String spec, String doc) {
        register(Kind.EDIT, group, name, spec, doc);
    }

    private static void action(String group, String name, String spec, String doc) {
        register(Kind.ACTION, group, name, spec, doc);
    }

    static void register(Kind kind, String category, String name, String spec, String doc) {
        var hints = obj("readOnlyHint", kind == Kind.READ, "destructiveHint", kind != Kind.READ);
        var def =
                obj(
                        "name",
                        name,
                        "description",
                        doc
                                + switch (kind) {
                                    case EDIT -> " Draft only. Batchable.";
                                    case WORLD ->
                                            " Preview only. Batch in execute_worldedit. Commit"
                                                    + " separately.";
                                    default -> "";
                                },
                        "annotations",
                        hints,
                        "inputSchema",
                        signature(name, spec));
        if (entries.put(name, new Entry(kind, category, def)) != null)
            throw new IllegalStateException(name);
    }

    public static List<JsonObject> list() {
        return entries.values().stream().map(e -> e.definition.deepCopy()).toList();
    }

    public static List<JsonObject> summary() {
        return entries.entrySet().stream()
                .map(
                        e ->
                                obj(
                                        "name",
                                        e.getKey(),
                                        "enabled",
                                        true,
                                        "batchable",
                                        batchable(e.getKey()),
                                        "world_batchable",
                                        worldBatchable(e.getKey()),
                                        "category",
                                        e.getValue().category))
                .toList();
    }

    public static boolean batchable(String name) {
        var e = entries.get(name);
        return e != null && e.kind == Kind.EDIT;
    }

    public static void validate(String name, JsonObject args) {
        var entry = entries.get(name);
        check(entry != null, "Unknown tool " + name);
        InputSchema.validate(entry.definition.getAsJsonObject("inputSchema"), args);
    }

    private static JsonObject signature(String name, String spec) {
        var props = obj();
        var required = new ArrayList<String>();
        for (String field : spec.split(" ")) {
            if (field.isEmpty()) continue;
            String key = field.replace("!", "");
            if (field.endsWith("!")) required.add(key);
            props.add(key, parameter(name, key));
        }
        return object(props, required);
    }

    private static JsonObject initial(JsonObject rule, Object value) {
        rule.add("default", new Gson().toJsonTree(value));
        return rule;
    }

    private static JsonObject shortName() {
        var value = text();
        value.addProperty("maxLength", 48);
        return value;
    }

    private static JsonObject parameter(String tool, String key) {
        if (WorldTools.names.contains(tool) && !key.equals("operations"))
            return WorldTools.parameter(tool, key);
        boolean project = tool.equals("create_project"), info = tool.equals("get_mesh_info");
        var vector = array(3, 3, obj("type", project ? "integer" : "number"));
        var zero = new int[3];
        var flag = obj("type", "boolean");
        return switch (key) {
            case "operations" ->
                    array(
                            1,
                            128,
                            object(
                                    obj(
                                            "name",
                                            text(),
                                            "arguments",
                                            obj(
                                                    "type",
                                                    "object",
                                                    "properties",
                                                    obj(),
                                                    "required",
                                                    List.of(),
                                                    "additionalProperties",
                                                    true)),
                                    List.of("name", "arguments")));
            case "id", "mesh_id", "project", "merge_into", "preview_id", "face" -> text();
            case "ids" -> array(1, 32, text());
            case "name" -> {
                var n = shortName();
                if (tool.equals("save_project") || tool.equals("open_project"))
                    n.addProperty("pattern", "^[a-z0-9_-]{1,48}$");
                yield n;
            }
            case "newName", "new_name" -> shortName();
            case "format_id", "format" -> {
                String f = tool.equals("capture_screenshot") ? "png" : "curvemeow";
                yield initial(text(f), f);
            }
            case "enabled" -> flag;
            case "include_cubes", "include_meshes", "include_faces", "include_vertices" ->
                    initial(flag, true);
            case "include_uv" -> initial(obj("type", "boolean", "const", false), false);
            case "include_tools",
                            "include_blocks",
                            "include_voxels",
                            "discard_details",
                            "replace" ->
                    initial(flag, false);
            case "size" -> initial(vector, new int[] {8, 4, 4});
            case "grid" ->
                    initial(obj("type", "number", "enum", List.of(1, .5, .25, .125, .0625)), .5);
            case "max_depth" -> initial(range(1, 32), 32);
            case "rotation", "origin" -> {
                if (!project && !tool.equals("transform_element")) {
                    vector.add("const", new Gson().toJsonTree(zero));
                    initial(vector, zero);
                }
                yield vector;
            }
            case "offset" -> tool.equals("duplicate_element") ? initial(vector, zero) : vector;
            case "inflate" -> initial(obj("type", "number", "const", 0), 0);
            case "from", "to" ->
                    tool.equals("box")
                            ? initial(vector, key.equals("from") ? zero : new int[] {1, 1, 1})
                            : vector;
            case "axis" -> text("x", "y", "z");
            case "texture" ->
                    obj(
                            "type",
                            "string",
                            "maxLength",
                            128,
                            "pattern",
                            "^[a-z0-9_.-]+:[a-z0-9_./-]+$");
            case "applyTo" -> initial(text("all", "blank", "none"), "blank");
            case "group" -> initial(text("root"), "root");
            case "elements" ->
                    switch (tool) {
                        case "place_cube" ->
                                array(
                                        1,
                                        128,
                                        signature("box", "name! from to rotation origin inflate"));
                        case "subtract_cube" ->
                                array(1, 128, signature("subtract", "name from! to!"));
                        default -> array(1, 1, text());
                    };
            case "action" ->
                    tool.equals("edit_voxels")
                            ? text("add", "remove")
                            : initial(text("select"), "select");
            case "mode" ->
                    switch (tool) {
                        case "set_geometry_mode" -> text("mesh", "voxel");
                        case "select_mesh_elements" -> text("face");
                        default -> initial(text("faces"), "faces");
                    };
            case "locations" -> array(1, 8192, vector);
            case "point", "location", "normal", "offsets", "seed" -> vector;
            case "vertex_offset", "face_offset", "voxel_offset", "offset_index" ->
                    initial(
                            range(
                                    0,
                                    key.equals("offset_index")
                                            ? 128
                                            : key.equals("voxel_offset")
                                                    ? 8192
                                                    : Integer.MAX_VALUE),
                            0);
            case "limit" -> initial(range(1, info ? 500 : 128), info ? 100 : 20);
            case "distance", "height" -> obj("type", "number");
            case "type" -> text("TRI6", "QUAD9");
            case "nodes" -> array(1, 9, signature("node", "index! point!"));
            case "index" -> range(0, 8);
            case "faces" ->
                    tool.equals("place_cube")
                            ? initial(obj("type", "boolean", "const", true), true)
                            : faces();
            case "vertices" -> array(tool.equals("add_decal") ? 3 : 0, 32, vector);
            case "color" -> array(3, 4, obj("type", "number", "minimum", 0, "maximum", 1));
            case "material" ->
                    obj(
                            "type",
                            "string",
                            "maxLength",
                            128,
                            "pattern",
                            "^(#[0-9A-Fa-f]{6}|[a-z0-9_.-]+:[a-z0-9_./-]+)$");
            case "layer_index" -> range(0, 127);
            case "view" -> {
                var views = new ArrayList<>(angles);
                views.add("active");
                yield text(views.toArray(String[]::new));
            }
            case "views" -> array(1, 4, text(angles.toArray(String[]::new)));
            case "max_size" -> initial(range(128, 1536), 768);
            case "shading" -> text("material", "solid", "wireframe");
            case "steps" -> initial(range(1, 12), 1);
            case "scope" -> initial(text("draft", "world"), "draft");
            default -> throw new IllegalStateException(key);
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
