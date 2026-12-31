package luckytail.katanacraft.client.meikai;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ShaderCompat;
import luckytail.katanacraft.meikai.MeikaiLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * 冥界第一層の月と、天井の霧（雲の切れ間から月がのぞく）。
 *
 * 影MOD や Distant Horizons では、次元の空を描く仕組み（renderSky）が使われなかったり、描画の範囲が変わったりして、
 * 月が欠けたり消えたりする。そこで月は世界の描画の段に合わせて自分で描く:
 *  - ふつう: 空を描いた直後（地形や霧より先）に描く。何もかもが月の手前に来る。
 *  - 影MOD: 絵が出来上がった後に描き直す（ShaderCompat）。その時は「空の所（奥行きがいちばん奥）」にだけ描く。
 * 天井の霧の雲は、月の後に描く（切れ間から月が見える）。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class MeikaiMoon {
    private MeikaiMoon() {}

    private static final ResourceLocation FOG = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/environment/meikai_ceiling_fog.png");

    private static final boolean CEILING_FX = false;

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent e) {
        if (!MeikaiSky.inMeikai()) return;
        boolean replay = e instanceof ShaderCompat.Replay;
        RenderLevelStageEvent.Stage st = e.getStage();
        Vec3 cam = e.getCamera().getPosition();
        float t = (Minecraft.getInstance().level.getGameTime() % 240000L) + e.getPartialTick();
        if (!replay && ShaderCompat.shaderPack()) return;   // 影MOD: 後で描き直す
        if (!replay && st == RenderLevelStageEvent.Stage.AFTER_SKY) {
            MeikaiSky.drawMoon(e.getPoseStack(), cam, t, false);
        } else if (replay && st == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            // 奥行きがいちばん奥（空）の所にだけ月を描く
            GL11.glDepthRange(1.0, 1.0);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            MeikaiSky.drawMoon(e.getPoseStack(), cam, t, true);
            GL11.glDepthRange(0.0, 1.0);
        }
        // 天井の霧は雲のブロックになった（MeikaiClouds）。前の描き方は使わない
        if (CEILING_FX && ((!replay && st == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) || (replay && st == RenderLevelStageEvent.Stage.AFTER_LEVEL))) {
            drawCeilingFog(e.getPoseStack(), cam, t);
        }
    }

    /** 天井の霧の雲（大穴の上の、開いた所の高い所に、何枚も重なって流れる） */
    private static void drawCeilingFog(PoseStack ps, Vec3 cam, float t) {
        float reach = MeikaiSky.DH ? MeikaiSky.nearReach() : Math.min(Minecraft.getInstance().options.getEffectiveRenderDistance() * 16F + 200F, 900F);
        double rc = Math.sqrt(cam.x * cam.x + cam.z * cam.z);
        if (rc > MeikaiLayout.R_HOLE + 300 + reach) return;
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f m = ps.last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, FOG);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int cell = reach > 900 ? 96 : 48;
        int gx0 = Mth.floor((cam.x - reach) / cell), gx1 = Mth.floor((cam.x + reach) / cell);
        int gz0 = Mth.floor((cam.z - reach) / cell), gz1 = Mth.floor((cam.z + reach) / cell);
        int[] layers = MeikaiLayout.CEIL_LAYERS;
        for (int li = 0; li < layers.length; li++) {
            float y = layers[li];
            float drift = t * (0.02F + li * 0.008F);
            float scale = 1F / (260F + li * 90F);
            float base = 0.55F + li * 0.1F;
            for (int gx = gx0; gx <= gx1; gx++) {
                for (int gz = gz0; gz <= gz1; gz++) {
                    double x0 = gx * cell, z0 = gz * cell, x1 = x0 + cell, z1 = z0 + cell;
                    double mx = x0 + cell / 2.0, mz = z0 + cell / 2.0;
                    double r = Math.sqrt(mx * mx + mz * mz);
                    if (r > MeikaiLayout.holeRadius(Math.atan2(mz, mx)) + 200) continue;
                    v(b, m, x0, y, z0, cam, reach, drift, scale, base, li);
                    v(b, m, x1, y, z0, cam, reach, drift, scale, base, li);
                    v(b, m, x1, y, z1, cam, reach, drift, scale, base, li);
                    v(b, m, x0, y, z1, cam, reach, drift, scale, base, li);
                }
            }
        }
        BufferUploader.drawWithShader(b.end());
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        ps.popPose();
    }

    private static void v(BufferBuilder b, Matrix4f m, double x, float y, double z, Vec3 cam, float reach, float drift, float scale, float base, int li) {
        double dx = x - cam.x, dz = z - cam.z;
        float fade = MeikaiSky.DH ? Mth.clamp((reach - (float) Math.sqrt(dx * dx + dz * dz)) / (reach * 0.15F), 0F, 1F)
                : Mth.clamp(1F - (float) Math.sqrt(dx * dx + dz * dz) / reach, 0F, 1F);
        // 月（大穴の中心の真上）に近いほど、月明かりで明るく
        double r = Math.sqrt(x * x + z * z);
        float moon = (float) Mth.clamp(1 - r / 1600, 0, 1);
        float l = 0.62F + 0.33F * moon - li * 0.03F;
        float a = base * (MeikaiSky.DH ? fade : 0.25F + 0.75F * fade);
        float u = (float) ((x + drift * (li % 2 == 0 ? 1 : -0.6)) * scale + li * 0.31F), w = (float) ((z + drift * 0.35) * scale + li * 0.57F);
        b.vertex(m, (float) x, y, (float) z).uv(u, w).color(l * 0.95F, l * 0.95F, l, a).endVertex();
    }
}
