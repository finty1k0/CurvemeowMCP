package io.finty.curvemeow.mcp.worldedit;

import static io.finty.curvemeow.mcp.Json.*;

import com.google.gson.JsonObject;
import com.sk89q.worldedit.*;
import com.sk89q.worldedit.forge.ForgeAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.util.SideEffectSet;
import com.sk89q.worldedit.world.*;
import com.sk89q.worldedit.world.block.*;

import io.finty.curvemeow.forge.CellVersion;
import io.finty.curvemeow.mcp.ToolFailure;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** A sparse in-memory World. Even direct WorldEdit world writes during planning land here. */
final class WorldPlan extends NullWorld {
    static final int LIMIT = io.finty.curvemeow.mcp.WorldTools.MAX_BLOCKS;
    final String id = "we-" + UUID.randomUUID();
    final ServerPlayer player;
    final World world;
    final LocalSession session;
    final int limit;
    final Map<BlockVector3, BaseBlock> before = new LinkedHashMap<>();
    final Map<BlockVector3, BaseBlock> writes = new LinkedHashMap<>();
    final Map<BlockVector3, ModelData> models = new HashMap<>();
    final Map<BlockVector3, CellVersion> revisions = new HashMap<>();
    ClipboardHolder cut;
    private int visits;

    WorldPlan(ServerPlayer player, World world, LocalSession session) {
        this.player = player;
        this.world = world;
        this.session = session;
        int max = session.getBlockChangeLimit();
        limit = max < 0 ? LIMIT : Math.min(max, LIMIT);
    }

    static BlockPos pos(BlockVector3 p) {
        return new BlockPos(p.getBlockX(), p.getBlockY(), p.getBlockZ());
    }

    @Override
    public int getMinY() {
        return world.getMinY();
    }

    @Override
    public int getMaxY() {
        return world.getMaxY();
    }

    @Override
    public BlockState getBlock(BlockVector3 p) {
        return getFullBlock(p).toImmutableState();
    }

    void access(BlockVector3 p) {
        var l = player.serverLevel();
        var q = pos(p);
        check(
                l.isInWorldBounds(q)
                        && l.getWorldBorder().isWithinBounds(q)
                        && l.hasChunkAt(q)
                        && l.mayInteract(player, q),
                "Outside loaded editable world at " + p);
    }

    private BaseBlock read(BlockVector3 p) {
        access(p);
        check(before.size() < LIMIT * 4, "Read budget exceeded");
        revisions.put(p, CellVersion.at(player.serverLevel(), pos(p)));
        return world.getFullBlock(p);
    }

    @Override
    public BaseBlock getFullBlock(BlockVector3 p) {
        check(++visits < LIMIT * 64, "Operation budget exceeded");
        var changed = writes.get(p);
        return changed != null ? changed : before.computeIfAbsent(p, this::read);
    }

    @Override
    public <B extends BlockStateHolder<B>> boolean setBlock(
            BlockVector3 p, B block, SideEffectSet effects) {
        var old = getFullBlock(p);
        var next = block.toBaseBlock();
        if (next.equals(old) && model(p) == null) return false;
        var l = player.serverLevel();
        var q = pos(p);
        check(
                !old.hasNbtData()
                        && !next.hasNbtData()
                        && !l.getBlockState(q).hasBlockEntity()
                        && !ForgeAdapter.adapt(next.toImmutableState()).hasBlockEntity(),
                "Block entity at " + p);
        stage(p, next, null);
        return true;
    }

    ModelData model(BlockVector3 p) {
        return writes.containsKey(p) ? models.get(p) : ModelData.read(player.serverLevel(), p);
    }

    void stage(BlockVector3 p, BaseBlock next, ModelData model) {
        if (next.equals(before.get(p))
                && Objects.equals(ModelData.read(player.serverLevel(), p), model)) {
            writes.remove(p);
            models.remove(p);
        } else {
            writes.put(p, next);
            models.put(p, model);
        }
        check(writes.size() <= limit, "WorldEdit change budget exceeded");
    }

    JsonObject summary(int count) {
        ModelData.detachPartial(models);
        var removed = new ArrayList<int[]>();
        var groups = new HashSet<UUID>();
        for (var p : writes.keySet()) {
            var previous = ModelData.read(player.serverLevel(), p);
            if (previous == null) continue;
            removed.add(WorldBridge.xyz(p));
            if (previous.group() != null && groups.add(previous.group().id())) {
                for (var q :
                        io.finty.curvemeow.server.BatchEdits.members(
                                player.serverLevel(), previous.group().id()))
                    check(writes.containsKey(ForgeAdapter.adapt(q)), "Edit the whole model group");
            }
        }
        var types = new TreeMap<String, Integer>();
        writes.values().forEach(b -> types.merge(b.getBlockType().getId(), 1, Integer::sum));
        return obj(
                "engine",
                "worldedit",
                "replace_models",
                removed,
                "placed_models",
                models.values().stream().filter(Objects::nonNull).count(),
                "preview_id",
                id,
                "can_commit",
                !writes.isEmpty(),
                "changes",
                writes.size(),
                "operations",
                count,
                "read",
                before.size(),
                "blocks",
                types,
                "conflicts",
                List.of());
    }

    private void write(Map<BlockVector3, BaseBlock> data, EditSession edit)
            throws WorldEditException {
        edit.setReorderMode(EditSession.ReorderMode.NONE);
        edit.setSideEffectApplier(SideEffectSet.none());
        for (var p : writes.keySet()) edit.setBlock(p, data.get(p));
    }

    private EditSession edit() {
        return WorldEdit.getInstance()
                .newEditSessionBuilder()
                .world(world)
                .actor(ForgeAdapter.adaptPlayer(player))
                .maxBlocks(limit)
                .build();
    }

    JsonObject commit(ServerPlayer actor) throws WorldEditException {
        check(actor == player && !writes.isEmpty(), "Empty or expired world edit");
        check(
                session.getBlockChangeLimit() < 0 || writes.size() <= session.getBlockChangeLimit(),
                "WorldEdit limit changed");
        for (var e : before.entrySet()) {
            var p = e.getKey();
            access(p);
            if (!world.getFullBlock(p).equals(e.getValue())
                    || !CellVersion.at(player.serverLevel(), pos(p)).equals(revisions.get(p)))
                throw new ToolFailure(
                                "WORLD_CONFLICT",
                                "preview_id",
                                "World changed at " + p,
                                "Preview the operation again.")
                        .phase("commit");
        }
        var real = edit();
        var trace = EditRecord.of(real);
        check(trace != null, "WorldEdit tracking unavailable");
        trace.stage(models);
        try {
            try (real) {
                write(writes, real);
            }
            for (var e : writes.entrySet())
                check(
                        world.getFullBlock(e.getKey()).equals(e.getValue()),
                        "Placement failed at " + e.getKey());
        } catch (Exception failure) {
            try (var reverse = edit()) {
                write(before, reverse);
            } catch (Exception rollback) {
                failure.addSuppressed(rollback);
            }
            trace.restore(false);
            throw failure;
        }
        session.remember(real);
        if (cut != null) session.setClipboard(cut);
        return obj("engine", "worldedit", "committed", writes.size(), "world_saved", false);
    }
}
