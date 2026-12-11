package luckytail.katanacraft.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.opengl.GL11;

/**
 * 奥行き（深度）を別の画面へ写す。
 * ふつうはそのまま写す（速い）。影MODが奥行きの形式を変えていてそのまま写せない時は、
 * 奥行きを絵として読み、奥行きとして書き直す（どんな形式でも写せる）。
 */
public final class DepthCopy {
    private DepthCopy() {}

    /** ClientModEvents で登録（assets/katanacraft/shaders/core/depth_copy.json） */
    public static ShaderInstance SHADER;

    /** from の奥行きを to へ。写せたら true。終わった後は to が描き先になっている */
    public static boolean copy(RenderTarget from, RenderTarget to) {
        clearErrors();
        to.copyDepthFrom(from);
        if (GlStateManager._getError() == GL11.GL_NO_ERROR) {
            to.bindWrite(false);
            return true;
        }
        if (SHADER == null) {
            to.bindWrite(false);
            return false;
        }
        to.bindWrite(true);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> SHADER);
        RenderSystem.setShaderTexture(0, from.getDepthTextureId());
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.vertex(-1, -1, 0).uv(0, 0).endVertex();
        b.vertex(1, -1, 0).uv(1, 0).endVertex();
        b.vertex(1, 1, 0).uv(1, 1).endVertex();
        b.vertex(-1, 1, 0).uv(0, 1).endVertex();
        BufferUploader.drawWithShader(b.end());
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.enableCull();
        boolean ok = GlStateManager._getError() == GL11.GL_NO_ERROR;
        to.bindWrite(false);
        return ok;
    }

    private static void clearErrors() {
        for (int i = 0; i < 16 && GlStateManager._getError() != GL11.GL_NO_ERROR; i++) {
            // 前に溜まったエラーを捨てる
        }
    }
}
