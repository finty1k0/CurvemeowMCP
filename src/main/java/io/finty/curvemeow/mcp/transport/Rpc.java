package io.finty.curvemeow.mcp.transport;

import static io.finty.curvemeow.mcp.Json.*;

import com.google.gson.*;

import io.finty.curvemeow.mcp.CurvemeowMCP;
import io.finty.curvemeow.mcp.ToolFailure;
import io.finty.curvemeow.mcp.Tools;

import java.util.*;
import java.util.function.BiFunction;

public final class Rpc {
    static final List<String> VERSIONS = List.of("2025-11-25", "2025-06-18", "2025-03-26");
    private final BiFunction<String, JsonObject, JsonObject> invoke;

    public Rpc(BiFunction<String, JsonObject, JsonObject> invoke) {
        this.invoke = invoke;
    }

    static JsonObject fail(JsonElement id, int code, String message) {
        return obj("jsonrpc", "2.0", "id", id, "error", obj("code", code, "message", message));
    }

    public JsonObject request(JsonObject req) {
        JsonElement id = req.get("id");
        if (!new JsonPrimitive("2.0").equals(req.get("jsonrpc"))
                || !(req.get("method") instanceof JsonPrimitive m && m.isString())
                || id != null && (!(id instanceof JsonPrimitive p) || p.isBoolean()))
            return fail(null, -32600, "Invalid request");
        if (id == null) return null;
        try {
            JsonObject params = req.has("params") ? req.getAsJsonObject("params") : obj();
            JsonObject result;
            switch (m.getAsString()) {
                case "initialize" -> {
                    String v = str(params, "protocolVersion", VERSIONS.get(0));
                    result =
                            obj(
                                    "protocolVersion",
                                    VERSIONS.contains(v) ? v : VERSIONS.get(0),
                                    "serverInfo",
                                    obj("name", "CurvemeowMCP", "version", CurvemeowMCP.VERSION),
                                    "capabilities",
                                    obj("tools", obj("listChanged", false)),
                                    "instructions",
                                    "Use tools/list. Local block units, Y up. Separate objects"
                                        + " cannot share a block. Use execute_operations for"
                                        + " batchable draft edits. WorldEdit tools use absolute"
                                        + " integer coordinates, inclusive endpoints and their own"
                                        + " execute_worldedit batch. Inspect capture_screenshot"
                                        + " with a draft view. Commit the exact preview_id only"
                                        + " when requested.");
                }
                case "ping" -> result = obj();
                case "tools/list" -> result = obj("tools", Tools.list());
                case "tools/call" -> {
                    String name = str(params, "name", null);
                    var args =
                            params.has("arguments") ? params.getAsJsonObject("arguments") : obj();
                    Tools.validate(name, args);
                    try {
                        JsonObject data = invoke.apply(name, args);
                        var image = data.remove("png");
                        var contents = new JsonArray();
                        contents.add(obj("type", "text", "text", data.toString()));
                        if (image != null)
                            contents.add(
                                    obj("type", "image", "mimeType", "image/png", "data", image));
                        result =
                                obj(
                                        "content",
                                        contents,
                                        "structuredContent",
                                        data,
                                        "isError",
                                        false);
                    } catch (RuntimeException e) {
                        JsonObject data = obj("error", ToolFailure.wrap(e).detail);
                        result =
                                obj(
                                        "isError",
                                        true,
                                        "content",
                                        List.of(obj("type", "text", "text", data.toString())),
                                        "structuredContent",
                                        data);
                    }
                }
                default -> {
                    return fail(id, -32601, "Method not found");
                }
            }
            return obj("jsonrpc", "2.0", "id", id, "result", result);
        } catch (RuntimeException e) {
            var response = fail(id, -32602, error(e));
            if (e instanceof ToolFailure failure)
                response.getAsJsonObject("error").add("data", failure.detail);
            return response;
        }
    }
}
