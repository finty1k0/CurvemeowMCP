package io.finty.curvemeow.mcp.operations;

import static io.finty.curvemeow.mcp.Json.*;
import static io.finty.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.mcp.*;
import io.finty.curvemeow.mcp.model.*;
import io.finty.curvemeow.modeling.*;

import java.util.*;

public final class SceneInfo {
    private SceneInfo() {}

    public static JsonObject describe(Workspace w) {
        var items = new JsonArray();
        w.objects()
                .forEach(
                        (name, m) ->
                                items.add(
                                        obj(
                                                "uuid",
                                                m.id(),
                                                "name",
                                                name,
                                                "mode",
                                                m.mesh() ? "mesh" : "voxel",
                                                "geometry_kind",
                                                m.kind(w.grid),
                                                "voxels",
                                                m.voxels().size(),
                                                "steps",
                                                m.steps().size(),
                                                "decal_count",
                                                m.decals().size(),
                                                "material",
                                                m.material())));
        return obj(
                "origin",
                xyz(w.origin),
                "size",
                xyz(w.size),
                "grid",
                w.grid,
                "group_id",
                w.grouped() ? w.binding().id() : null,
                "tracked_members",
                w.binding() == null ? 0 : w.binding().members().size(),
                "active",
                w.activeName(),
                "objects",
                items,
                "total",
                items.size());
    }
}
