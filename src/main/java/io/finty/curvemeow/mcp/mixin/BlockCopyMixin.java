package io.finty.curvemeow.mcp.mixin;

import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.transform.Transform;

import io.finty.curvemeow.mcp.worldedit.EditRecord;
import io.finty.curvemeow.templates.Mpd.Group;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

import java.util.*;

@Pseudo
@Mixin(targets = "com.sk89q.worldedit.function.block.ExtentBlockCopy", remap = false)
abstract class BlockCopyMixin {
    @Shadow @Final private Extent source;
    @Shadow @Final private Extent destination;
    @Shadow @Final private BlockVector3 from;
    @Shadow @Final private BlockVector3 to;
    @Shadow @Final private Transform transform;

    @Unique private final Map<UUID, Group> cmcp$bindings = new HashMap<>();

    @Inject(method = "apply", at = @At("HEAD"))
    private void cmcp$transfer(BlockVector3 p, CallbackInfoReturnable<Boolean> ci) {
        EditRecord.copy(source, destination, from, to, transform, p, cmcp$bindings);
    }
}
