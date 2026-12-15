package io.fin1k0.curvemeow.mcp.operations;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.geometry.V;
import io.fin1k0.curvemeow.mcp.model.*;
import io.fin1k0.curvemeow.modeling.Facet;
import io.fin1k0.curvemeow.modeling.Profile;

import java.util.*;

final class MeshOps {
    static void register(Operations ops) {
        ops.add(
                "voxel.to_mesh",
                "",
                "Expose the object's merged outer faces.",
                (w, a) -> {
                    Model m = w.active();
                    Facet.shell(m.voxels, w.grid);
                    m.mesh = true;
                });
        ops.add(
                "mesh.to_voxel",
                "",
                "Discard surface refinement and return to original voxel base.",
                (w, a) -> {
                    var m = w.active();
                    m.sheet = null;
                    m.profile = null;
                    m.selection = null;
                    m.mesh = false;
                    m.steps.clear();
                    m.body = null;
                });
        ops.add(
                "mesh.select_face_at",
                "point",
                "Select one exposed rectangle at a local point inside it.",
                (w, a) -> {
                    V p = vec(a, "point");
                    Model m = mesh(w);
                    var matches =
                            Facet.shell(m.voxels, w.grid).stream()
                                    .filter(f -> f.contains(p))
                                    .toList();
                    check(
                            matches.size() == 1,
                            "Expected one face at point. Select away from edges or use"
                                    + " mesh.select_face");
                    m.selection = matches.get(0);
                });
        ops.add(
                "mesh.select_face",
                "id",
                "Select a base face id from get_scene_info with fields=[faces].",
                (w, a) -> {
                    Model m = mesh(w);
                    var faces = Facet.shell(m.voxels, w.grid);
                    m.selection = faces.get(integer(a, "id", -1, 0, faces.size() - 1));
                });
        ops.add(
                "surface.sheet",
                "type?",
                "Replace object output with the selected open QUAD9 or TRI6 (first three corners)"
                        + " face. Move its nodes with mesh.set_node.",
                (w, a) -> {
                    Model m = mesh(w);
                    Facet f = selected(w);
                    String type = str(a, "type", "QUAD9");
                    check(type.equals("TRI6") || type.equals("QUAD9"), "Expected TRI6 or QUAD9");
                    int u = (f.axis() + (f.sign() > 0 ? 1 : 2)) % 3;
                    List<V> pts =
                            List.of(
                                    f.lo(),
                                    put(f.lo(), u, f.hi().get(u)),
                                    f.hi(),
                                    put(f.hi(), u, f.lo().get(u)));
                    m.sheet =
                            io.fin1k0.curvemeow.geometry.Face.of(
                                    pts.subList(0, type.equals("TRI6") ? 3 : 4), true);
                    m.profile = null;
                });
        ops.add(
                "mesh.set_node",
                "index point",
                "Set local sheet corner, edge midpoint or center (QUAD9 index 8). Zero based.",
                (w, a) -> {
                    Model m = mesh(w);
                    check(m.sheet != null, "Create surface.sheet first");
                    V p = vec(a, "point").snap();
                    check(
                            p.min(V.ZERO).equals(V.ZERO) && p.max(w.size).equals(w.size),
                            "Node outside workspace");
                    m.sheet =
                            m.sheet.with(integer(a, "index", -1, 0, m.sheet.nodes().size() - 1), p);
                });
        ops.add(
                "surface.arch",
                "axis height",
                "Bend the selected face along tangent X/Y/Z. Signed height along positive"
                        + " coordinate of face axis. One replaceable profile per object.",
                (w, a) -> profile(w, axis(a, "axis"), 0, num(a.get("height")), 0));
        ops.add(
                "surface.profile",
                "axis offsets",
                "Three signed offsets [start,mid,end] along world face axis. Quadratic or linear"
                        + " wedge. Replaces previous profile.",
                (w, a) -> {
                    V v = vec(a, "offsets");
                    profile(w, axis(a, "axis"), v.x(), v.y(), v.z());
                });
        ops.add(
                "mesh.extrude",
                "distance",
                "Signed distance along outward normal. Replaces previous profile.",
                (w, a) -> {
                    Facet f = selected(w);
                    double h = num(a.get("distance")) * f.sign();
                    profile(w, (f.axis() + 1) % 3, h, h, h);
                });
        ops.add(
                "mesh.bevel",
                "axis depth",
                "Slope selected face from inset at low edge to zero at high edge. Signed depth"
                        + " chooses edge.",
                (w, a) -> {
                    double d = num(a.get("depth")), h = -Math.abs(d) * selected(w).sign();
                    profile(w, axis(a, "axis"), d > 0 ? h : 0, h / 2, d < 0 ? h : 0);
                });
    }

    private static Model mesh(Workspace w) {
        Model m = w.active();
        check(m.mesh, "Use voxel.to_mesh first");
        check(
                m.steps.isEmpty(),
                "Solid history active. Continue with mesh.cut/add or reset via mesh.to_voxel");
        return m;
    }

    private static Facet selected(Workspace w) {
        Facet f = mesh(w).selection;
        check(f != null, "Select a mesh face");
        return f;
    }

    private static void profile(Workspace w, int axis, double start, double mid, double end) {
        Profile profile = new Profile(selected(w), axis, start, mid, end);
        profile.validate(w.size, w.grid);
        w.active().profile = profile;
        w.active().sheet = null;
    }
}
