package io.fin1k0.curvemeow.mcp.storage;

import static io.fin1k0.curvemeow.mcp.Json.check;
import static io.fin1k0.curvemeow.mcp.model.Space.aligned;

import io.fin1k0.curvemeow.geometry.*;
import io.fin1k0.curvemeow.mcp.model.*;
import io.fin1k0.curvemeow.modeling.*;

import java.util.*;

/** Stable wire names of project formats 1 and 2. Only these records are serialized. */
record ProjectData(
        Point origin,
        Point size,
        double grid,
        String active,
        Binding binding,
        boolean grouped,
        Map<String, ObjectData> objects) {
    record Point(double x, double y, double z) {
        static Point of(V p) {
            return p == null ? null : new Point(p.x(), p.y(), p.z());
        }

        V value() {
            return new V(x, y, z);
        }
    }

    record Member(Point position, long revision, String block) {}

    record Binding(UUID id, List<Member> members) {
        static Binding of(Footprint b) {
            return b == null
                    ? null
                    : new Binding(
                            b.id(),
                            b.members().stream()
                                    .map(
                                            m ->
                                                    new Member(
                                                            Point.of(m.position()),
                                                            m.revision(),
                                                            m.block()))
                                    .toList());
        }

        Footprint value() {
            return new Footprint(
                    id,
                    members.stream()
                            .map(m -> new Footprint.Member(m.position.value(), m.revision, m.block))
                            .toList());
        }
    }

    record Rectangle(int axis, int sign, Point lo, Point hi) {
        static Rectangle of(Facet f) {
            return f == null
                    ? null
                    : new Rectangle(f.axis(), f.sign(), Point.of(f.lo()), Point.of(f.hi()));
        }

        Facet value() {
            return new Facet(axis, sign, lo.value(), hi.value());
        }
    }

    record Shape(Rectangle face, int axis, double start, double middle, double end) {
        static Shape of(Profile p) {
            return p == null
                    ? null
                    : new Shape(Rectangle.of(p.face()), p.axis(), p.start(), p.middle(), p.end());
        }

        Profile value() {
            return new Profile(face.value(), axis, start, middle, end);
        }
    }

    record Patch(List<Point> nodes, int minDiv) {
        static Patch of(Face f) {
            return f == null
                    ? null
                    : new Patch(f.nodes().stream().map(Point::of).toList(), f.minDiv());
        }

        Face value() {
            return new Face(nodes.stream().map(p -> p == null ? null : p.value()).toList(), minDiv);
        }
    }

    record Edit(boolean add, List<Patch> faces, Point seed) {
        static Edit of(Step s) {
            return new Edit(
                    s.add(), s.faces().stream().map(Patch::of).toList(), Point.of(s.seed()));
        }

        Step value() {
            return new Step(add, faces.stream().map(Patch::value).toList(), seed.value());
        }
    }

    record ObjectData(
            List<Point> voxels,
            String material,
            boolean mesh,
            Rectangle selection,
            Shape profile,
            Patch sheet,
            List<Edit> steps) {
        static ObjectData of(Model m) {
            return new ObjectData(
                    m.voxels.stream().map(Point::of).toList(),
                    m.material,
                    m.mesh,
                    Rectangle.of(m.selection),
                    Shape.of(m.profile),
                    Patch.of(m.sheet),
                    m.steps.stream().map(Edit::of).toList());
        }

        Model value(Workspace w) {
            Model m = new Model();
            check(!voxels.isEmpty() && voxels.size() <= 8192, "Corrupt voxel data");
            for (var p : voxels)
                check(aligned(p.value(), w.grid) && m.voxels.add(p.value()), "Invalid voxel");
            if (material != null) m.material = material;
            m.mesh = mesh;
            if (selection != null) m.selection = selection.value();
            if (profile != null) m.profile = profile.value();
            if (sheet != null) m.sheet = sheet.value();
            // Version 1 objects predate solid history.
            if (steps != null) for (Edit e : steps) m.steps.add(e.value());
            check(
                    mesh
                            || selection == null
                                    && profile == null
                                    && sheet == null
                                    && m.steps.isEmpty(),
                    "Expected mesh mode");
            check(
                    sheet == null || profile == null && m.steps.isEmpty(),
                    "Conflicting surface data");
            return m;
        }
    }

    static ProjectData of(Workspace w) {
        var objects = new LinkedHashMap<String, ObjectData>();
        w.objects.forEach((key, m) -> objects.put(key, ObjectData.of(m)));
        return new ProjectData(
                Point.of(w.origin),
                Point.of(w.size),
                w.grid,
                w.active,
                Binding.of(w.binding),
                w.grouped,
                objects);
    }

    Workspace restore() {
        var w = new Workspace(origin.value(), size.value(), grid);
        check(!grouped || binding != null, "Missing group identity");
        w.grouped = grouped;
        if (binding != null) {
            w.binding = binding.value();
            for (var member : w.binding.members()) {
                V p = member.position().minus(w.origin);
                w.bounds(p, p.plus(V.ONE));
            }
        }
        objects.forEach((key, obj) -> w.add(key, obj.value(w)));
        w.validate();
        for (Model m : w.objects.values()) {
            if (m.selection != null || m.profile != null) {
                var shell = Facet.shell(m.voxels, w.grid);
                check(
                        (m.selection == null || shell.contains(m.selection))
                                && (m.profile == null || shell.contains(m.profile.face())),
                        "Invalid face reference");
            }
            if (m.profile != null) m.profile.validate(w.size, w.grid);
            if (!m.steps.isEmpty()) io.fin1k0.curvemeow.mcp.compiler.Solids.current(w, m);
        }
        if (!objects.isEmpty()) {
            w.active = active;
            w.active();
        }
        return w;
    }
}
