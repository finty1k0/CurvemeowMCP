package io.finty.curvemeow.mcp.worldedit;

import static io.finty.curvemeow.mcp.Json.*;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.extent.*;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.forge.ForgeAdapter;
import com.sk89q.worldedit.forge.ForgeWorld;
import com.sk89q.worldedit.history.change.BlockChange;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.transform.Transform;
import com.sk89q.worldedit.world.block.BaseBlock;

import io.finty.curvemeow.server.BatchEdits;
import io.finty.curvemeow.server.EditSnapshot;
import io.finty.curvemeow.templates.Mpd.Group;

import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** One companion per native edit, kept exactly as long as its WorldEdit history entry. */
public final class EditRecord {
    public interface Tracked {
        EditRecord cmcp$record();
    }

    private final ForgeWorld world;
    private final Map<BlockVector3, ModelData> before = new HashMap<>();
    private final Map<BlockVector3, ModelData> incoming = new HashMap<>();
    private final Map<BlockVector3, ModelData> after = new HashMap<>();
    private final Map<BlockVector3, BaseBlock> results = new HashMap<>();
    private final Map<BlockVector3, BaseBlock> originals = new HashMap<>();
    private final Set<BlockVector3> captured = new HashSet<>();
    private List<EditSnapshot> links = new ArrayList<>();
    private LocalSession pending;
    private boolean recorded, mcp;
    private final Set<UUID> groups = new HashSet<>();
    private boolean closed;

    public static EditRecord open(EditSession session) {
        if (!io.finty.curvemeow.mcp.Tools.worldTool("execute_worldedit")) return null;
        if (!(session.getWorld() instanceof ForgeWorld world)) return null;
        var server = world.getWorld().getServer();
        if (!server.isSameThread() || server.isPublished() || server.isDedicatedServer())
            return null;
        return new EditRecord(world);
    }

    private EditRecord(ForgeWorld world) {
        this.world = world;
    }

    public static EditRecord of(EditSession session) {
        return ((Tracked) (Object) session).cmcp$record();
    }

    /** Capture before vanilla replacement triggers Curvemeow's chunk cleanup. */
    public void touch(BlockVector3 p) {
        if (closed || before.containsKey(p)) return;
        var level = world.getWorld();
        if (!level.hasChunkAt(WorldPlan.pos(p))) return;
        snapshot(SharedHistory.owner(level), p, links);
        var value = ModelData.read(level, p);
        if (value == null) return;
        before.put(p, value);
        var group = value.group();
        if (group != null && groups.add(group.id())) {
            for (var q : BatchEdits.members(level, group.id())) {
                check(level.hasChunkAt(q), "Load all members of the model group");
                var member = ForgeAdapter.adapt(q);
                before.put(member, ModelData.read(level, member));
            }
        }
    }

    void stage(Map<BlockVector3, ModelData> models) {
        mcp = true;
        incoming.putAll(models);
    }

    private void snapshot(ServerPlayer player, BlockVector3 p, List<EditSnapshot> saved) {
        if (player == null || captured.contains(p)) return;
        var q = WorldPlan.pos(p);
        if (!SharedHistory.get(player).watches(q)) return;
        var level = player.serverLevel();
        var group = io.finty.curvemeow.forge.Cells.of(level).group(q);
        var targets = group == null ? Set.of(q) : BatchEdits.members(level, group.id());
        try {
            saved.add(EditSnapshot.capture(player, targets));
            for (var target : targets) captured.add(ForgeAdapter.adapt(target));
        } catch (IllegalArgumentException ignored) {
            // Some WorldEdit blocks cannot carry a core snapshot. Their history stays independent.
        }
    }

    List<EditSnapshot> capture(ServerPlayer player) {
        var saved = new ArrayList<EditSnapshot>();
        captured.clear();
        for (var p : results.keySet()) snapshot(player, p, saved);
        for (var p : before.keySet()) snapshot(player, p, saved);
        captured.clear();
        return saved;
    }

