package io.fin1k0.curvemeow.mcp.storage;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.mcp.model.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class Projects {
    private final Path dir;
    private final Gson gson = new Gson();

    public Projects(Path world, String dimension) {
        String key =
                Base64.getUrlEncoder()
                        .withoutPadding()
                        .encodeToString(
                                dimension.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        dir = world.resolve("curvemeow_mcp").resolve(key);
    }

    private Path file(String name) {
        check(name.matches("[a-z0-9_-]{1,48}"), "Project name: a-z, 0-9, _ and - only");
        return dir.resolve("model-" + name + ".json");
    }

    public void save(String name, Workspace w) {
        check(w != null, "No draft");
        Path dest = file(name);
        try {
            Files.createDirectories(dir);
            Path tmp = Files.createTempFile(dir, "cm-", ".tmp");
            try {
                String text = gson.toJson(obj("format", 2, "workspace", ProjectData.of(w)));
                check(
                        text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 2 << 20,
                        "Project too large");
                Files.writeString(tmp, text);
                Files.move(
                        tmp,
                        dest,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("Cannot write project " + name);
        }
    }

    public Workspace load(String name) {
        try {
            var src = file(name);
            check(Files.size(src) <= 2 << 20, "Project too large");
            JsonObject doc = JsonParser.parseString(Files.readString(src)).getAsJsonObject();
            check(
                    List.of(1, 2).contains(doc.get("format").getAsInt()),
                    "Unsupported project version");
            return gson.fromJson(doc.get("workspace"), ProjectData.class).restore();
        } catch (JsonParseException | NullPointerException | IllegalStateException ex) {
            throw new IllegalArgumentException("Corrupt project " + name, ex);
        } catch (IOException ex) {
            throw new IllegalArgumentException("Cannot read project " + name);
        }
    }
}
