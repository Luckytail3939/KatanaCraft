package luckytail.katanacraft.client.hydra;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.hydra.HydraGeyser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** 間欠泉: 岩の筒（深層岩・凝灰岩のブロックを輪に並べる）と、噴き上がる毒の水柱 */
public class HydraGeyserRenderer extends EntityRenderer<HydraGeyser> {
    static final ResourceLocation WATER = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/hydra/water.png");
    private static final BlockState[] ROCK = {Blocks.DEEPSLATE.defaultBlockState(), Blocks.TUFF.defaultBlockState(),
            Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.POLISHED_DEEPSLATE.defaultBlockState()};

    public HydraGeyserRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(HydraGeyser e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        float a = e.age(partial);
        int st = e.state();
        // 噴き出す順番待ち（まだ地面の下）
        if (st == HydraGeyser.WARN && a < 0) return;
        // 岩の筒: 予兆の間に地面からせり上がる
        float rise = st == HydraGeyser.WARN ? Mth.clamp(a / HydraGeyser.WARN_TIME, 0F, 1F) : 1F;
        rise = 1F - (1F - rise) * (1F - rise);
        var brd = Minecraft.getInstance().getBlockRenderer();
        int seed = e.getId();
        ps.pushPose();
        // 止まって時間がたった筒は、崩れて地面に沈む
        float crumble = st == HydraGeyser.DORMANT ? Mth.clamp((a - (HydraGeyser.DORMANT_LIFE - HydraGeyser.CRUMBLE)) / HydraGeyser.CRUMBLE, 0F, 1F) : 0F;
        ps.translate(0, -2.2F * (1F - rise) - 2.6F * crumble, 0);
        if (st == HydraGeyser.ERUPT) ps.translate((Math.random() - 0.5) * 0.06, 0, (Math.random() - 0.5) * 0.06);
        int n = 11;
        for (int i = 0; i < n; i++) {
            float ang = (float) (i * Math.PI * 2 / n) + seed * 0.37F;
            for (int layer = 0; layer < 2; layer++) {
                // 上の段は少し内側へ傾き、高さが不ぞろい
                int hsh = (seed * 31 + i * 7 + layer * 13) & 7;
                if (layer == 1 && hsh < 2) continue;
                float r = layer == 0 ? 1.85F : 1.68F;
                float sz = layer == 0 ? 1.05F : 0.8F + hsh * 0.03F;
                ps.pushPose();
                ps.translate(Mth.cos(ang) * r, layer * 0.95F, Mth.sin(ang) * r);
                ps.mulPose(Axis.YP.rotation(-ang));
                ps.mulPose(Axis.ZP.rotationDegrees(layer == 1 ? -8 : 0));
                ps.scale(sz, sz * (layer == 0 ? 1.0F : 0.9F), sz);
                ps.translate(-0.5, 0, -0.5);
                brd.renderSingleBlock(ROCK[(hsh + i) % ROCK.length], ps, buf, light, OverlayTexture.NO_OVERLAY);
                ps.popPose();
            }
        }
        ps.popPose();
        // 水柱
        if (st == HydraGeyser.ERUPT) {
            int len = e.eruptLen();
            float up = Mth.clamp(a / 5F, 0F, 1F);
            float down = Mth.clamp((len - a) / 8F, 0F, 1F);
            float h = (float) HydraGeyser.HEIGHT * up * (0.35F + 0.65F * down) + Mth.sin(a * 0.9F) * 0.4F;
            float t = e.tickCount + partial;
            VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(WATER));
            column(vc, ps, 1.55F + 0.18F * Mth.sin(t * 0.7F), 2.15F, h, t * 0.12F, 0.85F, 0xF000F0);
            column(vc, ps, 0.9F, 1.3F, h + 1.3F, t * 0.2F, 0.6F, 0xF000F0);
        } else if (st == HydraGeyser.WARN && a > HydraGeyser.WARN_TIME * 0.5F) {
            // 噴く直前: 筒の中から水がせり上がる
            float t = e.tickCount + partial;
            float h = 0.6F + (a - HydraGeyser.WARN_TIME * 0.5F) / (HydraGeyser.WARN_TIME * 0.5F) * 1.0F;
            VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(WATER));
            column(vc, ps, 1.4F, 1.4F, h, t * 0.05F, 0.75F, light);
        }
        super.render(e, yaw, partial, ps, buf, light);
    }

    /** 下が rBot・上が rTop の筒（側面のみ）。v を流して水が昇るように見せる */
    static void column(VertexConsumer vc, PoseStack ps, float rBot, float rTop, float h, float flow, float alpha, int light) {
        Matrix4f m = ps.last().pose();
        Matrix3f nm = ps.last().normal();
        int seg = 14;
        float vTop = -flow, vBot = h / 4F - flow;
        for (int i = 0; i < seg; i++) {
            float a0 = (float) (i * Math.PI * 2 / seg), a1 = (float) ((i + 1) * Math.PI * 2 / seg);
            float u0 = i / (float) seg * 2, u1 = (i + 1) / (float) seg * 2;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            v(vc, m, nm, c0 * rBot, 0, s0 * rBot, u0, vBot, alpha, light, c0, s0);
            v(vc, m, nm, c1 * rBot, 0, s1 * rBot, u1, vBot, alpha, light, c1, s1);
            v(vc, m, nm, c1 * rTop, h, s1 * rTop, u1, vTop, alpha * 0.7F, light, c1, s1);
            v(vc, m, nm, c0 * rTop, h, s0 * rTop, u0, vTop, alpha * 0.7F, light, c0, s0);
        }
    }

    static void v(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z, float u, float vv, float a, int light, float nx, float nz) {
        vc.vertex(m, x, y, z).color(1F, 1F, 1F, a).uv(u, vv).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, 0, nz).endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(HydraGeyser e) {
        return WATER;
    }
}
