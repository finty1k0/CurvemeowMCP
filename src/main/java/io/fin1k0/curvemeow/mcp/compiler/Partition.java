package io.fin1k0.curvemeow.mcp.compiler;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import io.fin1k0.curvemeow.geometry.*;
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

    static Set<V> candidates(Workspace w, Model m) {
        var f = m.profile;
        double g = w.grid;
        Set<V> candidates = new TreeSet<>(m.voxels);
        if (f != null) {
            f.validate(w);

            V lo = f.face().lo(), hi = f.face().hi();
            double extent = Math.ceil(Math.abs(f.depth()) / g) * g;
            box(
                    lo.plus(f.positive() ? V.ZERO : along(f.normal(), -extent)),
                    hi.plus(f.positive() ? along(f.normal(), extent) : V.ZERO),
                    g,
                    candidates::add);
        }
        return candidates;
    }

    static void voxel(Solid solid, V p, double g, Profile f, boolean occupied) {
        int a = f == null ? 0 : f.axis(), b = f == null ? 1 : f.normal(), c = 3 - a - b;
        int n = f == null ? 1 : f.slices(g);
        V dx = along(a, g / n), dy = along(b, g), rise = along(c, g);
        boolean edited = f != null && f.touches(p, g);
        // Split even neighboring base prisms at the same plane so shared edges match exactly.
        for (int i = 0; i < n; i++) {
            V q = p.plus(dx.mul(i));
            List<V> loop = List.of(q, q.plus(dx), q.plus(dx).plus(dy), q.plus(dy));
            if (f == null) {
                solid.prism(loop, a, b, rise);
                continue;
            }
            double h0 = f.height(q.get(a)), h1 = f.height(q.plus(dx).get(a));
            boolean low = occupied, high = occupied;
            if (edited) {
                if (f.positive()) low = f.add();
                else high = f.add();
            }
            if (low) solid.prism(Solid.clipped(loop, a, b, h0, h1, false), a, b, rise);
            if (high) solid.prism(Solid.clipped(loop, a, b, h0, h1, true), a, b, rise);
        }
    }
}
