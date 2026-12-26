package io.finty.curvemeow.mcp.worldedit;

import static io.finty.curvemeow.mcp.Json.*;

import com.google.gson.*;
import com.sk89q.worldedit.*;
import com.sk89q.worldedit.extension.input.ParserContext;
import com.sk89q.worldedit.forge.ForgeAdapter;
import com.sk89q.worldedit.function.mask.*;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.convolution.*;
import com.sk89q.worldedit.regions.*;
import com.sk89q.worldedit.regions.selector.CuboidRegionSelector;
import com.sk89q.worldedit.world.block.BlockTypes;

import io.finty.curvemeow.mcp.*;

import net.minecraft.server.level.ServerPlayer;

import java.util.*;

public final class WorldBridge implements WorldPort {
    private WorldPlan pending;
    private long revision = -1;

    @Override
    public Collection<io.finty.curvemeow.mcp.model.Footprint> updates(ServerPlayer player) {
        var h = SharedHistory.get(player);
        if (revision == h.revision()) return null;
        revision = h.revision();
        return h.bindings();
    }

    @Override
    public void clear() {
        pending = null;
    }

    @Override
    public JsonObject call(ServerPlayer player, String name, JsonObject args) {
        try {
            var actor = ForgeAdapter.adaptPlayer(player);
            var session = WorldEdit.getInstance().getSessionManager().get(actor);
            check(actor.hasPermission("worldedit.region.set"), "WorldEdit permission required");
            if (name.equals("get_edit_history")) return SharedHistory.get(player).list();
            if (name.equals("undo") || name.equals("redo")) {
                var result =
                        SharedHistory.get(player)
                                .replay(
                                        player,
                                        name.equals("redo"),
                                        args.has("transaction_id")
                                                ? str(args, "transaction_id", null)
                                                : null);
                pending = null;
                return result;
            }
            if (name.equals("commit")) {
                var plan = pending;
                if (plan == null || !plan.id.equals(str(args, "preview_id", null)))
                    throw new ToolFailure(
                                    "PREVIEW_EXPIRED",
                                    "preview_id",
                                    "Expired WorldEdit preview",
                                    "Preview the operation again.")
                            .phase("commit");
                pending = null;
                return plan.commit(player);
            }
            var plan = new WorldPlan(player, actor.getWorld(), session);
            if (!Tools.worldBatchable(name) && !name.equals("execute_worldedit"))
                return action(plan, name, args);
            check(
                    session.getMask() == null,
                    "Clear the global WorldEdit mask first or pass a tool mask");
            int count = 1;
            if (name.equals("execute_worldedit")) {
                int index = 0;
                for (var item : args.getAsJsonArray("operations")) {
                    var sub = item.getAsJsonObject();
                    var tool = str(sub, "name", null);
                    var input = sub.getAsJsonObject("arguments");
                    try {
                        if (!Tools.worldBatchable(tool))
                            throw new ToolFailure(
                                    "NOT_BATCHABLE",
                                    "",
                                    "Not a world edit: " + tool,
                                    "Check world_batchable.");
                        Tools.validate(tool, input);
                        edit(plan, tool, input);
                    } catch (Exception failure) {
                        throw problem(failure).item(index, tool);
                    }
                    index++;
                }
                count = index;
            } else edit(plan, name, args);
            var summary = plan.summary(count);
            pending = plan;
            return summary;
        } catch (Exception failure) {
            throw problem(failure);
        }
    }

    private static ToolFailure problem(Exception failure) {
        if (failure instanceof ToolFailure f) return f;
        return new ToolFailure(
                "WORLDEDIT_ERROR",
                "",
                error(failure),
                "Check selection, loaded chunks, permissions and block limits.");
    }

    static BlockVector3 point(JsonElement value) {
        var v = value.getAsJsonArray();
        return BlockVector3.at(v.get(0).getAsInt(), v.get(1).getAsInt(), v.get(2).getAsInt());
    }

    static int[] xyz(BlockVector3 p) {
        return new int[] {p.getBlockX(), p.getBlockY(), p.getBlockZ()};
    }

    static void bounded(Region r) {
        long volume = 1;
        int[] min = xyz(r.getMinimumPoint()), max = xyz(r.getMaximumPoint());
        for (int i = 0; i < 3; i++) {
            volume *= 1L + max[i] - min[i];
            check(volume > 0 && volume <= WorldPlan.LIMIT, "Region budget exceeded");
        }
    }