    List<EditSnapshot> exchange(List<EditSnapshot> saved) {
        var old = links;
        links = saved;
        return old;
    }

    void validate(boolean redo) {
        var level = world.getWorld();
        var blocks = redo ? originals : results;
        var models = redo ? before : after;
        blocks.forEach(
                (p, block) -> {
                    check(
                            level.hasChunkAt(WorldPlan.pos(p))
                                    && world.getFullBlock(p).equals(block)
                                    && Objects.equals(ModelData.read(level, p), models.get(p)),
                            "World changed at " + p);
                });
        models.forEach(
                (p, m) ->
                        check(
                                level.hasChunkAt(WorldPlan.pos(p))
                                        && Objects.equals(ModelData.read(level, p), m),
                                "Group changed at " + p));
    }

    // Commands remember before close; the MCP writer remembers after checking the flushed world.
    public void remember(LocalSession owner, EditSession edit) {
        if (recorded) return;
        if (!closed) {
            pending = owner;
            return;
        }
        recorded = true;
        pending = null;
        SharedHistory.remember(owner, edit, mcp);
    }

    public void finish(EditSession session) {
        if (closed) return;
        closed = true;
        var level = world.getWorld();
        // BlockOptimizedHistory synthesizes both fields from one side of the change.
        // Only its backward iterator carries the original blocks.
        var it = session.getChangeSet().backwardIterator();
        while (it.hasNext()) {
            if (!(it.next() instanceof BlockChange change)) continue;
            var p = change.getPosition();
            originals.put(p, change.getPrevious());
            results.put(p, world.getFullBlock(p));
        }
        // Reading the source of a copy must never make it an undo target.
        var affectedGroups = new HashSet<UUID>();
        for (var p : results.keySet()) {
            var previous = before.get(p);
            if (previous != null && previous.group() != null)
                affectedGroups.add(previous.group().id());
        }
        before.entrySet()
                .removeIf(
                        e ->
                                !results.containsKey(e.getKey())
                                        && (e.getValue() == null
                                                || e.getValue().group() == null
                                                || !affectedGroups.contains(
                                                        e.getValue().group().id())));
        after.putAll(before);
        links.removeIf(
                snapshot ->
                        snapshot.cells().keySet().stream()
                                .map(ForgeAdapter::adapt)
                                .noneMatch(p -> results.containsKey(p) || before.containsKey(p)));
        for (var p : results.keySet()) {
            if (!incoming.containsKey(p) && !before.containsKey(p)) continue;
            var placed = incoming.get(p);
            if (placed != null && !level.getBlockState(WorldPlan.pos(p)).is(placed.block()))
                placed = null;
            after.put(p, placed);
            before.putIfAbsent(p, null);
        }
        incoming.clear();
        ModelData.detachPartial(after);
        ModelData.publish(level, after);
        captured.clear();
        if (pending != null) remember(pending, session);
    }

    public void restore(boolean redo) {
        ModelData.publish(world.getWorld(), redo ? after : before);
    }

    private static Extent unwrap(Extent e) {
        while (e instanceof AbstractDelegateExtent wrapper) e = wrapper.getExtent();
        return e;
    }

    public static void copy(
            Extent source,
            Extent destination,
            BlockVector3 from,
            BlockVector3 to,
            Transform transform,
            BlockVector3 p,
            Map<UUID, Group> bindings) {
        var src = unwrap(source);
        var dest = unwrap(destination);
        ModelData model;
        if (src instanceof Clipboard c) model = ModelData.load(c, p);
        else if (src instanceof EditSession edit && of(edit) != null) {
            var trace = of(edit);
            trace.touch(p);
            model = trace.before.get(p);
        } else return;
        if (model == null) return;
        var target = transform.apply(p.subtract(from).toVector3()).toBlockPoint().add(to);
        var next = model.copy(transform, bindings);
        if (dest instanceof Clipboard clip) ModelData.store(clip, target, next);
        else if (dest instanceof EditSession edit && of(edit) != null)
            of(edit).incoming.put(target, next);
    }
}
