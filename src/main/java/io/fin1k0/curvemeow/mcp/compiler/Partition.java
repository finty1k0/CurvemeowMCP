package io.fin1k0.curvemeow.mcp.compiler;

import static io.fin1k0.curvemeow.mcp.Json.*;

import io.fin1k0.curvemeow.geometry.*;
import io.fin1k0.curvemeow.mcp.model.*;
import io.fin1k0.curvemeow.modeling.*;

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
        for (var e : w.objects().entrySet()) {
            Model m = e.getValue();

            Map<V, Form> cells = new TreeMap<>();
            if (m.sheet() != null) {
                cells.putAll(Fragments.split(m.sheet()));
                check(!cells.isEmpty(), "Sheet has no area");
            } else {
                var meshes =
                        m.steps().isEmpty()
                                ? Modeling.blocks(w.size, w.grid, m.voxels(), m.profile())
                                : BodyPartition.split(m.body());
                meshes.forEach((key, mesh) -> cells.put(key, new Form(mesh)));
            }
            for (var part : cells.entrySet()) {
                V key = part.getKey();
                w.bounds(key, key.plus(V.ONE));
                total += part.getValue().mesh().triangles().size();
                check(
                        total <= 32768 && out.size() < 128,
                        "Batch exceeds 128 blocks or 32768 triangles");
                check(
                        out.put(key, new Piece(e.getKey(), m.material(), part.getValue())) == null,
                        "Objects share block " + key + "; union with box_add on the same object");
            }
        }
        return Collections.unmodifiableMap(out);
    }
}
