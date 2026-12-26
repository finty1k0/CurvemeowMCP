package io.finty.curvemeow.mcp.worldedit;

import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.worldedit.WorldBridge.*;

import com.google.gson.JsonObject;
import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.extent.clipboard.*;
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.extent.transform.BlockTransformExtent;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.transform.AffineTransform;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BlockTypes;

import net.minecraft.world.level.storage.LevelResource;

import java.io.*;
import java.nio.file.*;
import java.util.zip.GZIPInputStream;

final class Clips {
    static ClipboardHolder copy(WorldPlan plan, Region region, JsonObject a) throws Exception {
        var data = new BlockArrayClipboard(region);
        data.setOrigin(a.has("origin") ? point(a.get("origin")) : region.getMinimumPoint());
        for (var p : region) {
            data.setBlock(p, plan.getFullBlock(p));
            ModelData.store(data, p, plan.model(p));
        }
        return new ClipboardHolder(data);
    }

    static JsonObject action(WorldPlan plan, String name, JsonObject a) throws Exception {
        if (name.startsWith("list_") || name.startsWith("save_") || name.startsWith("load_"))
            return file(plan, name, a);
        ClipboardHolder holder;
        if (name.equals("copy_region")) {
            holder = copy(plan, region(plan, a), a);
            plan.session.setClipboard(holder);
        } else {
            holder = plan.session.getClipboard();
            var transform = new AffineTransform();
            String axis = str(a, "axis", "y");
            if (name.equals("flip_clipboard"))
                transform =
                        transform.scale(
                                axis.equals("x") ? -1 : 1,
                                axis.equals("y") ? -1 : 1,
                                axis.equals("z") ? -1 : 1);
            else {
                int angle = -a.get("angle").getAsInt();
                transform =
                        switch (axis) {
                            case "x" -> transform.rotateX(angle);
                            case "z" -> transform.rotateZ(angle);
                            default -> transform.rotateY(angle);
                        };
            }
            holder.setTransform(holder.getTransform().combine(transform));
        }
        return obj(
                "dimensions",
                xyz(holder.getClipboard().getDimensions()),
                "origin",
                xyz(holder.getClipboard().getOrigin()));
    }

    static void edit(WorldPlan plan, EditSession session, String name, JsonObject a)
            throws Exception {
        boolean paste = name.equals("paste_clipboard");
        var r = paste ? null : region(plan, a);
        var holder =
                paste
                        ? (plan.cut != null ? plan.cut : plan.session.getClipboard())
                        : copy(plan, r, a);
        var data = holder.getClipboard();
        bounded(data.getRegion());
        if (name.equals("cut_region") || name.equals("move_region"))
            session.setBlocks(r, BlockTypes.AIR.getDefaultState());
        if (name.equals("cut_region")) {
            plan.cut = holder;
            return;
        }
        int count = integer(a, "count", 1, 1, 64);
        check(data.getRegion().getVolume() * count <= WorldPlan.LIMIT, "Copy budget exceeded");
        var step = paste ? BlockVector3.ZERO : direction(a);
        if (name.equals("stack_region")) step = step.multiply(data.getDimensions());
        if (name.equals("move_region")) step = step.multiply(a.get("distance").getAsInt());
        var base = paste ? point(a.get("position")) : data.getOrigin();
        var transform = holder.getTransform();
        for (int i = 1; i <= count; i++) {
            var dest = base.add(step.multiply(i));
            var groups =
                    new java.util.HashMap<java.util.UUID, io.finty.curvemeow.templates.Mpd.Group>();
            for (var p : data.getRegion()) {
                var state = data.getFullBlock(p);
                if (flag(a, "ignore_air", false) && state.getBlockType().getMaterial().isAir())
                    continue;
                var off = transform.apply(p.subtract(data.getOrigin()).toVector3()).toBlockPoint();
                var target = dest.add(off);
                var next = BlockTransformExtent.transform(state, transform);
                session.setBlock(target, next);
                var model = ModelData.load(data, p);
                if (model != null) plan.stage(target, next, model.copy(transform, groups));
            }
        }
    }

    private static JsonObject file(WorldPlan plan, String name, JsonObject a) throws Exception {
        Path folder =
                plan.player
                        .serverLevel()
                        .getServer()
                        .getWorldPath(LevelResource.ROOT)
                        .resolve("curvemeow-schematics");
        check(!Files.isSymbolicLink(folder), "Invalid schematic directory");
        if (name.equals("list_schematics")) {
            if (!Files.isDirectory(folder)) return obj("names", java.util.List.of());
            try (var entries = Files.list(folder)) {
                return obj(
                        "names",
                        entries.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                                .map(p -> p.getFileName().toString())
                                .filter(n -> n.matches("[a-z0-9_-]{1,48}\\.schem"))
                                .map(n -> n.substring(0, n.length() - 6))
                                .sorted()
                                .limit(512)
                                .toList());
            }
        }
        String key = str(a, "name", null);
        var path = folder.resolve(key + ".schem");
        var format = BuiltInClipboardFormat.SPONGE_SCHEMATIC;
        if (name.equals("load_schematic")) {
            check(
                    Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                            && Files.size(path) <= 4194304,
                    "Missing or oversized schematic");
            byte[] bytes = Files.readAllBytes(path);
            try (var in =
                    new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))) {
                var tag =
                        net.minecraft.nbt.NbtIo.read(
                                in, new net.minecraft.nbt.NbtAccounter(16L << 20));
                int w = tag.getShort("Width"),
                        h = tag.getShort("Height"),
                        d = tag.getShort("Length");
                check(
                        w > 0 && h > 0 && d > 0 && (long) w * h * d <= WorldPlan.LIMIT,
                        "Schematic dimensions exceed budget");
            }
            try (var reader = format.getReader(new ByteArrayInputStream(bytes))) {
                var clip = reader.read();
                bounded(clip.getRegion());
                plan.session.setClipboard(new ClipboardHolder(clip));
            }
        } else {
            var holder = plan.session.getClipboard();
            var clip = holder.getClipboard();
            check(
                    !ModelData.hasModels(clip),
                    "Sponge schematics cannot store Curvemeow models. Save the project instead.");
            bounded(clip.getRegion());
            check(
                    holder.getTransform().isIdentity(),
                    "Paste and copy the transformed result before saving");
            Files.createDirectories(folder);
            var bytes = new ByteArrayOutputStream();
            try (var writer = format.getWriter(bytes)) {
                writer.write(clip);
            }
            check(bytes.size() <= 4194304, "Oversized schematic");
            Files.write(path, bytes.toByteArray(), StandardOpenOption.CREATE_NEW);
        }
        return obj("name", key);
    }
}
