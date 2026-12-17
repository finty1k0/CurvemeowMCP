package io.fin1k0.curvemeow.mcp.model;

import static io.fin1k0.curvemeow.mcp.Json.check;

import io.fin1k0.curvemeow.decoration.Decal;
import io.fin1k0.curvemeow.geometry.V;

import java.util.List;

/** One named brush stroke in workspace coordinates, independent of block boundaries. */
public record DecalLayer(String name, V location, V normal, String material, List<V> vertices) {
    public DecalLayer {
        check(!name.isBlank() && name.length() <= 48, "Decal name must have 1..48 characters");
        check(normal.sq() > 1e-16 && Double.isFinite(normal.sq()), "Expected a nonzero normal");
        material = new Decal.Style(material, List.of()).material();
        vertices = List.copyOf(vertices);
        check(
                vertices.isEmpty() || vertices.size() >= 3 && vertices.size() <= Decal.POINTS,
                "Use [] or 3..32 vertices");
    }

    void validate(V size) {
        inside(location, size);
        for (V p : vertices) inside(p, size);
    }

    private static void inside(V p, V size) {
        check(p.min(V.ZERO).equals(V.ZERO) && p.max(size).equals(size), "Decal outside workspace");
    }

    DecalLayer move(V offset) {
        return new DecalLayer(
                name,
                location.plus(offset),
                normal,
                material,
                vertices.stream().map(offset::plus).toList());
    }
}
