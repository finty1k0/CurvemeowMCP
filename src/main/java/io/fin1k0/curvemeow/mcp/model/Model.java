package io.fin1k0.curvemeow.mcp.model;

import static io.fin1k0.curvemeow.mcp.Json.*;

import io.fin1k0.curvemeow.geometry.V;

import java.util.*;

public final class Model {
    public final Set<V> voxels = new TreeSet<>();
    public String material = "minecraft:stone";
    public boolean mesh;

    public Model copy() {
        Model result = new Model();
        result.voxels.addAll(voxels);
        result.material = material;
        result.mesh = mesh;
        return result;
    }

    public void editable() {
        check(!mesh, "Switch back with mesh.to_voxel before editing the voxel base");
    }
}
