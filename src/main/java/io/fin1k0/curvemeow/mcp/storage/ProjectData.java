package io.fin1k0.curvemeow.mcp.storage;

import static io.fin1k0.curvemeow.mcp.Json.check;
import static io.fin1k0.curvemeow.mcp.model.Space.aligned;

import io.fin1k0.curvemeow.geometry.*;
import io.fin1k0.curvemeow.mcp.model.*;
import io.fin1k0.curvemeow.modeling.*;

import java.util.*;

/** Stable wire names of project formats 1 through 3. Only these records are serialized. */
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

    record Paint(String name, Point location, Point normal, String material, List<Point> vertices) {
        static Paint of(DecalLayer d) {
            return new Paint(
                    d.name(),
                    Point.of(d.location()),
                    Point.of(d.normal()),
                    d.material(),
                    d.vertices().stream().map(Point::of).toList());
        }

        DecalLayer value() {
            return new DecalLayer(
                    name,
                    location.value(),
                    normal.value(),
                    material,
                    vertices.stream().map(Point::value).toList());
        }
    }

    record ObjectData(
            List<Point> voxels,
            String material,
            boolean mesh,
            Rectangle selection,
            Shape profile,
            Patch sheet,
            List<Edit> steps,
            List<Paint> decals) {
        static ObjectData of(Model m) {
            return new ObjectData(
                    m.voxels().stream().map(Point::of).toList(),
                    m.material(),
                    m.mesh(),
                    Rectangle.of(m.selection()),
                    Shape.of(m.profile()),
                    Patch.of(m.sheet()),
                    m.steps().stream().map(Edit::of).toList(),
                    m.decals().isEmpty() ? null : m.decals().stream().map(Paint::of).toList());
        }

        Model value(Workspace w) {
            Model m = new Model();
            check(!voxels.isEmpty() && voxels.size() <= 8192, "Corrupt voxel data");
            for (var p : voxels) {
                check(
                        aligned(p.value(), w.grid) && !m.voxels().contains(p.value()),
                        "Invalid voxel");
                m.voxel(p.value(), true);
            }
            if (material != null) m.assign(material);
            if (mesh) m.toMesh();
            if (selection != null) m.select(selection.value());
            check(profile == null || sheet == null, "Conflicting surface data");
            if (profile != null) m.useProfile(profile.value());
            if (sheet != null) m.useSheet(sheet.value());
            return m;
        }
    }

    static ProjectData of(Workspace w) {
        var objects = new LinkedHashMap<String, ObjectData>();
        w.objects().forEach((key, m) -> objects.put(key, ObjectData.of(m)));
        return new ProjectData(
                Point.of(w.origin),
                Point.of(w.size),
                w.grid,
                w.activeName(),
                Binding.of(w.binding()),
                w.grouped(),
                objects);
    }

    Workspace restore(int format) {
        var w = new Workspace(origin.value(), size.value(), grid);
        w.bind(binding == null ? null : binding.value(), grouped);
        objects.forEach((key, obj) -> w.add(key, obj.value(w)));
        w.validate();
        for (var entry : objects.entrySet()) {
            Model m = w.objects().get(entry.getKey());
            if (m.selection() != null || m.profile() != null) {
                var shell = Facet.shell(m.voxels(), w.grid);
                check(
                        (m.selection() == null || shell.contains(m.selection()))
                                && (m.profile() == null || shell.contains(m.profile().face())),
                        "Invalid face reference");
            }
            if (m.profile() != null) m.profile().validate(w.size, w.grid);
            // Version 1 had no history. Replay only after validating all object bounds.
            var steps = entry.getValue().steps;
            check(format < 3 || steps != null, "Missing edit history");
            if (steps != null) for (Edit edit : steps) m.append(w.size, w.grid, edit.value());
            var decals = entry.getValue().decals;
            if (decals != null) {
                check(format == 3 && decals.size() <= 128, "Invalid project decal data");
                for (var d : decals) m.insertDecal(m.decals().size(), d.value());
            }
        }
        w.validate();
        if (!objects.isEmpty()) w.select(active);
        return w;
    }
}
