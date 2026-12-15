package io.fin1k0.curvemeow.mcp.compiler;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.compiler.VoxelGeometry.*;

import io.fin1k0.curvemeow.geometry.*;
import io.fin1k0.curvemeow.modeling.BodyPartition;
import io.fin1k0.curvemeow.mcp.model.*;

import java.util.*;

/** All grid keys use local block units. Only at the final step are vertices translated to [0,1]. */
public final class Partition {
    public record Piece(String object, String material, Form form) {
        public Mesh mesh() {
            return form.mesh();
        }
    }

    public static Map<V, Piece> compile(Workspace w) {
        Map<V, Piece> out = new TreeMap<>();
        int total = 0;
        for (var e : w.objects.entrySet()) {
            Model m = e.getValue();
            Profile f = m.profile;
            double g = w.grid;
            if (m.sheet != null) {
                var fragments = Fragments.split(m.sheet);
                check(!fragments.isEmpty(), "Sheet has no area");
                for (var part : fragments.entrySet()) {
                    V p = part.getKey();
                    w.bounds(p, p.plus(V.ONE));
                    total += part.getValue().mesh().triangles().size();
                    check(total <= 32768 && out.size() < 128, "Sheet budget exceeded");
                    check(
                            out.put(p, new Piece(e.getKey(), m.material, part.getValue())) == null,
                            "Objects share block " + p);
                }
                continue;
            }
            if (!m.steps.isEmpty()) {
                var body = Modeling.current(w, m);
                for (var cell : BodyPartition.split(body).entrySet()) {
                    V key = cell.getKey();
                    w.bounds(key, key.plus(V.ONE));
                    total += cell.getValue().triangles().size();
                    check(total <= 32768 && out.size() < 128, "Solid budget exceeded");
                    check(
                            out.put(
                                            key,
                                            new Piece(
                                                    e.getKey(),
                                                    m.material,
                                                    new Form(cell.getValue())))
                                    == null,
                            "Objects share block " + key);
                }
                continue;
            }
            Set<V> candidates = candidates(w, m);
            Map<V, List<V>> blocks = new TreeMap<>();
            for (V p : candidates) blocks.computeIfAbsent(p.floor(), k -> new ArrayList<>()).add(p);
            check(blocks.size() + out.size() <= 128, "Maximum 128 candidate blocks");
            for (var cell : blocks.entrySet()) {
                V key = cell.getKey();
                if (Thread.currentThread().isInterrupted())
                    throw new IllegalStateException("Cancelled");
                boolean cut = f != null && cell.getValue().stream().anyMatch(p -> f.touches(p, g));
                Mesh mesh;
                try {
                    if (!cut && cell.getValue().size() * g * g * g == 1) mesh = Mesh.CUBE;
                    else {
                        Solid solid = new Solid(key);
                        for (V p : cell.getValue())
                            voxel(solid, p, g, cut ? f : null, m.voxels.contains(p));
                        mesh = solid.build();
                    }
                } catch (IllegalArgumentException ex) {
                    throw new IllegalArgumentException(
                            e.getKey() + " at " + key + " / " + error(ex));
                }
                if (mesh == null) continue;
                total += mesh.triangles().size();
                check(total <= 32768, "Maximum 32768 triangles per batch");
                check(
                        out.put(key, new Piece(e.getKey(), m.material, new Form(mesh))) == null,
                        "Objects share block " + key + "; union with box_add on the same object");
            }
        }
        return Collections.unmodifiableMap(out);
    }
}
