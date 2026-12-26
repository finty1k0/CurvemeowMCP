package io.finty.curvemeow.mcp;

import static io.finty.curvemeow.mcp.InputSchema.*;
import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.Tools.Kind.*;

import com.google.gson.JsonObject;

import java.util.*;

/**
 * Wire contract only. Coordinates are absolute, integer and inclusive, including inside a batch.
 */
public final class WorldTools {
    private WorldTools() {}

    public static final int MAX_BLOCKS = 32768;
    static final Set<String> names = new HashSet<>();
    private static final String REGION = "from to ";
    private static final String BOUNDS =
            " Supply both inclusive world corners or use the player's current WorldEdit selection.";

    private static void add(Tools.Kind mode, String group, String name, String spec, String doc) {
        names.add(name);
        Tools.register(
                mode,
                "worldedit_" + group,
                name,
                spec,
                doc + (spec.startsWith(REGION) ? BOUNDS : ""));
    }

    static void register() {
        add(
                READ,
                "history",
                "get_edit_history",
                "",
                "Shared server edit history, newest first. Excludes draft edits.");
        add(
                ACTION,
                "history",
                "redo",
                "scope transaction_id",
                "Redo one shared world transaction. Optional transaction_id checks the expected"
                        + " entry.");
        add(
                ACTION,
                "selection",
                "set_selection_type",
                "selection_type!",
                "Start a new empty WorldEdit selector for the player.");
        add(
                WORLD,
                "generation",
                "generate_shape",
                REGION + "pattern! expression! hollow",
                "Evaluate a bounded arithmetic expression of normalized x,y,z (-1 to 1).");
        add(
                READ,
                "query",
                "get_worldedit_commands",
                "",
                "List supported command aliases, patterns and limits.");
        add(
                READ,
                "query",
                "get_region_info",
                REGION,
                "Read the WorldEdit region bounds and volume.");
        add(READ, "query", "count_blocks", REGION + "mask!", "Count matching blocks.");
        add(READ, "query", "get_block_distribution", REGION, "Count block types including air.");
        add(
                ACTION,
                "selection",
                "select_region",
                "from! to!",
                "Set the player's WorldEdit cuboid selection.");
        for (String op : List.of("expand", "contract", "shift"))
            add(
                    ACTION,
                    "selection",
                    op + "_region",
                    "direction! distance!",
                    "Change the player's selection in a cardinal direction.");
        add(
                WORLD,
                "region",
                "set_blocks",
                REGION + "pattern! mask",
                "Fill with a block or weighted WorldEdit pattern.");
        add(
                WORLD,
                "region",
                "replace_blocks",
                REGION + "mask! pattern!",
                "Replace matching blocks with the pattern.");
        add(WORLD, "region", "clear_region", REGION + "mask", "Clear matching blocks to air.");
        for (String n : List.of("create_walls", "create_outline", "overlay_region"))
            add(
                    WORLD,
                    "region",
                    n,
                    REGION + "pattern! mask",
                    "Apply a WorldEdit pattern to the region.");
        add(
                WORLD,
                "region",
                "hollow_region",
                REGION + "thickness pattern",
                "Hollow the interior. Default thickness 1, fill air.");
        add(
                WORLD,
                "region",
                "naturalize_region",
                REGION,
                "Replace surface and subsurface materials.");
        add(WORLD, "region", "smooth_region", REGION + "iterations", "Smooth a cuboid height map.");
        add(
                WORLD,
                "region",
                "stack_region",
                REGION + "direction! count! ignore_air",
                "Repeat by whole selection widths.");
        add(
                WORLD,
                "region",
                "move_region",
                REGION + "direction! distance! ignore_air",
                "Move by blocks, filling the source with air.");
        add(
                WORLD,
                "generation",
                "create_sphere",
                "center! radius! pattern! hollow",
                "Generate a sphere. Radius may be a number or [x,y,z].");
        add(
                WORLD,
                "generation",
                "create_cylinder",
                "center! radius! height! pattern! hollow",
                "Generate a vertical cylinder from its base.");
        add(
                WORLD,
                "generation",
                "create_pyramid",
                "center! size! pattern! hollow",
                "Generate a square pyramid.");
        add(
                WORLD,
                "generation",
                "create_line",
                "from! to! pattern! radius hollow",
                "Draw a line between block positions.");
        add(
                WORLD,
                "generation",
                "create_curve",
                "points! pattern! radius hollow",
                "Draw a spline through world positions.");
        add(
                ACTION,
                "clipboard",
                "copy_region",
                REGION + "origin",
                "Copy blocks to the player's clipboard. Origin defaults to the minimum corner.");
        add(
                WORLD,
                "clipboard",
                "cut_region",
                REGION + "origin",
                "Stage the copy and the removal together.");
        add(
                WORLD,
                "clipboard",
                "paste_clipboard",
                "position! ignore_air",
                "Paste using the clipboard's origin and transform.");
        add(
                ACTION,
                "clipboard",
                "rotate_clipboard",
                "angle! axis",
                "Rotate in degrees around the clipboard origin. Default axis y.");
        add(ACTION, "clipboard", "flip_clipboard", "axis!", "Mirror the player's clipboard.");
        add(READ, "schematic", "list_schematics", "", "List local block schematics.");
        add(
                ACTION,
                "schematic",
                "load_schematic",
                "name!",
                "Load a local Sponge schematic into the clipboard.");
        add(
                ACTION,
                "schematic",
                "save_schematic",
                "name!",
                "Save untransformed clipboard blocks as a new local .schem file.");
        add(
                WORLD,
                "batch",
                "execute_worldedit_command",
                "command!",
                "Translate a supported //command to a structured preview. See"
                        + " get_worldedit_commands.");
        add(
                ACTION,
                "batch",
                "execute_worldedit",
                "operations!",
                "Ordered {name,arguments} world edits. One frozen preview, no draft or file"
                        + " operations.");
    }

    static JsonObject parameter(String tool, String key) {
        var pos = array(3, 3, range(-30000000, 30000000));
        return switch (key) {
            case "scope" -> text("world");
            case "transaction_id" -> text();
            case "selection_type" ->
                    text(
                            "cuboid",
                            "extending_cuboid",
                            "cylinder",
                            "sphere",
                            "ellipsoid",
                            "polygon",
                            "convex_polyhedron");
            case "expression" -> text();
            case "from", "to", "origin", "center", "position" -> pos;
            case "points" -> array(2, 32, pos);
            case "pattern", "mask", "command" -> text();
            case "name" -> obj("type", "string", "pattern", "^[a-z0-9_-]{1,48}$");
            case "axis" -> text("x", "y", "z");
            case "direction" -> text("east", "west", "north", "south", "up", "down");
            case "count", "size", "thickness" -> range(1, 64);
            case "iterations" -> range(1, 8);
            case "height", "distance" -> range(1, 512);
            case "angle" -> obj("type", "integer", "enum", List.of(-270, -180, -90, 90, 180, 270));
            case "radius" ->
                    tool.equals("create_sphere")
                            ? obj("oneOf", List.of(range(1, 64), array(3, 3, range(1, 64))))
                            : range(tool.equals("create_cylinder") ? 1 : 0, 64);
            case "hollow", "ignore_air" -> obj("type", "boolean");
            default -> throw new IllegalArgumentException(key);
        };
    }
}
