package io.finty.curvemeow.mcp.model;

import static io.finty.curvemeow.mcp.Json.check;

import io.finty.curvemeow.geometry.*;
import io.finty.curvemeow.modeling.*;

import java.util.*;
import java.util.function.UnaryOperator;

/**
 * Editable object. The derived solid is owned and invalidated here, never by individual commands.
 */
public final class Model {
    private UUID id = UUID.randomUUID(), geometry = UUID.randomUUID();

    public UUID id() {
        return id;
    }

    public UUID geometry() {
        return geometry;
    }

    public void invalidate() {
        geometry = UUID.randomUUID();
    }

    public record State(
            List<V> voxels,
            String material,
            boolean mesh,
            Facet selection,
            Profile profile,
            Face sheet,
            List<Step> steps,
            List<DecalLayer> decals) {}

    public State state() {
        return new State(
                List.copyOf(voxels),
                material,
                mesh,
                selection,
                profile,
                sheet,
                List.copyOf(steps),
                List.copyOf(decals));
    }

    public String kind(double grid) {
        if (mesh)
            return !steps.isEmpty()
                    ? "solid"
                    : sheet != null ? "sheet" : profile != null ? "profile" : "base";
        V d = Space.max(voxels).minus(Space.min(voxels)).mul(1 / grid).plus(V.ONE);
        return d.x() * d.y() * d.z() == voxels.size() ? "box" : "voxel_set";
    }

    private final Set<V> voxels = new TreeSet<>();
    private final List<DecalLayer> decals = new ArrayList<>();
    private final List<Step> steps = new ArrayList<>();
    private String material = "minecraft:stone";
    private boolean mesh;
    private Facet selection;
    private Profile profile;
    private Face sheet;
    private Body body;

    public Set<V> voxels() {
        return Collections.unmodifiableSet(voxels);
    }

    public List<Step> steps() {
        return Collections.unmodifiableList(steps);
    }

    public List<DecalLayer> decals() {
        return Collections.unmodifiableList(decals);
    }

    public int decalIndex(String name) {
        for (int i = 0; i < decals.size(); i++) if (decals.get(i).name().equals(name)) return i;
        throw new IllegalArgumentException("No decal named " + name);
    }

    public void insertDecal(int index, DecalLayer layer) {
        check(mesh, "Convert to mesh before adding decals");
        check(
                decals.size() < 128 && index >= 0 && index <= decals.size(),
                "Invalid decal layer or object exceeds 128 decals");
        check(
                decals.stream().noneMatch(d -> d.name().equals(layer.name())),
                "Duplicate decal " + layer.name());
        decals.add(index, layer);
    }

    public DecalLayer removeDecal(String name) {
        return decals.remove(decalIndex(name));
    }

    public String material() {
        return material;
    }

    public boolean mesh() {
        return mesh;
    }

    public Facet selection() {
        return selection;
    }

    public Profile profile() {
        return profile;
    }

    public Face sheet() {
        return sheet;
    }

    public Body body() {
        return body;
    }

    public Model duplicate() {
        Model m = copy();
        m.id = UUID.randomUUID();
        m.invalidate();
        return m;
    }

    public Model copy() {
        Model m = new Model();
        m.id = id;
        m.geometry = geometry;
        m.voxels.addAll(voxels);
        m.steps.addAll(steps);
        m.decals.addAll(decals);
        m.material = material;
        m.mesh = mesh;
        m.selection = selection;
        m.profile = profile;
        m.sheet = sheet;
        m.body = body;
        return m;
    }

    public void assign(String id) {
        check(id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"), "Use namespace:block");
        material = id;
    }

    private void editable() {
        check(!mesh, "Use set_geometry_mode to return to voxels first");
    }

    public void voxel(V p, boolean add) {
        editable();
        if (add) voxels.add(p);
        else voxels.remove(p);
    }

    public void transform(UnaryOperator<V> op) {
        editable();
        transformBase(op);
        invalidate();
    }

    private void transformBase(UnaryOperator<V> op) {
        var updated = voxels.stream().map(op).toList();
        voxels.clear();
        voxels.addAll(updated);
        body = null;
    }

    public void toMesh() {
        check(!voxels.isEmpty(), "Missing voxel base");
        mesh = true;
    }

    public void toVoxels() {
        mesh = false;
        sheet = null;
        profile = null;
        selection = null;
        steps.clear();
        decals.clear();
        body = null;
    }

    public void requireBaseMesh() {
        check(mesh, "Switch to mesh mode first");
        check(steps.isEmpty(), "Solid history active. Continue with cut_mesh or add_mesh");
    }

    public void select(Facet face) {
        requireBaseMesh();
        selection = face;
    }

    public void useSheet(Face next) {
        requireBaseMesh();
        sheet = Objects.requireNonNull(next);
        profile = null;
        body = null;
    }

    public void useProfile(Profile next) {
        requireBaseMesh();
        profile = Objects.requireNonNull(next);
        sheet = null;
        body = null;
    }

    public void append(V size, double grid, Step step) {
        check(mesh && sheet == null, "Requires a closed solid");
        check(steps.size() < Modeling.MAX_STEPS, "Maximum 128 steps per solid");
        Body base = body != null ? body : Modeling.initial(size, grid, voxels, profile);
        body = Modeling.apply(size, base, step);
        steps.add(step);
        selection = null;
    }

    private static Facet shift(Facet f, V d) {
        return new Facet(f.axis(), f.sign(), f.lo().plus(d), f.hi().plus(d));
    }

    public void move(V d, V size, double grid) {
        check(Space.aligned(d, grid), "Off-grid offset");
        steps.replaceAll(step -> step.move(d));
        decals.replaceAll(layer -> layer.move(d));
        if (selection != null) selection = shift(selection, d);
        if (sheet != null) sheet = sheet.map(p -> p.plus(d));
        if (profile != null) {
            Profile f = profile;
            profile = new Profile(shift(f.face(), d), f.axis(), f.start(), f.middle(), f.end());
        }
        transformBase(p -> p.plus(d));
        if (!steps.isEmpty()) body = Modeling.replay(size, grid, voxels, profile, steps);
    }
}
