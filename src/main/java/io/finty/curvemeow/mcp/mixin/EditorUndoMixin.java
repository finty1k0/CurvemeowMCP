package io.finty.curvemeow.mcp.mixin;

import io.finty.curvemeow.forge.Messages;
import io.finty.curvemeow.forge.WorldQueries;
import io.finty.curvemeow.mcp.Tools;
import io.finty.curvemeow.mcp.worldedit.SharedHistory;
import io.finty.curvemeow.sync.*;

import net.minecraft.server.level.*;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

import java.util.List;

/**
 * The editor has already handled draft undo and cancelled any pending preview. Intercept below the
 * core's request-id deduplication boundary.
 */
@Mixin(targets = "io.finty.curvemeow.server.Edits", remap = false)
abstract class EditorUndoMixin {
    @Inject(method = "execute", at = @At("HEAD"), cancellable = true)
    private static void cmcp$undo(
            ServerPlayer player,
            ServerLevel level,
            Wire.Request r,
            CallbackInfoReturnable<Wire.Reply> ci) {
        if ((r.action() != Action.UNDO && r.action() != Action.VOLUME_UNDO)
                || !Tools.worldTool("get_edit_history")
                || !WorldQueries.dim(level).equals(r.dimension())) return;
        try {
            if (SharedHistory.editor(player))
                ci.setReturnValue(
                        new Wire.Reply(
                                r.id(),
                                r.dimension(),
                                Messages.text("reply.undo"),
                                Wire.Status.OK,
                                null,
                                0,
                                List.of()));
        } catch (RuntimeException e) {
            ci.setReturnValue(
                    new Wire.Reply(
                            r.id(),
                            r.dimension(),
                            Messages.text("edit.undo"),
                            Wire.Status.REJECTED,
                            null,
                            0,
                            List.of()));
        }
    }
}
