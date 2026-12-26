package io.finty.curvemeow.mcp.worldedit;

import static io.finty.curvemeow.mcp.Json.*;

import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.Vector3;
import com.sk89q.worldedit.math.transform.Transform;

import io.finty.curvemeow.forge.Cells;
import io.finty.curvemeow.geometry.V;
import io.finty.curvemeow.server.WorldSync;
import io.finty.curvemeow.templates.Design;
import io.finty.curvemeow.templates.Mpd.Group;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

import java.util.*;

/** The in-memory companion to a clipboard. Unmodified group members carry a cube design. */
record ModelData(Block block, Design design, Group group) {
    private static final Map<Clipboard, Map<BlockVector3, ModelData>> clips =
            Collections.synchronizedMap(new WeakHashMap<>());

    static ModelData read(ServerLevel level, BlockVector3 p) {
        var q = WorldPlan.pos(p);
        var cells = Cells.of(level);
        var group = cells.group(q);
        var cell = cells.at(q);
        if (cell == null && group == null) return null;
        return new ModelData(
                level.getBlockState(q).getBlock(),
                cell == null ? Design.CUBE : cell.design(),
                group);
    }

    static void store(Clipboard clip, BlockVector3 p, ModelData value) {
        if (value != null) clips.computeIfAbsent(clip, k -> new HashMap<>()).put(p, value);
        else if (clips.containsKey(clip)) clips.get(clip).remove(p);
    }

    static ModelData load(Clipboard clip, BlockVector3 p) {
        return clips.getOrDefault(clip, Map.of()).get(p);
    }

    static boolean hasModels(Clipboard clip) {
        return !clips.getOrDefault(clip, Map.of()).isEmpty();
    }

    /**
     * Convert just the linear part. A stack translates the origin but leaves local geometry alone.
     */
    static io.finty.curvemeow.templates.Transform orientation(Transform transform) {
        var zero = transform.apply(Vector3.ZERO);
        V center = V.ONE.mul(.5);
        for (boolean mirror : new boolean[] {false, true})
            for (int i = 0; i < 24; i++) {
                var candidate = new io.finty.curvemeow.templates.Transform(i, mirror);
                boolean matches = true;
                for (V axis : V.AXES) {
                    V basis = candidate.apply(center.plus(axis)).minus(center);
                    var direction =
                            transform
                                    .apply(Vector3.at(axis.x(), axis.y(), axis.z()))
                                    .subtract(zero);
                    if (direction.distanceSq(Vector3.at(basis.x(), basis.y(), basis.z())) > 1e-12) {
                        matches = false;
                        break;
                    }
                }
                if (matches) return candidate;
            }
        throw new IllegalArgumentException(
                "Curvemeow models require quarter turns or axis mirrors");
    }

    ModelData copy(Transform transform, Map<UUID, Group> groups) {
        var t = orientation(transform);
        var next =
                design.equals(Design.CUBE) || t.orientation() == 0 && !t.mirror()
                        ? design
                        : t.apply(design);
        var binding =
                group == null
                        ? null
                        : groups.computeIfAbsent(
                                group.id(), k -> new Group(UUID.randomUUID(), group.size()));
        return new ModelData(block, next, binding);
    }

    // A subset copied with a mask must not advertise members which were never pasted.
    static void detachPartial(Map<BlockVector3, ModelData> parts) {
        Map<Group, Integer> counts = new HashMap<>();
        parts.values()
                .forEach(
                        m -> {
                            if (m != null && m.group != null)
                                counts.merge(m.group, 1, Integer::sum);
                        });
        parts.replaceAll(
                (p, m) -> {
                    if (m == null || m.group == null || counts.get(m.group) == m.group.size())
                        return m;
                    return m.design.equals(Design.CUBE)
                            ? null
                            : new ModelData(m.block, m.design, null);
                });
    }

    static void publish(ServerLevel level, Map<BlockVector3, ModelData> parts) {
        var changes = new LinkedHashMap<BlockPos, Cells.Cell>();
        var cells = Cells.of(level);
        parts.forEach(
                (p, m) -> {
                    var q = WorldPlan.pos(p);
                    check(
                            level.hasChunkAt(q)
                                    && (m == null || level.getBlockState(q).is(m.block)),
                            "Model material changed at " + p);
                    if (!Objects.equals(read(level, p), m))
                        changes.put(
                                q,
                                m == null || m.design.equals(Design.CUBE)
                                        ? null
                                        : new Cells.Cell(m.block, m.design, cells.revision(q) + 1));
                });
        if (changes.isEmpty()) return;
        parts.forEach(
                (p, m) -> {
                    var q = WorldPlan.pos(p);
                    if (changes.containsKey(q)) cells.group(q, m == null ? null : m.group);
                });
        WorldSync.publish(level, changes);
    }
}
