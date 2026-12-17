package io.fin1k0.curvemeow.mcp.client;

/** Material previews are swatches. The game model supplies the actual block sprite. */
final class PreviewColor {
    static int rgb(String material) {
        if (material.startsWith("#")) return Integer.parseInt(material.substring(1), 16);
        if (material.contains("planks")) return 0xe1ae6d;
        if (material.equals("minecraft:stone")) return 0xb7c4d1;
        if (material.contains(":white_")) return 0xf0f0ee;
        if (material.contains(":yellow_")) return 0xf5c830;
        if (material.contains(":black_")) return 0x252527;
        return 0x606060 | (material.hashCode() & 0x9f9f9f);
    }

    static int shade(int rgb, double k) {
        k = Math.min(1, k);
        return ((int) ((rgb >> 16) * k) << 16)
                | ((int) (((rgb >> 8) & 255) * k) << 8)
                | (int) ((rgb & 255) * k);
    }
}
