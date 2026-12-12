package io.fin1k0.curvemeow.mcp.client;

import static io.fin1k0.curvemeow.mcp.Json.*;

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
    static JsonObject look(JsonObject args, Session.Drawing drawing, BooleanSupplier available) {
        int size = integer(args, "max_size", 768, 128, 1536);
        String mode = str(args, "mode", "viewport");
        try {
            BufferedImage result;
            if (mode.equals("viewport")) {
                check(
                        !args.has("views") && !args.has("shading"),
                        "Use angles for views and shading");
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
                check(mode.equals("angles"), "mode: viewport or angles");
                check(drawing != null && !drawing.parts().isEmpty(), "No preview available");
                List<String> names = new ArrayList<>();
                if (args.has("views"))
                    args.getAsJsonArray("views").forEach(v -> names.add(v.getAsString()));
                else names.addAll(List.of("front", "right", "top", "three_quarter"));
                check(names.size() > 0 && names.size() <= 4, "Expected 1..4 views");
                result =
                        Projection.render(
                                drawing.parts(), names, size, str(args, "shading", "material"));
            }
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(result, "png", bytes);
            return obj(
                    "mode",
                    mode,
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
