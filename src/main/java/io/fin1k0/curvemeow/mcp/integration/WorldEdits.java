package io.fin1k0.curvemeow.mcp.integration;

import static io.fin1k0.curvemeow.mcp.Json.*;

import io.fin1k0.curvemeow.forge.*;
import io.fin1k0.curvemeow.geometry.*;
import io.fin1k0.curvemeow.mcp.compiler.Partition.Piece;
import io.fin1k0.curvemeow.mcp.model.*;
import io.fin1k0.curvemeow.server.BatchEdits;
import io.fin1k0.curvemeow.server.BatchEdits.Snapshot;
import io.fin1k0.curvemeow.server.BatchEdits.State;
import io.fin1k0.curvemeow.templates.*;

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

    private record Binding(UUID id) {}

    private final Deque<Binding> history = new ArrayDeque<>();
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
                            && snap.version().revision() == member.revision()
                            && snap.version().block().equals(member.block()),
                    "Group member changed at " + pos.toShortString());
            before.put(pos, snap);
        }
        check(
                BatchEdits.members(player.serverLevel(), saved.id()).equals(before.keySet()),
                "Group membership changed since project save");
    }

    private static State target(Piece piece, Mpd.Group group) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(piece.material()));
        check(Cells.allowed(block), "Unsupported material " + piece.material());
        return new State(
                block.defaultBlockState(),
                piece.mesh() == Mesh.CUBE ? Design.CUBE : new Design(piece.form(), List.of()),
                group);
    }

    public Plan preview(ServerPlayer player, Workspace w, Map<V, Piece> parts) {
        var before = new LinkedHashMap<BlockPos, Snapshot>();
        var after = new LinkedHashMap<BlockPos, State>();
        String dim = WorldQueries.dim(player.serverLevel());
        var conflicts = new ArrayList<String>();
        var removals = new ArrayList<V>();
        Footprint saved = w.binding;
        UUID id = saved == null ? null : saved.id();
        try {
            previous(player, saved, before);
            boolean detach = !w.grouped && !before.isEmpty();
            Mpd.Group group =
                    w.grouped && !parts.isEmpty() ? new Mpd.Group(id, parts.size()) : null;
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

    private static Result result(ServerPlayer player, int count, UUID id) {
        if (id == null) return new Result(count, null);
        var level = player.serverLevel();
        var members =
                WorldStorage.store(level).members(WorldQueries.dim(level), id).entrySet().stream()
                        .map(
                                e ->
                                        new Footprint.Member(
                                                e.getKey(),
                                                e.getValue().revision(),
                                                e.getValue().block()))
                        .toList();
        return new Result(count, new Footprint(id, members));
    }

    public Result commit(ServerPlayer player, Plan plan, String id) {
        check(plan != null && plan.id.equals(id), "Preview expired. Use workspace.preview");
        if (!plan.conflicts.isEmpty())
            throw new IllegalArgumentException("Resolve then refresh: " + plan.conflicts.get(0));
        int count = api.commit(player, plan.batch);
        history.push(new Binding(plan.group));
        if (history.size() > 8) history.removeLast();
        return result(player, count, plan.group);
    }

    public Result undo(ServerPlayer player) {
        int count = api.undo(player);
        return result(player, count, history.pop().id);
    }
}
