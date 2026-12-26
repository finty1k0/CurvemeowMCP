package io.finty.curvemeow.mcp;

import com.google.gson.*;

import java.util.*;

public final class Json {
    private static final Gson G = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();

    private Json() {}

    public static JsonObject obj(Object... pairs) {
        JsonObject out = new JsonObject();
        for (int i = 0; i < pairs.length; i += 2)
            out.add((String) pairs[i], G.toJsonTree(pairs[i + 1]));
        return out;
    }

    public static void check(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }

    public static boolean flag(JsonObject args, String key, boolean fallback) {
        if (!args.has(key)) return fallback;
        var value = args.get(key);
        check(value instanceof JsonPrimitive p && p.isBoolean(), "Expected boolean: " + key);
        return value.getAsBoolean();
    }

    public static String str(JsonObject a, String key, String fallback) {
        if (!a.has(key) && fallback != null) return fallback;
        JsonElement v = a.get(key);
        check(
                v instanceof JsonPrimitive p
                        && p.isString()
                        && !p.getAsString().isBlank()
                        && p.getAsString().length() <= 128,
                "Expected short string: " + key);
        return v.getAsString();
    }

    public static double num(JsonElement e) {
        check(
                e instanceof JsonPrimitive p && p.isNumber() && Double.isFinite(p.getAsDouble()),
                "Expected finite number");
        return e.getAsDouble();
    }

    public static int integer(JsonObject a, String key, int fallback, int min, int max) {
        double x = a.has(key) ? num(a.get(key)) : fallback;
        check(
                x == Math.rint(x) && x >= min && x <= max,
                key + " must be an integer in " + min + ".." + max);
        return (int) x;
    }

    public static String error(Throwable t) {
        while (t.getCause() != null) t = t.getCause();
        String msg = t.getMessage();
        return msg == null
                ? t.getClass().getSimpleName()
                : msg.substring(0, Math.min(msg.length(), 400));
    }
}
