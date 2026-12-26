package io.finty.curvemeow.mcp.mixin;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockStateHolder;

import io.finty.curvemeow.mcp.worldedit.EditRecord;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Pseudo
@Mixin(targets = "com.sk89q.worldedit.EditSession", remap = false)
abstract class EditSessionMixin implements EditRecord.Tracked {
    @Unique private EditRecord cmcp$trace;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void cmcp$start(CallbackInfo ci) {
        cmcp$trace = EditRecord.open((EditSession) (Object) this);
    }

    @Override
    public EditRecord cmcp$record() {
        return cmcp$trace;
    }

    @Inject(
            method =
                    "setBlock(Lcom/sk89q/worldedit/math/BlockVector3;Lcom/sk89q/worldedit/world/block/BlockStateHolder;Lcom/sk89q/worldedit/EditSession$Stage;)Z",
            at = @At("HEAD"))
    private void cmcp$before(
            BlockVector3 p,
            BlockStateHolder<?> block,
            EditSession.Stage stage,
            CallbackInfoReturnable<Boolean> ci) {
        if (cmcp$trace != null) cmcp$trace.touch(p);
    }

    @Inject(method = "close", at = @At("RETURN"))
    private void cmcp$finish(CallbackInfo ci) {
        if (cmcp$trace != null) cmcp$trace.finish((EditSession) (Object) this);
    }

    @Inject(method = "undo", at = @At("RETURN"))
    private void cmcp$undo(CallbackInfo ci) {
        if (cmcp$trace != null) cmcp$trace.restore(false);
    }

    @Inject(method = "redo", at = @At("RETURN"))
    private void cmcp$redo(CallbackInfo ci) {
        if (cmcp$trace != null) cmcp$trace.restore(true);
    }
}
