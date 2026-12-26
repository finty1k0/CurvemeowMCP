package io.finty.curvemeow.mcp.integration;

import static io.finty.curvemeow.mcp.Json.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/** Reject late queued tasks when the world pauses or the endpoint is closed. */
public final class GameThread {
    private final IntegratedServer server;
    private final UUID owner;
    private final String dimension;
    private volatile boolean closed;

    public GameThread(Minecraft mc) {
        server = mc.getSingleplayerServer();
        owner = mc.player.getUUID();
        dimension = mc.level.dimension().location().toString();
    }

    public String dimension() {
        return dimension;
    }

    public void close() {
        closed = true;
    }

    public <T> T run(Function<ServerPlayer, T> task) {
        check(!closed, "Session ended");
        var queued = new AtomicBoolean(true);
        var future =
                server.submit(
                        () -> {
                            check(
                                    queued.getAndSet(false) && !closed && !server.isPublished(),
                                    "Local server unavailable");
                            var player = server.getPlayerList().getPlayer(owner);
                            check(
                                    player != null
                                            && player.isCreative()
                                            && player.isAlive()
                                            && dimension.equals(
                                                    player.serverLevel()
                                                            .dimension()
                                                            .location()
                                                            .toString()),
                                    "Return to the original creative world or restart /cmcp");
                            return task.apply(player);
                        });
        try {
            return future.get(5, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            if (!queued.compareAndSet(true, false)) return future.join();
            throw new IllegalArgumentException("Game paused or busy. Resume Minecraft and retry.");
        } catch (InterruptedException e) {
            queued.set(false);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Session ended");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException failure) throw failure;
            throw new IllegalStateException(e);
        }
    }
}
