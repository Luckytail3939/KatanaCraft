package luckytail.katanacraft.client.arachne;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.raiju.RaijuFx;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.network.S2CArachneWarnPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * アラクネの攻撃の予告範囲（地面の赤紫の印）。縁の線を先に描き、中が内側から満ちていく。満ちた瞬間に攻撃が来る。
 * 印は中心（攻撃の出どころ）ほど濃く、外へ行くほど薄くなる。
 * 攻撃が当たった所には地面の割れ（黒い亀裂と、冷めていく紫の光）・衝撃の輪・土煙・火花を出す。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class ArachneFx {
    private ArachneFx() {}

    private record Warn(int shape, Vec3 at, float yaw, float a, float b, float start, int dur) {}

    private static final List<Warn> WARNS = new ArrayList<>();
    private static final boolean DH = net.minecraftforge.fml.ModList.get().isLoaded("distanthorizons");
    /** 下塗り（光でなく、ふつうの半透明の色）を描いている間 */
    private static boolean base;


    public static void handle(S2CArachneWarnPacket p) {
        float now = ClientKatanaState.clientTicks + Minecraft.getInstance().getFrameTime();
        if (p.shape >= S2CArachneWarnPacket.CRACK) {
            ArachneCrackFx.add(p, now);
            return;
        }
        WARNS.add(new Warn(p.shape, new Vec3(p.x, p.y + 0.06, p.z), p.yaw, p.a, p.b, now, Math.max(1, p.dur)));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        WARNS.clear();
        ArachneCrackFx.clear();
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || (WARNS.isEmpty() && ArachneCrackFx.isEmpty())) return;
        Minecraft mc = Minecraft.getInstance();
        float now = ClientKatanaState.clientTicks + event.getPartialTick();
        WARNS.removeIf(w -> now - w.start > w.dur + 5);
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        ArachneCrackFx.render(ps, buf, cam, now);   // 地面の割れ（先に描く）
        // 影MOD・DH: 明るい地面では足し合わせる光が見えにくいので、先に濃い赤紫を塗っておく
        if (event instanceof luckytail.katanacraft.client.ShaderCompat.Replay || DH) {
            VertexConsumer under = buf.getBuffer(FxTypes.GROUND);
            base = true;
            try {
                for (Warn w : WARNS) draw(ps, under, cam, w, now);
            } finally {
                base = false;
            }
            buf.endBatch(FxTypes.GROUND);
        }
        VertexConsumer vc = buf.getBuffer(FxTypes.GROUND_GLOW);
        for (Warn w : WARNS) draw(ps, vc, cam, w, now);
        buf.endBatch(FxTypes.GROUND_GLOW);
    }

    private static void draw(PoseStack ps, VertexConsumer vc, Vec3 cam, Warn w, float now) {
        float u = (now - w.start) / w.dur;
        float fill = Mth.clamp(u, 0F, 1F);
        // 満ちた後は一瞬強く光って消える
        float flash = u > 1F ? 1F - (u - 1F) * w.dur / 5F : 0F;
        float pulse = 0.7F + 0.3F * Mth.sin(now * 0.8F);
        float r = 0.95F, g = 0.15F, b = 0.4F;
        ps.pushPose();
        ps.translate(w.at.x - cam.x, w.at.y - cam.y, w.at.z - cam.z);
        ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-w.yaw));
        Matrix4f m = ps.last().pose();
        float al = 0.55F * pulse;
        final float EDGE = 0.12F;   // 外側の濃さ（中心を 1 として）
        switch (w.shape) {
            case S2CArachneWarnPacket.CIRCLE -> {
                RaijuFx.ring(ps.last(), vc, w.a, 0.1F, 0F, r, g, b, (al + flash) * 0.3F, 48);
                disc(m, vc, w.a, r, g, b, 0.12F, 0.12F * EDGE);
                float fa = 0.3F + flash * 0.5F;
                disc(m, vc, w.a * fill, r, g, b, fa, fa * Mth.lerp(fill, 1F, EDGE));
                RaijuFx.ring(ps.last(), vc, w.a * fill, 0.08F, 0F, 1F, 0.5F, 0.7F, 0.6F * Mth.lerp(fill, 1F, 0.25F), 48);
            }
            case S2CArachneWarnPacket.LINE -> {
                float hw = w.b * 0.5F;
                rectZ(m, vc, -hw, 0, hw, w.a, r, g, b, 0.12F, 0.12F * EDGE);
                float fa = 0.3F + flash * 0.5F;
                rectZ(m, vc, -hw, 0, hw, w.a * fill, r, g, b, fa, fa * Mth.lerp(fill, 1F, EDGE));
                float la = al + flash;
                rectZ(m, vc, -hw - 0.08F, 0, -hw, w.a, r, g, b, la, la * 0.2F);
                rectZ(m, vc, hw, 0, hw + 0.08F, w.a, r, g, b, la, la * 0.2F);
                // 進む向きの矢印（先ほど薄く）
                for (int i = 1; i <= 4; i++) {
                    float z = w.a * i / 5F;
                    float k = ((now * 0.15F + i * 0.25F) % 1F);
                    chevron(m, vc, z + k * 1.2F, hw * 0.6F, 1F, 0.5F, 0.7F, 0.6F * (1F - k) * (1F - 0.75F * z / w.a));
                }
            }
            case S2CArachneWarnPacket.SECTOR -> {
                fan(m, vc, w.a, w.b, r, g, b, 0.12F, 0.12F * EDGE);
                float fa = 0.32F + flash * 0.5F;
                fan(m, vc, w.a * fill, w.b, r, g, b, fa, fa * Mth.lerp(fill, 1F, EDGE));
                arc(m, vc, w.a, w.b, r, g, b, (al + flash) * 0.3F, al + flash);
            }
            default -> {
            }
        }
        ps.popPose();
    }

    private static void v(Matrix4f m, VertexConsumer vc, float x, float z, float r, float g, float b, float a) {
        if (base) vc.vertex(m, x, 0, z).color(r * 0.6F, g * 0.25F, b * 0.55F, Math.min(0.8F, a * 1.7F)).endVertex();
        else vc.vertex(m, x, 0, z).color(r, g, b, a).endVertex();
    }

    /** 円盤: 中心の濃さ ac から、縁の濃さ ae へ */
    private static void disc(Matrix4f m, VertexConsumer vc, float rad, float r, float g, float b, float ac, float ae) {
        int n = 40;
        for (int i = 0; i < n; i++) {
            float a0 = i * Mth.TWO_PI / n, a1 = (i + 1) * Mth.TWO_PI / n;
            v(m, vc, 0, 0, r, g, b, ac);
            v(m, vc, Mth.cos(a1) * rad, Mth.sin(a1) * rad, r, g, b, ae);
            v(m, vc, Mth.cos(a0) * rad, Mth.sin(a0) * rad, r, g, b, ae);
            v(m, vc, 0, 0, r, g, b, ac);
        }
    }

    private static void rect(Matrix4f m, VertexConsumer vc, float x0, float z0, float x1, float z1, float r, float g, float b, float a) {
        rectZ(m, vc, x0, z0, x1, z1, r, g, b, a, a);
    }

    /** 長方形: z0 側の濃さ a0 から、z1 側の濃さ a1 へ */
    private static void rectZ(Matrix4f m, VertexConsumer vc, float x0, float z0, float x1, float z1, float r, float g, float b, float a0, float a1) {
        v(m, vc, x0, z0, r, g, b, a0);
        v(m, vc, x0, z1, r, g, b, a1);
        v(m, vc, x1, z1, r, g, b, a1);
        v(m, vc, x1, z0, r, g, b, a0);
    }

    /** 扇（+Z が向き、半角 half 度）: 中心の濃さ ac から縁の濃さ ae へ */
    private static void fan(Matrix4f m, VertexConsumer vc, float rad, float half, float r, float g, float b, float ac, float ae) {
        int n = 20;
        float h = half * Mth.DEG_TO_RAD;
        for (int i = 0; i < n; i++) {
            float a0 = -h + 2 * h * i / n, a1 = -h + 2 * h * (i + 1) / n;
            v(m, vc, 0, 0, r, g, b, ac);
            v(m, vc, Mth.sin(a0) * rad, Mth.cos(a0) * rad, r, g, b, ae);
            v(m, vc, Mth.sin(a1) * rad, Mth.cos(a1) * rad, r, g, b, ae);
            v(m, vc, 0, 0, r, g, b, ac);
        }
    }

    /** 扇の縁（薄い）と、両脇の線（根もとが濃い） */
    private static void arc(Matrix4f m, VertexConsumer vc, float rad, float half, float r, float g, float b, float aRim, float aRoot) {
        int n = 20;
        float h = half * Mth.DEG_TO_RAD;
        for (int i = 0; i < n; i++) {
            float a0 = -h + 2 * h * i / n, a1 = -h + 2 * h * (i + 1) / n;
            v(m, vc, Mth.sin(a0) * (rad - 0.12F), Mth.cos(a0) * (rad - 0.12F), r, g, b, aRim);
            v(m, vc, Mth.sin(a0) * rad, Mth.cos(a0) * rad, r, g, b, aRim);
            v(m, vc, Mth.sin(a1) * rad, Mth.cos(a1) * rad, r, g, b, aRim);
            v(m, vc, Mth.sin(a1) * (rad - 0.12F), Mth.cos(a1) * (rad - 0.12F), r, g, b, aRim);
        }
        for (float e : new float[] {-h, h}) {
            float sx = Mth.sin(e), cz = Mth.cos(e), px = cz * 0.05F, pz = -sx * 0.05F;
            v(m, vc, -px, -pz, r, g, b, aRoot);
            v(m, vc, sx * rad - px, cz * rad - pz, r, g, b, aRim);
            v(m, vc, sx * rad + px, cz * rad + pz, r, g, b, aRim);
            v(m, vc, px, pz, r, g, b, aRoot);
        }
    }

    private static void chevron(Matrix4f m, VertexConsumer vc, float z, float w, float r, float g, float b, float a) {
        v(m, vc, -w, z - 0.5F, r, g, b, a);
        v(m, vc, -w, z - 0.3F, r, g, b, a);
        v(m, vc, 0, z, r, g, b, a);
        v(m, vc, 0, z - 0.2F, r, g, b, a);
        v(m, vc, 0, z - 0.2F, r, g, b, a);
        v(m, vc, 0, z, r, g, b, a);
        v(m, vc, w, z - 0.3F, r, g, b, a);
        v(m, vc, w, z - 0.5F, r, g, b, a);
    }
}
