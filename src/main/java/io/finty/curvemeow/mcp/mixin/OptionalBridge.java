package io.finty.curvemeow.mcp.mixin;

import net.minecraftforge.fml.loading.FMLLoader;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.*;

import java.util.*;

/** Avoid even resolving WorldEdit mixin targets on installations without the optional mod. */
public final class OptionalBridge implements IMixinConfigPlugin {
    @Override
    public List<String> getMixins() {
        if (!FMLLoader.getDist().isClient()
                || FMLLoader.getLoadingModList().getModFileById("worldedit") == null)
            return List.of();
        return List.of(
                "EditSessionMixin", "BlockCopyMixin", "LocalSessionMixin", "EditorUndoMixin");
    }

    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        return true;
    }

    @Override
    public void onLoad(String name) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void acceptTargets(Set<String> mine, Set<String> others) {}

    @Override
    public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}

    @Override
    public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
