package io.fin1k0.curvemeow.mcp.compiler;

import static io.fin1k0.curvemeow.mcp.model.Space.*;

import io.fin1k0.curvemeow.geometry.*;
import io.fin1k0.curvemeow.mcp.model.*;

import java.util.*;

/** Shared prism construction for base meshes and per-cell profile previews. */
final class VoxelGeometry {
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
