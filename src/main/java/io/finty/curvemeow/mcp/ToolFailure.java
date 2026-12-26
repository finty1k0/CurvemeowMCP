package io.finty.curvemeow.mcp;

import static io.finty.curvemeow.mcp.Json.*;

import com.google.gson.*;

/** Machine-readable failures keep the location of a bad subcall, never its entire input. */
public final class ToolFailure extends IllegalArgumentException {
    public final JsonObject detail;

    public ToolFailure(String code, String path, String message, String hint) {
        super(message);
        detail =
                obj("code", code, "phase", "apply", "path", path, "message", message, "hint", hint);
    }

    public ToolFailure phase(String value) {
        detail.addProperty("phase", value);
        return this;
    }

    public ToolFailure target(String name) {
        detail.addProperty("target", name);
        return this;
    }

    public ToolFailure at(String prefix) {
        String tail = detail.get("path").getAsString();
        detail.addProperty("path", prefix + (tail.isEmpty() ? "" : "." + tail));
        return this;
    }

    public ToolFailure item(int i, String name) {
        detail.addProperty("index", i);
        detail.addProperty("name", name);
        String prefix = "operations[" + i + "].";
        String path = detail.get("path").getAsString();
        if (path.equals("arguments") || path.startsWith("arguments.")) {
            detail.addProperty("path", prefix + path);
            return this;
        }
        return at(prefix + "arguments");
    }

    public static ToolFailure wrap(RuntimeException ex) {
        if (ex instanceof ToolFailure f) return f;
        String msg = error(ex);
        String code =
                msg.contains("grid")
                        ? "OFF_GRID"
                        : msg.contains("outside")
                                ? "OUT_OF_BOUNDS"
                                : msg.contains("budget")
                                                || msg.contains("exceed")
                                                || msg.contains("Maximum")
                                        ? "BUDGET_EXCEEDED"
                                        : "INVALID_GEOMETRY";
        return new ToolFailure(
                code, "", msg, "Check the workspace bounds, grid and target geometry.");
    }

    public static ToolFailure invalid(String path, String message) {
        return new ToolFailure(
                "INVALID_ARGUMENT", path, message, "Check the tool input schema and target mode.");
    }

    public static ToolFailure mode(String message) {
        return new ToolFailure(
                "MODE_CONFLICT",
                "",
                message,
                "Inspect geometry_kind before editing. Never discard details implicitly.");
    }
}
