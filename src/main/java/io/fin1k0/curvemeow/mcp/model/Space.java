package io.fin1k0.curvemeow.mcp.model;

import static io.fin1k0.curvemeow.mcp.Json.*;

import com.google.gson.*;

import io.fin1k0.curvemeow.geometry.V;

import java.util.*;
import java.util.function.Consumer;

public final class Space {
    public static double[] xyz(V v) {
        return new double[] {v.x(), v.y(), v.z()};
    }

    public static V vec(JsonObject a, String key) {
        return vector(a.get(key), key);
    }

    public static V vector(JsonElement value, String key) {
        check(
                value instanceof JsonArray && value.getAsJsonArray().size() == 3,
                "Expected [x,y,z]: " + key);
        var v = value.getAsJsonArray();
        return new V(num(v.get(0)), num(v.get(1)), num(v.get(2)));
    }

    public static int axis(JsonObject a, String key) {
        int i = List.of("X", "Y", "Z").indexOf(str(a, key, null).toUpperCase(Locale.ROOT));
        check(i >= 0, "Axis must be X, Y or Z");
        return i;
    }

    public static V along(int axis, double n) {
        return V.AXES.get(axis).mul(n);
    }

    public static V put(V v, int axis, double n) {
        return v.plus(along(axis, n - v.get(axis)));
    }

    public static boolean aligned(V p, double grid) {
        return p.mul(1 / grid).floor().mul(grid).equals(p);
    }

    public static boolean positive(V p) {
        return p.x() > 0 && p.y() > 0 && p.z() > 0;
    }

    public static void box(V lo, V hi, double step, Consumer<V> visit) {
        for (double x = lo.x(); x < hi.x(); x += step)
            for (double y = lo.y(); y < hi.y(); y += step)
                for (double z = lo.z(); z < hi.z(); z += step) visit.accept(new V(x, y, z));
    }

    public static V min(Collection<V> ps) {
        return ps.stream().reduce(V::min).orElseThrow();
    }

    public static V max(Collection<V> ps) {
        return ps.stream().reduce(V::max).orElseThrow();
    }
}
