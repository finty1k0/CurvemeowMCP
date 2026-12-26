package io.finty.curvemeow.mcp;

import net.minecraftforge.fml.common.Mod;

@Mod(CurvemeowMCP.ID)
public final class CurvemeowMCP {
    public CurvemeowMCP() {
        if (net.minecraftforge.fml.ModList.get().isLoaded("worldedit") && historyAvailable()) {
            Tools.enableWorldEdit();
            io.finty.curvemeow.mcp.worldedit.SharedHistory.install();
        }
    }

    public static boolean historyAvailable() {
        try {
            Class.forName(
                    "io.finty.curvemeow.server.EditHistory",
                    false,
                    CurvemeowMCP.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException absent) {
            com.mojang.logging.LogUtils.getLogger()
                    .warn(
                            "WorldEdit bridge requires Curvemeow with edit history (c4ace17 or"
                                    + " later)");
            return false;
        }
    }

    public static final String ID = "curvemeow_mcp";
    public static final String VERSION = "0.5.1";
}
