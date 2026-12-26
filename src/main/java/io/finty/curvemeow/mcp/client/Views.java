package io.finty.curvemeow.mcp.client;

import static io.finty.curvemeow.mcp.Json.*;

import com.google.gson.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

import javax.imageio.ImageIO;

final class Views {
    static JsonObject capture(
            JsonObject args, Drawing drawing, String previewId, BooleanSupplier available) {
        int size = integer(args, "max_size", 768, 128, 1536);
        check(!args.has("view") || !args.has("views"), "Specify view or views, not both");
        String view = str(args, "view", "active");
        boolean live = !args.has("views") && view.equals("active");
        try {
            BufferedImage result;
            if (live) {
                check(!args.has("shading"), "Shading applies only to draft views");
                Minecraft mc = Minecraft.getInstance();
                var task =
                        mc.submit(
                                () -> {
                                    check(
                                            available.getAsBoolean() && mc.screen == null,
                                            "Return to game view first");
                                    try (var capture =
                                            Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                                        return capture.asByteArray();
                                    } catch (IOException ex) {
                                        throw new UncheckedIOException(ex);
                                    }
                                });
                var raw = ImageIO.read(new ByteArrayInputStream(task.get(5, TimeUnit.SECONDS)));
                double s = Math.min(1, (double) size / Math.max(raw.getWidth(), raw.getHeight()));
                result =
                        new BufferedImage(
                                Math.max(1, (int) (raw.getWidth() * s)),
                                Math.max(1, (int) (raw.getHeight() * s)),
                                BufferedImage.TYPE_INT_RGB);
                var g = result.createGraphics();
                g.setRenderingHint(
                        java.awt.RenderingHints.KEY_INTERPOLATION,
                        java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(raw, 0, 0, result.getWidth(), result.getHeight(), null);
                g.dispose();
            } else {
                check(drawing != null && !drawing.parts().isEmpty(), "No preview available");
                List<String> names = new ArrayList<>();
                if (args.has("views"))
                    args.getAsJsonArray("views").forEach(v -> names.add(v.getAsString()));
                else names.add(view);
                check(names.size() > 0 && names.size() <= 4, "Expected 1..4 views");
                result =
                        Projection.render(
                                drawing.parts(), names, size, str(args, "shading", "material"));
            }
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(result, "png", bytes);
            return obj(
                    "source",
                    live ? "viewport" : "draft",
                    "preview_id",
                    live ? null : previewId,
                    "width",
                    result.getWidth(),
                    "height",
                    result.getHeight(),
                    "png",
                    Base64.getEncoder().encodeToString(bytes.toByteArray()));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
