package io.finty.curvemeow.mcp;

import net.minecraftforge.fml.common.Mod;

@Mod(CurvemeowMCP.ID)
public final class CurvemeowMCP {
    public CurvemeowMCP() {
        if (net.minecraftforge.fml.ModList.get().isLoaded("worldedit")) {
            Tools.enableWorldEdit();
        }
    }

    public static final String ID = "curvemeow_mcp";
    public static final String VERSION = "0.5.0";
}
