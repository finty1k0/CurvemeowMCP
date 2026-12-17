package io.fin1k0.curvemeow.mcp.integration;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.forge.*;
import io.fin1k0.curvemeow.geometry.V;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;

/** An explicit, bounded scene query. Never load a missing chunk to answer it. */
public final class Area {
    public static JsonObject read(ServerPlayer player, V origin, V size) {
        var level = player.serverLevel();
        var cells = new JsonArray();
        var skipped = new JsonArray();
        box(
                V.ZERO,
                size,
                1,
                local -> {
                    V world = origin.plus(local);
                    var p = WorldQueries.pos(world);
                    if (!level.isInWorldBounds(p)
                            || !level.hasChunkAt(p)
                            || !level.getWorldBorder().isWithinBounds(p)
                            || player.distanceToSqr(p.getX() + .5, p.getY() + .5, p.getZ() + .5)
                                    >= 144
                            || !level.mayInteract(player, p)) {
                        skipped.add(obj("at", xyz(local)));
                        return;
                    }
                    var state = level.getBlockState(p);
                    if (state.isAir()) return;
                    var block = state.getBlock();
                    var cell = Cells.of(level).at(p);
                    cells.add(
                            obj(
                                    "at",
                                    xyz(local),
                                    "block",
                                    BuiltInRegistries.BLOCK.getKey(block).toString(),
                                    "allowed",
                                    Materials.allowed(block),
                                    "group_id",
                                    Cells.of(level).group(p) == null
                                            ? null
                                            : Cells.of(level).group(p).id(),
                                    "revision",
                                    Cells.of(level).revision(p),
                                    "decal_count",
                                    cell == null ? 0 : cell.design().decals().size(),
                                    "modified",
                                    cell != null,
                                    "triangles",
                                    cell == null ? 0 : cell.mesh().triangles().size()));
                });
        return obj("local_non_air", cells, "not_inspected", skipped);
    }
}