    static Region region(WorldPlan plan, JsonObject a) throws WorldEditException {
        check(a.has("from") == a.has("to"), "Supply both from and to");
        Region region;
        if (a.has("from")) {
            var lo = point(a.get("from"));
            var hi = point(a.get("to"));
            plan.access(lo);
            plan.access(hi);
            region = new CuboidRegion(plan.world, lo, hi);
        } else region = plan.session.getSelection(plan.world).clone();
        bounded(region);
        return region;
    }

    static BlockVector3 direction(JsonObject a) {
        return switch (str(a, "direction", null)) {
            case "east" -> BlockVector3.UNIT_X;
            case "west" -> BlockVector3.UNIT_X.multiply(-1);
            case "up" -> BlockVector3.UNIT_Y;
            case "down" -> BlockVector3.UNIT_Y.multiply(-1);
            case "south" -> BlockVector3.UNIT_Z;
            default -> BlockVector3.UNIT_Z.multiply(-1);
        };
    }

    private static JsonObject action(WorldPlan plan, String name, JsonObject a) throws Exception {
        if (name.equals("get_worldedit_commands")) return Aliases.list();
        if (name.equals("set_selection_type")) {
            String type = str(a, "selection_type", null);
            var selector =
                    com.sk89q.worldedit.regions.selector.RegionSelectorType.valueOf(
                                    type.toUpperCase(Locale.ROOT))
                            .createSelector();
            plan.session.setRegionSelector(plan.world, selector);
            plan.session.dispatchCUISelection(ForgeAdapter.adaptPlayer(plan.player));
            return obj("selection_type", type);
        }
        if (name.endsWith("_clipboard")
                || name.endsWith("_schematic")
                || name.equals("list_schematics")
                || name.equals("copy_region")) return Clips.action(plan, name, a);
        var region = region(plan, a);
        if (name.equals("count_blocks") || name.equals("get_block_distribution")) {
            var counts = new TreeMap<String, Integer>();
            Mask match = mask(context(plan), a);
            int total = 0;
            for (var p : region)
                if (match.test(p)) {
                    counts.merge(plan.getBlock(p).getBlockType().getId(), 1, Integer::sum);
                    total++;
                }
            return obj("count", total, "blocks", counts);
        }
        if (!name.equals("get_region_info")) {
            check(region instanceof CuboidRegion, "Use a cuboid selection");
            if (!name.equals("select_region")) {
                var offset = direction(a).multiply(a.get("distance").getAsInt());
                switch (name) {
                    case "expand_region" -> region.expand(offset);
                    case "contract_region" -> region.contract(offset);
                    case "shift_region" -> region.shift(offset);
                    default -> throw new IllegalArgumentException("Unknown selection operation");
                }
            }
            bounded(region);
            plan.access(region.getMinimumPoint());
            plan.access(region.getMaximumPoint());
            plan.session.setRegionSelector(
                    plan.world,
                    new CuboidRegionSelector(
                            plan.world, region.getMinimumPoint(), region.getMaximumPoint()));
            plan.session.dispatchCUISelection(ForgeAdapter.adaptPlayer(plan.player));
        }
        return obj(
                "from",
                xyz(region.getMinimumPoint()),
                "to",
                xyz(region.getMaximumPoint()),
                "volume",
                region.getVolume(),
                "type",
                region.getClass().getSimpleName());
    }

    private static ParserContext context(WorldPlan plan) {
        var context = new ParserContext();
        context.setWorld(plan);
        context.setExtent(plan);
        context.setActor(ForgeAdapter.adaptPlayer(plan.player));
        context.setSession(plan.session);
        context.setRestricted(true);
        return context;
    }

    private static String expression(JsonObject a, String key) {
        var value = str(a, key, null);
        check(
                value.matches("[a-zA-Z0-9_.,:%!#=+\\[\\]/-]+") && !value.startsWith("="),
                "Use block IDs, block states, masks or weighted patterns");
        return value;
    }

    private static Mask mask(ParserContext context, JsonObject a) throws WorldEditException {
        if (!a.has("mask")) return Masks.alwaysTrue();
        return WorldEdit.getInstance()
                .getMaskFactory()
                .parseFromInput(expression(a, "mask"), context);
    }

