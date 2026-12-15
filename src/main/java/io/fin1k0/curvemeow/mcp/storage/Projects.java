package io.fin1k0.curvemeow.mcp.storage;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.mcp.model.*;
import io.fin1k0.curvemeow.modeling.Facet;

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
                String text = gson.toJson(obj("format", 2, "workspace", w));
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
            Workspace w = gson.fromJson(doc.get("workspace"), Workspace.class);
            Workspace result = new Workspace(w.origin, w.size, w.grid);
            result.binding = w.binding;
            result.grouped = w.grouped;
            check(!result.grouped || result.binding != null, "Missing group identity");
            if (w.binding != null)
                for (var member : w.binding.members()) {
                    var p = member.position().minus(w.origin);
                    result.bounds(p, p.plus(io.fin1k0.curvemeow.geometry.V.ONE));
                }
            for (var entry : w.objects.entrySet()) {
                var m = entry.getValue().copy();
                check(
                        !m.voxels.isEmpty() && m.voxels.stream().allMatch(p -> aligned(p, w.grid)),
                        "Corrupt voxel data");
                result.add(entry.getKey(), m);
            }
            result.validate();
            for (Model m : result.objects.values()) {
                if (!m.steps.isEmpty()) io.fin1k0.curvemeow.mcp.compiler.Solids.current(result, m);
                if (m.selection != null || m.profile != null) {
                    var shell = Facet.shell(m.voxels, w.grid);
                    check(
                            (m.selection == null || shell.contains(m.selection))
                                    && (m.profile == null || shell.contains(m.profile.face())),
                            "Invalid face reference");
                }
            }
            result.active = w.active;
            if (!result.objects.isEmpty()) result.active();
            return result;
        } catch (IOException ex) {
            throw new IllegalArgumentException("Cannot read project " + name);
        }
    }
}
