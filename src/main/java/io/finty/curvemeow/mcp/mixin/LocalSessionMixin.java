package io.finty.curvemeow.mcp.mixin;

import com.sk89q.worldedit.*;
import com.sk89q.worldedit.extension.platform.Actor;
import com.sk89q.worldedit.extent.inventory.BlockBag;

import io.finty.curvemeow.mcp.worldedit.EditRecord;
import io.finty.curvemeow.mcp.worldedit.SharedHistory;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

import java.util.LinkedList;

@Pseudo
@Mixin(targets = "com.sk89q.worldedit.LocalSession", remap = false)
abstract class LocalSessionMixin implements SharedHistory.Cursor {
    @Shadow @Final private LinkedList<EditSession> history;
    @Shadow private int historyPointer;

    @Override
    public EditSession cmcp$next(boolean redo) {
        int index = redo ? historyPointer : historyPointer - 1;
        return index < 0 || index >= history.size() ? null : history.get(index);
    }

    @Inject(method = "remember", at = @At("RETURN"))
    private void cmcp$remember(EditSession edit, CallbackInfo ci) {
        if (edit.size() == 0 || cmcp$next(false) != edit) return;
        var record = EditRecord.of(edit);
        if (record != null) record.remember((LocalSession) (Object) this, edit);
    }

    @Inject(method = "clearHistory", at = @At("RETURN"))
    private void cmcp$clear(CallbackInfo ci) {
        SharedHistory.clear((LocalSession) (Object) this);
    }

    @Inject(method = "undo", at = @At("HEAD"), cancellable = true)
    private void cmcp$undo(BlockBag bag, Actor actor, CallbackInfoReturnable<EditSession> ci) {
        SharedHistory.route((LocalSession) (Object) this, actor, false, ci::setReturnValue);
    }

    @Inject(method = "redo", at = @At("HEAD"), cancellable = true)
    private void cmcp$redo(BlockBag bag, Actor actor, CallbackInfoReturnable<EditSession> ci) {
        SharedHistory.route((LocalSession) (Object) this, actor, true, ci::setReturnValue);
    }
}
