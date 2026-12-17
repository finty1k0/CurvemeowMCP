package io.fin1k0.curvemeow.mcp.operations;

import static io.fin1k0.curvemeow.mcp.Json.*;

import com.google.gson.JsonObject;

import io.fin1k0.curvemeow.mcp.InputSchema;
import io.fin1k0.curvemeow.mcp.model.Workspace;

import java.util.*;
import java.util.function.BiConsumer;

/** Registration and schema validation shared by the command families. */
final class OperationCatalog {
    private record Spec(JsonObject entry, BiConsumer<Workspace, JsonObject> action) {}

    private final Map<String, Spec> specs = new LinkedHashMap<>();

    void add(String op, String args, String doc, BiConsumer<Workspace, JsonObject> action) {
        var entry = OperationHelp.describe(op, args, doc);
        InputSchema.validate(
                entry.getAsJsonObject("inputSchema"), entry.getAsJsonObject("example"));
        if (specs.put(op, new Spec(entry, action)) != null) throw new IllegalStateException(op);
    }

    JsonObject describe(String prefix) {
        JsonObject out = obj();
        specs.forEach(
                (k, v) -> {
                    if (k.startsWith(prefix)) out.add(k, v.entry.deepCopy());
                });
        return obj(
                "units",
                "Block units, Y up, vectors [x,y,z]. ? optional. Ops use active object. Batch is"
                        + " atomic.",
                "operations",
                out);
    }

    BiConsumer<Workspace, JsonObject> validate(String op, JsonObject a) {
        Spec spec = specs.get(op);
        check(spec != null, "Unknown op. See get_operations");
        InputSchema.validate(spec.entry.getAsJsonObject("inputSchema"), a);
        return spec.action;
    }
}
