package io.fin1k0.curvemeow.mcp.model;

import static io.fin1k0.curvemeow.mcp.Json.*;

import io.fin1k0.curvemeow.geometry.V;
import io.fin1k0.curvemeow.modeling.Facet;
import io.fin1k0.curvemeow.modeling.Profile;
import io.fin1k0.curvemeow.modeling.Step;

import java.util.*;

public final class Model {
    public final Set<V> voxels = new TreeSet<>();
    public String material = "minecraft:stone";
    public boolean mesh;
    public Facet selection;
    public Profile profile;
    public io.fin1k0.curvemeow.geometry.Face sheet;

    public final List<Step> steps = new ArrayList<>();
    public transient io.fin1k0.curvemeow.geometry.Body body;

    public Model copy() {
        Model result = new Model();
        result.voxels.addAll(voxels);
        result.material = material;
        result.mesh = mesh;
        result.selection = selection;
        result.profile = profile;
        result.sheet = sheet;
        result.steps.addAll(steps);
        result.body = body;
        return result;
    }

    public void editable() {
        check(!mesh, "Switch back with mesh.to_voxel before editing the voxel base");
    }
}
