package luckytail.katanacraft.client.jorogumo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.raiju.RaijuFx;
import luckytail.katanacraft.combat.JorogumoManager;
import luckytail.katanacraft.network.S2CJorogumoPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * 紫電・絡新婦（クライアント側の見た目とカメラ）。
 *  空の紫の門 → 門から垂れる魂の糸 → 地面の蜘蛛の魔法陣 → 魔法陣どうしを結ぶ巣の糸。
 *  爆ぜた魔法陣は、紫の閃光と広がる輪を残して消える（つながる糸も切れる）。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class JorogumoClient {
    private JorogumoClient() {}

    private static final class Web {
        final Vec3[] nodes, portals;
        final int[][] edges;
        final int[] nodePortal;
        final float[] blown;
        /** 本家: 糸が切れた時刻（-1 = 残っている） */
        final float[] cut;
        final long start;
        long end = Long.MAX_VALUE;
        /** 冥糸・絡新婦（本家）: 黒い魂の糸で描く */
        final boolean meishi;
        /** 発動した位置と向き（カメラ・演出の基準） */
        Vec3 center;
        float yaw;
        Web(S2CJorogumoPacket p, long now) {
            nodes = p.nodes;
            portals = p.portals;
            edges = p.edges;
            meishi = p.meishi;
            start = now;
            blown = new float[nodes.length];
            java.util.Arrays.fill(blown, -1F);
            cut = new float[edges.length];
            java.util.Arrays.fill(cut, -1F);
            nodePortal = new int[nodes.length];
            for (int i = 0; i < nodes.length; i++) {
                int best = 0;
                for (int k = 1; k < portals.length; k++) {
                    if (horiz(portals[k], nodes[i]) < horiz(portals[best], nodes[i])) best = k;
                }
                nodePortal[i] = best;
            }
        }
    }

    private static double horiz(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return dx * dx + dz * dz;
    }

    private static final Map<Integer, Web> WEBS = new HashMap<>();

    public static void handle(S2CJorogumoPacket p) {
        long now = ClientKatanaState.clientTicks;
        switch (p.type) {
            case S2CJorogumoPacket.CREATE -> {
                Web old = WEBS.get(p.casterId);
                WEBS.put(p.casterId, new Web(p, now));
                Minecraft mc = Minecraft.getInstance();
                if (old != null) old.end = now;
                Web w = WEBS.get(p.casterId);
                if (mc.level != null && mc.level.getEntity(p.casterId) instanceof Player pl) {
                    w.center = pl.position();
                    w.yaw = pl.getYRot();
                    // 構える → 円を描く → 掲げる → 突き立てる
                    luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, 0, JorogumoManager.ARM + 4);
                    luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, "jorogumo_cast", 1);
                    if (pl == mc.player) beginCamera(w);
                } else {
                    w.center = p.nodes.length > 0 ? p.nodes[0] : Vec3.ZERO;
                }
            }
            case S2CJorogumoPacket.BLOW -> {
                Web w = WEBS.get(p.casterId);
                if (w != null && p.index >= 0 && p.index < w.blown.length) w.blown[p.index] = now;
            }
            case S2CJorogumoPacket.CUT -> {
                Web w = WEBS.get(p.casterId);
                if (w != null && p.index >= 0 && p.index < w.cut.length) w.cut[p.index] = now;
            }
            case S2CJorogumoPacket.END -> {
                Web w = WEBS.get(p.casterId);
                if (w != null && w.end == Long.MAX_VALUE) w.end = now;
            }
            default -> {
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        WEBS.clear();
        endCamera();
    }

    /** 自分が発動の演出中か（入力を止める） */
    public static boolean localActive() {
        return camWeb != null;
    }

    // ------------------------------------------------------------------ 描画

    private static final float FADE = 10F;
    /** 魔法陣の輪の分割数（多いほど重い） */
    private static final int RING_N = 20;
    /** 遠い魔法陣を簡略にして描く */
    private static boolean farLod;
    @javax.annotation.Nullable
    private static net.minecraft.client.renderer.culling.Frustum frustum;

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || WEBS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        float now = ClientKatanaState.clientTicks + partial;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        WEBS.values().removeIf(w -> now - w.end > FADE + 12);
        frustum = event.getFrustum();

        // 門の暗い穴（加算では暗くできないので、ふつうの半透明で先に描く）
        VertexConsumer dark = buf.getBuffer(RenderType.debugQuads());
        for (Web w : WEBS.values()) {
            float t = now - w.start;
            float fade = fade(w, now);
            for (int k = 0; k < w.portals.length; k++) {
                float open = portalOpen(t, k) * fade;
                if (open <= 0.01F) continue;
                Vec3 o = w.portals[k].subtract(cam);
                GateMesh.draw(ps.last().pose(), dark, o, 2.4F * ease(open), open, now, k, cam.add(o).subtract(w.portals[k]).subtract(o));
            }
        }
        buf.endBatch(RenderType.debugQuads());

        drawWebs(ps, buf.getBuffer(RenderType.lightning()), cam, now, false);
        buf.endBatch(RenderType.lightning());
        // 本家（冥糸）: 黒い糸は加算では描けないので、ふつうの半透明で色を黒紫に置きかえて描く
        boolean anyDark = false;
        for (Web w : WEBS.values()) anyDark |= w.meishi;
        if (anyDark) {
            // 地面の巣は、赤みのある薄い紫の透ける巣（SilkWeb）
            VertexConsumer floor = buf.getBuffer(luckytail.katanacraft.client.ult.FxTypes.GROUND);
            for (Web w : WEBS.values()) if (w.meishi) silk(ps, floor, cam, w, now);
            buf.endBatch(luckytail.katanacraft.client.ult.FxTypes.GROUND);
            drawWebs(ps, new DarkTint(buf.getBuffer(luckytail.katanacraft.client.ult.FxTypes.DARK)), cam, now, true);
            buf.endBatch(luckytail.katanacraft.client.ult.FxTypes.DARK);
        }
    }

    private static void drawWebs(PoseStack ps, VertexConsumer vc, Vec3 cam, float now, boolean meishiPass) {
        for (Web w : WEBS.values()) {
            if (w.meishi != meishiPass) continue;
            float t = now - w.start;
            float fade = fade(w, now);
            boolean armed = t >= JorogumoManager.ARM;
            // 空の門
            for (int k = 0; k < w.portals.length; k++) {
                float open = portalOpen(t, k) * fade;
                if (open <= 0.01F) continue;
                gate(ps, vc, cam, w.portals[k], open, now, k, t - JorogumoManager.RAISE - k * 1.2F);
            }
            // 門どうしを結ぶ雷
            if (!w.meishi && w.portals.length > 1 && portalOpen(t, w.portals.length - 1) > 0.5F) {
                int k = (int) (now * 0.35F) % w.portals.length;
                if (((int) (now * 0.7F)) % 4 != 0) {
                    Vec3 a0 = w.portals[k], a1 = w.portals[(k + 1) % w.portals.length];
                    RaijuFx.glowBolt(ps.last(), vc, a0.subtract(cam), a1.subtract(cam), (long) (now * 0.75F) * 17L + k, 0.04F, 14, 0.9F, 0.7F * fade);
                }
            }
            // 門から垂れる糸
            for (int i = 0; i < w.nodes.length && !w.meishi; i++) {        // 本家の垂れる糸も silk で描く
                if (w.blown[i] >= 0) continue;
                float f = Mth.clamp((t - threadStart(i)) / 3F, 0F, 1F);
                if (f <= 0) continue;
                Vec3 a = w.portals[w.nodePortal[i]];
                Vec3 b = w.nodes[i].add(0, 0.08, 0);
                thread(ps, vc, cam, a, b, f, now, i, 0.016F, 0.62F * fade);
            }
            // 巣の糸（魔法陣どうし）
            for (int e = 0; e < w.edges.length && !w.meishi; e++) {        // 本家の地面の巣は silk で描く
                int ia = w.edges[e][0], ib = w.edges[e][1];
                if (w.blown[ia] >= 0 || w.blown[ib] >= 0) continue;
                float g = Mth.clamp((t - (JorogumoManager.ARM - 12) - e * 0.25F) / 5F, 0F, 1F);
                if (g <= 0) continue;
                Vec3 a = w.nodes[ia].add(0, 0.3, 0), b = w.nodes[ib].add(0, 0.3, 0);
                web(ps, vc, cam, a, b, g, now, e, (armed ? 0.75F : 0.5F) * fade);
                // 紫電の雷が、ときどき糸を走る
                if (g >= 1F && ((int) (now * 0.5F) + e * 5) % 11 == 0) {
                    RaijuFx.glowBolt(ps.last(), vc, a.subtract(cam), b.subtract(cam), (long) (now * 0.5F) * 7L + e, 0.025F, 8, 0.18F, 0.55F * fade);
                }
            }
            castFx(ps, vc, cam, w, t, now, fade);
            // 蜘蛛の魔法陣
            for (int i = 0; i < w.nodes.length && !w.meishi; i++) {
                float s = Mth.clamp((t - threadStart(i) - 4F) / 5F, 0F, 1F);
                if (w.blown[i] >= 0) {
                    renderBlast(ps, vc, cam, w.nodes[i], now - w.blown[i], i);
                    continue;
                }
                if (s <= 0) continue;
                Vec3 nd = w.nodes[i];
                if (frustum != null && !frustum.isVisible(new net.minecraft.world.phys.AABB(nd.x - 2.5, nd.y - 0.5, nd.z - 2.5, nd.x + 2.5, nd.y + 1.5, nd.z + 2.5))) continue;
                farLod = nd.distanceToSqr(cam) > 26 * 26;
                float pulse = armed ? 0.75F + 0.25F * Mth.sin(now * 0.25F + i) : 0.55F;
                spider(ps, vc, cam, nd, 1.5F * ease(s), now * 0.02F + i * 0.7F, pulse * fade * s);
                farLod = false;
            }
        }
    }

    /** 本家（冥糸）の地面の巣: 糸の降りた所ごとの小さな巣と、それを結ぶ糸、張るまでの足もとの大きな巣。空の門から垂れる糸。どれも赤みのある薄い紫で透ける */
    private static void silk(PoseStack ps, VertexConsumer vc, Vec3 cam, Web w, float now) {
        float t = now - w.start, fade = fade(w, now);
        boolean armed = t >= JorogumoManager.ARM;
        for (int e = 0; e < w.edges.length; e++) {
            int ia = w.edges[e][0], ib = w.edges[e][1];
            if (w.blown[ia] >= 0 || w.blown[ib] >= 0) continue;
            float cutA = w.cut[e] < 0 ? 1F : 1F - (now - w.cut[e]) / 6F;        // 切れた糸は、ちぎれて消える
            float g = Mth.clamp((t - (JorogumoManager.ARM - 12) - e * 0.25F) / 5F, 0F, 1F);
            if (g <= 0 || cutA <= 0) continue;
            Vec3 a = w.nodes[ia].add(0, 0.3, 0), b = w.nodes[ib].add(0, 0.3, 0), prev = a;
            var out = luckytail.katanacraft.client.meishi.SilkWeb.red(luckytail.katanacraft.client.meishi.MeishiFx.silk(ps, vc, Vec3.ZERO.subtract(cam)));
            for (int j = 1; j <= 6; j++) {
                float u = j / 6F * g;
                Vec3 q = a.add(b.subtract(a).scale(u)).add(0, -0.16 * Mth.sin(u * Mth.PI), 0);
                luckytail.katanacraft.client.meishi.SilkWeb.link(prev.x, prev.y, prev.z, q.x, q.y, q.z, 0.013, (armed ? 1F : 0.7F) * fade * cutA, out);
                prev = q;
            }
        }
        // 空の門から垂れる糸
        for (int i = 0; i < w.nodes.length; i++) {
            float f = Mth.clamp((t - threadStart(i)) / 3F, 0F, 1F);
            if (f <= 0 || w.blown[i] >= 0) continue;
            Vec3 a = w.portals[w.nodePortal[i]], b = w.nodes[i];
            luckytail.katanacraft.client.meishi.SilkWeb.hang(a.x, a.y, a.z, b.x, b.y + 0.08, b.z, f, now, i, 0.018, fade,
                    luckytail.katanacraft.client.meishi.SilkWeb.red(luckytail.katanacraft.client.meishi.MeishiFx.silk(ps, vc, Vec3.ZERO.subtract(cam))));
        }
        for (int i = 0; i < w.nodes.length; i++) {
            float s = Mth.clamp((t - threadStart(i) - 4F) / 5F, 0F, 1F), al = s * fade * (armed ? 1F : 0.75F), size = 2.0F * ease(s);
            if (w.blown[i] >= 0) {      // 何度も触れられた巣は、ほどけて消える（爆ぜない）
                float u = now - w.blown[i];
                al *= 1F - u / 8F;
                size *= 1F + u * 0.05F;
            }
            if (al <= 0.01F) continue;
            Vec3 nd = w.nodes[i];
            if (frustum != null && !frustum.isVisible(new net.minecraft.world.phys.AABB(nd.x - 2.6, nd.y - 0.5, nd.z - 2.6, nd.x + 2.6, nd.y + 1, nd.z + 2.6))) continue;
            luckytail.katanacraft.client.meishi.SilkWeb.draw(size, now * 0.006 + i * 0.7, 11, 5, i * 17, ((now + i * 5) % 30F) / 30F * 1.2F, 0.5, 0, now, al, nd.distanceToSqr(cam) > 26 * 26,
                    luckytail.katanacraft.client.meishi.SilkWeb.red(luckytail.katanacraft.client.meishi.MeishiFx.silk(ps, vc, nd.add(0, 0.06, 0).subtract(cam))));
        }
        float u = t - JorogumoManager.STAB;
        if (w.center != null && u >= 0) {
            if (u < 12) luckytail.katanacraft.client.meishi.SilkWeb.ripple((JorogumoManager.OUTER_R + 1.5) * ease(Math.min(1F, u / 8F)), 1.8, 0.5 * (1 - u / 12F),
                    luckytail.katanacraft.client.meishi.SilkWeb.red(luckytail.katanacraft.client.meishi.MeishiFx.silk(ps, vc, w.center.add(0, 0.08, 0).subtract(cam))));
            float al = Mth.clamp(u / 4F, 0F, 1F) * Mth.clamp(1F - (t - JorogumoManager.ARM) / 10F, 0F, 1F) * fade;
            luckytail.katanacraft.client.meishi.SilkWeb.draw(5.8 * ease(Math.min(1F, u / 8F)), -now * 0.008, 18, 9, 3, (u % 16F) / 16F * 1.2F, 0.6, 0, now, al, false,
                    luckytail.katanacraft.client.meishi.SilkWeb.red(luckytail.katanacraft.client.meishi.MeishiFx.silk(ps, vc, w.center.add(0, 0.07, 0).subtract(cam))));
        }
    }

    /** 光の色を、黒い魂の糸の色（明るいほど黒く、縁は暗い紫）に置きかえる */
    public static final class DarkTint implements VertexConsumer {
        private final VertexConsumer d;

        public DarkTint(VertexConsumer d) {
            this.d = d;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            d.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            float l = (r + g + b) / 765F;
            d.color((int) (70 * (1 - l) + 8 * l), (int) (14 * (1 - l) + 2 * l), (int) (105 * (1 - l) + 14 * l), Math.min(255, (int) (a * 1.35F)));
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            d.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            d.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            d.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            d.normal(x, y, z);
            return this;
        }

        @Override
        public void endVertex() {
            d.endVertex();
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
            d.defaultColor(r, g, b, a);
        }

        @Override
        public void unsetDefaultColor() {
            d.unsetDefaultColor();
        }
    }

    private static float threadStart(int i) {
        return JorogumoManager.STAB + i * 0.5F;
    }

    private static float portalOpen(float t, int k) {
        return Mth.clamp((t - JorogumoManager.RAISE - k * 1.2F) / 5F, 0F, 1F);
    }

    /** 発動の演出: 刀で描く円・天へ昇る雷・突き立てた衝撃と足元の大きな魔法陣 */
    private static void castFx(PoseStack ps, VertexConsumer vc, Vec3 cam, Web w, float t, float now, float fade) {
        if (w.center == null) return;
        Vec3 c = w.center;
        int sweep = JorogumoManager.SWEEP, raise = JorogumoManager.RAISE, stab = JorogumoManager.STAB, arm = JorogumoManager.ARM;
        // 刀で描いた円（描いた所から光が残る）
        if (t > sweep && t < raise + 8) {
            float u = Mth.clamp((t - sweep) / (raise - sweep), 0F, 1F);
            float al = t < raise ? 1F : 1F - (t - raise) / 8F;
            float base = (float) Math.toRadians(-w.yaw) + Mth.PI * 0.5F;
            Vec3 prev = null;
            int n = 28;
            for (int j = 0; j <= n; j++) {
                float f = j / (float) n;
                if (f > u) break;
                float a = base + f * Mth.TWO_PI;
                Vec3 q = c.add(Mth.sin(a) * 3.0, 0.9, Mth.cos(a) * 3.0);
                if (prev != null) {
                    float tail = 1F - (u - f) * 0.7F;
                    RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), j, 0.05F, 1, 0F, 1F, 0.9F, 1F, al * tail);
                    RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), j, 0.18F, 1, 0F, 0.7F, 0.3F, 1F, al * tail * 0.45F);
                }
                prev = q;
            }
        }
        // 掲げた刀から、天と門へ昇る雷
        if (t > raise && t < stab + 2) {
            float al = Mth.clamp((t - raise) / 3F, 0F, 1F) * (t > stab ? 1F - (t - stab) / 2F : 1F);
            Vec3 tip = c.add(0, 2.7, 0);
            long sd = (long) (now * 0.75F) * 31L;
            RaijuFx.glowBolt(ps.last(), vc, tip.subtract(cam), tip.add(0, 18, 0).subtract(cam), sd, 0.12F * al, 14, 0.8F, al);
            for (int k = 0; k < w.portals.length; k++) {
                if (portalOpen(t, k) <= 0) continue;
                RaijuFx.glowBolt(ps.last(), vc, tip.subtract(cam), w.portals[k].subtract(cam), sd + k * 7L, 0.05F * al, 10, 0.6F, al * 0.8F);
            }
            RaijuFx.orb(ps.last(), vc, tip.subtract(cam), 0.5F + 0.15F * Mth.sin(now * 1.3F), sd, al);
        }
        // 突き立てた衝撃: 地を走る輪と稲妻
        float u = t - stab;
        if (u >= 0 && u < 12 && !w.meishi) {      // 本家は、淡い波が広がるだけ（silk）
            float a = 1F - u / 12F;
            ps.pushPose();
            ps.translate(c.x - cam.x, c.y + 0.1 - cam.y, c.z - cam.z);
            float r = (float) (JorogumoManager.OUTER_R + 1.5) * ease(Math.min(1F, u / 8F));
            RaijuFx.ring(ps.last(), vc, r, 0.35F * a, 0F, 0.8F, 0.35F, 1F, a);
            RaijuFx.ring(ps.last(), vc, r * 0.8F, 0.12F * a, 0F, 1F, 0.85F, 1F, a * 0.8F);
            ps.popPose();
            for (int k = 0; k < 10; k++) {
                float ang = k / 10F * Mth.TWO_PI + 0.3F;
                Vec3 e = c.add(Mth.cos(ang) * r, 0.15, Mth.sin(ang) * r);
                RaijuFx.glowBolt(ps.last(), vc, c.add(0, 0.15, 0).subtract(cam), e.subtract(cam), k * 13L + (long) u, 0.06F * a, 10, 0.5F, a);
            }
            RaijuFx.orb(ps.last(), vc, c.add(0, 0.4, 0).subtract(cam), 1.2F + u * 0.2F, 77L + (long) u, a);
        }
        // 足元の大きな蜘蛛の魔法陣（巣が張られるまで）
        if (u >= 0) {
            float al = Mth.clamp(u / 4F, 0F, 1F) * Mth.clamp(1F - (t - arm) / 10F, 0F, 1F) * fade;
            if (al > 0 && !w.meishi) spider(ps, vc, cam, c, 4.2F, -now * 0.03F, al);
        }
    }

    private static float fade(Web w, float now) {
        return w.end == Long.MAX_VALUE ? 1F : Mth.clamp(1F - (now - w.end) / FADE, 0F, 1F);
    }

    private static float ease(float f) {
        float g = 1F - f;
        return 1F - g * g * g;
    }

    /** 門から地面へ垂れる糸（少し揺れる） */
    /** 冥糸の糸（神格の技「禍津大蜘蛛」でも使う） */
    public static void thread(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, float f, float now, int seed, float w, float al) {
        Vec3 prev = a;
        int n = 6;
        for (int j = 1; j <= n; j++) {
            float u = j / (float) n * f;
            Vec3 q = a.add(b.subtract(a).scale(u));
            double sway = Mth.sin(now * 0.08F + seed + u * 3F) * 0.25 * Mth.sin(u * Mth.PI);
            q = q.add(sway, 0, sway * 0.6);
            RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), seed * 31L + j, w, 1, 0F, 0.95F, 0.9F, 1F, al);
            RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), seed * 31L + j, w * 4F, 1, 0F, 0.55F, 0.2F, 0.9F, al * 0.3F);
            prev = q;
        }
    }

    /** 地面すれすれに張られた巣の糸（わずかにたわむ）。途中に細かい横糸 */
    private static void web(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, float g, float now, int seed, float al) {
        Vec3 prev = a;
        int n = 4;
        for (int j = 1; j <= n; j++) {
            float u = j / (float) n * g;
            Vec3 q = a.add(b.subtract(a).scale(u)).add(0, -0.12 * Mth.sin(u * Mth.PI), 0);
            RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), seed * 17L + j, 0.014F, 1, 0F, 0.95F, 0.85F, 1F, al);
            RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), seed * 17L + j, 0.05F, 1, 0F, 0.6F, 0.2F, 0.95F, al * 0.3F);
            prev = q;
        }
        // ところどころに光る雫
        if (g >= 1F) {
            float u = (now * 0.01F + seed * 0.37F) % 1F;
            Vec3 q = a.add(b.subtract(a).scale(u)).add(0, -0.12 * Mth.sin(u * Mth.PI), 0);
            RaijuFx.spark(ps.last(), vc, q.subtract(cam), 0.08F, al * 0.8F);
        }
    }

    /** 刻印の字形（接線方向 u・半径方向 v の線分。-1〜1） */
    private static final float[][][] GLYPHS = {
            {{-1, -1, -1, 1}, {-1, 0, 1, 0}, {1, -1, 1, 1}},
            {{-1, 1, 0, -1}, {0, -1, 1, 1}, {-0.5F, 0.2F, 0.5F, 0.2F}},
            {{0, -1, 0, 1}, {-1, 1, 1, 1}, {-1, -0.3F, 1, -0.3F}},
            {{-1, -1, 1, 1}, {1, -1, -1, 1}},
            {{-1, 1, 1, 1}, {1, 1, 1, -1}, {1, -1, -1, -1}, {0, 1, 0, -0.2F}},
            {{-1, 0, 0, 1}, {0, 1, 1, 0}, {1, 0, 0, -1}},
    };

    /**
     * 雷蜘蛛の陣（地面に平たく描く魔法陣）。
     *  外の二重の輪と刻印の帯 → 逆へ回る八芒星 → 内の輪と回る光点 → 中心の紋（八本脚の爪）→ 浮いて回る小さな輪。
     *  頂点どうしを、ときどき紫電が走る。
     */
    private static void spider(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 at, float scale, float rot, float al) {
        float now = ClientKatanaState.clientTicks + Minecraft.getInstance().getFrameTime();
        ps.pushPose();
        ps.translate(at.x - cam.x, at.y + 0.06 - cam.y, at.z - cam.z);
        ps.scale(scale, 1F, scale);
        float R = 1.4F;
        float pulse = 0.85F + 0.15F * Mth.sin(now * 0.3F + rot * 3F);

        // 外側: 太い輪＋細い輪、その間に刻印の帯（ゆっくり回る）
        ps.pushPose();
        ps.mulPose(Axis.YP.rotation(rot));
        PoseStack.Pose pose = ps.last();
        RaijuFx.ring(pose, vc, R, 0.07F, 0F, 0.75F, 0.25F, 1F, al * pulse, RING_N);
        RaijuFx.ring(pose, vc, R * 1.08F, 0.02F, 0F, 0.95F, 0.75F, 1F, al * 0.8F, RING_N);
        RaijuFx.ring(pose, vc, R * 0.8F, 0.03F, 0F, 0.95F, 0.6F, 1F, al * 0.85F, RING_N);
        int runes = farLod ? 0 : 16;
        for (int k = 0; k < runes; k++) {
            float a = (k + 0.5F) / runes * Mth.TWO_PI;
            float[][] gl = GLYPHS[(k * 7 + 3) % GLYPHS.length];
            float rc = R * 0.9F, hu = 0.07F, hv = 0.06F;
            for (float[] sg : gl) {
                float a0 = a + sg[0] * hu / rc, a1 = a + sg[2] * hu / rc;
                float r0 = rc + sg[1] * hv, r1 = rc + sg[3] * hv;
                line(pose, vc, Mth.cos(a0) * r0, Mth.sin(a0) * r0, Mth.cos(a1) * r1, Mth.sin(a1) * r1, 0.012F, 1F, 0.85F, 1F, al * 0.9F);
            }
            // 刻印の区切り
            float d = k / (float) runes * Mth.TWO_PI;
            line(pose, vc, Mth.cos(d) * R * 0.82F, Mth.sin(d) * R * 0.82F, Mth.cos(d) * R * 0.98F, Mth.sin(d) * R * 0.98F, 0.01F, 0.8F, 0.4F, 1F, al * 0.6F);
        }
        // 外へ伸びる8本の爪（脚の名残）
        for (int k = 0; k < (farLod ? 0 : 8); k++) {
            float a = k / 8F * Mth.TWO_PI + Mth.PI / 8F;
            float r0 = R * 1.08F, r1 = R * 1.32F;
            float b = a + 0.12F;
            line(pose, vc, Mth.cos(a) * r0, Mth.sin(a) * r0, Mth.cos(b) * r1, Mth.sin(b) * r1, 0.025F, 0.9F, 0.4F, 1F, al * pulse);
            line(pose, vc, Mth.cos(b) * r1, Mth.sin(b) * r1, Mth.cos(b + 0.1F) * (r1 - 0.12F), Mth.sin(b + 0.1F) * (r1 - 0.12F), 0.02F, 1F, 0.8F, 1F, al);
        }
        ps.popPose();

        // 中: 逆に回る八芒星（四角を2つ重ねる）
        ps.pushPose();
        ps.mulPose(Axis.YP.rotation(-rot * 1.6F));
        pose = ps.last();
        float rs = R * 0.78F;
        Vec3[] pts = new Vec3[8];
        for (int k = 0; k < 8; k++) {
            float a = k / 8F * Mth.TWO_PI;
            pts[k] = new Vec3(Mth.cos(a) * rs, 0, Mth.sin(a) * rs);
        }
        for (int k = 0; k < 8; k++) {
            Vec3 p0 = pts[k], p1 = pts[(k + 3) % 8];
            line(pose, vc, (float) p0.x, (float) p0.z, (float) p1.x, (float) p1.z, 0.022F, 0.85F, 0.35F, 1F, al * pulse);
        }
        // 頂点の光
        for (int k = 0; k < 8; k++) {
            float tw = 0.5F + 0.5F * Mth.sin(now * 0.4F + k * 0.8F);
            RaijuFx.spark(pose, vc, pts[k], 0.05F + 0.03F * tw, al * (0.5F + 0.5F * tw));
        }
        // 頂点どうしを紫電が走る
        int zap = (int) (now * 0.5F + rot * 10F) % 8;
        if ((int) (now * 0.5F + rot * 7F) % 3 == 0) {
            RaijuFx.glowBolt(pose, vc, pts[zap], pts[(zap + 2) % 8], (long) (now * 0.75F) * 13L + zap, 0.02F, 6, 0.1F, al * 0.8F);
        }
        ps.popPose();

        // 内: 輪と、回る6つの光点
        ps.pushPose();
        ps.mulPose(Axis.YP.rotation(rot * 2.4F));
        pose = ps.last();
        RaijuFx.ring(pose, vc, R * 0.42F, 0.035F, 0F, 0.9F, 0.5F, 1F, al, RING_N);
        RaijuFx.ring(pose, vc, R * 0.34F, 0.012F, 0F, 1F, 0.85F, 1F, al * 0.7F, RING_N);
        for (int k = 0; k < 6; k++) {
            float a = k / 6F * Mth.TWO_PI;
            RaijuFx.spark(pose, vc, new Vec3(Mth.cos(a) * R * 0.42F, 0, Mth.sin(a) * R * 0.42F), 0.04F, al * 0.9F);
        }
        // 中心の紋: 菱形と、それを貫く十字
        float rd = R * 0.24F;
        line(pose, vc, 0, -rd, rd * 0.6F, 0, 0.02F, 1F, 0.85F, 1F, al);
        line(pose, vc, rd * 0.6F, 0, 0, rd, 0.02F, 1F, 0.85F, 1F, al);
        line(pose, vc, 0, rd, -rd * 0.6F, 0, 0.02F, 1F, 0.85F, 1F, al);
        line(pose, vc, -rd * 0.6F, 0, 0, -rd, 0.02F, 1F, 0.85F, 1F, al);
        line(pose, vc, 0, -rd * 1.3F, 0, rd * 1.3F, 0.012F, 0.9F, 0.5F, 1F, al * 0.8F);
        line(pose, vc, -rd * 1.1F, 0, rd * 1.1F, 0, 0.012F, 0.9F, 0.5F, 1F, al * 0.8F);
        ps.popPose();
        RaijuFx.spark(ps.last(), vc, new Vec3(0, 0.05, 0), 0.12F * pulse, al * 0.8F);
        ps.popPose();

        // 浮いて回る小さな輪（少し傾く）
        if (farLod) return;
        ps.pushPose();
        double bob = 0.45 + 0.08 * Mth.sin(now * 0.12F + rot * 5F);
        ps.translate(at.x - cam.x, at.y + bob * scale - cam.y, at.z - cam.z);
        ps.mulPose(Axis.YP.rotation(-rot * 3F));
        ps.mulPose(Axis.XP.rotation(0.25F));
        ps.scale(scale, 1F, scale);
        RaijuFx.ring(ps.last(), vc, R * 0.55F, 0.015F, 0F, 0.95F, 0.7F, 1F, al * 0.6F, RING_N);
        for (int k = 0; k < 3; k++) {
            float a = now * 0.08F + k / 3F * Mth.TWO_PI;
            RaijuFx.spark(ps.last(), vc, new Vec3(Mth.cos(a) * R * 0.55F, 0, Mth.sin(a) * R * 0.55F), 0.035F, al * 0.8F);
        }
        ps.popPose();
    }

    private static void circle(PoseStack.Pose pose, VertexConsumer vc, float cx, float cz, float r, float w, float al) {
        int n = 16;
        for (int j = 0; j < n; j++) {
            float a0 = j / (float) n * Mth.TWO_PI, a1 = (j + 1) / (float) n * Mth.TWO_PI;
            line(pose, vc, cx + Mth.cos(a0) * r, cz + Mth.sin(a0) * r, cx + Mth.cos(a1) * r, cz + Mth.sin(a1) * r, w, 0.95F, 0.5F, 1F, al);
        }
    }

    private static void line(PoseStack.Pose pose, VertexConsumer vc, float x0, float z0, float x1, float z1, float w,
                             float r, float g, float b, float al) {
        RaijuFx.bolt(pose, vc, new Vec3(x0, 0, z0), new Vec3(x1, 0, z1), 0, w, 1, 0F, r, g, b, al);
    }

    /** 魔法陣が爆ぜた: 閃光・広がる輪・立ち上る糸の火 */
    private static void renderBlast(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 at, float u, int seed) {
        if (u < 0 || u > 12) return;
        float a = 1F - u / 12F;
        Vec3 c = at.add(0, 0.6, 0);
        RaijuFx.orb(ps.last(), vc, c.subtract(cam), 0.9F + u * 0.5F, seed * 7L + (long) u, a * a);
        ps.pushPose();
        ps.translate(at.x - cam.x, at.y + 0.08 - cam.y, at.z - cam.z);
        float rr = 0.5F + (float) JorogumoManager.BLAST_R * ease(Math.min(1F, u / 6F));
        RaijuFx.ring(ps.last(), vc, rr, 0.18F * a, 0F, 0.8F, 0.3F, 1F, a);
        RaijuFx.ring(ps.last(), vc, rr * 0.7F, 0.06F * a, 0F, 1F, 0.8F, 1F, a * 0.7F);
        ps.popPose();
        // 魔法陣の残像が大きくなって消える
        if (u < 6) spider(ps, vc, cam, at, 1.5F + u * 0.35F, seed, (1F - u / 6F) * 0.9F);
        // 立ち上る火柱
        for (int k = 0; k < 6; k++) {
            float ang = k / 6F * Mth.TWO_PI + seed;
            Vec3 b0 = at.add(Mth.cos(ang) * 0.6, 0, Mth.sin(ang) * 0.6);
            Vec3 b1 = b0.add(Mth.cos(ang) * 0.4, 1.6 + 1.4 * a, Mth.sin(ang) * 0.4);
            RaijuFx.glowBolt(ps.last(), vc, b0.subtract(cam), b1.subtract(cam), seed * 13L + k + (long) (u * 0.5F), 0.05F * a, 5, 0.25F, a);
        }
    }

    /**
     * 空の門（王の財宝の紫版）。下向きに開く。
     *  黒い穴の中で渦を巻く光 → 逆向きに回る三重の輪と刻印 → 脈打つ棘の冠 → 縁を回る光の玉・走る雷。
     *  開いた瞬間には、光の輪が大きく弾ける。
     */
    private static void gate(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 o, float open, float now, int k, float since) {
        float e = ease(open);
        float r = 2.4F * e;
        ps.pushPose();
        ps.translate(o.x - cam.x, o.y - cam.y, o.z - cam.z);
        // 開いた瞬間の弾ける輪
        if (since >= 0 && since < 8) {
            float u = since / 8F;
            RaijuFx.ring(ps.last(), vc, 1.6F + u * 3.5F, 0.25F * (1F - u), 0F, 0.9F, 0.6F, 1F, (1F - u) * open);
            RaijuFx.orb(ps.last(), vc, Vec3.ZERO, 1.2F * (1F - u), 90 + k, (1F - u) * 0.8F);
        }
        // 波の峰の光（水面の波紋に沿って広がっていく）
        PoseStack.Pose pose = ps.last();
        for (int j = 0; j < GateMesh.WAVES; j++) {
            float rc = GateMesh.crest(r, now, k, j);
            if (rc <= r * 0.08F || rc >= r * 0.98F) continue;
            float fr = rc / r;
            float al = open * Mth.sin(fr * Mth.PI) * 0.9F;
            Vec3 prev = null;
            for (int i = 0; i <= 40; i++) {
                float a = i / 40F * Mth.TWO_PI;
                float rr = rc * GateMesh.wobble(a, now, k);
                Vec3 q = new Vec3(Mth.cos(a) * rr, GateMesh.height(rr, a, r, now, k) - 0.01, Mth.sin(a) * rr);
                if (prev != null)
                    RaijuFx.bolt(pose, vc, prev, q, j * 41L + i, 0.025F + 0.03F * (1F - fr), 1, 0F, 0.95F, 0.75F, 1F, al);
                prev = q;
            }
        }
        // 縁の光（歪んだ縁取り）
        Vec3 prevRim = null;
        for (int i = 0; i <= 48; i++) {
            float a = i / 48F * Mth.TWO_PI;
            float rr = r * GateMesh.wobble(a, now, k);
            Vec3 q = new Vec3(Mth.cos(a) * rr, GateMesh.height(rr, a, r, now, k), Mth.sin(a) * rr);
            if (prevRim != null) {
                RaijuFx.bolt(pose, vc, prevRim, q, 300L + i, 0.05F, 1, 0F, 1F, 0.85F, 1F, open);
                RaijuFx.bolt(pose, vc, prevRim, q, 300L + i, 0.22F, 1, 0F, 0.6F, 0.2F, 1F, open * 0.45F);
            }
            prevRim = q;
        }
        // 歪んだ空間の外にかかる三重の輪（交互に逆回り）と刻印
        for (int ring = 0; ring < 3; ring++) {
            ps.pushPose();
            ps.mulPose(Axis.YP.rotation(now * (ring % 2 == 0 ? 0.05F : -0.08F) * (1 + ring) + k));
            pose = ps.last();
            float rr = r * (1.75F + ring * 0.2F);
            RaijuFx.ring(pose, vc, rr, ring == 0 ? 0.14F : 0.04F, 0F, ring == 0 ? 0.8F : 0.95F, ring == 0 ? 0.3F : 0.75F, 1F, open * (1F - ring * 0.2F));
            if (ring == 1) {
                for (int j = 0; j < 20; j++) {
                    float a = j / 20F * Mth.TWO_PI;
                    float[][] gl = GLYPHS[(j * 5 + k) % GLYPHS.length];
                    for (float[] sg : gl) {
                        float a0 = a + sg[0] * 0.07F / rr, a1 = a + sg[2] * 0.07F / rr;
                        float r0 = rr - 0.12F + sg[1] * 0.05F, r1 = rr - 0.12F + sg[3] * 0.05F;
                        line(pose, vc, Mth.cos(a0) * r0, Mth.sin(a0) * r0, Mth.cos(a1) * r1, Mth.sin(a1) * r1, 0.012F, 1F, 0.85F, 1F, open * 0.85F);
                    }
                }
            }
            ps.popPose();
        }
        // 脈打つ棘の冠
        ps.pushPose();
        ps.mulPose(Axis.YP.rotation(-now * 0.03F + k));
        pose = ps.last();
        float rc = r * 2.3F;
        for (int j = 0; j < 24; j++) {
            float a = j / 24F * Mth.TWO_PI;
            float l = (j % 2 == 0 ? 0.7F : 0.35F) * (0.75F + 0.25F * Mth.sin(now * 0.35F + j * 0.9F)) * e;
            RaijuFx.bolt(pose, vc, new Vec3(Mth.cos(a) * rc, 0, Mth.sin(a) * rc), new Vec3(Mth.cos(a) * (rc + l), -l * 0.25F, Mth.sin(a) * (rc + l)),
                    j, 0.03F, 1, 0F, 0.85F, 0.4F, 1F, 0.8F * open);
        }
        ps.popPose();
        // 縁を回る光の玉と、縁を走る雷
        for (int j = 0; j < 4; j++) {
            float a = now * 0.15F + j / 4F * Mth.TWO_PI + k;
            RaijuFx.orb(ps.last(), vc, new Vec3(Mth.cos(a) * r * 1.9F, 0, Mth.sin(a) * r * 1.9F), 0.12F, 70 + j, open);
        }
        if (((int) (now * 0.75F) + k) % 3 == 0) {
            float a = (now * 0.4F + k) % Mth.TWO_PI;
            Vec3 p0 = new Vec3(Mth.cos(a) * r, 0, Mth.sin(a) * r);
            Vec3 p1 = new Vec3(Mth.cos(a + 1.4F) * r, 0, Mth.sin(a + 1.4F) * r);
            RaijuFx.glowBolt(ps.last(), vc, p0, p1, (long) (now * 0.75F) * 5L + k, 0.04F, 8, 0.35F, open);
        }
        // 下へこぼれる光の帯
        RaijuFx.glowBolt(ps.last(), vc, Vec3.ZERO, new Vec3(0, -2.5 * e, 0), (long) (now * 0.5F) + k, 0.25F * e, 4, 0.1F, 0.35F * open);
        ps.popPose();
    }

    /** 水平な円板（門の暗い穴） */
    private static void disk(Matrix4f m, VertexConsumer vc, Vec3 c, float r, float rr, float g, float b, float al) {
        int n = 24;
        for (int j = 0; j < n; j++) {
            float a0 = j / (float) n * Mth.TWO_PI, a1 = (j + 1) / (float) n * Mth.TWO_PI;
            float x = (float) c.x, y = (float) c.y, z = (float) c.z;
            vc.vertex(m, x, y, z).color(rr, g, b, al).endVertex();
            vc.vertex(m, x + Mth.cos(a0) * r, y, z + Mth.sin(a0) * r).color(rr, g, b, al * 0.6F).endVertex();
            vc.vertex(m, x + Mth.cos(a1) * r, y, z + Mth.sin(a1) * r).color(rr, g, b, al * 0.6F).endVertex();
            vc.vertex(m, x, y, z).color(rr, g, b, al).endVertex();
        }
    }

    // ------------------------------------------------------------------ カメラ（発動の演出）

    private static Web camWeb;
    private static net.minecraft.world.entity.Marker cam;
    private static net.minecraft.client.CameraType savedType;
    private static float camEye = 1.62F;
    private static float cYaw, cPitch, cRoll, cFov = 70F;
    private static Vec3 smPos, smLook;
    private static float lastFrame = -1F;
    /** 演出の長さ（巣が張られた後、少しかけて視点を戻す） */
    private static final int CAM_END = JorogumoManager.ARM + 10;

    private static void beginCamera(Web w) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (camWeb == null) savedType = mc.options.getCameraType();
        camWeb = w;
        camEye = mc.player.getEyeHeight();
        cam = new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityType.MARKER, mc.level) {
            @Override
            protected float getEyeHeight(net.minecraft.world.entity.Pose pose, net.minecraft.world.entity.EntityDimensions dims) {
                return camEye;
            }
        };
        cam.refreshDimensions();
        smPos = mc.player.getEyePosition();
        smLook = smPos.add(mc.player.getViewVector(1F).scale(6));
        cFov = (float) (double) mc.options.fov().get();
        lastFrame = -1F;
        mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        mc.setCameraEntity(cam);
    }

    private static void endCamera() {
        if (camWeb == null) return;
        Minecraft mc = Minecraft.getInstance();
        camWeb = null;
        cam = null;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (savedType != null) mc.options.setCameraType(savedType);
    }

    private record Shot(Vec3 pos, Vec3 look, float fov, float roll, float follow) {}

    private static Shot shot(Web w, float t) {
        Vec3 c = w.center;
        float yr = (float) Math.toRadians(w.yaw);
        Vec3 fwd = new Vec3(-Mth.sin(yr), 0, Mth.cos(yr));
        Vec3 side = new Vec3(-fwd.z, 0, fwd.x);
        Vec3 up = new Vec3(0, 1, 0);
        if (t < JorogumoManager.SWEEP + 2) {
            // 正面の低い所から: 低く構える姿
            return new Shot(c.add(fwd.scale(3.0)).add(side.scale(1.2)).add(up.scale(0.5)), c.add(up.scale(1.0)), 58F, -3F, 0.35F);
        }
        if (t < JorogumoManager.RAISE) {
            // 横から: 刀で円を描く
            return new Shot(c.add(side.scale(4.2)).add(fwd.scale(1.0)).add(up.scale(1.4)), c.add(up.scale(0.9)), 66F, 2F, 0.3F);
        }
        if (t < JorogumoManager.STAB) {
            // 足元から見上げる: 掲げた刀と、空に開く門
            return new Shot(c.subtract(fwd.scale(2.6)).add(side.scale(0.9)).add(up.scale(0.3)), c.add(up.scale(11.0)).add(fwd.scale(1.0)), 88F, -4F, 0.3F);
        }
        if (t < JorogumoManager.STAB + 4) {
            // 突き立てる瞬間: 寄る
            return new Shot(c.add(side.scale(2.6)).add(fwd.scale(1.6)).add(up.scale(1.2)), c.add(up.scale(0.4)), 70F, 0F, 0.6F);
        }
        // 真上から: 糸が降りて巣が広がる（ゆっくり回る）
        float u = t - JorogumoManager.STAB - 4;
        float a = yr + u * 0.025F;
        Vec3 off = new Vec3(-Mth.sin(a), 0, Mth.cos(a)).scale(3.0);
        return new Shot(c.add(off).add(up.scale(22.0 + u * 0.12)), c.subtract(off.scale(0.2)), 78F, 0F, 0.12F);
    }

    private static Vec3 unclip(Vec3 anchor, Vec3 want) {
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.world.phys.BlockHitResult hit = mc.level.clip(new net.minecraft.world.level.ClipContext(anchor, want,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, cam));
        if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return want;
        Vec3 dir = want.subtract(anchor);
        double len = dir.length();
        return len < 1e-4 ? want : anchor.add(dir.scale(Math.max(0.2, hit.getLocation().distanceTo(anchor) - 0.25) / len));
    }

    @SubscribeEvent
    public static void onRenderTick(net.minecraftforge.event.TickEvent.RenderTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.START || camWeb == null || cam == null) return;
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null || mc.level == null || !WEBS.containsValue(camWeb)) {
            endCamera();
            return;
        }
        float t = ClientKatanaState.clientTicks + event.renderTickTime - camWeb.start;
        if (t >= CAM_END) {
            endCamera();
            return;
        }
        if (mc.getCameraEntity() != cam) mc.setCameraEntity(cam);
        float dt = lastFrame < 0 ? 1F : Mth.clamp(t - lastFrame, 0F, 2F);
        lastFrame = t;
        Vec3 wantPos, wantLook;
        float wantFov, wantRoll, follow;
        Vec3 anchor = camWeb.center.add(0, 1.2, 0);
        if (t < JorogumoManager.ARM) {
            Shot s = shot(camWeb, t);
            wantPos = unclip(anchor, s.pos());
            wantLook = s.look();
            wantFov = s.fov();
            wantRoll = s.roll();
            follow = s.follow();
        } else {
            // 自分の目へ戻る
            float u = Mth.clamp((t - JorogumoManager.ARM) / (CAM_END - JorogumoManager.ARM), 0F, 1F);
            u = u * u * (3 - 2 * u);
            Shot last = shot(camWeb, JorogumoManager.ARM - 0.01F);
            Vec3 eye = p.getEyePosition(event.renderTickTime);
            Vec3 lp = unclip(anchor, last.pos());
            wantPos = lp.add(eye.subtract(lp).scale(u));
            wantLook = last.look().add(eye.add(p.getViewVector(event.renderTickTime).scale(8)).subtract(last.look()).scale(u));
            wantFov = Mth.lerp(u, last.fov(), (float) (double) mc.options.fov().get());
            wantRoll = 0F;
            follow = 0.3F + 0.7F * u;
        }
        float k = 1F - (float) Math.pow(1F - follow, dt);
        smPos = smPos.add(wantPos.subtract(smPos).scale(k));
        smLook = smLook.add(wantLook.subtract(smLook).scale(Math.min(1F, k * 1.4F)));
        cFov = Mth.lerp(Math.min(1F, k), cFov, wantFov);
        cRoll = Mth.lerp(Math.min(1F, k), cRoll, wantRoll);
        double feetY = smPos.y - camEye;
        cam.setPos(smPos.x, feetY, smPos.z);
        cam.xo = cam.xOld = smPos.x;
        cam.yo = cam.yOld = feetY;
        cam.zo = cam.zOld = smPos.z;
        Vec3 d = smLook.subtract(smPos);
        double hz = Math.sqrt(d.x * d.x + d.z * d.z);
        cYaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        cPitch = (float) (-Mth.atan2(d.y, hz) * Mth.RAD_TO_DEG);
        // 突き立てた瞬間の揺れ・門が開く震え
        float shake = 0F;
        float su = t - JorogumoManager.STAB;
        if (su >= 0 && su < 10) shake = 3.5F * (1F - su / 10F);
        float ru = t - JorogumoManager.RAISE;
        if (ru >= 0 && ru < 8) shake = Math.max(shake, 0.8F * (1F - ru / 8F));
        if (shake > 0) {
            cYaw += (float) Math.sin(t * 7.3) * shake;
            cPitch += (float) Math.cos(t * 9.1) * shake;
        }
        cam.setYRot(cYaw);
        cam.setXRot(cPitch);
        cam.yRotO = cYaw;
        cam.xRotO = cPitch;
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onCameraAngles(net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles event) {
        if (camWeb == null) return;
        event.setYaw(cYaw);
        event.setPitch(cPitch);
        event.setRoll(cRoll);
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onFov(net.minecraftforge.client.event.ViewportEvent.ComputeFov event) {
        if (camWeb != null && event.usedConfiguredFov()) event.setFOV(cFov);
    }

    @SubscribeEvent
    public static void onRenderHand(net.minecraftforge.client.event.RenderHandEvent event) {
        if (camWeb != null) event.setCanceled(true);
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void onOverlay(net.minecraftforge.client.event.RenderGuiOverlayEvent.Pre event) {
        if (camWeb != null) event.setCanceled(true);
    }

    /** 映画の黒帯・突き立てた瞬間の閃光・紫の縁 */
    @SubscribeEvent
    public static void onGuiPost(net.minecraftforge.client.event.RenderGuiEvent.Post event) {
        if (camWeb == null) return;
        float t = ClientKatanaState.clientTicks + event.getPartialTick() - camWeb.start;
        int w = event.getWindow().getGuiScaledWidth(), h = event.getWindow().getGuiScaledHeight();
        var g = event.getGuiGraphics();
        float bars = Mth.clamp(t / 6F, 0F, 1F) * Mth.clamp((CAM_END - t) / 6F, 0F, 1F);
        int bh = Math.round(h * 0.1F * bars);
        if (bh > 0) {
            g.fill(0, 0, w, bh, 0xFF000000);
            g.fill(0, h - bh, w, h, 0xFF000000);
        }
        // 紫の縁（門が開いてから）
        float edge = Mth.clamp((t - JorogumoManager.RAISE) / 6F, 0F, 1F) * bars;
        if (edge > 0) {
            int a = Math.round(90 * edge);
            int col = (a << 24) | 0x3A0A5A;
            int ew = Math.max(4, w / 14);
            g.fillGradient(0, bh, w, bh + ew, col, 0x003A0A5A);
            g.fillGradient(0, h - bh - ew, w, h - bh, 0x003A0A5A, col);
        }
        // 突き立てた瞬間の閃光
        float f = t - JorogumoManager.STAB;
        if (f >= 0 && f < 6) {
            int a = Math.round(200 * (1F - f / 6F));
            g.fill(0, 0, w, h, (a << 24) | 0xE8D8FF);
        }
    }

    @SuppressWarnings("unused")
    private static boolean alive(Entity e) {
        return e != null && e.isAlive();
    }
}
