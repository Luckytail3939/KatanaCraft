package luckytail.katanacraft.client.chikurai;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.network.S2CChikuraiPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * 紫電・蓄雷のクライアント側。
 *  受付時間（集めた瞬間）の間、体の周りに半透明の紫のシールドを出す。
 *  一人称の自分は、シールドの代わりに視界の端を薄紫にする。
 *  受付中に攻撃を受けて雷を放つと、シールドが弾けて消える。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class ChikuraiClient {
    private ChikuraiClient() {}

    private static final int FADE_IN = 3, FADE_OUT = 5, BURST = 8;

    private static final class Shield {
        int kind;
        int counters;
        // 「まだ閉じていない」「まだ弾けていない」は十分遠い値で表す（足し算であふれないように）
        static final long NEVER = 1L << 40;
        long open, close = NEVER, burst = -NEVER;
    }

    private static final Map<Integer, Shield> SHIELDS = new HashMap<>();

    public static void handle(S2CChikuraiPacket p) {
        long now = ClientKatanaState.clientTicks;
        if (p.state == S2CChikuraiPacket.START) {
            // 抜いて刀を立て、雷を集める（鞘に納めるのは 60）
            castMotion(p.entityId, "chikurai_cast", 2, 60);
        } else if (p.state == S2CChikuraiPacket.OPEN) {
            Shield s = new Shield();
            s.open = now;
            s.kind = p.kind;
            SHIELDS.put(p.entityId, s);
        } else if (p.state == S2CChikuraiPacket.COUNTER) {
            // 雷鏡: 反撃した瞬間に光る（シールドは残る）
            Shield s = SHIELDS.get(p.entityId);
            if (s != null) s.burst = now;
            counterMotion(p.entityId, p.target, s);
        } else {
            Shield s = SHIELDS.get(p.entityId);
            if (s == null) return;
            s.close = now;
            if (p.state == S2CChikuraiPacket.DISCHARGE) {
                s.burst = now;
                if (s.kind == S2CChikuraiPacket.KIND_CHIKURAI) castMotion(p.entityId, "chikurai_burst", 0, 17);
            }
        }
    }

    /** 蓄雷の体の動き（一人称の自分には付けない）。draw: 抜く tick / sheathe: 鞘に納まる tick */
    private static void castMotion(int id, String clip, int draw, int sheathe) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(id) instanceof net.minecraft.world.entity.player.Player pl)) return;
        if (luckytail.katanacraft.client.ClientDrawState.isDrawnOrDrawing(pl)) draw = 0; // すでに抜いている
        if (!luckytail.katanacraft.client.KatanaAnimationHooks.playThirdPerson(pl, clip, 2)) return;
        luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, draw, sheathe);
    }

    // ------------------------------------------------------------------ 雷鏡の反撃の動き

    /** 飛び道具を弾いたとき: 一太刀ずつ順に振る */
    private static final String[] COUNTER_ANIMS = {"light_1", "light_2", "light_3"};

    /** 斬撃の光。targetId があれば、その相手の体に重ねて描く */
    private record Slash(int targetId, Vec3 center, Vec3 dir, float born, double tilt, Vec3 jitter, float size) {}

    private static final java.util.List<Slash> SLASHES = new java.util.ArrayList<>();
    private static final java.util.Random RNG = new java.util.Random();

    private static void counterMotion(int casterId, int targetId, Shield s) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(casterId) instanceof net.minecraft.world.entity.player.Player pl)) return;
        int n = s != null ? s.counters++ : 0;
        Entity t = targetId >= 0 ? mc.level.getEntity(targetId) : null;
        boolean flurry = t instanceof net.minecraft.world.entity.LivingEntity;
        luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, 0, flurry ? 22 : 16);
        luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl,
                flurry ? "raikyo_flurry" : COUNTER_ANIMS[n % COUNTER_ANIMS.length], 1);
        Vec3 from = pl.position().add(0, 1.1, 0);
        Vec3 to = t != null ? t.position().add(0, t.getBbHeight() * 0.5, 0) : from.add(pl.getLookAngle().scale(2));
        Vec3 d = to.subtract(from);
        Vec3 flat = new Vec3(d.x, 0, d.z);
        if (flat.lengthSqr() > 1e-4) {
            float yaw = (float) (Mth.atan2(-flat.x, flat.z) * Mth.RAD_TO_DEG);
            pl.yBodyRot = yaw;
            pl.yBodyRotO = yaw;
            if (pl != mc.player) {
                pl.yHeadRot = yaw;
                pl.yHeadRotO = yaw;
            }
        }
        Vec3 dir = d.lengthSqr() < 1e-4 ? pl.getLookAngle() : d.normalize();
        float now = ClientKatanaState.clientTicks;
        if (flurry) {
            // 1チックに1〜2本ずつ、あらゆる向きの斬撃が相手に重なる
            int hits = luckytail.katanacraft.combat.RaikyoManager.FLURRY_HITS;
            float sz = Math.max(1.0F, Math.max(t.getBbWidth(), t.getBbHeight()) * 0.75F);
            for (int i = 0; i < hits * 2; i++) {
                Vec3 j = new Vec3(RNG.nextGaussian() * 0.25, RNG.nextGaussian() * 0.3, RNG.nextGaussian() * 0.25);
                SLASHES.add(new Slash(targetId, to, dir, now + i * 0.5F, RNG.nextDouble() * Math.PI * 2, j, sz * (0.8F + RNG.nextFloat() * 0.5F)));
            }
            // 締めの大きな一閃
            SLASHES.add(new Slash(targetId, to, dir, now + hits, 0.35, Vec3.ZERO, sz * 2.0F));
        } else {
            Vec3 at = t != null && d.length() < 6 ? to.subtract(dir.scale(0.4)) : from.add(dir.scale(1.6));
            double tilt = n % 3 == 0 ? 0.25 : n % 3 == 1 ? -0.7 : 1.1;
            SLASHES.add(new Slash(-1, at, dir, now, tilt, Vec3.ZERO, 1.3F));
        }
        while (SLASHES.size() > 96) SLASHES.remove(0);
    }

    private static void renderSlashes(PoseStack ps, MultiBufferSource.BufferSource buf, Vec3 cam, float t) {
        if (SLASHES.isEmpty()) return;
        SLASHES.removeIf(s -> t - s.born() > 5);
        Minecraft mc = Minecraft.getInstance();
        float partial = mc.getFrameTime();
        VertexConsumer vc = buf.getBuffer(RenderType.lightning());
        for (Slash s : SLASHES) {
            float u = t - s.born();
            if (u < 0) continue;
            // 一瞬で走って、すぐ消える
            float al = u < 1F ? 1F : 1F - (u - 1F) / 4F;
            float grow = Math.min(1F, u * 1.6F + 0.2F); // 描かれていく割合
            Vec3 c = s.center();
            Entity e = s.targetId() >= 0 && mc.level != null ? mc.level.getEntity(s.targetId()) : null;
            if (e != null) {
                c = new Vec3(Mth.lerp(partial, e.xo, e.getX()), Mth.lerp(partial, e.yo, e.getY()) + e.getBbHeight() * 0.5,
                        Mth.lerp(partial, e.zo, e.getZ()));
            }
            c = c.add(s.jitter());
            Vec3 side = s.dir().cross(new Vec3(0, 1, 0));
            if (side.lengthSqr() < 1e-4) side = new Vec3(1, 0, 0);
            side = side.normalize();
            Vec3 up = side.cross(s.dir()).normalize();
            Vec3 ax = side.scale(Math.cos(s.tilt())).add(up.scale(Math.sin(s.tilt())));
            float rad = s.size();
            // 相手を横切る、ゆるい弧の一閃
            Vec3 prev = null;
            int segs = 10;
            for (int j = 0; j <= segs; j++) {
                double f = j / (double) segs;
                if (f > grow) break;
                double ang = -1.0 + 2.0 * f;
                Vec3 q = c.add(ax.scale(Math.sin(ang) * rad)).add(s.dir().scale((Math.cos(ang) - 0.75) * rad * 0.6));
                if (prev != null) {
                    float mid = 1F - (float) Math.abs(f - 0.5) * 2F;
                    luckytail.katanacraft.client.raiju.RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), j, 0.015F + 0.05F * mid, 1, 0F,
                            1F, 1F, 1F, al);
                    luckytail.katanacraft.client.raiju.RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), j, 0.06F + 0.12F * mid, 1, 0F,
                            0.7F, 0.55F, 1F, al * 0.4F);
                }
                prev = q;
            }
        }
    }

    /** 0〜1: シールドの濃さ */
    private static float alpha(Shield s, float t) {
        float in = Mth.clamp((t - s.open) / FADE_IN, 0F, 1F);
        float out = t < s.close ? 1F : Mth.clamp(1F - (t - s.close) / FADE_OUT, 0F, 1F);
        return in * out;
    }

    /** 0〜1: 弾けた光 */
    private static float burst(Shield s, float t) {
        float f = (t - s.burst) / BURST;
        return f < 0F || f > 1F ? 0F : 1F - f;
    }

    private static boolean expired(Shield s, float t) {
        return s.close != Shield.NEVER && t > s.close + Math.max(FADE_OUT, BURST) + 1;
    }

    private static boolean firstPersonSelf(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        return e == mc.player && mc.options.getCameraType().isFirstPerson();
    }

    // ------------------------------------------------------------------ シールド（球）

    private static final int LAT = 14, LON = 28;

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || (SHIELDS.isEmpty() && SLASHES.isEmpty())) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        float t = ClientKatanaState.clientTicks + partial;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();

        SHIELDS.entrySet().removeIf(en -> expired(en.getValue(), t));
        for (Map.Entry<Integer, Shield> en : SHIELDS.entrySet()) {
            Entity e = mc.level.getEntity(en.getKey());
            if (e == null) continue;
            boolean fp = firstPersonSelf(e); // 一人称の自分: 球は描かない（足元の領域だけ）
            Shield s = en.getValue();
            float a = alpha(s, t), b = burst(s, t);
            if (a <= 0F && b <= 0F) continue;
            double x = Mth.lerp(partial, e.xo, e.getX()) - cam.x;
            double y = Mth.lerp(partial, e.yo, e.getY()) + e.getBbHeight() * 0.5 - cam.y;
            double z = Mth.lerp(partial, e.zo, e.getZ()) - cam.z;
            // 弾けると、ふくらんで消える
            boolean mirror = s.kind == S2CChikuraiPacket.KIND_RAIKYO;
            if (mirror) {
                // 雷鏡の領域: 足元の円（ここに入った敵を自動で斬る）
                double fy = Mth.lerp(partial, e.yo, e.getY()) + 0.08 - cam.y;
                float da = alpha(s, t);
                if (da > 0) {
                    ps.pushPose();
                    ps.translate(x, fy, z);
                    ps.mulPose(com.mojang.math.Axis.YP.rotation(t * 0.03F));
                    VertexConsumer lv = buf.getBuffer(RenderType.lightning());
                    float rr = (float) luckytail.katanacraft.combat.RaikyoManager.DOMAIN_RADIUS;
                    float pulse = 0.8F + 0.2F * Mth.sin(t * 0.4F) + burst(s, t) * 0.6F;
                    luckytail.katanacraft.client.raiju.RaijuFx.ring(ps.last(), lv, rr, 0.07F, 0F, 0.8F, 0.85F, 1F, 0.75F * da * pulse);
                    luckytail.katanacraft.client.raiju.RaijuFx.ring(ps.last(), lv, rr * 0.96F, 0.03F, 0F, 0.65F, 0.5F, 1F, 0.5F * da * pulse);
                    // 目盛り
                    for (int k = 0; k < 24; k++) {
                        float a0 = k / 24F * Mth.TWO_PI;
                        float r0 = rr - (k % 3 == 0 ? 0.45F : 0.22F);
                        luckytail.katanacraft.client.raiju.RaijuFx.bolt(ps.last(), lv,
                                new Vec3(Mth.cos(a0) * r0, 0, Mth.sin(a0) * r0), new Vec3(Mth.cos(a0) * rr, 0, Mth.sin(a0) * rr),
                                k, 0.02F, 1, 0F, 0.85F, 0.88F, 1F, 0.6F * da * pulse);
                    }
                    ps.popPose();
                }
            }
            boolean closing = t >= s.close;
            float r = Math.max(e.getBbWidth(), e.getBbHeight()) * 0.62F * (1F + (1F - b) * (b > 0F ? (closing || !mirror ? 0.45F : 0.12F) : 0F))
                    * (0.97F + 0.03F * Mth.sin(t * 0.9F));
            ps.pushPose();
            ps.translate(x, y, z);
            Matrix4f m = ps.last().pose();
            Vec3 view = new Vec3(x, y, z).normalize(); // カメラ → 球の中心
            if (!fp) {
                sphere(buf.getBuffer(RenderType.debugQuads()), m, r, view, t, a * (mirror ? 0.16F : 0.22F) + b * 0.25F, false, mirror);
                sphere(buf.getBuffer(RenderType.lightning()), m, r, view, t, a * 0.75F + b, true, mirror);
            }
            ps.popPose();
        }
        renderSlashes(ps, buf, cam, t);
        buf.endBatch(RenderType.debugQuads());
        buf.endBatch(RenderType.lightning());
    }

    /**
     * 球。手前の面だけ描く。rim = 縁ほど明るい光（加算）、それ以外は薄い紫の膜（半透明）。
     */
    private static void sphere(VertexConsumer vc, Matrix4f m, float r, Vec3 view, float t, float a, boolean rim, boolean mirror) {
        if (a <= 0.003F) return;
        for (int i = 0; i < LAT; i++) {
            float th0 = Mth.PI * i / LAT, th1 = Mth.PI * (i + 1) / LAT;
            for (int j = 0; j < LON; j++) {
                float ph0 = Mth.TWO_PI * j / LON, ph1 = Mth.TWO_PI * (j + 1) / LON;
                float thc = (th0 + th1) * 0.5F, phc = (ph0 + ph1) * 0.5F;
                double nx = Mth.sin(thc) * Mth.cos(phc), ny = Mth.cos(thc), nz = Mth.sin(thc) * Mth.sin(phc);
                double facing = nx * view.x + ny * view.y + nz * view.z; // < 0 で手前
                if (facing > 0.05) continue;
                // 雷鏡: 鏡の面のように、ひとつおきに明るさを変える
                float facet = mirror ? (((i + j) & 1) == 0 ? 1.15F : 0.75F) : 1F;
                vert(vc, m, r, th0, ph0, view, t, a * facet, rim, mirror);
                vert(vc, m, r, th1, ph0, view, t, a * facet, rim, mirror);
                vert(vc, m, r, th1, ph1, view, t, a * facet, rim, mirror);
                vert(vc, m, r, th0, ph1, view, t, a * facet, rim, mirror);
            }
        }
    }

    private static void vert(VertexConsumer vc, Matrix4f m, float r, float th, float ph, Vec3 view, float t, float a, boolean rim, boolean mirror) {
        float nx = Mth.sin(th) * Mth.cos(ph), ny = Mth.cos(th), nz = Mth.sin(th) * Mth.sin(ph);
        float d = (float) Math.abs(nx * view.x + ny * view.y + nz * view.z); // 1 = 正面、0 = 縁
        float edge = 1F - d;
        // ゆっくり流れる電気の筋
        float flow = 0.5F + 0.5F * Mth.sin(th * 9F + ph * 3F - t * 0.35F) * Mth.sin(ph * 7F + t * 0.22F);
        float k;
        float cr, cg, cb;
        if (rim) {
            k = a * (edge * edge * edge * 0.9F + flow * flow * 0.12F);
            cr = 0.70F; cg = 0.42F; cb = 1.00F;
            if (mirror) { cr = 0.80F; cg = 0.86F; cb = 1.00F; }
        } else {
            k = a * (0.55F + 0.45F * edge);
            cr = 0.55F; cg = 0.30F; cb = 0.95F;
            if (mirror) { cr = 0.70F; cg = 0.72F; cb = 0.95F; }
        }
        vc.vertex(m, nx * r, ny * r, nz * r).color(cr, cg, cb, Mth.clamp(k, 0F, 1F)).endVertex();
    }

    // ------------------------------------------------------------------ 一人称: 視界の端を薄紫に

    private static final ResourceLocation VIGNETTE = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/edge_glow.png");

    public static final IGuiOverlay EDGE = (gui, g, partialTick, width, height) -> {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !firstPersonSelf(mc.player)) return;
        Shield s = SHIELDS.get(mc.player.getId());
        if (s == null) return;
        float t = ClientKatanaState.clientTicks + partialTick;
        float a = alpha(s, t) * (0.85F + 0.15F * Mth.sin(t * 0.5F)) + burst(s, t) * 0.9F;
        if (a <= 0F) return;
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        // 縁ほど白い光の輪を、紫で加算する
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        if (s.kind == S2CChikuraiPacket.KIND_RAIKYO) RenderSystem.setShaderColor(0.40F * a, 0.42F * a, 0.55F * a, 1F);
        else RenderSystem.setShaderColor(0.42F * a, 0.24F * a, 0.62F * a, 1F);
        g.blit(VIGNETTE, 0, 0, -90, 0F, 0F, width, height, width, height);
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    };

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        SHIELDS.clear();
    }
}