    private static void edit(WorldPlan plan, String name, JsonObject a) throws Exception {
        if (name.equals("execute_worldedit_command")) {
            var parsed = Aliases.parse(str(a, "command", null), plan);
            Tools.validate(parsed.name(), parsed.args());
            edit(plan, parsed.name(), parsed.args());
            return;
        }
        var we = WorldEdit.getInstance();
        var context = context(plan);
        var pattern =
                a.has("pattern")
                        ? we.getPatternFactory().parseFromInput(expression(a, "pattern"), context)
                        : BlockTypes.AIR.getDefaultState();
        var mask = mask(context, a);
        boolean filled = !flag(a, "hollow", false);
        try (var session = we.newEditSessionBuilder().world(plan).maxBlocks(plan.limit).build()) {
            session.setReorderMode(EditSession.ReorderMode.NONE);
            // A deferred chunk flush would overwrite model metadata staged by clipboard pastes.
            session.setBatchingChunks(false);
            if (a.has("mask")) session.setMask(mask);
            switch (name) {
                case "set_blocks", "replace_blocks", "clear_region" ->
                        session.setBlocks(region(plan, a), pattern);
                case "create_walls" -> session.makeWalls(region(plan, a), pattern);
                case "create_outline" -> session.makeFaces(region(plan, a), pattern);
                case "hollow_region" ->
                        session.hollowOutRegion(
                                region(plan, a), integer(a, "thickness", 1, 1, 64), pattern);
                case "overlay_region" -> session.overlayCuboidBlocks(region(plan, a), pattern);
                case "naturalize_region" -> session.naturalizeCuboidBlocks(region(plan, a));
                case "smooth_region" -> {
                    var r = region(plan, a);
                    check(r instanceof CuboidRegion, "Smoothing requires a cuboid");
                    new HeightMap(session, r, null)
                            .applyFilter(
                                    new HeightMapFilter(new GaussianKernel(5, 1.0)),
                                    integer(a, "iterations", 1, 1, 8));
                }
                case "create_cylinder" ->
                        session.makeCylinder(
                                point(a.get("center")),
                                pattern,
                                a.get("radius").getAsDouble(),
                                a.get("height").getAsInt(),
                                filled);
                case "create_sphere" -> {
                    var center = point(a.get("center"));
                    var radius = a.get("radius");
                    if (radius.isJsonArray()) {
                        var r = point(radius);
                        session.makeSphere(
                                center,
                                pattern,
                                r.getBlockX(),
                                r.getBlockY(),
                                r.getBlockZ(),
                                filled);
                    } else session.makeSphere(center, pattern, radius.getAsDouble(), filled);
                }
                case "generate_shape" -> {
                    String expression = str(a, "expression", null);
                    check(
                            expression.matches("[0-9xyz. +*/^%()<>!=&|-]+")
                                    && !expression.contains("++")
                                    && !expression.contains("--"),
                            "Use arithmetic and comparisons on x,y,z");
                    var r = region(plan, a);
                    var unit =
                            r.getMaximumPoint()
                                    .subtract(r.getMinimumPoint())
                                    .toVector3()
                                    .multiply(0.5);
                    session.makeShape(
                            r,
                            r.getCenter(),
                            unit.getMaximum(com.sk89q.worldedit.math.Vector3.ONE),
                            pattern,
                            expression,
                            !filled,
                            50);
                }
                case "create_pyramid" ->
                        session.makePyramid(
                                point(a.get("center")), pattern, a.get("size").getAsInt(), filled);
                case "create_line", "create_curve" -> {
                    var nodes = new ArrayList<BlockVector3>();
                    if (name.equals("create_line")) {
                        nodes.add(point(a.get("from")));
                        nodes.add(point(a.get("to")));
                    } else for (var p : a.getAsJsonArray("points")) nodes.add(point(p));
                    int radius = integer(a, "radius", 0, 0, 64);
                    double length = 1;
                    for (int i = 1; i < nodes.size(); i++)
                        length += nodes.get(i).toVector3().distance(nodes.get(i - 1).toVector3());
                    check(
                            length * Math.pow(2 * radius + 1, 3) < WorldPlan.LIMIT * 4,
                            "Line budget exceeded");
                    if (name.equals("create_line"))
                        session.drawLine(pattern, nodes, radius, filled);
                    else session.drawSpline(pattern, nodes, 0, 0, 0, 10, radius, filled);
                }
                default -> Clips.edit(plan, session, name, a);
            }
        }
    }
}
