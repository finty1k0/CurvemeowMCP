package io.fin1k0.curvemeow.mcp.client;

import static io.fin1k0.curvemeow.mcp.Json.*;

import com.google.gson.JsonObject;

import io.fin1k0.curvemeow.mcp.*;

import net.minecraft.client.Minecraft;

final class Session {
    private final io.fin1k0.curvemeow.mcp.operations.Operations operations =
            new io.fin1k0.curvemeow.mcp.operations.Operations();
    private volatile boolean closed;

    Session(Minecraft mc) {}

    void close() {
        closed = true;
    }

    JsonObject call(String tool, JsonObject args) {
        check(!closed, "Session closed");
        if (tool.equals("get_addon_status"))
            return obj("version", CurveMeowMCP.VERSION, "mode", "integrated");
        if (tool.equals("get_operations")) return operations.catalog(str(args, "prefix", ""));
        throw new IllegalArgumentException("No workspace");
    }
}
