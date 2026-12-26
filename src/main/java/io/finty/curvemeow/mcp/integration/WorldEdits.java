package io.finty.curvemeow.mcp.integration;

import static io.finty.curvemeow.mcp.Json.*;

import io.finty.curvemeow.forge.*;
import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.compiler.Partition.Piece;
import io.finty.curvemeow.mcp.model.*;
import io.finty.curvemeow.server.BatchEdits;
import io.finty.curvemeow.server.BatchEdits.Snapshot;
import io.finty.curvemeow.server.BatchEdits.State;
import io.finty.curvemeow.templates.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.Blocks;

import java.util.*;

/** Convert draft pieces and saved group revisions into a core-owned transaction. */
public final class WorldEdits {
    public record Plan(
            String id,
            BatchEdits.Plan batch,
            UUID group,
            List<V> removals,
            List<String> conflicts) {}

    public record Result(int count, Footprint binding) {}

    private final BatchEdits api = new BatchEdits();

    private static void previous(
            ServerPlayer player, Footprint saved, Map<BlockPos, Snapshot> before) {
        if (saved == null) return;
        for (var member : saved.members()) {
            var pos = WorldQueries.pos(member.position());
            Snapshot snap = BatchEdits.read(player, pos);
            var g = snap.state().group();
            check(
                    g != null
                            && g.id().equals(saved.id())
                            && snap.stamp().revision() == member.revision()
                            && snap.stamp().block().equals(member.block()),
                    "Group member changed at " + pos.toShortString());
            before.put(pos, snap);
        }
        check(
                BatchEdits.members(player.serverLevel(), saved.id()).equals(before.keySet()),
                "Group membership changed since project save");
    }

    public static boolean allowed(String block) {
        var id = ResourceLocation.tryParse(block);
        return id != null
                && BuiltInRegistries.BLOCK.containsKey(id)
                && Materials.allowed(BuiltInRegistries.BLOCK.get(id));
    }

    private static State target(Piece piece, Mpd.Group group) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(piece.material()));
        check(Materials.allowed(block), "Unsupported material " + piece.material());
        return new State(block.defaultBlockState(), piece.design(), group);
    }

    public Plan preview(ServerPlayer player, Workspace w, Map<V, Piece> parts) {
        var before = new LinkedHashMap<BlockPos, Snapshot>();
        var after = new LinkedHashMap<BlockPos, State>();
        String dim = WorldQueries.dim(player.serverLevel());
        var conflicts = new ArrayList<String>();
        var removals = new ArrayList<V>();
        Footprint saved = w.binding();
        UUID id = saved == null ? null : saved.id();
        try {
            previous(player, saved, before);
            boolean detach = !w.grouped() && !before.isEmpty();
            Mpd.Group group =
                    w.grouped() && !parts.isEmpty() ? new Mpd.Group(id, parts.size()) : null;
            Set<V> targets = new TreeSet<>();
            for (var entry : parts.entrySet()) {
                var point = w.origin.plus(entry.getKey());
                targets.add(point);
                var p = WorldQueries.pos(point);
                boolean owned = before.containsKey(p);
                var snap = before.computeIfAbsent(p, k -> BatchEdits.read(player, k));
                State prior = snap.state();
                var desired = target(entry.getValue(), group);
                check(owned || prior.group() == null, "Already grouped at " + p.toShortString());
                check(
                        owned
                                || prior.block().is(Blocks.AIR)
                                || prior.block().equals(desired.block()),
                        "Occupied by another material at " + p.toShortString());
                check(
                        !detach || owned && prior.grouped(null).equals(desired),
                        "Ungroup the unchanged draft separately");
                if (!desired.equals(prior)) after.put(p, desired);
            }
            if (saved != null) {
                var obsolete = saved.obsolete(targets);
                check(!detach || obsolete.isEmpty(), "Ungroup the unchanged draft separately");
                for (var point : obsolete) {
                    removals.add(point);
                    after.put(
                            WorldQueries.pos(point),
                            new State(Blocks.AIR.defaultBlockState(), null, null));
                }
            }
            BatchEdits.validate(player, new BatchEdits.Plan(dim, player.getUUID(), before, after));
        } catch (IllegalArgumentException ex) {
            conflicts.add(error(ex));
        }
        return new Plan(
                UUID.randomUUID().toString(),
                new BatchEdits.Plan(dim, player.getUUID(), before, after),
                id,
                List.copyOf(removals),
                List.copyOf(conflicts));
    }

    private static Result result(BatchEdits.Result result) {
        if (result.group() == null) return new Result(result.count(), null);
        var members =
                result.members().stream()
                        .map(
                                t ->
                                        new Footprint.Member(
                                                Coordinates.v(t.pos()), t.revision(), t.block()))
                        .toList();
        return new Result(result.count(), new Footprint(result.group(), members));
    }

    public Result commit(ServerPlayer player, Plan plan, String id) {
        check(plan != null && plan.id.equals(id), "Preview expired. Use refresh_preview");
        if (!plan.conflicts.isEmpty())
            throw new IllegalArgumentException("Resolve then refresh: " + plan.conflicts.get(0));
        return result(api.commitTracked(player, plan.batch, plan.group));
    }

    public Result undo(ServerPlayer player) {
        return result(api.undoTracked(player));
    }
}
