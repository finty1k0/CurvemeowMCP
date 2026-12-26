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
        w.select(w.resolve(str(a, "mesh_id", w.activeName()), "mesh_id"));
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
            face =
                    shell.get(
                            MeshInfo.faceIndex(
                                    m, key, shell.size(), a.has("face") ? "face" : "elements[0]"));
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

    private static void requireReplace(JsonObject a, Model m, Workspace w, JsonObject result) {
        if (!flag(a, "replace", false))
            throw new ToolFailure(
                    "REPLACE_REQUIRED",
                    "replace",
                    "This would replace the current " + m.kind(w.grid) + " output",
                    "Inspect the shape, then pass replace=true if intended.");
        result.addProperty("replaced", m.kind(w.grid));
    }

    static void profile(Workspace w, String tool, JsonObject a, JsonObject result) {
        Model m = activate(w, a);
        Facet f = choose(w, m, a);
        if (m.sheet() != null || m.profile() != null && !m.profile().face().equals(f))
            requireReplace(a, m, w, result);
        int tangent;
        V offsets;
        if (tool.equals("extrude_mesh")) {
            double distance = a.has("distance") ? num(a.get("distance")) : w.grid;
            offsets = V.ONE.mul(distance * f.sign());
            tangent = (f.axis() + 1) % 3;
        } else {
            tangent = axis(a, "axis");
            offsets =
                    tool.equals("create_arch")
                            ? new V(0, num(a.get("height")), 0)
                            : vec(a, "offsets");
        }
        Profile p = new Profile(f, tangent, offsets.x(), offsets.y(), offsets.z());
        p.validate(w.size, w.grid);
        if (!p.equals(m.profile())) {
            m.useProfile(p);
            m.invalidate();
        }
    }

    static void nodes(Workspace w, JsonObject a, JsonObject result) {
        Model m = activate(w, a);
        Face sheet = m.sheet();
        if (a.has("type")) {
            if (!m.steps().isEmpty()) throw ToolFailure.mode("Cannot replace solid history");
            requireReplace(a, m, w, result);
            Facet f = choose(w, m, a);
            int n = str(a, "type", null).equals("TRI6") ? 3 : 4;
            sheet = Face.of(MeshInfo.corners(f).subList(0, n), true);
        } else {
            if (sheet == null)
                throw ToolFailure.mode("Supply type and replace=true to create a sheet");
            if (!a.has("nodes") || a.has("face") || a.has("point"))
                throw ToolFailure.invalid("nodes", "Update the existing sheet with nodes only");
        }
        if (a.has("nodes")) {
            var seen = new HashSet<Integer>();
            var points = new ArrayList<>(sheet.nodes());
            for (var entry : a.getAsJsonArray("nodes")) {
                JsonObject node = entry.getAsJsonObject();
                int index = integer(node, "index", -1, 0, points.size() - 1);
                check(seen.add(index), "Repeated node index");
                V p = vec(node, "point").snap();
                check(
                        p.min(V.ZERO).equals(V.ZERO) && p.max(w.size).equals(w.size),
                        "Node outside workspace");
                points.set(index, p);
            }
            sheet = new Face(points, sheet.minDiv());
        }
        if (!sheet.equals(m.sheet())) {
            m.useSheet(sheet);
            m.invalidate();
        }
    }
}
