package io.fin1k0.curvemeow.mcp.client;

import static io.fin1k0.curvemeow.mcp.Json.*;

import com.mojang.brigadier.arguments.IntegerArgumentType;

import io.fin1k0.curvemeow.mcp.*;
import io.fin1k0.curvemeow.mcp.transport.*;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

@Mod.EventBusSubscriber(modid = CurveMeowMCP.ID, value = Dist.CLIENT)
public final class LocalServer {
    private static Endpoint endpoint;
    private static Session session;

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent e) {
        e.getDispatcher()
                .register(
                        Commands.literal("cmcp")
                                .executes(c -> status())
                                .then(Commands.literal("status").executes(c -> status()))
                                .then(
                                        Commands.literal("start")
                                                .executes(c -> start(9877))
                                                .then(
                                                        Commands.argument(
                                                                        "port",
                                                                        IntegerArgumentType.integer(
                                                                                1024, 65535))
                                                                .executes(
                                                                        c ->
                                                                                start(
                                                                                        IntegerArgumentType
                                                                                                .getInteger(
                                                                                                        c,
                                                                                                        "port")))))
                                .then(
                                        Commands.literal("stop")
                                                .executes(
                                                        c -> {
                                                            stop();
                                                            return status();
                                                        })));
    }

    private static int message(String key, Object... args) {
        var player = Minecraft.getInstance().player;
        if (player != null)
            player.displayClientMessage(
                    Component.translatable("curvemeow_mcp." + key, args), false);
        return 1;
    }

    static int status() {
        return endpoint == null ? message("off") : message("on", endpoint.port());
    }

    static int start(int port) {
        var mc = Minecraft.getInstance();
        if (endpoint != null) return status();
        if (mc.getSingleplayerServer() == null
                || mc.getSingleplayerServer().isPublished()
                || mc.player == null
                || !mc.player.isCreative()) return message("requires");
        try {
            session = new Session(mc);
            endpoint =
                    new Endpoint(
                            port,
                            FMLPaths.CONFIGDIR.get().resolve("curvemeow_mcp.token"),
                            new Rpc(session::call));
        } catch (Exception ex) {
            stop();
            return message("error", error(ex));
        }
        return status();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        stop();
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (session != null && session.matches(Minecraft.getInstance()))
            Overlay.draw(e, session.overlay);
    }

    @SubscribeEvent
    public static void tick(net.minecraftforge.event.TickEvent.ClientTickEvent e) {
        if (session != null
                && e.phase == net.minecraftforge.event.TickEvent.Phase.END
                && !session.matches(Minecraft.getInstance())) stop();
    }

    static void stop() {
        if (session != null) session.close();
        if (endpoint != null) endpoint.close();
        session = null;
        endpoint = null;
    }
}
