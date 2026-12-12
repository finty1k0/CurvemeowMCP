package io.fin1k0.curvemeow.mcp.integration;

import static io.fin1k0.curvemeow.mcp.Json.*;

import io.fin1k0.curvemeow.forge.*;
import io.fin1k0.curvemeow.geometry.*;
import io.fin1k0.curvemeow.mcp.compiler.Partition.Piece;
import io.fin1k0.curvemeow.server.WorldSync;
import io.fin1k0.curvemeow.sync.Wire.Target;
import io.fin1k0.curvemeow.templates.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** Only the integrated server thread reads, validates and publishes block state. */
public final class WorldEdits {
    private record State(BlockState block, Design design) {}

    private record Snapshot(State state, Target version) {}

    public record Plan(
            String id,
            Map<BlockPos, Snapshot> before,
            Map<BlockPos, State> after,
            List<String> conflicts) {}

    private record History(
            Map<BlockPos, Snapshot> expected,
            Map<BlockPos, State> restore,
            Map<BlockPos, Snapshot> original) {}

    private final Deque<History> history = new ArrayDeque<>();

    private static Snapshot read(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        check(
                level.hasChunkAt(pos)
                        && level.isInWorldBounds(pos)
                        && level.getWorldBorder().isWithinBounds(pos),
                "Unloaded or out of bounds");
        check(
                player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 144
                        && level.mayInteract(player, pos),
                "Restricted or beyond 12 blocks");
        Target t = Target.at(level, pos);
        check(t.epoch() != 0, "Chunk is not ready");
        return new Snapshot(
                new State(level.getBlockState(pos), WorldQueries.current(level, pos)), t);
    }

    private static void collisions(ServerLevel level, BlockPos pos, State next) {
        if (next.block.isAir()) return;
        var hull = Cells.hull(next.design.shape().mesh());
        for (var entity :
                level.getEntities(
                        (net.minecraft.world.entity.Entity) null,
                        new AABB(pos),
                        e -> e.isAlive() && !e.isSpectator() && !e.noPhysics)) {
            check(
                    !hull.overlaps(Cells.box(entity.getBoundingBox()).move(Cells.v(pos).mul(-1))),
                    "Entity overlap at " + pos.toShortString());
        }
    }

    private static int bytes(Design design) {
        if (design == Design.CUBE) return 0;
        return Mpd.template(design, !design.history().isEmpty()).length();
    }

    public Plan preview(ServerPlayer player, V origin, Map<V, Piece> parts) {
        var before = new LinkedHashMap<BlockPos, Snapshot>();
        var after = new LinkedHashMap<BlockPos, State>();
        List<String> conflicts = new ArrayList<>();
        int cost = 0;
        for (var entry : parts.entrySet()) {
            var pos = WorldQueries.pos(origin.plus(entry.getKey()));
            Piece piece = entry.getValue();
            try {
                var snap = read(player, pos);
                Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(piece.material()));
                check(Cells.allowed(b), "Unsupported material " + piece.material());
                check(
                        snap.state.block.is(Blocks.AIR) || snap.state.block.is(b),
                        "Occupied by another material");
                Design design =
                        piece.mesh() == Mesh.CUBE
                                ? Design.CUBE
                                : new Design(piece.form(), List.of());
                var state = new State(b.defaultBlockState(), design);
                before.put(pos, snap);
                if (state.equals(snap.state)) continue;
                collisions(player.serverLevel(), pos, state);
                cost += bytes(design) + bytes(snap.state.design);
                after.put(pos, state);
            } catch (IllegalArgumentException e) {
                conflicts.add(pos.toShortString() + " / " + error(e));
            }
        }
        if (cost > 8 << 20) conflicts.add("Batch exceeds 8 MiB");
        return new Plan(UUID.randomUUID().toString(), before, after, List.copyOf(conflicts));
    }

    public int commit(ServerPlayer player, Plan plan, String id) {
        check(plan != null && plan.id.equals(id), "Preview expired. Use workspace.preview");
        if (!plan.conflicts.isEmpty())
            throw new IllegalArgumentException("Resolve then refresh: " + plan.conflicts.get(0));
        check(!plan.after.isEmpty(), "Nothing to change");
        var saved = apply(player, plan.before, plan.after);
        history.push(saved);
        if (history.size() > 8) history.removeLast();
        return saved.expected.size();
    }

    public int undo(ServerPlayer player) {
        check(!history.isEmpty(), "No world commit in this session");
        History h = history.peek();
        var restored = apply(player, h.expected, h.restore);
        history.pop();
        // Only rebase an older snapshot if the entire restored state matches.
        for (var item : restored.expected.entrySet()) {
            for (History older : history) {
                Snapshot previous = older.expected.get(item.getKey());
                if (previous == null) continue;
                if (previous.equals(h.original.get(item.getKey())))
                    older.expected.put(item.getKey(), item.getValue());
                break;
            }
        }
        return restored.expected.size();
    }

    private static History apply(
            ServerPlayer player, Map<BlockPos, Snapshot> before, Map<BlockPos, State> after) {
        ServerLevel level = player.serverLevel();
        var restore = new LinkedHashMap<BlockPos, State>();
        before.forEach(
                (p, s) -> {
                    check(
                            read(player, p).equals(s),
                            "World changed at " + p.toShortString() + ". Refresh preview");
                    if (!after.containsKey(p)) return;
                    collisions(level, p, after.get(p));
                    WorldStorage.store(level).region(WorldStorage.region(level, p));
                    restore.put(p, s.state);
                });
        try {
            publish(level, after);
        } catch (RuntimeException failure) {
            try {
                publish(level, restore);
            } catch (RuntimeException rollback) {
                failure.addSuppressed(rollback);
            }
            throw failure;
        }
        var expected = new LinkedHashMap<BlockPos, Snapshot>();
        after.forEach((p, state) -> expected.put(p, new Snapshot(state, Target.at(level, p))));
        return new History(expected, restore, before);
    }

    private static void publish(ServerLevel level, Map<BlockPos, State> next) {
        var updates = new LinkedHashMap<BlockPos, Cells.Cell>();
        for (var e : next.entrySet()) {
            BlockPos p = e.getKey();
            State s = e.getValue();
            if (!level.getBlockState(p).equals(s.block))
                check(
                        level.setBlock(p, s.block, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE),
                        "Could not place " + p);
            check(level.getBlockState(p).equals(s.block), "Block changed at " + p);
            updates.put(
                    p,
                    s.design.equals(Design.CUBE)
                            ? null
                            : new Cells.Cell(
                                    s.block.getBlock(), s.design, Cells.of(level).revision(p) + 1));
        }
        WorldSync.publish(level, updates);
        next.forEach((p, s) -> level.updateNeighborsAt(p, s.block.getBlock()));
    }
}
