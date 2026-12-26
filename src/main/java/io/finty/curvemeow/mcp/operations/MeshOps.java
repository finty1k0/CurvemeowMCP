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
        if (a.has("face") || a.has("elements")) {
            String key =
                    a.has("face")
                            ? str(a, "face", null)
                            : a.getAsJsonArray("elements").get(0).getAsString();
            var shell = Facet.shell(m.voxels(), w.grid);
            if (m.sheet() != null)
                throw ToolFailure.mode("Sheet triangles are available only for decals");
            face = shell.get(MeshInfo.faceIndex(m, key, shell.size()));
        }
        if (face == null) throw ambiguous();
        m.select(face);
        return face;
    }

    static void select(Workspace w, JsonObject a, JsonObject response) {
        if (!a.has("elements") && !a.has("point")) throw ambiguous();
        Model m = activate(w, a);
        if (m.sheet() != null)
            throw ToolFailure.mode("Use sheet nodes instead of selecting sheet triangles");
        choose(w, m, a);
        response.add("selection", SceneInfo.selection(w));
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
