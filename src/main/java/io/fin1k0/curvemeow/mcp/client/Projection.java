package io.fin1k0.curvemeow.mcp.client;

import static io.fin1k0.curvemeow.mcp.Json.*;

import io.fin1k0.curvemeow.geometry.*;
import io.fin1k0.curvemeow.mcp.compiler.Partition.Piece;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Map;

/** Orthographic preview without moving the player's camera. Larger z is closer to the eye. */
public final class Projection {
    private final BufferedImage img;
    private final double[] depths;
    private final int size;
    private V right, up, eye, center;
    private double scale;

    private Projection(int size) {
        this.size = size;
        img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        depths = new double[size * size];
        java.util.Arrays.fill(depths, Double.NEGATIVE_INFINITY);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0x162331));
        g.fillRect(0, 0, size, size);
        g.setColor(new Color(0x213344));
        int spacing = Math.max(12, size / 14);
        for (int i = size / 2 % spacing; i < size; i += spacing) {
            g.drawLine(i, 0, i, size);
            g.drawLine(0, i, size, i);
        }
        g.dispose();
    }

    public static BufferedImage render(
            Map<V, Piece> pieces, List<String> names, int max, String style) {
        check(
                List.of("solid", "material", "wireframe").contains(style),
                "shading: material, solid or wireframe");
        int cols = names.size() > 1 ? 2 : 1;
        int size = max / cols;
        BufferedImage image =
                new BufferedImage(
                        cols * size, ((names.size() + 1) / 2) * size, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(new Color(0x101921));
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        for (int i = 0; i < names.size(); i++) {
            Projection view = new Projection(size);
            view.draw(pieces, names.get(i), style);
            g.drawImage(view.img, (i % cols) * size, (i / cols) * size, null);
        }
        g.dispose();
        return image;
    }

    private V basis(V p) {
        return new V(p.dot(right), -p.dot(up), p.dot(eye));
    }

    private V pixel(V p) {
        return basis(p).minus(center).mul(scale).plus(new V(size * .5, size * .53, 0));
    }

    private void draw(Map<V, Piece> pieces, String name, String style) {
        eye =
                switch (name) {
                    case "front" -> V.Z;
                    case "back" -> V.Z.mul(-1);
                    case "top" -> V.Y;
                    case "left" -> V.X.mul(-1);
                    case "right" -> V.X;
                    case "three_quarter" -> new V(.8, .68, 1).unit();
                    default -> throw new IllegalArgumentException("Unknown view " + name);
                };
        right = eye == V.Y ? V.X : V.Y.cross(eye).unit();
        up = eye.cross(right);
        V min = new V(100, 100, 100), max = min.mul(-1);
        for (var entry : pieces.entrySet())
            for (Tri tri : entry.getValue().mesh().triangles())
                for (V p : tri.points()) {
                    V q = basis(p.plus(entry.getKey()));
                    min = min.min(q);
                    max = max.max(q);
                }
        center = min.plus(max).mul(.5);
        scale = .81 * size / Math.max(.001, Math.max(max.x() - min.x(), max.y() - min.y()));
        pieces.forEach(
                (offset, piece) -> {
                    for (var part : piece.preview()) {
                        Tri t = part.back() ? part.triangle().flip() : part.triangle();
                        V n = t.normal();
                        if ((piece.mesh().solid() || !piece.decals().isEmpty()) && n.dot(eye) <= 0)
                            continue;
                        int base =
                                style.equals("material")
                                        ? PreviewColor.rgb(
                                                part.paint() == null
                                                        ? piece.material()
                                                        : part.paint().style().material())
                                        : 0x65dcc3;
                        double k =
                                .57
                                        + .4 * n.dot(new V(-.32, .81, .49))
                                        + .09 * Math.abs(n.dot(eye));
                        int color = PreviewColor.shade(base, k);
                        triangle(
                                pixel(t.a().plus(offset)),
                                pixel(t.b().plus(offset)),
                                pixel(t.c().plus(offset)),
                                color,
                                style.equals("wireframe"));
                    }
                });
        var g = img.createGraphics();
        g.setColor(new Color(0x344555));
        g.drawRect(0, 0, size - 1, size - 1);
        g.setFont(new Font(Font.MONOSPACED, Font.BOLD, Math.max(9, size / 30)));
        g.setColor(new Color(0x94efdb));
        g.drawString(name.replace('_', ' '), size / 22, Math.max(12, size / 14));
        g.dispose();
    }

    private void triangle(V a, V b, V c, int color, boolean wire) {
        V u = b.minus(a), v = c.minus(a), lo = a.min(b).min(c), hi = a.max(b).max(c);
        double d = u.x() * v.y() - u.y() * v.x();
        if (Math.abs(d) < 1e-10) return;
        double ab = Math.hypot(u.x(), u.y()),
                ac = Math.hypot(v.x(), v.y()),
                bc = Math.hypot(b.x() - c.x(), b.y() - c.y());
        for (int y = Math.max(0, (int) lo.y()); y <= Math.min(size - 1, hi.y()); y++)
            for (int x = Math.max(0, (int) lo.x()); x <= Math.min(size - 1, hi.x()); x++) {
                double px = x + .5 - a.x(), py = y + .5 - a.y();
                double s = (px * v.y() - py * v.x()) / d,
                        t = (py * u.x() - px * u.y()) / d,
                        r = 1 - s - t;
                if (Math.min(s, Math.min(t, r)) < -1e-8) continue;
                double z = a.z() + s * u.z() + t * v.z();
                int i = y * size + x;
                if (z <= depths[i]) continue;
                depths[i] = z;
                boolean edge =
                        wire && Math.abs(d) * Math.min(s / ac, Math.min(t / ab, r / bc)) < .64;
                img.setRGB(x, y, edge ? 0x132838 : color);
            }
    }
}
