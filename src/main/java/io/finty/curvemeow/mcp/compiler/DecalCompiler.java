package io.finty.curvemeow.mcp.compiler;

import static io.finty.curvemeow.mcp.Json.*;

import io.finty.curvemeow.decoration.*;
import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.model.DecalLayer;

import java.util.*;

/**
 * Resolve a logical stroke against the current object only. All propagation, polygon validation,
 * clipping and material priority are owned by Curvemeow.
 */
final class DecalCompiler {
    // Allow for the approximation error of curved faces sampled on the geometry lattice.
    private static final double EPS = 1.0 / 200;

    static Map<V, List<Decal>> compile(Map<V, Form> forms, List<DecalLayer> layers) {
        var byCell = new TreeMap<V, List<Decal>>();
        for (var layer : layers) {
            try {
                var stroke = pick(forms, layer);
                for (var placement : stroke.place(forms)) {
                    var list = byCell.computeIfAbsent(placement.cell(), k -> new ArrayList<>());
                    check(
                            list.size() < Decal.LIMIT,
                            "More than 32 layers in cell " + placement.cell());
                    list.add(placement.decal());
                }
            } catch (IllegalArgumentException ex) {
                throw new io.finty.curvemeow.mcp.ToolFailure(
                                error(ex).startsWith("No matching")
                                        ? "DECAL_DETACHED"
                                        : "INVALID_GEOMETRY",
                                "",
                                "Decal " + layer.name() + " / " + error(ex),
                                "Move or remove this decal in the same batch.")
                        .target(layer.name());
            }
        }
        return byCell;
    }

    private static Stroke pick(Map<V, Form> forms, DecalLayer layer) {
        V n = layer.normal().unit(), delta = n.mul(-2 * EPS);
        Stroke best = null;
        double distance = Double.POSITIVE_INFINITY, alignment = 0;
        for (var entry : forms.entrySet()) {
            V cell = entry.getKey(), local = layer.location().minus(cell);
            if (local.minus(local.max(V.ZERO).min(V.ONE)).sq() > EPS * EPS) continue;
            V start = local.plus(n.mul(EPS));
            var mesh = entry.getValue().mesh();
            for (Tri tri : mesh.triangles()) {
                double time = tri.ray(start, delta);
                if (!Double.isFinite(time)) continue;
                double dot = tri.normal().dot(n), gap = Math.abs(time - .5);
                if (mesh.solid() && dot <= 0
                        || gap > distance + 1e-8
                        || Math.abs(gap - distance) <= 1e-8 && Math.abs(dot) <= alignment) continue;
                V hit = start.plus(delta.mul(time)).max(V.ZERO).min(V.ONE);
                if (mesh.solid() && internal(forms, cell, tri, hit)) continue;
                best =
                        new Stroke(
                                cell, tri, dot < 0, hit.snap(), layer.material(), layer.vertices());
                distance = gap;
                alignment = Math.abs(dot);
            }
        }
        check(
                best != null,
                "No matching exposed surface at location. Check normal, move the pick or remove the"
                        + " decal.");
        return best;
    }

    /** A cell cap with material on both sides is not part of the object's exposed surface. */
    private static boolean internal(Map<V, Form> forms, V cell, Tri tri, V hit) {
        V n = tri.normal();
        int axis = Decal.dominant(n);
        double boundary = n.get(axis) > 0 ? 1 : 0;
        if (tri.a().get(axis) != boundary
                || tri.b().get(axis) != boundary
                || tri.c().get(axis) != boundary) return false;
        n = V.AXES.get(axis).mul(boundary == 1 ? 1 : -1);
        var adjacent = forms.get(cell.plus(n));
        if (adjacent == null || !adjacent.mesh().solid()) return false;
        V start = hit.minus(n.mul(1.001));
        for (var t : adjacent.mesh().triangles())
            if (t.normal().dot(n) < -.999999 && Math.abs(t.ray(start, n.mul(.002)) - .5) < 1e-7)
                return true;
        return false;
    }
}
