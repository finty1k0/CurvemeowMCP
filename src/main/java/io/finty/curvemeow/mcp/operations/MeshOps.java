package io.finty.curvemeow.mcp.operations;

import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.*;
import io.finty.curvemeow.mcp.model.*;
import io.finty.curvemeow.modeling.*;

import java.util.*;

final class MeshOps {
    static Model activate(Workspace w, JsonObject a) {
        w.select(w.resolve(str(a, "mesh_id", w.activeName())));
        Model m = w.active();
        if (!m.mesh()) m.toMesh();
        return m;
    }

    static Facet choose(Workspace w, Model m, JsonObject a) {
        if (!m.steps().isEmpty()) throw ToolFailure.mode("Continue with solid edits");
        Facet face = m.selection();
        if (a.has("point")) {
            if (a.has("face") || a.has("elements"))
                throw ToolFailure.invalid("point", "Choose one target");
            var point = vec(a, "point");
            var matches =
                    Facet.shell(m.voxels(), w.grid).stream()
                            .filter(f -> f.contains(point))
                            .toList();
            if (matches.size() != 1) throw ambiguous();
            face = matches.get(0);
            for (int i = 0; i < 3; i++)
                if (i != face.axis()
                        && (point.get(i) <= face.lo().get(i) || point.get(i) >= face.hi().get(i)))
                    throw ambiguous();
        }
        if (a.has("face")) throw ToolFailure.invalid("face", "Use the current base face key");
        if (face == null) throw ambiguous();
        m.select(face);
        return face;
    }

    static ToolFailure ambiguous() {
        return new ToolFailure(
                "FACE_AMBIGUOUS",
                "point",
                "Expected one base face",
                "Use a point inside a rectangle or query get_mesh_info.");
    }

    static void arch(Workspace w, JsonObject a) {
        Model m = activate(w, a);
        Facet f = choose(w, m, a);
        Profile p = new Profile(f, axis(a, "axis"), 0, num(a.get("height")), 0);
        p.validate(w.size, w.grid);
        m.useProfile(p);
        m.invalidate();
    }
}
