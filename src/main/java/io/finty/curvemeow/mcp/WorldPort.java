package io.finty.curvemeow.mcp;

import com.google.gson.JsonObject;

import net.minecraft.server.level.ServerPlayer;

/** Keep optional platform classes out of the editor session's field and method descriptors. */
public interface WorldPort {
    static WorldPort open() {
        return Tools.worldTool("execute_worldedit")
                ? new io.finty.curvemeow.mcp.worldedit.WorldBridge()
                : null;
    }

    JsonObject call(ServerPlayer player, String name, JsonObject args);

    /** Null means the world history hasn't moved since the last RPC. */
    java.util.Collection<io.finty.curvemeow.mcp.model.Footprint> updates(ServerPlayer player);

    void clear();
}
