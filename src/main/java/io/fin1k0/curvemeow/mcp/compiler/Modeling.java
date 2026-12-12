package io.fin1k0.curvemeow.mcp.compiler;

import static io.fin1k0.curvemeow.mcp.Json.check;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import io.fin1k0.curvemeow.geometry.*;
import io.fin1k0.curvemeow.mcp.model.*;

/** Rebuild only on load or translation. Draft copies can share immutable intermediate solids. */
public final class Modeling {
    private static Body initial(Workspace w, Model m) {
        double g = w.grid;
        V lo = min(m.voxels), hi = max(m.voxels).plus(V.ONE.mul(g)), d = hi.minus(lo);
        if (m.profile == null && m.voxels.size() * g * g * g == d.x() * d.y() * d.z())
            return Body.box(lo, hi);
        var solid = new Solid(V.ZERO);
        var cells = VoxelGeometry.candidates(w, m);
        check(
                (long) cells.size() * (m.profile == null ? 1 : m.profile.slices(g)) <= 65536,
                "Too many base prisms");
        for (V p : cells) VoxelGeometry.voxel(solid, p, g, m.profile, m.voxels.contains(p));
        return new Body(solid.triangles());
    }

    private static void bounds(Workspace w, V p) {
        check(
                p.min(V.ZERO).equals(V.ZERO) && p.max(w.size).equals(w.size) && p.snap().equals(p),
                "Patch outside workspace or off lattice");
    }

    private static Body apply(Workspace w, Body body, Step step) {
        bounds(w, step.seed());
        for (var f : step.faces()) for (V p : f.nodes()) if (p != null) bounds(w, p);
        Body next = body.edit(step.add(), step.faces(), step.seed());
        for (Tri t : next.triangles()) for (V p : t.points()) bounds(w, p);
        return next;
    }

    public static Body current(Workspace w, Model m) {
        check(m.mesh && m.sheet == null, "Requires a closed voxel.to_mesh solid");
        check(m.steps.size() <= 128, "Maximum 128 steps per solid");
        if (m.body == null) {
            Body body = initial(w, m);
            for (var step : m.steps) body = apply(w, body, step);
            m.body = body;
        }
        return m.body;
    }

    public static void append(Workspace w, Step step) {
        Model m = w.active();
        check(m.steps.size() < 128, "Maximum 128 steps per solid");
        m.body = apply(w, current(w, m), step);
        m.steps.add(step);
        m.selection = null;
    }
}
