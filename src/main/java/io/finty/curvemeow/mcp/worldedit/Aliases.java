package io.finty.curvemeow.mcp.worldedit;

import static io.finty.curvemeow.mcp.Json.*;

import com.google.gson.JsonObject;

import java.util.*;

/** Deliberately translates a finite grammar. No command dispatcher or script evaluation. */
final class Aliases {
    record Call(String name, JsonObject args) {}

    private static final Map<String, String> formats =
            Map.ofEntries(
                    Map.entry("//set", "pattern"),
                    Map.entry("//replace", "mask pattern"),
                    Map.entry("//walls", "pattern"),
                    Map.entry("//faces", "pattern"),
                    Map.entry("//outline", "pattern"),
                    Map.entry("//overlay", "pattern"),
                    Map.entry("//hollow", "[thickness]"),
                    Map.entry("//naturalize", ""),
                    Map.entry("//stack", "count direction"),
                    Map.entry("//move", "distance direction"),
                    Map.entry("//smooth", "[iterations]"),
                    Map.entry("//sphere", "pattern radius"),
                    Map.entry("//hsphere", "pattern radius"),
                    Map.entry("//cyl", "pattern radius height"),
                    Map.entry("//hcyl", "pattern radius height"),
                    Map.entry("//pyramid", "pattern size"),
                    Map.entry("//hpyramid", "pattern size"),
                    Map.entry("//paste", ""),
                    Map.entry("//cut", ""));

    static JsonObject list() {
        return obj(
                "commands",
                formats,
                "max_blocks",
                WorldPlan.LIMIT,
                "selection",
                "Current WorldEdit selection. Structured tools also accept inclusive from/to.",
                "patterns",
                "Block IDs and weighted lists, e.g. 70%stone,30%oak_planks");
    }

    static Call parse(String input, WorldPlan plan) {
        String[] parts = input.strip().split("\\s+");
        var cmd = parts[0];
        check(formats.containsKey(cmd), "Unsupported command. See get_worldedit_commands");
        var format = formats.get(cmd);
        String[] keys = format.isEmpty() ? new String[0] : format.split(" ");
        check(
                parts.length == keys.length + 1 || (format.startsWith("[") && parts.length == 1),
                "Expected " + cmd + " " + format);
        var args = obj();
        for (int i = 1; i < parts.length; i++) {
            String k = keys[i - 1].replace("[", "").replace("]", "");
            if (Set.of("count", "distance", "iterations", "thickness", "radius", "height", "size")
                    .contains(k)) args.addProperty(k, Integer.parseInt(parts[i]));
            else args.addProperty(k, parts[i]);
        }
        String name =
                switch (cmd) {
                    case "//set" -> "set_blocks";
                    case "//replace" -> "replace_blocks";
                    case "//walls" -> "create_walls";
                    case "//faces", "//outline" -> "create_outline";
                    case "//sphere", "//hsphere" -> "create_sphere";
                    case "//cyl", "//hcyl" -> "create_cylinder";
                    case "//pyramid", "//hpyramid" -> "create_pyramid";
                    case "//paste" -> "paste_clipboard";
                    default -> cmd.substring(2) + "_region";
                };
        if (args.has("radius") || args.has("size") || cmd.equals("//paste")) {
            int[] p =
                    WorldBridge.xyz(
                            com.sk89q.worldedit.forge.ForgeAdapter.adapt(
                                    plan.player.blockPosition()));
            if (cmd.equals("//paste"))
                args.add("position", new com.google.gson.Gson().toJsonTree(p));
            else {
                args.add("center", new com.google.gson.Gson().toJsonTree(p));
                args.addProperty("hollow", cmd.startsWith("//h"));
            }
        }
        return new Call(name, args);
    }
}
