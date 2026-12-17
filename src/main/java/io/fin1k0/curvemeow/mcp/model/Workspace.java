package io.fin1k0.curvemeow.mcp.model;

import static io.fin1k0.curvemeow.mcp.Json.*;
import static io.fin1k0.curvemeow.mcp.model.Space.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.geometry.V;

import java.util.*;

public final class Workspace {
    public final V origin, size;
    public final double grid;
    private String active = "";
    private Footprint binding;
    private boolean grouped;
    private final Map<String, Model> objects = new LinkedHashMap<>();

    public Workspace(V origin, V size, double grid) {
        check(aligned(origin, 1) && origin.len() < 43000000, "Expected integer world origin");
        check(
                positive(size)
                        && aligned(size, 1)
                        && size.len() <= 32
                        && size.x() * size.y() * size.z() <= 512,
                "Workspace: 1..512 whole blocks, diagonal <=32");
        check(
                grid == 1 || grid == .5 || grid == .25 || grid == .125 || grid == .0625,
                "grid must be 1, 0.5, 0.25, 0.125 or 0.0625");
        this.origin = origin;
        this.size = size;
        this.grid = grid;
    }

    public String activeName() {
        return active;
    }

    public Map<String, Model> objects() {
        return Collections.unmodifiableMap(objects);
    }

    public Footprint binding() {
        return binding;
    }

    public boolean grouped() {
        return grouped;
    }

    public void select(String name) {
        check(objects.containsKey(name), "No active object");
        active = name;
    }

    public void deleteActive() {
        active();
        objects.remove(active);
        active = objects.keySet().stream().findFirst().orElse("");
    }

    public void group() {
        if (binding == null) binding = new Footprint(UUID.randomUUID(), List.of());
        grouped = true;
    }

    public void ungroup() {
        check(grouped, "No active group");
        grouped = false;
    }

    public void bind(Footprint value, boolean grouped) {
        check(!grouped || value != null, "Missing group identity");
        if (value != null)
            for (var member : value.members()) {
                V p = member.position().minus(origin);
                bounds(p, p.plus(V.ONE));
            }
        binding = value;
        this.grouped = grouped;
    }

    public Workspace copy() {
        Workspace next = new Workspace(origin, size, grid);
        next.active = active;
        next.binding = binding;
        next.grouped = grouped;
        objects.forEach((n, o) -> next.objects.put(n, o.copy()));
        return next;
    }

    public Model active() {
        var model = objects.get(active);
        check(model != null, "No active object");
        return model;
    }

    public void add(String name, Model m) {
        check(
                !name.isBlank()
                        && name.length() <= 48
                        && objects.size() < 32
                        && !objects.containsKey(name),
                "Expected a unique name (1..48), maximum 32 objects");
        objects.put(name, m);
        active = name;
    }

    public void bounds(V lo, V hi) {
        check(
                aligned(lo, grid)
                        && aligned(hi, grid)
                        && positive(hi.minus(lo))
                        && lo.min(V.ZERO).equals(V.ZERO)
                        && hi.max(size).equals(size),
                "Box off grid or outside workspace");
    }

    public void validate() {
        int total = 0, layers = 0;
        for (var o : objects.values()) {
            layers += o.decals().size();
            check(layers <= 512, "512 decal workspace budget exceeded");
            for (var d : o.decals()) d.validate(size);
            total += o.voxels().size();
            check(total <= 8192, "8192 voxel budget exceeded");
            if (!o.voxels().isEmpty())
                bounds(min(o.voxels()), max(o.voxels()).plus(V.ONE.mul(grid)));
        }
    }
}
