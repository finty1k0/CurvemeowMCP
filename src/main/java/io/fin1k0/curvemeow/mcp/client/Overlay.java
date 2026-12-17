package io.fin1k0.curvemeow.mcp.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;

import io.fin1k0.curvemeow.forge.Coordinates;
import io.fin1k0.curvemeow.geometry.*;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraftforge.client.event.RenderLevelStageEvent;

import org.joml.Matrix4f;

final class Overlay {
    static void draw(RenderLevelStageEvent e, Drawing drawing) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                || drawing == null
                || drawing.parts().isEmpty()) return;
        V base = drawing.origin().minus(Coordinates.v(e.getCamera().getPosition()));
        Matrix4f pose = e.getPoseStack().last().pose();
        BufferBuilder out = Tesselator.getInstance().getBuilder();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        try {
            out.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            drawing.parts()
                    .forEach(
                            (p, piece) -> {
                                V at = base.plus(p);
                                for (var part : piece.preview()) {
                                    Tri t = part.back() ? part.triangle().flip() : part.triangle();
                                    if (!piece.decals().isEmpty()
                                            && !piece.mesh().solid()
                                            && t.normal().dot(t.a().plus(at)) >= 0) continue;
                                    double shade =
                                            .55
                                                    + .45
                                                            * Math.abs(
                                                                    t.normal().y()
                                                                            + .35 * t.normal().x()
                                                                            + .15 * t.normal().z());
                                    int color =
                                            drawing.conflict()
                                                    ? 0x76ff5348
                                                    : part.paint() == null
                                                            ? 0x62000000
                                                                    | PreviewColor.shade(
                                                                            0x48eccf, shade)
                                                            : 0xd0000000
                                                                    | PreviewColor.shade(
                                                                            PreviewColor.rgb(
                                                                                    part.paint()
                                                                                            .style()
                                                                                            .material()),
                                                                            shade);
                                    vertex(out, pose, t.a().plus(at), color);
                                    vertex(out, pose, t.b().plus(at), color);
                                    vertex(out, pose, t.c().plus(at), color);
                                }
                            });
            BufferUploader.drawWithShader(out.end());
        } finally {
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
        }
    }

    static void vertex(VertexConsumer out, Matrix4f pose, V p, int color) {
        out.vertex(pose, (float) p.x(), (float) p.y(), (float) p.z()).color(color).endVertex();
    }
}
