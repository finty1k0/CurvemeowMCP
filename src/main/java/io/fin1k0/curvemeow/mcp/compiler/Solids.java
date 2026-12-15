package io.fin1k0.curvemeow.mcp.compiler;

import static io.fin1k0.curvemeow.mcp.Json.check;

import io.fin1k0.curvemeow.geometry.Body;
import io.fin1k0.curvemeow.mcp.model.*;
import io.fin1k0.curvemeow.modeling.Modeling;
import io.fin1k0.curvemeow.modeling.Step;

/** Keep cached results and the project's editable step list in sync. */
public final class Solids {
    public static Body current(Workspace w, Model m) {
        check(m.mesh && m.sheet == null, "Requires a closed voxel.to_mesh solid");
        if (m.body == null) m.body = Modeling.replay(w.size, w.grid, m.voxels, m.profile, m.steps);
        return m.body;
    }

    public static void append(Workspace w, Step step) {
        Model m = w.active();
        check(m.steps.size() < Modeling.MAX_STEPS, "Maximum 128 steps per solid");
        m.body = Modeling.apply(w.size, current(w, m), step);
        m.steps.add(step);
        m.selection = null;
    }
}
