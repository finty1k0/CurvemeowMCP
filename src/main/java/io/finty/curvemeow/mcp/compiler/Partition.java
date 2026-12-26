package io.finty.curvemeow.mcp.compiler;

import static io.finty.curvemeow.mcp.Json.*;

import io.finty.curvemeow.decoration.*;
import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.model.*;
import io.finty.curvemeow.modeling.*;
import io.finty.curvemeow.templates.Design;

import java.util.*;

/** All grid keys use local block units. Only at the final step are vertices translated to [0,1]. */
public final class Partition {
    public record Piece(
            String object,
            String material,
            Form form,
            List<Decal> decals,
            List<SurfacePartition.Piece> preview) {
        private static Piece of(String object, String material, Form form, List<Decal> decals) {
            // Bake once for both preview renderers. Never split polygons on the render thread.
            var preview =
                    decals.isEmpty()
                            ? form.mesh().triangles().stream()
                                    .map(t -> new SurfacePartition.Piece(t, t, false, null))
                                    .toList()
                            : SurfacePartition.bake(form, decals);
            return new Piece(object, material, form, List.copyOf(decals), preview);
        }

        public Design design() {
            return decals.isEmpty() && mesh() == Mesh.CUBE
                    ? Design.CUBE
                    : new Design(form, List.of(), decals);
        }

        public Mesh mesh() {
            return form.mesh();
        }
    }

    public static Map<V, Piece> compile(Workspace w) {
        Map<V, Piece> out = new TreeMap<>();
        int total = 0, rendered = 0;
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
            var layers = DecalCompiler.compile(cells, m.decals());
            for (var part : cells.entrySet()) {
                V key = part.getKey();
                w.bounds(key, key.plus(V.ONE));
                total += part.getValue().mesh().triangles().size();
                check(
                        total <= 32768 && out.size() < 128,
                        "Batch exceeds 128 blocks or 32768 triangles");
                var piece =
                        Piece.of(
                                e.getKey(),
                                m.material(),
                                part.getValue(),
                                layers.getOrDefault(key, List.of()));
                rendered += piece.preview().size();
                check(rendered <= 131072, "Preview exceeds 131072 rendered triangles");
                var prior = out.put(key, piece);
                if (prior != null)
                    throw new io.finty.curvemeow.mcp.ToolFailure(
                                    "SHARED_BLOCK",
                                    "",
                                    "Objects "
                                            + prior.object()
                                            + " and "
                                            + piece.object()
                                            + " share block "
                                            + key,
                                    "Use merge_into on one voxel object.")
                            .target(piece.object());
            }
        }
        return Collections.unmodifiableMap(out);
    }
}
