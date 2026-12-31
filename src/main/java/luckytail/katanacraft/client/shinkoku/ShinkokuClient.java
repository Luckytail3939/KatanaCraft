package luckytail.katanacraft.client.shinkoku;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.raiei.RaieiClient;
import luckytail.katanacraft.client.raiju.RaijuFx;
import luckytail.katanacraft.combat.ShinkokuPlan;
import luckytail.katanacraft.network.S2CShinkokuPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * 奥義「神刻断ち」（クライアント側の見た目とカメラ）。
 *  時が止まる（白黒・空の巨大な時計の針が止まる）→ 金の分身が止まった世界を斬り抜け、空間に切れ目が残る
 *  → 天を貫く光の刀身 → 空から大地まで斜めに断ち割る → 裂け目が開く
 *  → 時が動き出す（切れ目が一斉に弾ける）→ すべてが裂け目へ吸い込まれる → 一点に縮んで大爆発
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class ShinkokuClient {
    private ShinkokuClient() {}

    private static final class Cast {
        final int casterId;
        final ShinkokuPlan plan;
        final long start;
        long end = Long.MAX_VALUE;
        Cast(int id, ShinkokuPlan plan, long start) { this.casterId = id; this.plan = plan; this.start = start; }
        /** 台本の時刻（すべてが止まる間は進まない） */
        float time(float partial) { return ShinkokuPlan.eff(raw(partial)); }
        float raw(float partial) { return ClientKatanaState.clientTicks + partial - start; }
        float lastT = -1;
    }

    private static final Map<Integer, Cast> CASTS = new HashMap<>();

    public static void handle(S2CShinkokuPacket p) {
        Minecraft mc = Minecraft.getInstance();
        long now = ClientKatanaState.clientTicks;
        if (p.start && p.plan != null) {
            Cast c = new Cast(p.casterId, p.plan, now);
            CASTS.put(p.casterId, c);
            RiftWorlds.prepare(worldOf(p.plan));
            if (mc.level != null && mc.level.getEntity(p.casterId) instanceof Player pl) {
                luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, 44, ShinkokuPlan.END + ShinkokuPlan.EXTRA + 4);
                luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, "shinkoku_cast", 2);
                if (pl == mc.player) beginCamera(c);
            }
        } else {
            Cast c = CASTS.get(p.casterId);
            if (c != null && c.end == Long.MAX_VALUE) {
                c.end = now;
                if (mc.level != null && mc.level.getEntity(p.casterId) instanceof Player pl) {
                    luckytail.katanacraft.client.KatanaAnimationHooks.stop(pl, 8);
                    ShinkokuFx.shatterKatana(pl);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CASTS.clear();
        endCamera();
    }

    /** 他の演出（ShinkokuFx）から見る、奥義の始まり・筋書き・時の中から見ているか */
    public record CastView(long start, ShinkokuPlan plan, boolean inside) {}

    public static java.util.List<CastView> views() {
        java.util.List<CastView> out = new java.util.ArrayList<>();
        for (Cast c : CASTS.values()) out.add(new CastView(c.start, c.plan, inside(c)));
        return out;
    }

    public static boolean any() {
        return !CASTS.isEmpty();
    }

    /** 自分が撃っている最中か（入力を止める） */
    public static boolean localActive() {
        return camCast != null;
    }

    /** 時の中から見ているか（撃った本人は範囲の外にカメラがあっても） */
    private static boolean inside(Cast c) {
        Vec3 cp = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return c == camCast || cp.distanceTo(c.plan.center) <= ShinkokuPlan.RADIUS * 2.2;
    }

    /** 鏡（ウユニ塩湖）の半径 */
    public static final float MIRROR_R = 72F;

    /**
     * 白黒と鏡の具合 {半径, 反転, 鏡の濃さ, 鏡の半径, 中心x, y, z, 向き, 時間}。かからない時は null（UltRenderer.grayPass から）
     */
    public static float[] gray(float partial) {
        for (Cast c : CASTS.values()) {
            if (!inside(c)) continue;
            float t = c.time(partial);
            float radius, invert;
            if (t < ShinkokuPlan.RESUME) {
                float f = ShinkokuPlan.stopIn(t);
                if (f <= 0F) continue;
                radius = 1.3F * f;
                invert = 0F;
            } else if (t < ShinkokuPlan.RESUME + 14) {
                float f = (t - ShinkokuPlan.RESUME) / 14F;
                radius = 1.3F * (1F - (1F - f) * (1F - f));
                invert = 1F;
            } else {
                continue;
            }
            float grow = ShinkokuPlan.stopIn(t);
            float mirror = t < ShinkokuPlan.RESUME ? 1F : Math.max(0F, 1F - (t - ShinkokuPlan.RESUME) / 14F);
            Vec3 m = c.plan.caster;
            return new float[] {radius, invert, mirror, MIRROR_R * grow, (float) m.x, (float) m.y, (float) m.z, c.plan.yaw, t};
        }
        return null;
    }

    // ------------------------------------------------------------------ 時が巻き戻って、昨日の夜になる（見た目だけ）

    private static boolean skyOverride;
    private static long skyRealStart, skyStartTick, skyTarget, skyCast = Long.MIN_VALUE;

    private static void applySky(float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { skyOverride = false; return; }
        Cast c = null;
        for (Cast x : CASTS.values()) if (inside(x)) { c = x; break; }
        long now = ClientKatanaState.clientTicks;
        if (c == null || c.time(partial) >= ShinkokuPlan.END) {
            if (skyOverride) {
                mc.level.setDayTime(skyRealStart + (now - skyStartTick));
                skyOverride = false;
            }
            return;
        }
        if (!skyOverride || skyCast != c.start) {
            if (!skyOverride) {
                skyRealStart = mc.level.getDayTime();
                skyStartTick = now;
            }
            skyCast = c.start;
            // いちばん近い過去の真夜中（近すぎる時は、もう一日前）へ
            long d = skyRealStart, day = Math.floorDiv(d, 24000L);
            long target = Math.floorMod(d, 24000L) >= 18000L ? day * 24000L + 18000L : (day - 1) * 24000L + 18000L;
            if (d - target < 8000L) target -= 24000L;
            skyTarget = target;
            skyOverride = true;
        }
        float t = c.time(partial);
        double real = skyRealStart + (now - skyStartTick) + partial;
        double back = Mth.clamp((t - (ShinkokuPlan.END - 14)) / 14F, 0F, 1F);
        back = back * back * (3 - 2 * back);
        double v = real + (skyTarget - real) * ShinkokuPlan.rewind(t);
        v = v + (real - v) * back;
        mc.level.setDayTime(dayValue(v));
    }

    /** 刻みの始まりと終わりにも（空の明るさや影 MOD の値は刻みごとに計算されることがある） */
    @SubscribeEvent
    public static void onSkyTick(TickEvent.ClientTickEvent event) {
        if (CASTS.isEmpty() && !skyOverride) return;
        applySky(event.phase == TickEvent.Phase.START ? 0F : 1F);
    }

    /**
     * 時刻を書き込む値に。巻き戻して 0 より前になったら 8 日分（月の満ち欠けが一巡りする長さ）先へずらす
     * （負の時刻は「昼夜が進まない」印として扱われ、昼に戻ってしまうため）
     */
    public static long dayValue(double v) {
        long x = (long) Math.floor(v);
        while (x < 0) x += 192000L;
        return x;
    }

    @SubscribeEvent
    public static void onSkyFrame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (CASTS.isEmpty() && !skyOverride) return;
        applySky(event.renderTickTime);
    }

    /** 満天の星の濃さ 0〜1（夜へ巻き戻ると現れ、元の時刻へ戻ると消える） */
    public static float stars(float partial) {
        float k = 0F;
        for (Cast c : CASTS.values()) {
            if (!inside(c)) continue;
            float t = c.time(partial);
            if (t >= ShinkokuPlan.END) continue;
            float back = Mth.clamp((t - (ShinkokuPlan.END - 14)) / 14F, 0F, 1F);
            float rw = ShinkokuPlan.rewind(t);
            k = Math.max(k, rw * rw * (1F - back));
        }
        return k;
    }

    /** 空の暗さ 0〜1（時が止まると暗くなり、一点が爆ぜるまで続く） */
    public static float darkness(float partial) {
        float k = 0F;
        for (Cast c : CASTS.values()) {
            if (!inside(c)) continue;
            k = Math.max(k, moonAlpha(c.time(partial)));
        }
        return k;
    }

    private static float moonAlpha(float t) {
        float in = ShinkokuPlan.stopIn(t);
        float out = Mth.clamp(1F - (t - ShinkokuPlan.BOOM) / 30F, 0F, 1F);
        return in * out;
    }

    /** 赤い月 {濃さ, 向き, 時間}（UltRenderer.bloodMoon から） */
    public static float[] moon(float partial) {
        Cast best = null;
        float a = 0F;
        for (Cast c : CASTS.values()) {
            if (!inside(c)) continue;
            float k = moonAlpha(c.time(partial));
            if (k > a) { a = k; best = c; }
        }
        return best == null ? null : new float[] {a, best.plan.yaw, best.time(partial)};
    }

    // ------------------------------------------------------------------ 吸い込まれる画面のゆがみ

    /** ClientModEvents で登録（assets/katanacraft/shaders/core/shinkoku_warp.json） */
    public static net.minecraft.client.renderer.ShaderInstance WARP_SHADER;
    private static com.mojang.blaze3d.pipeline.TextureTarget warpCopy;

    /** 亀裂のまわりの空間が波打つ強さ（亀裂が開いてから爆ぜるまで） */
    private static float rippleStrength(float t) {
        if (t < ShinkokuPlan.RIFT || t >= ShinkokuPlan.BOOM) return 0F;
        return Mth.clamp((t - ShinkokuPlan.RIFT) / 6F, 0F, 1F) * (0.85F + 0.15F * Mth.sin(t * 0.6F));
    }

    /** 世界の点（カメラから見た位置）を画面の 0〜1 へ。後ろなら fallback の方へ寄せて手前で切る。どちらも後ろなら null */
    private static float[] screenOf(Matrix4f view, Matrix4f proj, Vec3 w, Vec3 fallback) {
        org.joml.Vector4f v = view.transform(new org.joml.Vector4f((float) w.x, (float) w.y, (float) w.z, 1F));
        if (v.z > -0.5F) {
            org.joml.Vector4f f = view.transform(new org.joml.Vector4f((float) fallback.x, (float) fallback.y, (float) fallback.z, 1F));
            if (f.z > -0.5F) return null;
            float u = (-0.5F - v.z) / (f.z - v.z);
            v.lerp(f, u);
        }
        org.joml.Vector4f c = proj.transform(new org.joml.Vector4f(v));
        return new float[] {c.x / c.w * 0.5F + 0.5F, c.y / c.w * 0.5F + 0.5F};
    }

    /** ゆがみの強さ: 時が動き出すと一気に強まり、亀裂が縮むほど強くなって、爆ぜる瞬間に消える */
    private static float warpStrength(float t) {
        if (t < ShinkokuPlan.RESUME || t >= ShinkokuPlan.BOOM) return 0F;
        float in = Mth.clamp((t - ShinkokuPlan.RESUME) / 6F, 0F, 1F);
        float grow = Mth.clamp((t - ShinkokuPlan.COLLAPSE) / (ShinkokuPlan.BOOM - ShinkokuPlan.COLLAPSE), 0F, 1F);
        float pulse = 0.9F + 0.1F * Mth.sin(t * 0.8F);
        return in * (0.6F + 0.55F * grow * grow) * pulse;
    }

    @SubscribeEvent
    public static void onRenderWarp(RenderLevelStageEvent event) {
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || WARP_SHADER == null || CASTS.isEmpty()) return;
        float partial = event.getPartialTick();
        Cast best = null;
        float str = 0F, rip = 0F;
        for (Cast c : CASTS.values()) {
            if (!inside(c)) continue;
            float tt = c.time(partial);
            float k = warpStrength(tt);
            float rk = rippleStrength(tt);
            if (k + rk > str + rip) { str = k; rip = rk; best = c; }
        }
        // 光の門が出ている間は、門のまわりの空間をゆがめる
        Cast gateCast = null;
        for (Cast c : CASTS.values()) {
            float tt = c.time(partial);
            if (inside(c) && tt >= GATE_T && tt < ShinkokuPlan.SLASH + 8) { gateCast = c; break; }
        }
        if ((best == null || str + rip <= 0.01F) && gateCast == null) return;
        if (best == null || str + rip <= 0.01F) {
            best = gateCast;
            str = 0F;
            rip = 0F;
        }
        float t = best.time(partial);
        // 亀裂の両端を画面の座標へ（カメラの後ろに回った側は手前で切る）
        // 亀裂の真ん中を画面の座標へ。見る向きはカメラの角度から作る（この段階のポーズは当てにしない）
        net.minecraft.client.Camera camera = event.getCamera();
        Vec3 cp = camera.getPosition();
        float roll = camCast != null ? cRoll : 0F;
        Matrix4f view = new Matrix4f().rotation(Axis.ZP.rotationDegrees(roll))
                .rotate(Axis.XP.rotationDegrees(camera.getXRot()))
                .rotate(Axis.YP.rotationDegrees(camera.getYRot() + 180F));
        Matrix4f proj = event.getProjectionMatrix();
        Vec3 wm = best.plan.riftMid().subtract(cp);
        org.joml.Vector4f vm = view.transform(new org.joml.Vector4f((float) wm.x, (float) wm.y, (float) wm.z, 1F));
        float cx, cy;
        if (vm.z < -0.5F) {
            org.joml.Vector4f cm = proj.transform(new org.joml.Vector4f(vm));
            cx = cm.x / cm.w * 0.5F + 0.5F;
            cy = cm.y / cm.w * 0.5F + 0.5F;
        } else {
            // 真ん中が後ろにある時は、画面の外のその方向へ
            float len = (float) Math.max(1e-3, Math.sqrt(vm.x * vm.x + vm.y * vm.y));
            cx = 0.5F + vm.x / len * 1.5F;
            cy = 0.5F + vm.y / len * 1.5F;
            str *= 0.6F;
        }

        // 亀裂の線（両端）と幅を画面の座標へ: まわりの空間を波打たせる
        float[] sa = screenOf(view, proj, best.plan.riftPoint(0.02F, t).subtract(cp), best.plan.riftMid().subtract(cp));
        float[] sb = screenOf(view, proj, best.plan.riftPoint(0.98F, t).subtract(cp), best.plan.riftMid().subtract(cp));
        Vec3 nrm = edgeNormal(best.plan, best.plan.riftMid(), cp, t);
        float[] se = screenOf(view, proj, best.plan.riftMid().add(nrm.scale(ShinkokuPlan.riftWidth(t))).subtract(cp), best.plan.riftMid().subtract(cp));
        float band = 0F;
        if (se != null) {
            Minecraft mc0 = Minecraft.getInstance();
            float asp = mc0.getMainRenderTarget().width / (float) Math.max(1, mc0.getMainRenderTarget().height);
            float dx = (se[0] - cx) * asp, dy = se[1] - cy;
            band = (float) Math.sqrt(dx * dx + dy * dy);
        }
        if (sa == null || sb == null) rip = 0F;

        Minecraft mc = Minecraft.getInstance();
        com.mojang.blaze3d.pipeline.RenderTarget main = mc.getMainRenderTarget();
        boolean disp = gateCast != null && GATE_DISP_SHADER != null && drawGateDisp(event, gateCast, partial, main, view, proj);
        if (warpCopy == null || warpCopy.width != main.width || warpCopy.height != main.height) {
            if (warpCopy != null) warpCopy.destroyBuffers();
            warpCopy = new com.mojang.blaze3d.pipeline.TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            warpCopy.setFilterMode(org.lwjgl.opengl.GL11.GL_LINEAR);
        }
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, warpCopy.frameBufferId);
        com.mojang.blaze3d.platform.GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, warpCopy.width, warpCopy.height,
                org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT, org.lwjgl.opengl.GL11.GL_NEAREST);
        main.bindWrite(false);

        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.systems.RenderSystem.setShader(() -> WARP_SHADER);
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, warpCopy.getColorTextureId());
        WARP_SHADER.safeGetUniform("C").set(cx, cy);
        if (sa != null && sb != null) {
            WARP_SHADER.safeGetUniform("A").set(sa[0], sa[1]);
            WARP_SHADER.safeGetUniform("B").set(sb[0], sb[1]);
        }
        WARP_SHADER.safeGetUniform("Band").set(band);
        WARP_SHADER.safeGetUniform("Ripple").set(rip);
        WARP_SHADER.safeGetUniform("DispOn").set(disp ? 1F : 0F);
        if (disp) com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(1, dispTarget.getColorTextureId());
        WARP_SHADER.safeGetUniform("Strength").set(str);
        WARP_SHADER.safeGetUniform("Time").set(t / 20F);
        WARP_SHADER.safeGetUniform("Aspect").set(main.width / (float) Math.max(1, main.height));
        com.mojang.blaze3d.vertex.BufferBuilder b = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        b.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX);
        b.vertex(-1, -1, 0).uv(0, 0).endVertex();
        b.vertex(1, -1, 0).uv(1, 0).endVertex();
        b.vertex(1, 1, 0).uv(1, 1).endVertex();
        b.vertex(-1, 1, 0).uv(0, 1).endVertex();
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.end());
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }

    /** ClientModEvents で登録（assets/katanacraft/shaders/core/gate_disp.json） */
    public static net.minecraft.client.renderer.ShaderInstance GATE_DISP_SHADER;
    private static com.mojang.blaze3d.pipeline.TextureTarget dispTarget;

    /** 門 i の開き具合 0〜1（rain() と同じ決まり） */
    static float gateOpenK(int i, float t) {
        float ga = t - gateAppear(i);
        if (ga < 0) return 0F;
        float closeAll = Mth.clamp(1F - (t - (VOLLEY_T + VOLLEY_LEN + 4)) / 10F, 0F, 1F);
        float closeChain = Mth.clamp(1F - (t - ShinkokuPlan.SLASH) / 8F, 0F, 1F);
        return Mth.clamp(ga / 6F, 0F, 1F) * (isChainGate(i) ? closeChain : closeAll);
    }

    /** 門のまわりの「ずらし量」を半分の大きさの画面に描く。描いたら true */
    private static boolean drawGateDisp(RenderLevelStageEvent event, Cast c, float partial, com.mojang.blaze3d.pipeline.RenderTarget main,
                                        Matrix4f view, Matrix4f proj) {
        float t = c.time(partial);
        int w = Math.max(1, main.width / 2), h = Math.max(1, main.height / 2);
        if (dispTarget == null || dispTarget.width != w || dispTarget.height != h) {
            if (dispTarget != null) dispTarget.destroyBuffers();
            dispTarget = new com.mojang.blaze3d.pipeline.TextureTarget(w, h, false, Minecraft.ON_OSX);
            dispTarget.setFilterMode(org.lwjgl.opengl.GL11.GL_LINEAR);
        }
        dispTarget.setClearColor(0.5F, 0.5F, 0F, 1F);
        dispTarget.clear(Minecraft.ON_OSX);
        dispTarget.bindWrite(true);
        net.minecraft.client.Camera camera = event.getCamera();
        Vec3 cp = camera.getPosition();
        org.joml.Vector3f lv = camera.getLeftVector(), uv = camera.getUpVector();
        Vec3 right = new Vec3(-lv.x(), -lv.y(), -lv.z()), up = new Vec3(uv.x(), uv.y(), uv.z());
        // 画面の座標はカメラの角度から自分で計算する（カメラを回してもゆがみが門に付いてくる）
        Matrix4f vp = new Matrix4f(proj).mul(view);
        com.mojang.blaze3d.vertex.BufferBuilder b = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        b.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_TEX);
        int count = 0;
        for (int i = 0; i < GATE_N; i++) {
            float open = gateOpenK(i, t);
            if (open <= 0.02F) continue;
            Vec3 p = gatePos(c.plan, i).subtract(cp);
            float R = (3.2F + (i % 3) * 0.8F) * 2.6F * open;
            Vec3 rx = right.scale(R), uy = up.scale(R);
            float ph = (i * 0.37F) % 1F;
            Vec3[] q = {p.subtract(rx).subtract(uy), p.add(rx).subtract(uy), p.add(rx).add(uy), p.subtract(rx).add(uy)};
            float[][] tc = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
            float[][] nd = new float[4][];
            boolean ok = true;
            for (int k = 0; k < 4; k++) {
                org.joml.Vector4f v = vp.transform(new org.joml.Vector4f((float) q[k].x, (float) q[k].y, (float) q[k].z, 1F));
                if (v.w <= 0.1F) { ok = false; break; } // カメラの後ろ
                nd[k] = new float[] {v.x / v.w, v.y / v.w};
            }
            if (!ok) continue;
            for (int k = 0; k < 4; k++) b.vertex(nd[k][0], nd[k][1], 0).color(ph, 0F, 0F, open).uv(tc[k][0], tc[k][1]).endVertex();
            count++;
        }
        if (count == 0) {
            b.end().release();
            main.bindWrite(true);
            return false;
        }
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.systems.RenderSystem.setShader(() -> GATE_DISP_SHADER);
        GATE_DISP_SHADER.safeGetUniform("Time").set(t / 20F);
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.end());
        main.bindWrite(true); // 描く範囲（ビューポート）も画面いっぱいに戻す
        return true;
    }

    // ------------------------------------------------------------------ 吸い込まれる粒

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || CASTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        long now = ClientKatanaState.clientTicks;
        CASTS.values().removeIf(c -> now - c.start > ShinkokuPlan.BOOM + ShinkokuPlan.EXTRA + 230 || (c.end != Long.MAX_VALUE && now - c.end > 200));
        var rnd = mc.level.random;
        for (Cast c : CASTS.values()) {
            float raw = now - c.start;
            float t = ShinkokuPlan.eff(raw);
            ShinkokuPlan plan = c.plan;
            // スローの間は台本の 1 tick が何 tick にも延びる（同じ時刻の出来事は一度だけ）
            t = (float) Math.floor(t);
            if (t == c.lastT) continue;
            c.lastT = t;
            if (t == ShinkokuPlan.REW_A && inside(c)) {
                // 時が巻き戻る
                mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(luckytail.katanacraft.registry.ModSounds.TIME_REWIND.get(), 1.0F, 1.0F));
            }
            if (t == ShinkokuPlan.RIFT && inside(c)) {
                // 時が引き延ばされる
                mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(luckytail.katanacraft.registry.ModSounds.TIME_RESUME_SLOWMO.get(), 1.0F, 1.0F));
                mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.BEACON_AMBIENT, 0.5F, 1.0F));
            }
            if (t > ShinkokuPlan.RESUME && t < ShinkokuPlan.BOOM) {
                Vec3 mid = plan.riftMid();
                for (int i = 0; i < 24; i++) {
                    Vec3 q = mid.add((rnd.nextDouble() - 0.5) * 120, (rnd.nextDouble() - 0.5) * 70, (rnd.nextDouble() - 0.5) * 120);
                    Vec3 v = mid.subtract(q).scale(0.05);
                    mc.level.addParticle(i % 3 == 0 ? ParticleTypes.END_ROD : ParticleTypes.REVERSE_PORTAL, q.x, q.y, q.z, v.x, v.y, v.z);
                }
                // 地面がめくれて、かけらが亀裂の真ん中へ吸い上げられる
                for (int i = 0; i < 10; i++) {
                    double a = rnd.nextDouble() * Math.PI * 2, r = 4 + rnd.nextDouble() * 50;
                    net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.containing(plan.center.x + Math.cos(a) * r, plan.center.y + 3, plan.center.z + Math.sin(a) * r);
                    for (int dy = 0; dy < 10 && mc.level.getBlockState(bp).isAir(); dy++) bp = bp.below();
                    net.minecraft.world.level.block.state.BlockState bs = mc.level.getBlockState(bp);
                    if (bs.isAir()) continue;
                    Vec3 q = Vec3.atCenterOf(bp).add(0, 0.6, 0);
                    Vec3 v = mid.subtract(q).scale(0.035 + rnd.nextDouble() * 0.02);
                    mc.level.addParticle(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, bs), q.x, q.y, q.z, v.x, v.y, v.z);
                }
            }
            if (t == ShinkokuPlan.BOOM) scorch(plan);
            // 金の雷が地面を焦がしながら進む（通った所に焼け筋が残り、火花と煙が上がる）
            if (t >= VOLLEY_T && t <= VOLLEY_T + VOLLEY_LEN + RAIN_LIFE) {
                for (int k = 0; k < RAIN_N; k++) {
                    Object[] ray = rainRay(plan, k);
                    float lt = t - (float) ray[0];
                    if (lt < RAIN_FALL || lt > RAIN_FALL + SWEEP + 1) continue;
                    Vec3 g = sweepAt(ray, lt);
                    if (((int) t + k) % 3 == 0) {
                        Vec3 p0 = sweepAt(ray, lt - 3);
                        if (p0.distanceToSqr(g) > 0.25)
                            luckytail.katanacraft.client.ult.ScorchMarks.addPath(p0, g, plan.seed ^ 0x7711L, plan.seed + k * 31L + (long) t, 1.2, false);
                    }
                    if (rnd.nextInt(2) == 0) mc.level.addParticle(ParticleTypes.LAVA, g.x, g.y + 0.2, g.z, 0, 0, 0);
                    mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK, g.x, g.y + 0.3, g.z, rnd.nextGaussian() * 0.3, 0.2, rnd.nextGaussian() * 0.3);
                    if (rnd.nextInt(3) == 0) mc.level.addParticle(ParticleTypes.SMOKE, g.x, g.y + 0.3, g.z, 0, 0.05, 0);
                }
                luckytail.katanacraft.client.ult.ScorchMarks.ignite(plan.seed ^ 0x7711L);
                if (inside(c) && t > VOLLEY_T + 1 && t < VOLLEY_T + VOLLEY_LEN + SWEEP)
                    mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_IMPACT, 1.5F + rnd.nextFloat() * 0.5F, 0.3F));
            }
            // 巨大な刀身が顕現する音
            if (t == ShinkokuPlan.RISE && inside(c)) {
                mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, 0.5F, 1.0F));
                mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.TRIDENT_THUNDER, 0.6F, 0.9F));
            }
            // 大事な音は、カメラが遠くても聞こえるように聞く人の耳元で鳴らす
            if (inside(c)) {
                net.minecraft.client.sounds.SoundManager sm = mc.getSoundManager();
                if (t == ShinkokuPlan.RIFT) {
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(luckytail.katanacraft.registry.ModSounds.RIFT_SHATTER.get(), 0.8F, 1.0F));
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.END_PORTAL_SPAWN, 0.6F, 0.8F));
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.GLASS_BREAK, 0.5F, 0.9F));
                }
                if (t == ShinkokuPlan.RIFT + 6) sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.PORTAL_TRIGGER, 0.6F, 0.6F));
                if (t == ShinkokuPlan.RESUME) {
                    // スローモーションが終わり、吸い込まれていく
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(luckytail.katanacraft.registry.ModSounds.SLOWMO_END.get(), 1.0F, 1.0F));
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(luckytail.katanacraft.registry.ModSounds.TIME_RESUME_EXPLOSION.get(), 1.0F, 1.0F));
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.AMETHYST_CLUSTER_BREAK, 0.5F, 0.9F));
                }
                if (t > ShinkokuPlan.RESUME && t < ShinkokuPlan.BOOM && ((int) t) % 8 == 0)
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.PORTAL_AMBIENT, 0.5F + (t - ShinkokuPlan.RESUME) / 80F, 0.7F));
                if (t == ShinkokuPlan.COLLAPSE) sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.BEACON_DEACTIVATE, 0.5F, 1.0F));
                if (t == ShinkokuPlan.BOOM) {
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE, 0.45F, 1.0F));
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_THUNDER, 0.5F, 1.0F));
                }
            }
            // 門が並ぶ音・向きを揃える音・撃ち出す音・地面に落ちる音（聞く人の耳元で）
            if (t >= GATE_T && t <= VOLLEY_T + VOLLEY_LEN + 10 && inside(c)) {
                net.minecraft.client.sounds.SoundManager sm = mc.getSoundManager();
                int opens = 0;
                for (int i = 0; i < GATE_N && opens < 1; i++) {
                    if ((int) Math.floor(gateAppear(i)) == (int) t) {
                        sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(luckytail.katanacraft.registry.ModSounds.GATE_OPEN.get(), 0.8F + rnd.nextFloat() * 0.5F, 0.35F));
                        opens++;
                    }
                }
                if (t == AIM_T) sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT, 1.4F, 0.8F));
                int fires = 0, hits = 0;
                for (int k = 0; k < RAIN_N; k++) {
                    Object[] ray = rainRay(plan, k);
                    int ts = (int) Math.floor((float) ray[0]);
                    if (ts == (int) t && fires < 3) {
                        sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(luckytail.katanacraft.registry.ModSounds.GATE_FIRE.get(), 0.8F + rnd.nextFloat() * 0.4F, 0.55F));
                        fires++;
                    }
                    if ((int) Math.floor((float) ray[0] + RAIN_FALL) == (int) t && hits < 1) {
                        Vec3 b = (Vec3) ray[2];
                        sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7F + rnd.nextFloat() * 0.5F, 0.45F));
                        for (int i = 0; i < 6; i++) mc.level.addParticle(ParticleTypes.END_ROD, b.x, b.y + 0.5, b.z, rnd.nextGaussian() * 0.25, 0.2 + rnd.nextDouble() * 0.4, rnd.nextGaussian() * 0.25);
                        hits++;
                    }
                }
            }
            if (inside(c)) {
                net.minecraft.client.sounds.SoundManager sm = mc.getSoundManager();
                // 雷の鎖が伸びて、縛る
                if (t == CHAIN_T) {
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.CHAIN_BREAK, 0.6F, 1.0F));
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.TRIDENT_RIPTIDE_3, 1.2F, 0.7F));
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_IMPACT, 1.4F, 0.6F));
                }
                if (t > CHAIN_T && t < BIND_T && ((int) t) % 2 == 0)
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.CHAIN_STEP, 0.6F + (t - CHAIN_T) * 0.05F, 0.8F));
                if (t == BIND_T) {
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.CHAIN_PLACE, 0.5F, 1.0F));
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.ANVIL_LAND, 0.6F, 0.6F));
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_THUNDER, 1.2F, 0.6F));
                }
                // 鎖のまわりで弾ける雷
                if (t > BIND_T && t < ShinkokuPlan.SLASH - 9 && ((int) t) % 5 == 0)
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_IMPACT, 1.6F + rnd.nextFloat() * 0.4F, 0.25F));
                // 一閃で鎖が砕ける
                if (t == ShinkokuPlan.SLASH + 1) sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.CHAIN_BREAK, 0.5F, 1.0F));
                // 鎖で宙へ吊り上げる
                if (t > ShinkokuPlan.LIFT_T && t < ShinkokuPlan.LIFT_T + ShinkokuPlan.LIFT_LEN && ((int) t) % 4 == 0)
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.CHAIN_STEP,
                            0.6F + (t - ShinkokuPlan.LIFT_T) / 60F, 0.9F));
                if (t == ShinkokuPlan.LIFT_T + ShinkokuPlan.LIFT_LEN) {
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.CHAIN_PLACE, 0.6F, 1.0F));
                    sm.play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, 0.8F, 0.8F));
                }
            }
            // 爆風: 外へ吹き飛ぶ煙・炎・地面のかけら（衝撃の輪に合わせて）
            float bt = t - ShinkokuPlan.BOOM;
            if (bt >= 0 && bt < 24 && inside(c)) {
                Vec3 g = new Vec3(plan.center.x, plan.center.y + 0.5, plan.center.z);
                float x = Mth.clamp(bt / 26F, 0F, 1F);
                double R = 120 * 1.3 * (1 - Math.pow(1 - x, 3));
                for (int i = 0; i < 40; i++) {
                    double a = rnd.nextDouble() * Math.PI * 2, rr = R * (0.85 + rnd.nextDouble() * 0.2);
                    double px = g.x + Math.cos(a) * rr, pz = g.z + Math.sin(a) * rr;
                    double vx = Math.cos(a) * 0.8, vz = Math.sin(a) * 0.8;
                    var type = i % 4 == 0 ? ParticleTypes.FLAME : i % 4 == 1 ? ParticleTypes.LARGE_SMOKE : i % 4 == 2 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.POOF;
                    mc.level.addParticle(type, true, px, g.y + rnd.nextDouble() * 3, pz, vx, 0.05 + rnd.nextDouble() * 0.2, vz);
                }
                if (bt < 10) {
                    for (int i = 0; i < 30; i++) {
                        mc.level.addParticle(i % 2 == 0 ? ParticleTypes.FLAME : ParticleTypes.LAVA, true, g.x, g.y + 2, g.z,
                                rnd.nextGaussian() * 1.6, 0.6 + rnd.nextDouble() * 2.2, rnd.nextGaussian() * 1.6);
                    }
                }
            }
            if (t == ShinkokuPlan.BOOM && inside(c)) {
                mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        luckytail.katanacraft.registry.ModSounds.STUN_RING.get(), 1.0F, 0.9F));
            }
            if (t == ShinkokuPlan.RESUME) {
                for (int j = 0; j < plan.cutA.length; j++) {
                    Vec3 m = plan.cutA[j].add(plan.cutB[j]).scale(0.5);
                    for (int i = 0; i < 4; i++) {
                        mc.level.addParticle(ParticleTypes.END_ROD, m.x, m.y, m.z, rnd.nextGaussian() * 0.25, rnd.nextGaussian() * 0.25, rnd.nextGaussian() * 0.25);
                    }
                }
            }
        }
    }

    /**
     * 大爆発の跡: 中心の大きな焦げ1枚と、そこから外へ放射する焼け筋、筋の間の小さな焦げ。
     * 跡どうしが重なるとちらつくので、重ならない位置にだけ置く
     */
    private static void scorch(ShinkokuPlan plan) {
        Vec3 m = plan.riftMid();
        long tag = plan.seed ^ 0x5A17L;
        java.util.Random r = new java.util.Random(plan.seed + 77);
        double gy = plan.center.y;
        Vec3 g = new Vec3(m.x, gy, m.z);
        final double core = 30;
        luckytail.katanacraft.client.ult.ScorchMarks.addRound(g, core, tag, plan.seed);
        int rays = 20;
        for (int k = 0; k < rays; k++) {
            double a = (k + 0.5) / rays * Math.PI * 2 + (r.nextDouble() - 0.5) * 0.06;
            double len = 85 + r.nextDouble() * 35;
            // 太い焼け筋（中心ほど太く、外へ細る）
            luckytail.katanacraft.client.ult.ScorchMarks.addPath(g.add(Math.cos(a) * (core + 1), 0, Math.sin(a) * (core + 1)),
                    g.add(Math.cos(a) * len, 0, Math.sin(a) * len), tag, r.nextLong(), 7.0 + r.nextDouble() * 3, true);
            // 筋と筋の間に細い筋と焦げ
            double b = (k + 1.0) / rays * Math.PI * 2;
            luckytail.katanacraft.client.ult.ScorchMarks.addPath(g.add(Math.cos(b) * (core + 14), 0, Math.sin(b) * (core + 14)),
                    g.add(Math.cos(b) * (core + 40 + r.nextDouble() * 20), 0, Math.sin(b) * (core + 40 + r.nextDouble() * 20)), tag, r.nextLong(), 2.5, true);
            double rr = core + 70 + r.nextDouble() * 10;
            luckytail.katanacraft.client.ult.ScorchMarks.addRound(g.add(Math.cos(b) * rr, 0, Math.sin(b) * rr), 5 + r.nextDouble() * 2, tag, r.nextLong());
        }
        luckytail.katanacraft.client.ult.ScorchMarks.ignite(tag);
    }

    // ------------------------------------------------------------------ 描画

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || CASTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();

        // 裂け目の闇（加算では暗くできないので、ふつうの半透明で先に）
        // 霧で遠くの物が消えないように、この奥義の描画の間は霧を切る
        float fogStart = com.mojang.blaze3d.systems.RenderSystem.getShaderFogStart();
        com.mojang.blaze3d.systems.RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        // 裂け目の向こうの別の世界（窓の向こうに遠景が見えるように）
        buf.endBatch();
        for (Cast c : CASTS.values()) {
            float t = c.time(partial);
            if (ShinkokuPlan.riftWidth(t) <= 0.05F) continue;
            com.mojang.blaze3d.vertex.BufferBuilder sb = RiftWorlds.beginStrip();
            portalStrip(ps, sb, cam, c.plan, t);
            RiftWorlds.render(ps, cam, c.plan, t, worldOf(c.plan), sb.end());
        }
        VertexConsumer dark = buf.getBuffer(RenderType.debugQuads());
        for (Cast c : CASTS.values()) riftDark(ps, dark, cam, c.plan, c.time(partial));
        buf.endBatch(RenderType.debugQuads());

        // 金の分身
        for (Cast c : CASTS.values()) renderClones(mc, c, c.time(partial), cam, ps, buf);

        // 雷の巨人の鎧の腕（光らない、実体のある部分）
        VertexConsumer armor = buf.getBuffer(RenderType.debugQuads());
        for (Cast c : CASTS.values()) {
            float fd = c.end == Long.MAX_VALUE ? 1F : Mth.clamp(1F - (ClientKatanaState.clientTicks + partial - c.end) / 20F, 0F, 1F);
            giantArmor(ps, armor, cam, c.plan, c.time(partial), fd);
        }
        buf.endBatch(RenderType.debugQuads());

        VertexConsumer vc = buf.getBuffer(RenderType.lightning());
        for (Cast c : CASTS.values()) {
            float t = c.time(partial);
            float fade = c.end == Long.MAX_VALUE ? 1F : Mth.clamp(1F - (ClientKatanaState.clientTicks + partial - c.end) / 20F, 0F, 1F);
            draw(ps, vc, cam, c.plan, t, fade);
        }
        buf.endBatch(RenderType.lightning());
        com.mojang.blaze3d.systems.RenderSystem.setShaderFogStart(fogStart);
    }

    private static final float GR = 1F, GG = 0.78F, GB = 0.3F;
    /** 閃光で真っ白な時間・戻るまでの時間（ticks） */
    private static final float STUN_HOLD = 8F, STUN_FADE = 60F;

    /** 白い芯＋金の光 */
    private static void glow(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, long seed, float w, float jag, float al) {
        if (al <= 0.005F || a.distanceToSqr(b) < 1e-6) return;
        int segs = jag > 0 ? Math.max(2, (int) (a.distanceTo(b) / 1.5)) : 1;
        RaijuFx.bolt(ps.last(), vc, a.subtract(cam), b.subtract(cam), seed, w * 4F, segs, jag, GR, GG * 0.8F, GB * 0.5F, al * 0.3F);
        RaijuFx.bolt(ps.last(), vc, a.subtract(cam), b.subtract(cam), seed, w * 1.8F, segs, jag, GR, GG, GB, al * 0.65F);
        RaijuFx.bolt(ps.last(), vc, a.subtract(cam), b.subtract(cam), seed, w * 0.6F, segs, jag, 1F, 1F, 0.95F, al);
    }

    private static void draw(PoseStack ps, VertexConsumer vc, Vec3 cam, ShinkokuPlan plan, float t, float fade) {
        long seed = plan.seed;
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 c = plan.center;
        float stopIn = Mth.clamp(t / ShinkokuPlan.STOP, 0F, 1F);
        float frozen = t < ShinkokuPlan.RESUME ? stopIn : Mth.clamp(1F - (t - ShinkokuPlan.RESUME) / 10F, 0F, 1F);

        // --- 空の時計（止まると針も止まる。動き出すと逆回りに狂ったように回る）
        // --- 空の魔法陣（時計）。刻断ちの一太刀で断たれ、広がりながら砕けて消える
        // 時が動き出す瞬間に、針が逆回転して砕ける。裂け目が開いた後は少し控えめに
        float cut = Mth.clamp((t - ShinkokuPlan.RESUME) / 16F, 0F, 1F);
        float dim = t < ShinkokuPlan.RIFT ? 1F : 1F - 0.45F * Mth.clamp((t - ShinkokuPlan.RIFT) / 8F, 0F, 1F);
        float clockA = (1F - cut) * Mth.clamp(t / 6F, 0F, 1F) * fade * dim;
        if (t >= ShinkokuPlan.RESUME && t < ShinkokuPlan.RESUME + 40) clockShards(ps, vc, cam, plan, t, fade);
        if (clockA > 0.01F) magicCircle(ps, vc, cam, plan, t, clockA, cut);

        // --- 魔法陣から降りそそぐ光（刻断ちの前）
        rain(ps, vc, cam, plan, t, fade);

        // --- 分身が空から雷となって降ってくる
        for (int i = 0; i < ShinkokuPlan.count(); i++) {
            float s = plan.startT[i];
            float lt = t - s + 2.5F;
            if (lt < 0 || lt > 5) continue;
            float al = (lt < 1 ? lt : 1F - (lt - 1) / 4F) * (0.75F + 0.25F * Mth.sin(t * 13F + i)) * fade;
            boolean big = i >= ShinkokuPlan.CLONES;
            Vec3 bottom = plan.from[i].subtract(0, 1.2, 0); // 分身の足元へ落ち、そこに分身が現れる
            java.util.Random r = new java.util.Random(seed + i * 977L);
            Vec3 top = bottom.add((r.nextDouble() - 0.5) * 30, 70 + r.nextDouble() * 30, (r.nextDouble() - 0.5) * 30);
            skyBolt(ps, vc, cam, top, bottom, seed + i * 31L + (long) (t * 1.5F), big ? 0.9F : 0.55F, al);
        }
        // 一斉攻撃: 中心へ巨大な雷
        float bt0 = t - ShinkokuPlan.BURST;
        if (bt0 >= 0 && bt0 < 8) {
            float al = (1F - bt0 / 8F) * (0.8F + 0.2F * Mth.sin(t * 11F)) * fade;
            Vec3 g = c.add(0, 0.2, 0);
            for (int k = 0; k < 3; k++) skyBolt(ps, vc, cam, g.add(Mth.cos(k * 2.1F) * 8, 110, Mth.sin(k * 2.1F) * 8), g, seed + 5000 + k * 7L + (long) (t * 2), k == 0 ? 2.2F : 1.0F, al);
            RaijuFx.orb(ps.last(), vc, g.add(0, 1.5, 0).subtract(cam), 4F * (1F - bt0 / 8F) + 1F, seed + 5050, al);
            ps.pushPose();
            ps.translate(g.x - cam.x, g.y - cam.y, g.z - cam.z);
            RaijuFx.ring(ps.last(), vc, 3F + bt0 * 3.5F, 0.8F, 0F, GR, GG, GB, al);
            RaijuFx.ring(ps.last(), vc, 1.5F + bt0 * 2F, 0.4F, 0F, 1F, 1F, 0.95F, al);
            ps.popPose();
        }

        // --- 地面の陣（止まった範囲の縁）
        if (frozen > 0.01F) {
            // 時の止まった範囲: 空と同じ模様の魔法陣を地面に（直径およそ100ブロック）と、縁に立つ光の幕
            Vec3 g = c.add(0, 0.3, 0);
            float gs = (float) ShinkokuPlan.RADIUS / 132F;
            float gcut = Mth.clamp((t - ShinkokuPlan.RESUME) / 10F, 0F, 1F);
            magicCircle(ps, vc, cam, g, plan.side, plan.fwd, gs, t, 0.9F * frozen * fade, gcut);
            float R = (float) ShinkokuPlan.RADIUS * stopIn;
            Matrix4f m = ps.last().pose();
            float[] gold = {GR, GG, GB};
            int n = 96;
            for (int k = 0; k < n; k++) {
                float a0 = k / (float) n * Mth.TWO_PI, a1 = (k + 1) / (float) n * Mth.TWO_PI;
                float h0 = 7F + 2.5F * Mth.sin(a0 * 6 + t * 0.2F), h1 = 7F + 2.5F * Mth.sin(a1 * 6 + t * 0.2F);
                Vec3 b0 = g.add(Mth.cos(a0) * R, 0, Mth.sin(a0) * R), b1 = g.add(Mth.cos(a1) * R, 0, Mth.sin(a1) * R);
                quadG(m, vc, cam, b0, b1, b1.add(0, h1, 0), b0.add(0, h0, 0), gold, 0.22F * frozen * fade);
            }
            // 幕を昇る光の粒
            java.util.Random wr = new java.util.Random(seed + 4400);
            for (int k = 0; k < 60; k++) {
                float a = wr.nextFloat() * Mth.TWO_PI;
                float ph = (t * (0.015F + wr.nextFloat() * 0.02F) + wr.nextFloat()) % 1F;
                Vec3 q = g.add(Mth.cos(a) * R, ph * 12, Mth.sin(a) * R);
                glow(ps, vc, cam, q, q.add(0, 1.2, 0), seed + 4500 + k, 0.08F, 0F, Mth.sin(ph * Mth.PI) * frozen * fade);
            }
        }

        // --- 分身の斬り抜けた軌跡と、空間に残る切れ目
        for (int i = 0; i < ShinkokuPlan.count(); i++) {
            float s = plan.startT[i];
            if (t < s) continue;
            float u = Mth.clamp((t - s) / ShinkokuPlan.DASH, 0F, 1F);
            float trail = Mth.clamp(1F - (t - s - ShinkokuPlan.DASH) / 6F, 0F, 1F);
            float trail2 = Mth.clamp(1F - (t - s - ShinkokuPlan.DASH) / 4F, 0F, 1F);
            if (trail2 > 0) {
                // 雷のように: ギザギザの光が一瞬で走り、ちらつきながら消える
                Vec3 head = plan.from[i].add(plan.to[i].subtract(plan.from[i]).scale(u));
                long sd = seed + i * 13L + (long) (t * 2);
                float fl = 0.7F + 0.3F * Mth.sin(t * 9F + i);
                glow(ps, vc, cam, plan.from[i], head, sd, 0.12F, 0.7F, trail2 * fl * fade);
                RaijuFx.bolt(ps.last(), vc, plan.from[i].subtract(cam), head.subtract(cam), sd + 5, 0.05F, 10, 1.3F, 1F, 0.95F, 0.7F, 0.6F * trail2 * fade);
                if (t - s < 2.5F) {
                    RaijuFx.orb(ps.last(), vc, plan.from[i].subtract(cam), 0.7F, sd + 1, (1F - (t - s) / 2.5F) * fade);
                    RaijuFx.orb(ps.last(), vc, head.subtract(cam), 0.9F, sd + 2, fade);
                }
            }
        }
        for (int j = 0; j < plan.cutA.length; j++) {
            float ct = plan.cutT[j];
            if (t < ct) continue;
            float grow = Mth.clamp((t - ct) / 2F, 0F, 1F);
            boolean kj = plan.cutKanji[j];
            float al;
            float w = kj ? 1.1F : 0.12F;
            if (t < ShinkokuPlan.RESUME) {
                al = kj ? 1F : 0.9F;
            } else {
                // 時が動き出すと、文字ごと弾ける
                float f = (t - ShinkokuPlan.RESUME) / (kj ? 9F : 6F);
                if (f >= 1F) continue;
                al = 1.5F * (1F - f);
                w = w + (kj ? 2.4F : 0.6F) * f;
            }
            Vec3 m = plan.cutA[j].add(plan.cutB[j]).scale(0.5);
            Vec3 a = m.add(plan.cutA[j].subtract(m).scale(grow)), b = plan.cutA[j].add(plan.cutB[j].subtract(plan.cutA[j]).scale(grow));
            slash(ps, vc, cam, plan.cutA[j], b, plan.fwd, w * 0.5F, al * fade);
        }

        // --- 巨大な雷の刀身: 掲げて顕現し、亀裂と同じ角度で天から大地まで振り抜く
        giantBladeFx(ps, vc, cam, plan, t, fade);

        // --- 次元の裂け目（縁の稲妻・中の星と渦・砕けた空間のかけら・空へ走るひび）
        float rw = ShinkokuPlan.riftWidth(t);
        if (rw > 0.05F) rift(ps, vc, cam, plan, t, rw, fade);

        // --- 一点への収縮 → 大爆発
        Vec3 mid = plan.riftMid();
        if (t >= ShinkokuPlan.COLLAPSE && t < ShinkokuPlan.BOOM) {
            float u = (t - ShinkokuPlan.COLLAPSE) / (ShinkokuPlan.BOOM - ShinkokuPlan.COLLAPSE);
            RaijuFx.orb(ps.last(), vc, mid.subtract(cam), 1F + 4F * u * u, seed + 800, (0.5F + 0.5F * u) * fade);
        }
        float bt = t - ShinkokuPlan.BOOM;
        if (bt >= 0 && bt < ShinkokuPlan.END - ShinkokuPlan.BOOM) explosion(ps, vc, cam, plan, bt, fade);
    }

    /** 大爆発: 半球の衝撃波・地を這う衝撃の輪・天を衝く火柱ときのこ雲・放射する稲妻 */
    private static void explosion(PoseStack ps, VertexConsumer vc, Vec3 cam, ShinkokuPlan plan, float bt, float fade) {
        long seed = plan.seed;
        Vec3 mid = plan.riftMid();
        Vec3 ground = new Vec3(mid.x, plan.center.y + 0.2, mid.z);
        float life = ShinkokuPlan.END - ShinkokuPlan.BOOM;
        float u = bt / life;
        float al = (1F - u) * (1F - u) * fade;
        float x = Mth.clamp(bt / 26F, 0F, 1F);
        float R = 120F * (1F - (1F - x) * (1F - x) * (1F - x));
        // 中心の火の玉（はじめは一点から膨らむ）
        float fb = Mth.clamp(bt / 5F, 0F, 1F);
        RaijuFx.orb(ps.last(), vc, ground.add(0, 6 + 10 * fb, 0).subtract(cam), 22F * fb * (1F - u) + 3F, seed + 902, al);
        RaijuFx.orb(ps.last(), vc, mid.subtract(cam), 8F * (1F - u) + 2F, seed + 903, al * 0.8F);
        // 半球の衝撃波（緯線と経線）
        float da = al * 0.8F * Mth.clamp(1F - x * 0.4F, 0F, 1F);
        for (int j = 0; j < 7; j++) {
            double phi = j / 7.0 * Math.PI / 2;
            float rr = (float) (R * 0.85 * Math.cos(phi));
            ps.pushPose();
            ps.translate(ground.x - cam.x, ground.y + R * 0.85 * Math.sin(phi) * 0.75 - cam.y, ground.z - cam.z);
            RaijuFx.ring(ps.last(), vc, rr, 1.6F, 0F, GR, GG * 0.9F, GB * 0.7F, da * (1F - j / 9F));
            ps.popPose();
        }
        for (int k = 0; k < 16; k++) {
            double th = k / 16.0 * Math.PI * 2;
            Vec3 prev = null;
            for (int j = 0; j <= 8; j++) {
                double phi = j / 8.0 * Math.PI / 2;
                Vec3 q = ground.add(Math.cos(th) * Math.cos(phi) * R * 0.85, Math.sin(phi) * R * 0.85 * 0.75, Math.sin(th) * Math.cos(phi) * R * 0.85);
                if (prev != null) glow(ps, vc, cam, prev, q, seed + 1000 + k * 10 + j, 0.5F, 0F, da * 0.7F);
                prev = q;
            }
        }
        // 地を這う衝撃の輪（いちばん外まで広がる）
        ps.pushPose();
        ps.translate(ground.x - cam.x, ground.y - cam.y, ground.z - cam.z);
        RaijuFx.ring(ps.last(), vc, R * 1.3F, 5F, 0F, GR, GG, GB, al);
        RaijuFx.ring(ps.last(), vc, R * 1.25F, 2F, 0F, 1F, 1F, 0.95F, al);
        RaijuFx.ring(ps.last(), vc, R * 0.9F, 3F, 0F, GR, GG * 0.7F, GB * 0.4F, al * 0.7F);
        RaijuFx.ring(ps.last(), vc, R * 0.5F, 2F, 0F, 1F, 0.9F, 0.6F, al * 0.6F);
        ps.popPose();
        // 天を衝く火柱と、きのこ雲の傘
        float colW = 12F * (1F - u) + 2F;
        glow(ps, vc, cam, ground, ground.add(0, 260, 0), seed + 900, colW, 0F, al);
        glow(ps, vc, cam, ground, ground.add(0, 260, 0), seed + 901, colW * 0.3F, 3F, al);
        float capH = 50F + 60F * x, capR = 18F + 45F * x;
        for (int j = 0; j < 4; j++) {
            ps.pushPose();
            ps.translate(ground.x - cam.x, ground.y + capH + j * 5 - cam.y, ground.z - cam.z);
            RaijuFx.ring(ps.last(), vc, capR * (1F - j * 0.18F), 3F - j * 0.5F, 0F, GR, GG * (0.9F - j * 0.1F), GB * 0.5F, al * 0.8F);
            ps.popPose();
        }
        RaijuFx.orb(ps.last(), vc, ground.add(0, capH + 8, 0).subtract(cam), 10F * (1F - u) + 4F, seed + 904, al * 0.8F);
        // 縦の輪（爆風が空へ抜ける）
        ps.pushPose();
        ps.translate(ground.x - cam.x, ground.y + R * 0.35 - cam.y, ground.z - cam.z);
        ps.mulPose(Axis.YP.rotationDegrees(-plan.yaw));
        ps.mulPose(Axis.XP.rotationDegrees(90));
        RaijuFx.ring(ps.last(), vc, R * 0.7F, 2.4F, 0F, GR, GG, GB, al * 0.6F);
        ps.mulPose(Axis.ZP.rotationDegrees(90));
        RaijuFx.ring(ps.last(), vc, R * 0.6F, 1.6F, 0F, 1F, 0.9F, 0.6F, al * 0.5F);
        ps.popPose();
        // 放射する稲妻
        for (int k = 0; k < 28; k++) {
            float a = k / 28F * Mth.TWO_PI + seed % 7;
            Vec3 e = ground.add(Mth.cos(a) * R * 1.1F, 2 + (k % 4) * 6, Mth.sin(a) * R * 1.1F);
            glow(ps, vc, cam, ground.add(0, 3, 0), e, seed + 950 + k + (long) (bt / 2), 0.5F * (1F - u), 6F, al);
        }
    }

    // ------------------------------------------------------------------ 空の時計・細い斬撃

    /** 空の時計: 半径・高さ・敵より奥へずらす距離・傾き（負 = 奥側が下がり、本体から見上げて正面） */
    private static final float CLOCK_R = 100F, CLOCK_H = 250F, CLOCK_BACK = 110F, CLOCK_TILT = -40F;

    /** 時計は敵（中心）の上空 */
    static Vec3 clockCenter(ShinkokuPlan plan) {
        return plan.center.add(plan.fwd.scale(CLOCK_BACK)).add(0, CLOCK_H, 0);
    }

    /** 文字盤の面の2軸（本体の方へ CLOCK_TILT 度傾ける） */
    static Vec3[] clockAxes(ShinkokuPlan plan) {
        float a = CLOCK_TILT * Mth.DEG_TO_RAD;
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 e2 = plan.fwd.scale(Mth.cos(a)).add(up.scale(Mth.sin(a)));
        return new Vec3[] {plan.side, e2};
    }

    /** 砕けた魔法陣のかけら（面の上から外へ飛び、落ちながら消える） */
    private static void clockShards(PoseStack ps, VertexConsumer vc, Vec3 cam, ShinkokuPlan plan, float t, float fade) {
        Vec3 cc = clockCenter(plan);
        Vec3[] e = clockAxes(plan);
        Vec3 n = e[0].cross(e[1]).normalize();
        float u = (t - ShinkokuPlan.RESUME) / 40F;
        float al = (1F - u) * fade;
        Matrix4f m = ps.last().pose();
        java.util.Random r = new java.util.Random(plan.seed + 8800);
        for (int k = 0; k < 120; k++) {
            double a = r.nextDouble() * Math.PI * 2, rr = Math.sqrt(r.nextDouble()) * 130;
            Vec3 p0 = cc.add(e[0].scale(Math.cos(a) * rr)).add(e[1].scale(Math.sin(a) * rr));
            Vec3 vel = e[0].scale(Math.cos(a)).add(e[1].scale(Math.sin(a))).scale(1.2 + r.nextDouble() * 1.5)
                    .add(n.scale((r.nextDouble() - 0.5) * 1.5));
            float tt = t - ShinkokuPlan.RESUME;
            Vec3 p = p0.add(vel.scale(tt)).add(0, -0.03 * tt * tt, 0);
            float sz = 3F + r.nextFloat() * 6F;
            float rot = tt * (r.nextFloat() - 0.5F) * 0.3F + k;
            Vec3 a1 = e[0].scale(Mth.cos(rot)).add(n.scale(Mth.sin(rot))), a2 = e[1].scale(Mth.cos(rot * 0.7F)).add(n.scale(Mth.sin(rot * 0.7F)));
            Vec3 v0 = p.add(a1.scale(sz)), v1 = p.add(a2.scale(sz * 0.8)), v2 = p.subtract(a1.scale(sz * 0.5)).subtract(a2.scale(sz * 0.6));
            tri(m, vc, cam, v0, v1, v2, GR, GG, GB, 0.12F * al, 0.05F * al);
            glow(ps, vc, cam, v0, v1, k, 0.18F, 0F, al);
            glow(ps, vc, cam, v1, v2, k + 1000, 0.18F, 0F, al);
            glow(ps, vc, cam, v2, v0, k + 2000, 0.18F, 0F, al);
        }
    }

    // ---- 光の門（ゲートオブバビロン）と、束ねて撃ち下ろす光

    /** 門の数・門が並ぶ時間・向きを揃える時間・撃つ時刻と撃ち続ける長さ */
    static final int GATE_T = ShinkokuPlan.GATE_T, GATE_N = 72, DEPLOY = 50, AIM_T = GATE_T + DEPLOY + 2, AIM_LEN = 12;
    static final int VOLLEY_T = AIM_T + AIM_LEN + 2, VOLLEY_LEN = 16, RAIN_N = GATE_N;
    /** 雷が地面を薙ぎ払う長さ（tick） */
    static final float SWEEP = 14F;
    /** 雷の鎖: 伸び始め・縛る瞬間・本数 */
    static final int CHAIN_T = ShinkokuPlan.CHAIN_T, BIND_T = ShinkokuPlan.PRESS_T, CHAINS = 8;
    /** 雷の色（紫電） */
    private static final float VR = 0.78F, VG = 0.55F, VB = 1F;

    /** 鎖を撃つ門の番号（左右に散らばる 8 つ） */
    static int chainGate(int j) {
        return Math.min(GATE_N - 1, Math.round((j + 0.5F) * GATE_N / CHAINS));
    }

    static boolean isChainGate(int i) {
        for (int j = 0; j < CHAINS; j++) if (chainGate(j) == i) return true;
        return false;
    }

    /** 縛った敵のいる所（吊り上げに合わせて昇る） */
    static Vec3 boundAt(ShinkokuPlan plan, float t) {
        float lu = Mth.clamp((t - ShinkokuPlan.LIFT_T) / ShinkokuPlan.LIFT_LEN, 0F, 1F);
        lu = lu * lu * (3 - 2 * lu);
        return plan.center.add(0, 1.0 + ShinkokuPlan.HOLD_H * lu, 0);
    }

    /** 門 i の方角（敵から見て、本体の向きを 0 として左右 ±130°） */
    static float gateAz(int i) {
        return (-130F + 260F * (i + 0.5F) / GATE_N) * Mth.DEG_TO_RAD;
    }

    /** 門 i の位置（敵のまわりの空に、広く並ぶ） */
    static Vec3 gatePos(ShinkokuPlan plan, int i) {
        java.util.Random r = new java.util.Random(plan.seed * 31 + i * 104729L);
        float az = gateAz(i) + (r.nextFloat() - 0.5F) * 0.05F;
        double rad = 60 + r.nextDouble() * 55, h = 38 + r.nextDouble() * 75;
        Vec3 dir = plan.fwd.scale(Mth.cos(az)).add(plan.side.scale(Mth.sin(az)));
        return plan.center.add(dir.scale(rad)).add(0, h, 0);
    }

    /** 門 i が現れる時刻（左から右へ、順に） */
    static float gateAppear(int i) {
        return GATE_T + (DEPLOY - 8) * i / (float) GATE_N;
    }

    /** k 本目の光: {撃つ時刻, 門の番号, 地面の落ちる点, 太さ} */
    /**
     * k 本目の雷: {撃つ時刻, 門の番号, 薙ぎ払いの始まり, 終わり, 太さ}。
     * どの雷も地面を薙ぎ払いながら進み、その途中で必ず敵の所を通る
     */
    private static Object[] rainRay(ShinkokuPlan plan, int k) {
        java.util.Random r = new java.util.Random(plan.seed * 13 + k * 7919L);
        int gi = k % GATE_N;
        float ts = VOLLEY_T + r.nextFloat() * VOLLEY_LEN;
        double ang = r.nextDouble() * Math.PI * 2, len = 22 + r.nextDouble() * 24;
        Vec3 g = new Vec3(plan.center.x, plan.center.y + 0.15, plan.center.z);
        Vec3 d = new Vec3(Math.cos(ang), 0, Math.sin(ang)).scale(len * 0.5);
        return new Object[] {ts, gi, g.subtract(d), g.add(d), 0.05F + r.nextFloat() * 0.04F};
    }

    /** 雷が地面に触れている所（lt = 撃ってからの時間） */
    static Vec3 sweepAt(Object[] ray, float lt) {
        Vec3 a = (Vec3) ray[2], b = (Vec3) ray[3];
        float u = Mth.clamp((lt - RAIN_FALL) / SWEEP, 0F, 1F);
        u = u * u * (3 - 2 * u);
        return a.add(b.subtract(a).scale(u));
    }

    /** 門が向く先（敵） */
    static Vec3 gateAim(ShinkokuPlan plan, int i) {
        return new Vec3(plan.center.x, plan.center.y + 1, plan.center.z);
    }

    private static final float RAIN_FALL = 1.2F, RAIN_LIFE = 1.2F + 14F + 4F;

    /**
     * 軽い門: 金の水面と縁。内側から波紋が次々に広がり、撃つ直前は中心が盛り上がるように明るくなる。n = 向き
     * fire = 撃った瞬間の光（1→0）、ready = 撃つ直前の溜め（0→1）
     */
    private static void lightGate(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 c, Vec3 n, float R, float open, float t, long seed,
                                  float fire, float ready) {
        if (open <= 0.01F) return;
        Vec3 ref = Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 e1 = n.cross(ref).normalize(), e2 = n.cross(e1).normalize();
        float r = R * (0.2F + 0.8F * open);
        Matrix4f m = ps.last().pose();
        int N = 16;
        float ph = (seed % 100) * 0.1F;
        // 水面（中心が手前へ少し盛り上がる。撃つ直前ほど強く）
        Vec3 bulge = c.add(n.scale(r * (0.08F + 0.3F * ready)));
        Vec3 prev = null;
        for (int i = 0; i <= N; i++) {
            float a = i / (float) N * Mth.TWO_PI;
            float wob = 1F + 0.05F * Mth.sin(5F * a + t * 0.35F + ph);
            Vec3 p = c.add(e1.scale(Mth.cos(a) * r * wob)).add(e2.scale(Mth.sin(a) * r * wob));
            if (prev != null) {
                tri(m, vc, cam, bulge, prev, p, GR, GG * 0.85F, GB * 0.55F, (0.35F + 0.4F * ready + 0.4F * fire) * open, 0.08F * open);
                quadV(m, vc, cam, prev, p, p.add(p.subtract(c).normalize().scale(0.3)), prev.add(prev.subtract(c).normalize().scale(0.3)), 1F, 0.95F, 0.8F, open);
            }
            prev = p;
        }
        // 内側から外へ広がる波紋（3つ。撃つ直前は速く）
        float speed = 0.06F + 0.12F * ready;
        for (int j = 0; j < 3; j++) {
            float f = ((t * speed + j / 3F + ph) % 1F);
            Vec3 rc = c.add(n.scale(r * 0.15F * (1F - f)));
            gateRing(ps, vc, cam, rc, e1, e2, r * f, 0.06F + 0.1F * (1F - f), Mth.sin(f * Mth.PI) * open * (0.6F + 0.4F * ready), t, ph + j, 14);
        }
        if (ready > 0) RaijuFx.orb(ps.last(), vc, bulge.subtract(cam), r * 0.3F * ready, seed + 1, ready * open);
        if (fire > 0) RaijuFx.orb(ps.last(), vc, c.subtract(cam), r * 0.5F * fire, seed, fire * open);
    }

    private static void babylonGate(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 c, Vec3 n, float R, float open, float t, long seed, float lt, float fade) {
        if (open <= 0.01F) return;
        Vec3 ref = Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 e1 = n.cross(ref).normalize(), e2 = n.cross(e1).normalize();
        float r = R * (0.25F + 0.75F * open);
        float al = open * fade;
        Matrix4f m = ps.last().pose();
        int N = 28;
        float ph = (seed % 100) * 0.1F;
        // 水面（中心ほど明るい金。少しへこんだ皿のように）
        for (int i = 0; i < N; i++) {
            float a0 = i / (float) N * Mth.TWO_PI, a1 = (i + 1) / (float) N * Mth.TWO_PI;
            float w0 = gateWob(a0, t, ph), w1 = gateWob(a1, t, ph);
            Vec3 p0 = c.add(e1.scale(Mth.cos(a0) * r * w0)).add(e2.scale(Mth.sin(a0) * r * w0));
            Vec3 p1 = c.add(e1.scale(Mth.cos(a1) * r * w1)).add(e2.scale(Mth.sin(a1) * r * w1));
            tri(m, vc, cam, c.subtract(n.scale(r * 0.25)), p0, p1, GR, GG * 0.85F, GB * 0.55F, 0.55F * al, 0.12F * al);
        }
        // 波紋（中心から外へ）
        for (int j = 0; j < 4; j++) {
            float f = ((t * 0.06F + j / 4F + ph) % 1F);
            float rr = r * f;
            float ra = Mth.sin(f * Mth.PI) * al * 0.9F;
            gateRing(ps, vc, cam, c.subtract(n.scale(r * 0.25 * (1 - f * f))), e1, e2, rr, 0.12F + 0.25F * (1 - f), ra, t, ph, 20);
        }
        // うねる縁（白熱）と外のにじみ、まわりの刻印の輪
        gateRing(ps, vc, cam, c, e1, e2, r, 0.35F, al, t, ph, N);
        gateRing(ps, vc, cam, c, e1, e2, r * 1.18F, 0.9F, al * 0.25F, t, ph + 1, N);
        gateRing(ps, vc, cam, c, e1, e2, r * 1.42F, 0.12F, al * 0.6F, t * 0.3F, ph + 2, N);
        for (int j = 0; j < 8; j++) {
            float a = j / 8F * Mth.TWO_PI + t * 0.05F;
            Vec3 q0 = c.add(e1.scale(Mth.cos(a) * r * 1.32)).add(e2.scale(Mth.sin(a) * r * 1.32));
            Vec3 q1 = c.add(e1.scale(Mth.cos(a) * r * 1.52)).add(e2.scale(Mth.sin(a) * r * 1.52));
            glow(ps, vc, cam, q0, q1, seed + j, 0.12F, 0F, al * 0.8F);
        }
        // 撃ち出した瞬間の閃光と、弾ける輪
        if (lt >= 0 && lt < 6) {
            float fa = (1F - lt / 6F) * al;
            RaijuFx.orb(ps.last(), vc, c.subtract(cam), r * 0.7F, seed + 50, fa);
            gateRing(ps, vc, cam, c, e1, e2, r * (1.2F + lt * 0.35F), 0.3F, fa, t, ph, N);
        }
    }

    private static float gateWob(float a, float t, float ph) {
        return 1F + 0.06F * Mth.sin(5F * a + t * 0.25F + ph) + 0.04F * Mth.sin(9F * a - t * 0.37F + ph * 2F);
    }

    /** 門の輪（縁がうねる）。芯は白、外は金 */
    private static void gateRing(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 c, Vec3 e1, Vec3 e2, float r, float w, float al, float t, float ph, int n) {
        if (al <= 0.01F || r <= 0.05F) return;
        Matrix4f m = ps.last().pose();
        for (int i = 0; i < n; i++) {
            float a0 = i / (float) n * Mth.TWO_PI, a1 = (i + 1) / (float) n * Mth.TWO_PI;
            float w0 = gateWob(a0, t, ph), w1 = gateWob(a1, t, ph);
            Vec3 d0 = e1.scale(Mth.cos(a0) * w0).add(e2.scale(Mth.sin(a0) * w0)), d1 = e1.scale(Mth.cos(a1) * w1).add(e2.scale(Mth.sin(a1) * w1));
            quadV(m, vc, cam, c.add(d0.scale(r - w)), c.add(d1.scale(r - w)), c.add(d1.scale(r + w)), c.add(d0.scale(r + w)), 1F, 0.95F, 0.78F, al);
            quadV(m, vc, cam, c.add(d0.scale(r + w)), c.add(d1.scale(r + w)), c.add(d1.scale(r + w * 4)), c.add(d0.scale(r + w * 4)), GR, GG, GB, al * 0.3F);
        }
    }

    private static void rain(PoseStack ps, VertexConsumer vc, Vec3 cam, ShinkokuPlan plan, float t, float fade) {
        if (t < GATE_T || t > ShinkokuPlan.SLASH + 16) return;
        long seed = plan.seed;
        // 1. 光の門が空一面に並び、敵へ向きを揃えて、極細の雷を一斉に撃つ
        float aim = Mth.clamp((t - AIM_T) / AIM_LEN, 0F, 1F);
        aim = aim * aim * (3 - 2 * aim);
        float closeAll = Mth.clamp(1F - (t - (VOLLEY_T + VOLLEY_LEN + 4)) / 10F, 0F, 1F);
        float closeChain = Mth.clamp(1F - (t - ShinkokuPlan.SLASH) / 8F, 0F, 1F);
        Vec3 bound = boundAt(plan, t);
        for (int i = 0; i < GATE_N; i++) {
            float ga = t - gateAppear(i);
            if (ga < 0) continue;
            boolean cg = isChainGate(i);
            float open = Mth.clamp(ga / 6F, 0F, 1F) * (cg ? closeChain : closeAll);
            if (open <= 0.01F) continue;
            Vec3 p = gatePos(plan, i);
            Vec3 out = p.subtract(plan.center).normalize();
            Vec3 to = (cg && t >= CHAIN_T ? bound : gateAim(plan, i)).subtract(p).normalize();
            Vec3 n = out.scale(1F - aim).add(to.scale(aim));
            n = n.lengthSqr() < 1e-4 ? to : n.normalize();
            float fire = 0F, ready = 0F;
            for (int v = 0; v < 2; v++) {
                float lt = t - (float) rainRay(plan, i + v * GATE_N)[0];
                if (lt >= 0 && lt < 4) fire = Math.max(fire, 1F - lt / 4F);
                if (lt < 0 && lt > -8) ready = Math.max(ready, 1F + lt / 8F);
            }
            if (t >= AIM_T) ready = Math.max(ready, 0.25F * aim);
            if (cg && t >= CHAIN_T - 8 && t < BIND_T) ready = Math.max(ready, Mth.clamp((t - CHAIN_T + 8) / 8F, 0F, 1F));
            lightGate(ps, vc, cam, p, n, 3.2F + (i % 3) * 0.8F, open * fade, t, seed + i * 131L, fire, ready);
        }
        // 極細の金の雷: 一瞬で地面まで走り、地面を焦がしながら薙ぎ払っていく（必ず敵の所を通る）
        if (t < VOLLEY_T + VOLLEY_LEN + RAIN_LIFE + 1) {
            for (int k = 0; k < RAIN_N; k++) {
                Object[] ray = rainRay(plan, k);
                float lt = t - (float) ray[0];
                if (lt < 0 || lt > RAIN_LIFE) continue;
                Vec3 a = gatePos(plan, (int) ray[1]);
                Vec3 g = sweepAt(ray, lt), g0 = (Vec3) ray[2];
                float w = (float) ray[4];
                float hu = Mth.clamp(lt / RAIN_FALL, 0F, 1F);
                Vec3 head = a.add(g.subtract(a).scale(hu));
                float flick = lt < RAIN_FALL ? 1F : (((int) (lt * 3F) + k) % 4 == 0 ? 0.35F : 1F);
                float al = (lt < RAIN_LIFE - 3 ? 1F : (RAIN_LIFE - lt) / 3F) * fade * flick;
                int segs = Math.max(8, (int) (a.distanceTo(head) / 3));
                long sd = seed + 7100 + k * 7L + (long) (t * 4);
                RaijuFx.bolt(ps.last(), vc, a.subtract(cam), head.subtract(cam), sd, w * 7F, segs, 2.2F, GR, GG * 0.85F, GB * 0.5F, 0.22F * al);
                RaijuFx.bolt(ps.last(), vc, a.subtract(cam), head.subtract(cam), sd, w * 2.2F, segs, 2.2F, GR, GG, GB, 0.7F * al);
                RaijuFx.bolt(ps.last(), vc, a.subtract(cam), head.subtract(cam), sd, w, segs, 2.2F, 1F, 1F, 0.95F, al);
                if (hu < 1F) continue;
                // 枝分かれ
                java.util.Random br = new java.util.Random(sd);
                Vec3 d = g.subtract(a);
                for (int j = 0; j < 2; j++) {
                    Vec3 o = a.add(d.scale(0.45 + br.nextDouble() * 0.45));
                    Vec3 e = o.add(d.normalize().scale(4 + br.nextDouble() * 8)).add(br.nextGaussian() * 5, 0, br.nextGaussian() * 5);
                    RaijuFx.bolt(ps.last(), vc, o.subtract(cam), e.subtract(cam), sd + 50 + j, w * 0.7F, 6, 1.2F, 1F, 0.95F, 0.7F, 0.7F * al);
                }
                // 地面に触れている所: バチバチと弾ける火花
                float sa = al;
                RaijuFx.orb(ps.last(), vc, g.add(0, 0.5, 0).subtract(cam), 1.2F + 0.4F * Mth.sin(t * 13F + k), seed + 7400 + k, sa);
                for (int j = 0; j < 3; j++) {
                    Vec3 sp = g.add(br.nextGaussian() * 1.2, 0.2 + br.nextDouble() * 1.5, br.nextGaussian() * 1.2);
                    RaijuFx.bolt(ps.last(), vc, g.add(0, 0.2, 0).subtract(cam), sp.subtract(cam), sd + 70 + j, 0.04F, 3, 0.4F, 1F, 0.9F, 0.5F, sa);
                }
                // 焼けて赤く光る通り道（すぐに冷めていく）
                float ta = Mth.clamp(1F - (lt - RAIN_FALL - SWEEP) / 6F, 0F, 1F) * fade;
                if (g.distanceToSqr(g0) > 0.01) {
                    glow(ps, vc, cam, g0.add(0, 0.12, 0), g.add(0, 0.12, 0), seed + 7500 + k, 0.35F, 0F, 0.45F * ta);
                }
            }
        }

        // 2. 雷の鎖（天の鎖）: 8 つの門から伸びて敵を縛り、宙へ吊り上げて固定する。一閃で砕け散る
        if (t >= CHAIN_T) {
            float shatter = Mth.clamp((t - ShinkokuPlan.SLASH) / 12F, 0F, 1F);
            float al = (1F - shatter) * fade;
            if (al > 0.01F) {
                for (int j = 0; j < CHAINS; j++) {
                    int gi = chainGate(j);
                    Vec3 a = gatePos(plan, gi);
                    // 体のまわりの、それぞれ違う所に絡みつく
                    float aj = j / (float) CHAINS * Mth.TWO_PI;
                    Vec3 anchor = bound.add(Mth.cos(aj) * 1.1, (j % 3) * 0.6 - 0.4, Mth.sin(aj) * 1.1);
                    float ext = Mth.clamp((t - CHAIN_T - j * 0.6F) / (BIND_T - CHAIN_T), 0F, 1F);
                    if (ext <= 0) continue;
                    Vec3 tip = a.add(anchor.subtract(a).scale(ext * (2 - ext)));
                    chain(ps, vc, cam, a, tip, t, seed + 8000 + j * 97L, al, shatter);
                    if (ext < 1F) {
                        // 伸びていく先端: 楔と光
                        Vec3 d = tip.subtract(a).normalize();
                        glow(ps, vc, cam, tip.subtract(d.scale(2.2)), tip, seed + 8100 + j, 0.35F, 0F, al);
                        RaijuFx.orb(ps.last(), vc, tip.subtract(cam), 1.1F, seed + 8110 + j, al);
                    }
                }
                // 縛った所: 体に巻きつく鎖と、まわりで弾ける雷
                float wrap = Mth.clamp((t - BIND_T) / 6F, 0F, 1F);
                if (wrap > 0) {
                    int n = (int) (36 * wrap);
                    Vec3 prev = null;
                    for (int k = 0; k <= n; k++) {
                        float u = k / 36F;
                        float ang = u * Mth.TWO_PI * 3F + t * 0.02F;
                        Vec3 q = bound.add(Mth.cos(ang) * 1.25, -1.0 + u * 2.6, Mth.sin(ang) * 1.25);
                        if (prev != null) chain(ps, vc, cam, prev, q, t, seed + 8200 + k, al, shatter);
                        prev = q;
                    }
                    for (int k = 0; k < 6; k++) {
                        java.util.Random r = new java.util.Random(seed + 8300 + k + (long) (t / 2) * 31);
                        Vec3 q0 = bound.add(r.nextGaussian() * 1.2, r.nextGaussian() * 1.4, r.nextGaussian() * 1.2);
                        Vec3 q1 = q0.add(r.nextGaussian() * 2.0, r.nextGaussian() * 2.0, r.nextGaussian() * 2.0);
                        RaijuFx.bolt(ps.last(), vc, q0.subtract(cam), q1.subtract(cam), seed + 8310 + k + (long) t, 0.05F, 6, 0.7F, 1F, 1F, 1F, al * wrap);
                        RaijuFx.bolt(ps.last(), vc, q0.subtract(cam), q1.subtract(cam), seed + 8310 + k + (long) t, 0.25F, 6, 0.7F, VR, VG, VB, 0.3F * al * wrap);
                    }
                    float flash = Mth.clamp(1F - (t - BIND_T) / 6F, 0F, 1F);
                    if (flash > 0) RaijuFx.orb(ps.last(), vc, bound.subtract(cam), 4F * flash + 1F, seed + 8400, flash * fade);
                }
            }
        }
    }

    /**
     * 天の鎖のような、半透明の雷の鎖（a から b へ、張りつめた一本）。
     * 輪を交互に90°ずらしてつなぎ、まわりに雷がまとわりつく。shatter = 砕け散る具合（0〜1）
     */
    private static void chain(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, float t, long seed, float al, float shatter) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 0.3) return;
        Vec3 dir = d.scale(1 / len);
        Vec3 ref = Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = dir.cross(ref).normalize(), v = dir.cross(u).normalize();
        Matrix4f m = ps.last().pose();
        final double L = 1.7, W = 0.75, STEP = L * 0.78, TH = 0.09;
        int links = Math.max(1, (int) (len / STEP));
        java.util.Random r = new java.util.Random(seed);
        for (int k = 0; k < links; k++) {
            Vec3 c = a.add(dir.scale(k * STEP + L * 0.5));
            Vec3 pl = (k % 2 == 0) ? u : v, nrm = (k % 2 == 0) ? v : u;
            if (shatter > 0) {
                // 砕けた輪は外へ散り、回りながら消える
                Vec3 fly = new Vec3(r.nextGaussian(), r.nextGaussian() + 0.3, r.nextGaussian()).scale(6 * shatter);
                c = c.add(fly);
                double rot = shatter * (r.nextDouble() * 6 - 3);
                pl = pl.scale(Math.cos(rot)).add(dir.scale(Math.sin(rot)));
            }
            Vec3 prev = null;
            int seg = 8;
            for (int i = 0; i <= seg; i++) {
                double th = i / (double) seg * Math.PI * 2;
                Vec3 p = c.add(dir.scale(Math.cos(th) * L * 0.5)).add(pl.scale(Math.sin(th) * W * 0.5));
                if (prev != null) {
                    quadV(m, vc, cam, prev.subtract(nrm.scale(TH)), prev.add(nrm.scale(TH)), p.add(nrm.scale(TH)), p.subtract(nrm.scale(TH)),
                            1F, 0.93F, 0.75F, 0.42F * al);
                }
                prev = p;
            }
        }
        if (shatter > 0) return;
        // 鎖にまとわりつく雷（短い雷があちこちで弾け、細い雷が鎖に沿って走る）
        long fl = (long) (t / 2);
        java.util.Random br = new java.util.Random(seed * 7 + fl * 1013);
        int n = Math.max(2, (int) (len / 14));
        for (int k = 0; k < n; k++) {
            double s0 = br.nextDouble() * len, s1 = Math.min(len, s0 + 2 + br.nextDouble() * 4);
            Vec3 q0 = a.add(dir.scale(s0)).add(u.scale(br.nextGaussian() * 0.6)).add(v.scale(br.nextGaussian() * 0.6));
            Vec3 q1 = a.add(dir.scale(s1)).add(u.scale(br.nextGaussian() * 0.6)).add(v.scale(br.nextGaussian() * 0.6));
            RaijuFx.bolt(ps.last(), vc, q0.subtract(cam), q1.subtract(cam), seed + fl * 17 + k, 0.04F, 5, 0.5F, 1F, 1F, 1F, al);
            RaijuFx.bolt(ps.last(), vc, q0.subtract(cam), q1.subtract(cam), seed + fl * 17 + k, 0.2F, 5, 0.5F, VR, VG, VB, 0.3F * al);
        }
        int segs = Math.max(4, (int) (len / 3));
        RaijuFx.bolt(ps.last(), vc, a.subtract(cam), b.subtract(cam), seed + fl * 31, 0.03F, segs, 0.45F, 0.9F, 0.85F, 1F, 0.55F * al);
    }

    // ---- 魔法陣（文字盤の面の上の2次元の図形。x, y はブロック）

    private static Vec3 mcC, mcE1, mcE2;
    private static PoseStack mcPs;
    private static VertexConsumer mcVc;
    private static Vec3 mcCam;
    private static float mcScale = 1F;

    private static Vec3 P(double x, double y) {
        return mcC.add(mcE1.scale(x * mcScale)).add(mcE2.scale(y * mcScale));
    }

    /** 面の上の線（白い芯＋金の光） */
    private static void ln(double x0, double y0, double x1, double y1, float w, float al) {
        if (al <= 0.005F) return;
        double dx = x1 - x0, dy = y1 - y0, l = Math.sqrt(dx * dx + dy * dy);
        if (l < 1e-4) return;
        double nx = -dy / l, ny = dx / l;
        Matrix4f m = mcPs.last().pose();
        float gw = w * 3.2F;
        quadV(m, mcVc, mcCam, P(x0 - nx * gw, y0 - ny * gw), P(x0 + nx * gw, y0 + ny * gw), P(x1 + nx * gw, y1 + ny * gw), P(x1 - nx * gw, y1 - ny * gw), GR, GG * 0.85F, GB * 0.5F, al * 0.22F);
        float cw = w * 0.5F;
        quadV(m, mcVc, mcCam, P(x0 - nx * cw, y0 - ny * cw), P(x0 + nx * cw, y0 + ny * cw), P(x1 + nx * cw, y1 + ny * cw), P(x1 - nx * cw, y1 - ny * cw), 1F, 0.93F, 0.72F, al);
    }

    /** 円弧（a0 から a1 まで）。prog で描きかけ */
    private static void arc(double cx, double cy, double r, double a0, double a1, float w, float al) {
        int n = Mth.clamp((int) (Math.abs(a1 - a0) * r * 0.5), 6, 160);
        double px = cx + Math.cos(a0) * r, py = cy + Math.sin(a0) * r;
        for (int i = 1; i <= n; i++) {
            double a = a0 + (a1 - a0) * i / n;
            double x = cx + Math.cos(a) * r, y = cy + Math.sin(a) * r;
            ln(px, py, x, y, w, al);
            px = x;
            py = y;
        }
    }

    private static void circ(double cx, double cy, double r, float w, float al, float prog, double rot) {
        if (prog <= 0) return;
        arc(cx, cy, r, rot, rot + Math.PI * 2 * prog, w, al);
    }

    /** 星形 {n/step}（六芒星 = 6,2 / 八芒星 = 8,3） */
    private static void star(double cx, double cy, double r, int n, int step, double rot, float w, float al) {
        for (int i = 0; i < n; i++) {
            double a0 = rot + i * Math.PI * 2 / n, a1 = rot + (i + step) * Math.PI * 2 / n;
            ln(cx + Math.cos(a0) * r, cy + Math.sin(a0) * r, cx + Math.cos(a1) * r, cy + Math.sin(a1) * r, w, al);
        }
    }

    /** 太陽: 二重の円と、長短交互の光線 */
    private static void sun(double cx, double cy, double r, int rays, double rot, float w, float al) {
        circ(cx, cy, r, w, al, 1F, 0);
        circ(cx, cy, r * 0.62, w * 0.7F, al, 1F, 0);
        for (int i = 0; i < rays; i++) {
            double a = rot + i * Math.PI * 2 / rays;
            double l = i % 2 == 0 ? 1.75 : 1.4;
            ln(cx + Math.cos(a) * r * 1.12, cy + Math.sin(a) * r * 1.12, cx + Math.cos(a) * r * l, cy + Math.sin(a) * r * l, w * 0.8F, al);
        }
    }

    /** 月（phase 0 = 新月 … PI = 満月）。外の弧と、満ち欠けの境目 */
    private static void moon(double cx, double cy, double r, double phase, double rot, float w, float al) {
        double k = Math.cos(phase);
        int n = 18;
        double ox = 0, oy = 0, ix = 0, iy = 0;
        for (int i = 0; i <= n; i++) {
            double a = -Math.PI / 2 + Math.PI * i / n;
            double sx = Math.cos(a), sy = Math.sin(a);
            // 外の弧（右半分）と境目（楕円）
            double x1 = sx * r, y1 = sy * r, x2 = sx * r * k, y2 = sy * r;
            double c = Math.cos(rot), s = Math.sin(rot);
            double X1 = cx + x1 * c - y1 * s, Y1 = cy + x1 * s + y1 * c;
            double X2 = cx + x2 * c - y2 * s, Y2 = cy + x2 * s + y2 * c;
            if (i > 0) {
                ln(ox, oy, X1, Y1, w, al);
                ln(ix, iy, X2, Y2, w * 0.8F, al);
            }
            ox = X1; oy = Y1; ix = X2; iy = Y2;
        }
    }

    /** 空を覆う直径およそ200ブロックの魔法陣。中心は時計、まわりに八芒星・六芒星・太陽と月の満ち欠け */
    private static void magicCircle(PoseStack ps, VertexConsumer vc, Vec3 cam, ShinkokuPlan plan, float t, float alpha, float cut) {
        Vec3[] e = clockAxes(plan);
        magicCircle(ps, vc, cam, clockCenter(plan), e[0], e[1], 1F, t, alpha, cut);
    }

    /** 魔法陣を任意の面に描く（scale = 大きさの倍率。1 で直径およそ260ブロック） */
    private static void magicCircle(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 center, Vec3 e1, Vec3 e2, float scale, float t, float alpha, float cut) {
        mcC = center;
        mcE1 = e1;
        mcE2 = e2;
        mcPs = ps;
        mcVc = vc;
        mcCam = cam;
        float open = Mth.clamp(t / ShinkokuPlan.STOP, 0F, 1F);
        open = 1F - (1F - open) * (1F - open);
        mcScale = scale * (0.55F + 0.45F * open) * (1F + 0.3F * cut);
        float pulse = 0.85F + 0.15F * Mth.sin(t * 0.25F);
        float A = alpha * pulse;
        // 外から内へ順に描かれていく
        float p1 = Mth.clamp(t / 12F, 0F, 1F), p2 = Mth.clamp((t - 5) / 12F, 0F, 1F), p3 = Mth.clamp((t - 10) / 12F, 0F, 1F),
                p4 = Mth.clamp((t - 15) / 12F, 0F, 1F);
        double rotSlow = t * 0.003, rotMid = -t * 0.006, rotFast = t * 0.01;

        // 0. いちばん外の一回り（逆回り）: 二重の輪、刻みの帯、16の小さな星の輪
        float p0 = Mth.clamp((t + 3) / 12F, 0F, 1F);
        circ(0, 0, 132, 1.2F, A, p0, Math.PI / 2);
        circ(0, 0, 128, 0.4F, A, p0, -Math.PI / 2);
        circ(0, 0, 112, 0.6F, A, p0, 0);
        circ(0, 0, 108, 0.3F, A, p0, Math.PI);
        if (p0 > 0.3F) {
            float ga = A * (p0 - 0.3F) / 0.7F;
            for (int i = 0; i < 128; i++) {
                double a = -rotSlow * 1.3 + i * Math.PI * 2 / 128;
                double l = i % 8 == 0 ? 105 : 109.5;
                ln(Math.cos(a) * l, Math.sin(a) * l, Math.cos(a) * 112, Math.sin(a) * 112, i % 8 == 0 ? 0.45F : 0.25F, ga);
            }
            for (int k = 0; k < 16; k++) {
                double a = -rotSlow * 1.3 + (k + 0.5) * Math.PI * 2 / 16;
                double cx = Math.cos(a) * 120, cy = Math.sin(a) * 120;
                circ(cx, cy, 6.5, 0.45F, ga, 1F, 0);
                if (k % 4 == 0) sun(cx, cy, 2.4, 10, rotFast, 0.3F, ga);
                else if (k % 4 == 2) moon(cx, cy, 4.2, Math.PI * (0.3 + 0.1 * k), a, 0.35F, ga);
                else star(cx, cy, 5.6, k % 4 == 1 ? 6 : 8, k % 4 == 1 ? 2 : 3, rotFast, 0.3F, ga);
                // 隣の輪とつなぐ弧
                arc(0, 0, 120, a + 0.058, a + Math.PI * 2 / 16 - 0.058, 0.3F, ga * 0.8F);
            }
        }
        // 1. 外の縁と文字の帯
        circ(0, 0, 100, 1.6F, A, p1, -Math.PI / 2);
        circ(0, 0, 97, 0.5F, A, p1, Math.PI / 2);
        circ(0, 0, 90, 0.6F, A, p1, 0);
        if (p1 > 0.3F) {
            float ga = A * (p1 - 0.3F) / 0.7F;
            for (int i = 0; i < 96; i++) {
                double a = rotSlow + i * Math.PI * 2 / 96;
                double c = Math.cos(a), sn = Math.sin(a), tc = -sn, ts = c;
                double r0 = 91.5, r1 = 95.5, rm = 93.5;
                switch (i % 4) {
                    case 0 -> ln(c * r0, sn * r0, c * r1, sn * r1, 0.4F, ga);
                    case 1 -> { ln(c * r0 + tc, sn * r0 + ts, c * r1 - tc, sn * r1 - ts, 0.35F, ga); ln(c * rm - tc, sn * rm - ts, c * rm + tc, sn * rm + ts, 0.35F, ga); }
                    case 2 -> { ln(c * r0, sn * r0, c * rm + tc, sn * rm + ts, 0.35F, ga); ln(c * rm + tc, sn * rm + ts, c * r1, sn * r1, 0.35F, ga); }
                    default -> circ(c * rm, sn * rm, 0.9, 0.3F, ga, 1F, 0);
                }
            }
        }
        // 2. 12の飾り輪: 太陽と、月の満ち欠け
        circ(0, 0, 78, 0.4F, A * 0.7F, p2, 0);
        for (int k = 0; k < 12; k++) {
            double a = Math.PI / 2 - k * Math.PI * 2 / 12;
            double cx = Math.cos(a) * 78, cy = Math.sin(a) * 78;
            float ma = A * p2;
            circ(cx, cy, 9, 0.6F, ma, p2, a);
            circ(cx, cy, 7.6, 0.3F, ma, p2, a + Math.PI);
            if (k % 2 == 0) sun(cx, cy, 3.4, 12, rotFast, 0.35F, ma);
            else moon(cx, cy, 5.2, (k / 2) * Math.PI * 2 / 6 + Math.PI / 6, a + Math.PI, 0.4F, ma);
        }
        // 3. 八芒星（二重）と輪
        circ(0, 0, 66, 0.8F, A, p2, rotMid);
        circ(0, 0, 63, 0.35F, A, p2, -rotMid);
        star(0, 0, 66, 8, 3, rotMid, 0.6F, A * p2);
        star(0, 0, 66, 8, 2, rotMid + Math.PI / 8, 0.4F, A * p2 * 0.8F);
        // 八芒星の先に小さな月
        for (int k = 0; k < 8; k++) {
            double a = rotMid + k * Math.PI * 2 / 8;
            moon(Math.cos(a) * 70.5, Math.sin(a) * 70.5, 2.6, Math.PI * 0.6, a, 0.3F, A * p2);
        }
        // 4. 六芒星（逆回り）と六角形、間の三日月
        circ(0, 0, 50, 0.7F, A, p3, 0);
        star(0, 0, 48, 6, 2, -rotMid * 1.5, 0.6F, A * p3);
        star(0, 0, 48, 6, 1, -rotMid * 1.5, 0.35F, A * p3);
        for (int k = 0; k < 6; k++) {
            double a = -rotMid * 1.5 + (k + 0.5) * Math.PI * 2 / 6;
            moon(Math.cos(a) * 41, Math.sin(a) * 41, 3.2, Math.PI * 0.35, a + Math.PI, 0.35F, A * p3);
        }
        // 5. 時計の文字盤（60の刻み、12の大きな刻み、ローマ数字の代わりの小さな太陽）
        circ(0, 0, 36, 1.0F, A, p4, Math.PI / 2);
        circ(0, 0, 33, 0.4F, A, p4, Math.PI / 2);
        for (int i = 0; i < 60; i++) {
            double a = Math.PI / 2 - i * Math.PI * 2 / 60;
            double r1 = i % 5 == 0 ? 29 : 31.5;
            ln(Math.cos(a) * r1, Math.sin(a) * r1, Math.cos(a) * 33, Math.sin(a) * 33, i % 5 == 0 ? 0.6F : 0.25F, A * p4);
            if (i % 15 == 0) sun(Math.cos(a) * 25.5, Math.sin(a) * 25.5, 1.4, 8, 0, 0.25F, A * p4);
        }
        // 針（時が止まると止まる）
        // 初めは時を刻み、やがて狂ったように逆へ回って（巻き戻し）、止まる
        double spin = Math.min(t, ShinkokuPlan.REW_A) * 0.5 - ShinkokuPlan.rewind(t) * Math.PI * 2 * 9;
        // 時が動き出す前、針が狂ったように逆へ回る
        float rv = t - (ShinkokuPlan.RESUME - 14);
        if (rv > 0) spin -= rv * rv * 0.06;
        double hh = Math.PI / 2 - 1.1 - spin * 0.08, mm = Math.PI / 2 + 0.6 - spin, ss = Math.PI / 2 - 2.0 - spin * 4;
        ln(0, 0, Math.cos(hh) * 18, Math.sin(hh) * 18, 1.6F, A * p4);
        ln(0, 0, Math.cos(mm) * 28, Math.sin(mm) * 28, 0.9F, A * p4);
        ln(-Math.cos(ss) * 5, -Math.sin(ss) * 5, Math.cos(ss) * 32, Math.sin(ss) * 32, 0.35F, A * p4);
        // 6. 中心の太陽と小さな八芒星
        circ(0, 0, 12, 0.5F, A, p4, 0);
        star(0, 0, 12, 8, 3, -rotFast, 0.35F, A * p4);
        sun(0, 0, 4.2, 16, rotFast, 0.5F, A * p4);
        // 断たれた瞬間の光の線
        if (cut > 0 && cut < 0.3F) circ(0, 0, 100, 4F, (1F - cut / 0.3F) * alpha / Math.max(0.01F, 1F - cut), 1F, 0);
        mcPs = null;
        mcVc = null;
    }

    private static Vec3 at(Vec3 c, Vec3 e1, Vec3 e2, float a, float r) {
        return c.add(e1.scale(Mth.cos(a) * r)).add(e2.scale(Mth.sin(a) * r));
    }

    /** 空から落ちる派手な雷: 太い幹・枝分かれ・まわりの光、落ちた所の閃光と輪 */
    private static void skyBolt(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 top, Vec3 bottom, long seed, float w, float al) {
        if (al <= 0.01F) return;
        double len = top.distanceTo(bottom);
        int segs = Math.max(6, (int) (len / 2.5));
        float jag = (float) len * 0.05F;
        // 幹（幅の広い光＋金＋白い芯）
        RaijuFx.bolt(ps.last(), vc, top.subtract(cam), bottom.subtract(cam), seed, w * 7F, segs, jag, GR, GG * 0.7F, GB * 0.4F, al * 0.18F);
        RaijuFx.bolt(ps.last(), vc, top.subtract(cam), bottom.subtract(cam), seed, w * 3F, segs, jag, GR, GG, GB, al * 0.55F);
        RaijuFx.bolt(ps.last(), vc, top.subtract(cam), bottom.subtract(cam), seed, w, segs, jag, 1F, 1F, 0.96F, al);
        // 枝
        java.util.Random r = new java.util.Random(seed * 31 + 7);
        Vec3 d = bottom.subtract(top);
        for (int k = 0; k < 6; k++) {
            double u = 0.15 + r.nextDouble() * 0.7;
            Vec3 o = top.add(d.scale(u)).add((r.nextDouble() - 0.5) * jag, 0, (r.nextDouble() - 0.5) * jag);
            Vec3 bd = d.normalize().scale(0.6).add((r.nextDouble() - 0.5) * 1.6, 0, (r.nextDouble() - 0.5) * 1.6).normalize();
            Vec3 e = o.add(bd.scale(len * (0.12 + r.nextDouble() * 0.15)));
            RaijuFx.bolt(ps.last(), vc, o.subtract(cam), e.subtract(cam), seed + 100 + k, w * 1.4F, 6, jag * 0.4F, GR, GG, GB, al * 0.4F);
            RaijuFx.bolt(ps.last(), vc, o.subtract(cam), e.subtract(cam), seed + 100 + k, w * 0.4F, 6, jag * 0.4F, 1F, 1F, 0.95F, al * 0.8F);
        }
        // 落ちた所
        RaijuFx.orb(ps.last(), vc, bottom.subtract(cam), 1.2F + w * 1.5F, seed + 3, al);
        ps.pushPose();
        ps.translate(bottom.x - cam.x, bottom.y - cam.y, bottom.z - cam.z);
        RaijuFx.ring(ps.last(), vc, 1.5F + w * 4F * (1.2F - al), 0.25F, 0F, GR, GG, GB, al * 0.7F);
        ps.popPose();
    }

    /** 任意の面の輪（金） */
    private static void ringAt(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 c, Vec3 e1, Vec3 e2, float r, float w, float al) {
        Matrix4f m = ps.last().pose();
        int n = 72;
        for (int i = 0; i < n; i++) {
            float a0 = i / (float) n * Mth.TWO_PI, a1 = (i + 1) / (float) n * Mth.TWO_PI;
            Vec3 d0 = e1.scale(Mth.cos(a0)).add(e2.scale(Mth.sin(a0))), d1 = e1.scale(Mth.cos(a1)).add(e2.scale(Mth.sin(a1)));
            Vec3[] q = {c.add(d0.scale(r - w)), c.add(d1.scale(r - w)), c.add(d1.scale(r)), c.add(d0.scale(r))};
            Vec3[] o = {c.add(d0.scale(r + w * 2)), c.add(d1.scale(r + w * 2))};
            quadV(m, vc, cam, q[0], q[1], q[2], q[3], 1F, 0.95F, 0.8F, al);
            quadV(m, vc, cam, q[3], q[2], o[1], o[0], GR, GG, GB, al * 0.35F);
        }
    }

    private static void quadV(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float r, float g, float bl, float al) {
        Vec3[] q = {a, b, c, d, d, c, b, a};
        for (Vec3 v : q) vc.vertex(m, (float) (v.x - cam.x), (float) (v.y - cam.y), (float) (v.z - cam.z)).color(r, g, bl, al).endVertex();
    }

    /**
     * 細い斬撃: わずかに弧を描き、根元から切っ先へ細くなる光の刃（a が根元、b が切っ先）
     */
    private static void slash(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, Vec3 ref, float w, float al) {
        if (al <= 0.005F || a.distanceToSqr(b) < 1e-4) return;
        Vec3 d = b.subtract(a);
        double len = d.length();
        Vec3 dir = d.scale(1 / len);
        Vec3 n = dir.cross(ref);
        if (n.lengthSqr() < 1e-4) n = dir.cross(new Vec3(0, 1, 0));
        if (n.lengthSqr() < 1e-4) n = dir.cross(new Vec3(1, 0, 0));
        n = n.normalize();
        Vec3 s2 = dir.cross(n).normalize();
        Matrix4f m = ps.last().pose();
        int segs = 14;
        float[][] layers = {{3.2F, GR, GG * 0.85F, GB * 0.6F, 0.22F}, {1.6F, GR, GG, GB, 0.55F}, {0.55F, 1F, 1F, 0.95F, 1F}};
        for (float[] L : layers) {
            Vec3 prev = null, po1 = null, po2 = null;
            for (int k = 0; k <= segs; k++) {
                float u = k / (float) segs;
                Vec3 p = a.add(d.scale(u)).add(n.scale(len * 0.07 * Mth.sin(u * Mth.PI)));
                // 根元から少し太り、切っ先へ向かって細くなる
                float ww = w * L[0] * (float) Math.pow(Mth.sin(Mth.PI * Math.min(1F, 0.12F + u * 0.88F)), 0.55) * (1.1F - 0.8F * u);
                Vec3 o1 = n.scale(ww), o2 = s2.scale(ww * 0.35F);
                if (prev != null) {
                    quadV(m, vc, cam, prev.subtract(po1), prev.add(po1), p.add(o1), p.subtract(o1), L[1], L[2], L[3], al * L[4]);
                    quadV(m, vc, cam, prev.subtract(po2), prev.add(po2), p.add(o2), p.subtract(o2), L[1], L[2], L[3], al * L[4] * 0.6F);
                }
                prev = p;
                po1 = o1;
                po2 = o2;
            }
        }
    }

    /** 三角形（a の色 c1、b・c の色 c2）。裏表とも */
    private static void tri(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, Vec3 c, float r, float g, float bl, float a1, float a2) {
        Vec3[] q = {a, b, c, c, a, c, b, b};
        float[] al = {a1, a2, a2, a2, a1, a2, a2, a2};
        for (int i = 0; i < 8; i++) {
            Vec3 v = q[i];
            vc.vertex(m, (float) (v.x - cam.x), (float) (v.y - cam.y), (float) (v.z - cam.z)).color(r, g, bl, al[i]).endVertex();
        }
    }

    /** 裂け目の片側の幅（両端ほど細く、縁はぎざぎざに揺らぐ） */
    private static float riftHalfW(float rw, float u, float t, int k) {
        float jag = 0.78F + 0.22F * Mth.sin(k * 2.39F + t * 0.07F) + 0.12F * Mth.sin(k * 5.1F - t * 0.21F);
        return rw * (float) Math.pow(Mth.sin(u * Mth.PI), 0.55) * jag;
    }

    private static final int RIFT_N = 56;

    private static void rift(PoseStack ps, VertexConsumer vc, Vec3 cam, ShinkokuPlan plan, float t, float rw, float fade) {
        long seed = plan.seed;
        float open = Mth.clamp((t - ShinkokuPlan.RIFT) / 6F, 0F, 1F);
        float suck = t >= ShinkokuPlan.RESUME ? 1F : 0F;
        float pulse = 0.85F + 0.15F * Mth.sin(t * 0.9F);
        Matrix4f m = ps.last().pose();
        Vec3 a0 = plan.riftPoint(0, t), a1 = plan.riftPoint(1, t);
        Vec3 along = a1.subtract(a0);
        // 中: 縁に沿って奥へ流れる紫と金の帯、またたく星
        Vec3 prevL = null, prevR = null, prevIL = null, prevIR = null;
        for (int k = 0; k <= RIFT_N; k++) {
            float u = k / (float) RIFT_N;
            Vec3 p = plan.riftPoint(u, t);
            float w = riftHalfW(rw, u, t, k);
            Vec3 n2 = edgeNormal(plan, p, cam, t);
            Vec3 L = p.add(n2.scale(w)), R = p.subtract(n2.scale(w));
            Vec3 IL = p.add(n2.scale(w * 0.72)), IR = p.subtract(n2.scale(w * 0.72));
            if (prevL != null) {
                // 縁: 太い金の稲妻（2本ずつ）と白熱した内側の縁
                glow(ps, vc, cam, prevL, L, seed + 500 + k + (long) (t / 2), 0.9F, 1.4F, fade * pulse);
                glow(ps, vc, cam, prevR, R, seed + 600 + k + (long) (t / 2), 0.9F, 1.4F, fade * pulse);
                RaijuFx.bolt(ps.last(), vc, prevIL.subtract(cam), IL.subtract(cam), seed + 650 + k, 0.35F, 1, 0F, 0.75F, 0.45F, 1F, 0.45F * fade);
                RaijuFx.bolt(ps.last(), vc, prevIR.subtract(cam), IR.subtract(cam), seed + 660 + k, 0.35F, 1, 0F, 0.75F, 0.45F, 1F, 0.45F * fade);
                // 外へにじむ広い光
                quadV(m, vc, cam, prevL, L, L.add(n2.scale(rw * 0.5)), prevL.add(n2.scale(rw * 0.5)), GR, GG * 0.7F, GB * 0.4F, 0.08F * fade);
                quadV(m, vc, cam, prevR, R, R.subtract(n2.scale(rw * 0.5)), prevR.subtract(n2.scale(rw * 0.5)), GR, GG * 0.7F, GB * 0.4F, 0.08F * fade);
            }
            prevL = L; prevR = R; prevIL = IL; prevIR = IR;
        }
        // 中を流れる帯（亀裂に沿って、真ん中へ）
        for (int j = 0; j < 6; j++) {
            float lane = (j / 5F - 0.5F) * 1.1F;
            Vec3 prev = null;
            for (int k = 0; k <= 30; k++) {
                float u = k / 30F;
                Vec3 p = plan.riftPoint(u, t);
                float w = riftHalfW(rw, u, t, (int) (u * RIFT_N));
                Vec3 q = p.add(edgeNormal(plan, p, cam, t).scale(w * lane * Mth.sin(u * Mth.PI * 3 + t * 0.15F + j)));
                if (prev != null) {
                    float flow = 0.5F + 0.5F * Mth.sin(u * 40F - t * (0.5F + suck * 0.8F) * (u < 0.5F ? 1 : -1) + j);
                    float c = j % 2 == 0 ? 1F : 0F;
                    RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), seed + 800 + j * 40 + k, 0.4F + 0.3F * flow, 1, 0F,
                            0.55F + 0.45F * c, 0.25F + 0.5F * c, 1F - 0.7F * c, 0.12F * flow * open * fade);
                }
                prev = q;
            }
        }
        java.util.Random r = new java.util.Random(seed + 4242);
        for (int k = 0; k < 50; k++) {
            float u = r.nextFloat();
            Vec3 p = plan.riftPoint(u, t);
            float w = riftHalfW(rw, u, t, (int) (u * RIFT_N));
            Vec3 n2 = edgeNormal(plan, p, cam, t);
            Vec3 q = p.add(n2.scale(w * (r.nextFloat() * 1.4F - 0.7F))).add(cam.subtract(p).normalize().scale(0.5));
            float tw = 0.5F + 0.5F * Mth.sin(t * (0.4F + r.nextFloat()) + k);
            RaijuFx.bolt(ps.last(), vc, q.subtract(cam).add(0, -0.3, 0), q.subtract(cam).add(0, 0.3, 0), k, 0.18F + r.nextFloat() * 0.3F, 1, 0F,
                    1F, 0.95F, 0.85F, tw * open * fade);
        }
        // 砕けた空間のかけら（縁から剥がれて漂い、吸い込みが始まると真ん中へ流れる）
        Vec3 mid = plan.riftMid();
        for (int k = 0; k < 70; k++) {
            float u = 0.04F + r.nextFloat() * 0.92F;
            float side = r.nextBoolean() ? 1F : -1F;
            Vec3 p = plan.riftPoint(u, t);
            float w = riftHalfW(rw, u, t, (int) (u * RIFT_N));
            Vec3 n2 = edgeNormal(plan, p, cam, t);
            float drift = (t - ShinkokuPlan.RIFT) * (0.15F + r.nextFloat() * 0.25F);
            Vec3 q = p.add(n2.scale(side * (w * 1.05F + drift)));
            if (suck > 0) {
                float su = Mth.clamp((t - ShinkokuPlan.RESUME - r.nextFloat() * 14F) / 16F, 0F, 1F);
                q = q.add(mid.subtract(q).scale(su * su));
            }
            float sz = 2F + r.nextFloat() * 5F;
            float rot = t * (r.nextFloat() - 0.5F) * 0.2F + k;
            Vec3 e1 = along.normalize().scale(Mth.cos(rot)).add(n2.scale(Mth.sin(rot)));
            Vec3 e2 = along.normalize().cross(n2).normalize().scale(0.5).add(n2.scale(Mth.cos(rot))).normalize();
            Vec3 v0 = q.add(e1.scale(sz)), v1 = q.add(e2.scale(sz * 0.8)), v2 = q.subtract(e1.scale(sz * 0.6)).subtract(e2.scale(sz * 0.5));
            float al = open * fade * (0.6F + 0.4F * Mth.sin(t * 0.5F + k));
            tri(m, vc, cam, v0, v1, v2, 0.55F, 0.35F, 0.9F, 0.1F * al, 0.06F * al);
            glow(ps, vc, cam, v0, v1, seed + 2000 + k, 0.08F, 0F, al * 0.8F);
            glow(ps, vc, cam, v1, v2, seed + 2100 + k, 0.08F, 0F, al * 0.8F);
            glow(ps, vc, cam, v2, v0, seed + 2200 + k, 0.08F, 0F, al * 0.8F);
        }
        // 空へ走るひび（亀裂から枝分かれして、空間そのものがひび割れていく）
        float crack = Mth.clamp((t - ShinkokuPlan.RIFT) / 12F, 0F, 1F);
        for (int k = 0; k < 36; k++) {
            float u = 0.05F + r.nextFloat() * 0.9F;
            float side = r.nextBoolean() ? 1F : -1F;
            Vec3 p = plan.riftPoint(u, t);
            Vec3 n2 = edgeNormal(plan, p, cam, t);
            float w = riftHalfW(rw, u, t, (int) (u * RIFT_N));
            Vec3 dir = n2.scale(side).add(along.normalize().scale((r.nextFloat() - 0.5F) * 1.2F)).normalize();
            float len = (25F + r.nextFloat() * 55F) * crack;
            Vec3 s0 = p.add(n2.scale(side * w)), s1 = s0.add(dir.scale(len));
            float al = crack * fade * (0.55F + 0.45F * Mth.sin(t * 0.7F + k * 1.3F));
            glow(ps, vc, cam, s0, s1, seed + 3000 + k, 0.22F, len * 0.08F, al);
            if (k % 2 == 0) {
                Vec3 bmid = s0.add(s1.subtract(s0).scale(0.55));
                Vec3 bd = dir.add(along.normalize().scale(side * 0.8)).normalize();
                glow(ps, vc, cam, bmid, bmid.add(bd.scale(len * 0.4F)), seed + 3100 + k, 0.14F, len * 0.04F, al * 0.8F);
            }
        }
        // 向こうの世界から漏れる光: 裂け目の両側へ伸びる光の筋、まわりのにじみ、地上を照らす光の柱、ときどきの閃光
        float[] lc = WORLD_LIGHT[worldOf(plan)];
        float lk = open * fade;
        Vec3 alongN = along.normalize();
        for (int k = 0; k < 56; k++) {
            float u = (k + 0.5F) / 56F + (r.nextFloat() - 0.5F) / 56F;
            Vec3 p = plan.riftPoint(u, t);
            float w = riftHalfW(rw, u, t, (int) (u * RIFT_N));
            if (w < 1F) continue;
            Vec3 n2 = edgeNormal(plan, p, cam, t);
            float side = (k % 2 == 0) ? 1F : -1F;
            Vec3 toCam = cam.subtract(p).normalize();
            Vec3 dir = n2.scale(side).add(toCam.scale(0.35)).add(alongN.scale((r.nextFloat() - 0.5F) * 0.5F)).normalize();
            float L = (40F + r.nextFloat() * 90F) * (0.65F + 0.35F * Mth.sin(t * (0.15F + r.nextFloat() * 0.2F) + k));
            float bw = w * (0.25F + r.nextFloat() * 0.35F);
            Vec3 b0 = p.add(alongN.scale(bw)), b1 = p.subtract(alongN.scale(bw)), tip = p.add(dir.scale(w * 0.6 + L));
            tri(m, vc, cam, tip, b0, b1, lc[0], lc[1], lc[2], 0F, 0.22F * lk);
            Vec3 c0 = p.add(alongN.scale(bw * 0.3)), c1 = p.subtract(alongN.scale(bw * 0.3));
            tri(m, vc, cam, p.add(dir.scale(w * 0.6 + L * 0.6)), c0, c1, 1F, 1F, 0.95F, 0F, 0.25F * lk);
        }
        // 裂け目のまわりのにじむ光
        {
            Vec3 pL = null, pR = null, pOL = null, pOR = null;
            for (int k = 0; k <= 40; k++) {
                float u = k / 40F;
                Vec3 p = plan.riftPoint(u, t);
                float w = riftHalfW(rw, u, t, (int) (u * RIFT_N));
                Vec3 n2 = edgeNormal(plan, p, cam, t);
                Vec3 L = p.add(n2.scale(w)), R = p.subtract(n2.scale(w));
                Vec3 OL = p.add(n2.scale(w * 2.6 + 6)), OR = p.subtract(n2.scale(w * 2.6 + 6));
                if (pL != null) {
                    quadG(m, vc, cam, pL, L, OL, pOL, lc, 0.2F * lk);
                    quadG(m, vc, cam, pR, R, OR, pOR, lc, 0.2F * lk);
                }
                pL = L; pR = R; pOL = OL; pOR = OR;
            }
        }
        // 地上を照らす光の柱（ゆっくり首を振る）
        for (int k = 0; k < 7; k++) {
            float u = 0.15F + k * 0.11F;
            Vec3 p = plan.riftPoint(u, t);
            float sw = Mth.sin(t * 0.05F + k * 1.7F);
            Vec3 g = new Vec3(p.x + plan.fwd.x * sw * 40 + plan.side.x * Mth.cos(t * 0.04F + k) * 30, plan.center.y,
                    p.z + plan.fwd.z * sw * 40 + plan.side.z * Mth.cos(t * 0.04F + k) * 30);
            Vec3 dd = g.subtract(p).normalize();
            Vec3 pw = dd.cross(cam.subtract(p).normalize()).normalize();
            float bw0 = 3F, bw1 = 9F;
            quadV(m, vc, cam, p.add(pw.scale(bw0)), p.subtract(pw.scale(bw0)), g.subtract(pw.scale(bw1)), g.add(pw.scale(bw1)), lc[0], lc[1], lc[2], 0.07F * lk);
            RaijuFx.orb(ps.last(), vc, g.add(0, 0.5, 0).subtract(cam), 3F, seed + 3600 + k, 0.35F * lk);
        }
        // ときどき奥から閃光
        for (int k = 0; k < 4; k++) {
            float per = 9F + k * 3F;
            float ph = ((t + k * 7) % per) / per;
            if (ph > 0.35F) continue;
            java.util.Random fr = new java.util.Random(seed + 3700 + k * 100 + (long) ((t + k * 7) / per));
            Vec3 p = plan.riftPoint(0.1F + fr.nextFloat() * 0.8F, t);
            float fa = (1F - ph / 0.35F) * lk;
            RaijuFx.orb(ps.last(), vc, p.subtract(cam), 10F + 14F * fa, seed + 3800 + k, fa);
        }

        // 開いた瞬間: 線に沿った閃光
        float ot = t - ShinkokuPlan.RIFT;
        if (ot >= 0 && ot < 10) {
            float fa = (1F - ot / 10F) * fade;
            glow(ps, vc, cam, a0, a1, seed + 3500, 6F * fa, 0F, fa);
        }
        // 吸い込み中: 漏れ出す光の筋（真ん中へ）
        if (suck > 0) {
            for (int k = 0; k < 24; k++) {
                float u = (k + 0.5F) / 24F;
                Vec3 p = plan.riftPoint(u, t);
                float a = t * 0.2F + k * 2.1F;
                Vec3 d = new Vec3(Mth.cos(a), Mth.sin(a * 0.7F), Mth.sin(a)).scale(30 + 15 * Mth.sin(t * 0.3F + k));
                glow(ps, vc, cam, p.add(d), p, seed + 700 + k + (long) (t / 3), 0.25F, 2.5F, 0.7F * fade);
            }
        }
    }

    /** 向こうの世界の光の色（0 夕焼け / 1 青空 / 2 金 / 3 赤） */
    private static final float[][] WORLD_LIGHT = {{1F, 0.55F, 0.22F}, {0.75F, 0.88F, 1F}, {1F, 0.9F, 0.6F}, {1F, 0.3F, 0.08F}};

    /** a,b 側が濃く、c,d 側が透明な四角（加算の光のにじみ） */
    private static void quadG(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float[] col, float al) {
        Vec3[] q = {a, b, c, d, d, c, b, a};
        float[] aa = {al, al, 0, 0, 0, 0, al, al};
        for (int i = 0; i < 8; i++) {
            Vec3 v = q[i];
            vc.vertex(m, (float) (v.x - cam.x), (float) (v.y - cam.y), (float) (v.z - cam.z)).color(col[0], col[1], col[2], aa[i]).endVertex();
        }
    }

    // ------------------------------------------------------------------ 巨大な雷の刀身（無双の一太刀）

    /** 本体の背後に顕現する雷の巨人の肩（刀はこの肩を軸に振られる） */
    static Vec3 giantShoulder(ShinkokuPlan plan) {
        return plan.caster.subtract(plan.fwd.scale(34)).add(0, 70, 0).add(plan.side.scale(6));
    }

    static final float GIANT_ARM = 55F;

    /** 刀身の柄（巨人の手） */
    static Vec3 bladeHilt(ShinkokuPlan plan) {
        return giantShoulder(plan).add(riftLine(plan, -0.06F).subtract(giantShoulder(plan)).normalize().scale(GIANT_ARM));
    }

    /** 亀裂の線の上の点（u = 0 が空の端、1 が大地の側。範囲外は線を延ばした所） */
    static Vec3 riftLine(ShinkokuPlan plan, float u) {
        return plan.riftA.add(plan.riftB.subtract(plan.riftA).scale(u));
    }

    /** 振りの進み具合 0〜1（掲げている間は少し後ろへ引いて溜める） */
    static float swingU(float t) {
        float st = t - ShinkokuPlan.SLASH;
        if (st < 0) {
            float wind = Mth.clamp((t - (ShinkokuPlan.SLASH - 8)) / 8F, 0F, 1F);
            return -0.04F - 0.06F * wind * wind;
        }
        float u = Mth.clamp(st / 5F, 0F, 1F);
        return -0.1F + 1.1F * (1F - (1F - u) * (1F - u) * (1F - u));
    }

    private static void giantBladeFx(PoseStack ps, VertexConsumer vc, Vec3 cam, ShinkokuPlan plan, float t, float fade) {
        float rt = t - ShinkokuPlan.RISE;
        float st = t - ShinkokuPlan.SLASH;
        if (rt < 0 || st > 22) return;
        long seed = plan.seed;
        Vec3 S = giantShoulder(plan);
        Vec3 A = plan.riftA, B = plan.riftB;
        Vec3 N = A.subtract(S).cross(B.subtract(S)).normalize();
        float L = (float) Math.max(A.distanceTo(S), B.distanceTo(S)) * 1.1F - GIANT_ARM;
        // 顕現（柄から切っ先へ伸びる）
        float grow = Mth.clamp(rt / 12F, 0F, 1F);
        grow = 1F - (1F - grow) * (1F - grow);
        // 振り抜いた後は砕けて消える
        float gone = st < 6 ? 1F : Mth.clamp(1F - (st - 6) / 14F, 0F, 1F);
        float al = fade * gone;
        if (al <= 0.01F) return;
        float u = swingU(t);
        Vec3 dir = riftLine(plan, u).subtract(S).normalize();
        Vec3 sw = B.subtract(A);
        Vec3 edge = sw.subtract(dir.scale(sw.dot(dir))).normalize(); // 刃の向き（振る方向）
        Vec3 H = S.add(dir.scale(GIANT_ARM)); // 巨人の手（柄）
        // 巨人の腕（肩から手へ。少し肘を曲げて）
        float armA = Mth.clamp(rt / 10F, 0F, 1F) * al;
        Vec3 elbow = S.add(dir.scale(GIANT_ARM * 0.5)).subtract(edge.scale(7)).add(N.scale(3));
        giantArm(ps, vc, cam, S, elbow, 9F, 7.5F, t, seed + 50, armA);
        giantArm(ps, vc, cam, elbow, H, 7.5F, 6F, t, seed + 60, armA);
        RaijuFx.orb(ps.last(), vc, H.subtract(cam), 5F, seed + 72, 0.5F * armA);
        giantAura(ps, vc, cam, plan, S, elbow, H, t, seed, armA);
        // 振り抜いた跡に広がる光の扇
        if (st >= 0 && st < 12) {
            Matrix4f m = ps.last().pose();
            float u0 = Math.max(-0.1F, u - 0.35F);
            int n = 18;
            Vec3 prev = null;
            float fa = Mth.clamp(1F - st / 12F, 0F, 1F) * fade;
            for (int k = 0; k <= n; k++) {
                float uu = u0 + (u - u0) * k / n;
                Vec3 q = S.add(riftLine(plan, uu).subtract(S).normalize().scale(L + GIANT_ARM));
                if (prev != null) tri(m, vc, cam, H, prev, q, VR, VG, VB, 0F, 0.28F * fa * k / n);
                prev = q;
            }
        }
        // 刀が通った所に、空間の切れ目が残る（亀裂が開く前触れ）
        if (st >= 0) {
            float cu = Mth.clamp(u, 0F, 1F);
            float ca = Mth.clamp(1F - (st - 6) / 6F, 0F, 1F) * fade;
            if (cu > 0.01F && ca > 0.01F) {
                slash(ps, vc, cam, A, riftLine(plan, cu), plan.fwd, 2.6F, ca);
                slash(ps, vc, cam, A, riftLine(plan, cu), plan.fwd.scale(-1), 1.2F, 0.7F * ca);
            }
        }
        giantBlade(ps, vc, cam, H, dir, edge, N, L * grow, t, seed, al, st >= 0 && st < 4 ? 1F : 0F, st > 6 ? (st - 6) / 14F : 0F);
    }

    /** 巨人の姿勢 {肩, 肘, 手, 刀の向き, 刃の向き, 面の向き} と見え方。描かない時は null */
    private static Vec3[] giantPose(ShinkokuPlan plan, float t) {
        Vec3 S = giantShoulder(plan);
        Vec3 A = plan.riftA, B = plan.riftB;
        Vec3 N = A.subtract(S).cross(B.subtract(S)).normalize();
        Vec3 dir = riftLine(plan, swingU(t)).subtract(S).normalize();
        Vec3 sw = B.subtract(A);
        Vec3 edge = sw.subtract(dir.scale(sw.dot(dir))).normalize();
        Vec3 H = S.add(dir.scale(GIANT_ARM));
        Vec3 elbow = S.add(dir.scale(GIANT_ARM * 0.5)).subtract(edge.scale(7)).add(N.scale(3));
        return new Vec3[] {S, elbow, H, dir, edge, N};
    }

    /** 巨人の鎧（黒鉄の荒々しい甲冑）。棘の生えた重ね板の肩当て、重ね板の上腕、棘付きの肘当て、刃のひれ付きの籠手、爪の拳 */
    private static void giantArmor(PoseStack ps, VertexConsumer vc, Vec3 cam, ShinkokuPlan plan, float t, float fade) {
        float rt = t - ShinkokuPlan.RISE, st = t - ShinkokuPlan.SLASH;
        if (rt < 0 || st > 22) return;
        float gone = st < 6 ? 1F : Mth.clamp(1F - (st - 6) / 14F, 0F, 1F);
        float a = Mth.clamp(rt / 10F, 0F, 1F) * gone * fade;
        if (a <= 0.01F) return;
        Vec3[] g = giantPose(plan, t);
        Vec3 S = g[0], E = g[1], H = g[2], dir = g[3], edge = g[4], N = g[5];
        Vec3 up = new Vec3(0, 1, 0), out = edge.scale(-1);
        Vec3 ua = E.subtract(S).normalize(), fa = H.subtract(E).normalize();
        double ul = E.distanceTo(S), fl = H.distanceTo(E);
        Matrix4f m = ps.last().pose();
        float al = a;
        float[] IRON = {0.1F, 0.09F, 0.13F}, PLATE = {0.17F, 0.15F, 0.21F}, SPIKE = {0.14F, 0.12F, 0.17F}, MAIL = {0.07F, 0.06F, 0.09F};

        // 下地（筋肉のふくらみ、黒い鎖帷子）
        armorTube(m, vc, cam, S, E, 8.5F, 7F, 0.15F, al, MAIL[0], MAIL[1], MAIL[2]);
        armorTube(m, vc, cam, E, H.subtract(dir.scale(2)), 7F, 5.5F, 0.12F, al, MAIL[0], MAIL[1], MAIL[2]);

        // 肩当て: 丸い肩と、下へ広がるぎざぎざの重ね板 4 段、後ろへ反る角
        armorSphere(m, vc, cam, S, 9F, al, MAIL[0], MAIL[1], MAIL[2]);
        Vec3 pc = up.add(out.scale(0.7)).normalize();
        dome(m, vc, cam, S.subtract(ua.scale(2)), pc, 12.5F, 80, al, IRON);
        // 肩から腕へ流れ落ちる重ね板（上と外側だけを覆う殻、縁はぎざぎざ）
        for (int k = 0; k < 5; k++) {
            double c0 = -3 + k * 4.2;
            float r0 = 14.5F - k * 0.9F;
            lameArc(m, vc, cam, S.add(ua.scale(c0)), ua, 6, r0, r0 + 3F, 7, 2.6, pc, Math.toRadians(115 - k * 6), al, k % 2 == 0 ? PLATE : IRON);
        }
        // 肩の頂の鋸刃の鶏冠
        Vec3 crest0 = S.subtract(ua.scale(4)).add(pc.scale(12)), crestD = ua;
        for (int k = 0; k < 6; k++) {
            Vec3 r0 = crest0.add(crestD.scale(k * 4.2)).subtract(pc.scale(k * 0.35)), r1 = r0.add(crestD.scale(4.2));
            Vec3 tip = r0.add(pc.scale(7 - k * 0.7)).subtract(crestD.scale(3.5));
            fin(m, vc, cam, r0, r1, tip, crestD.cross(pc).normalize(), 0.8F, al, SPIKE);
        }
        // 後ろへ反る角
        double[][] horns = {{1, 0.6, 0.55, 24}, {1, 0.6, -0.55, 24}, {0.4, 1, 0.75, 18}, {0.4, 1, -0.75, 18}, {0.1, 1, 0, 15}};
        for (double[] h : horns) {
            Vec3 d = up.scale(h[0]).add(out.scale(h[1])).add(N.scale(h[2])).normalize();
            Vec3 d2 = d.add(ua.scale(-0.9)).normalize();
            horn(m, vc, cam, S.add(d.scale(12)), d, d2, (float) h[3], 3.2F, al, SPIKE);
        }

        // 上腕の重ね板
        for (int k = 0; k < 3; k++) {
            double f = 0.32 + k * 0.2;
            lame(m, vc, cam, S.add(ua.scale(ul * f)), ua, ul * 0.2, 8.8F - k * 0.4F, 9.8F - k * 0.4F, 8, 1.6, al, PLATE);
        }

        // 肘当て: 尖った肘と外へ突き出す棘
        armorSphere(m, vc, cam, E, 8F, al, PLATE[0], PLATE[1], PLATE[2]);
        Vec3 eo = out.scale(1).subtract(fa.scale(0.35)).normalize();
        horn(m, vc, cam, E.add(eo.scale(6.5)), eo, eo.subtract(ua.scale(0.5)).normalize(), 23F, 3.8F, al, SPIKE);
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            Vec3 d = eo.add(N.scale(0.7 * sgn)).normalize();
            horn(m, vc, cam, E.add(d.scale(6.5)), d, d.subtract(ua.scale(0.4)).normalize(), 12F, 2.4F, al, SPIKE);
        }

        // 籠手: ぎざぎざの重ね板 4 枚と、外側に後ろへ流れる刃のひれ
        for (int k = 0; k < 4; k++) {
            double f = 0.1 + k * 0.19;
            lame(m, vc, cam, E.add(fa.scale(fl * f)), fa, fl * 0.2, 7.6F - k * 0.45F, 8.6F - k * 0.45F, 10, 1.7, al, PLATE);
        }
        for (int k = 0; k < 3; k++) {
            double f = 0.18 + k * 0.22;
            Vec3 r0 = E.add(fa.scale(fl * f)).add(out.scale(7.5 - k * 0.4)), r1 = r0.add(fa.scale(fl * 0.17));
            Vec3 tip = r0.add(out.scale(12 - k * 1.5)).subtract(fa.scale(8));
            fin(m, vc, cam, r0, r1, tip, N, 0.9F, al, SPIKE);
        }
        // 手首の袖口
        lame(m, vc, cam, H.subtract(fa.scale(8)), fa, 4.5, 6.6F, 8.2F, 10, 1.6, al, PLATE);

        // 拳: 柄を握る指（爪の先）と拳の棘
        armorBox(m, vc, cam, H, dir, edge, N, 5F, 4.3F, 4.3F, al, IRON[0], IRON[1], IRON[2]);
        for (int i = 0; i < 4; i++) {
            Vec3 hc = H.add(dir.scale((i - 1.5) * 2.5));
            Vec3 prev = null;
            for (int s = 0; s <= 4; s++) {
                double th = s / 4.0 * Math.PI * 0.95;
                Vec3 p = hc.add(out.scale(Math.cos(th) * 5.6)).add(N.scale(Math.sin(th) * 5.6));
                if (prev != null) armorTube(m, vc, cam, prev, p, 1.45F, 1.35F, 0F, al, PLATE[0], PLATE[1], PLATE[2]);
                prev = p;
            }
            Vec3 tan = edge.scale(1).add(N.scale(-0.25)).normalize();
            horn(m, vc, cam, prev, tan, tan.add(N.scale(-0.8)).normalize(), 3.4F, 1.3F, al, SPIKE);
            Vec3 kn = hc.add(out.scale(6.2));
            horn(m, vc, cam, kn, out, out.add(fa.scale(-0.3)).normalize(), 4.2F, 1.2F, al, SPIKE);
        }
    }

    /** 重ね板: c から axis の方へ長さ len、太さ rTop→rBot に広がり、下の縁がぎざぎざ（teeth 本、長さ tooth）。縁の厚みも描く */
    private static void lame(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 c, Vec3 axis, double len, float rTop, float rBot,
                             int teeth, double tooth, float al, float[] col) {
        Vec3 ref = Math.abs(axis.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = axis.cross(ref).normalize(), v = axis.cross(u).normalize();
        int n = teeth * 2;
        Vec3 cb = c.add(axis.scale(len));
        for (int i = 0; i < n; i++) {
            double t0 = i / (double) n * Math.PI * 2, t1 = (i + 1) / (double) n * Math.PI * 2;
            Vec3 d0 = u.scale(Math.cos(t0)).add(v.scale(Math.sin(t0))), d1 = u.scale(Math.cos(t1)).add(v.scale(Math.sin(t1)));
            double e0 = i % 2 == 0 ? tooth : 0, e1 = (i + 1) % 2 == 0 ? tooth : 0;
            Vec3 a0 = c.add(d0.scale(rTop)), a1 = c.add(d1.scale(rTop));
            Vec3 b0 = cb.add(axis.scale(e0)).add(d0.scale(rBot)), b1 = cb.add(axis.scale(e1)).add(d1.scale(rBot));
            Vec3 nrm = d0.add(d1).normalize().scale(len).add(axis.scale(-(rBot - rTop))).normalize();
            shadedQuad(m, vc, cam, a0, a1, b1, b0, nrm, col[0], col[1], col[2], al);
            // 縁の厚み（少し明るい）
            Vec3 i0 = b0.subtract(d0.scale(rBot * 0.12)), i1 = b1.subtract(d1.scale(rBot * 0.12));
            shadedQuad(m, vc, cam, b0, b1, i1, i0, axis, col[0] * 1.6F, col[1] * 1.6F, col[2] * 1.6F, al);
        }
    }

    /** 一部だけを覆う重ね板（cdir を中心に ±half の弧） */
    private static void lameArc(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 c, Vec3 axis, double len, float rTop, float rBot,
                                int teeth, double tooth, Vec3 cdir, double half, float al, float[] col) {
        Vec3 u = cdir.subtract(axis.scale(cdir.dot(axis))).normalize(), v = axis.cross(u).normalize();
        int n = teeth * 2;
        Vec3 cb = c.add(axis.scale(len));
        for (int i = 0; i < n; i++) {
            double t0 = -half + 2 * half * i / n, t1 = -half + 2 * half * (i + 1) / n;
            Vec3 d0 = u.scale(Math.cos(t0)).add(v.scale(Math.sin(t0))), d1 = u.scale(Math.cos(t1)).add(v.scale(Math.sin(t1)));
            double e0 = i % 2 == 0 ? tooth : 0, e1 = (i + 1) % 2 == 0 ? tooth : 0;
            Vec3 a0 = c.add(d0.scale(rTop)), a1 = c.add(d1.scale(rTop));
            Vec3 b0 = cb.add(axis.scale(e0)).add(d0.scale(rBot)), b1 = cb.add(axis.scale(e1)).add(d1.scale(rBot));
            Vec3 nrm = d0.add(d1).normalize().scale(len).add(axis.scale(-(rBot - rTop))).normalize();
            shadedQuad(m, vc, cam, a0, a1, b1, b0, nrm, col[0], col[1], col[2], al);
            Vec3 i0 = b0.subtract(d0.scale(rBot * 0.1)), i1 = b1.subtract(d1.scale(rBot * 0.1));
            shadedQuad(m, vc, cam, b0, b1, i1, i0, axis, col[0] * 1.7F, col[1] * 1.7F, col[2] * 1.7F, al);
        }
    }

    /** pole を頂点とする球の一部（頂点から maxDeg 度まで） */
    private static void dome(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 c, Vec3 pole, float R, double maxDeg, float al, float[] col) {
        Vec3 ref = Math.abs(pole.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = pole.cross(ref).normalize(), v = pole.cross(u).normalize();
        int la = 7, lo = 18;
        double mx = Math.toRadians(maxDeg);
        for (int i = 0; i < la; i++) {
            double p0 = mx * i / la, p1 = mx * (i + 1) / la;
            for (int j = 0; j < lo; j++) {
                double q0 = Math.PI * 2 * j / lo, q1 = Math.PI * 2 * (j + 1) / lo;
                Vec3 a = domeV(pole, u, v, p0, q0), b = domeV(pole, u, v, p0, q1), cc = domeV(pole, u, v, p1, q1), d = domeV(pole, u, v, p1, q0);
                shadedQuad(m, vc, cam, c.add(a.scale(R)), c.add(b.scale(R)), c.add(cc.scale(R)), c.add(d.scale(R)), a.add(cc).normalize(), col[0], col[1], col[2], al);
            }
        }
    }

    private static Vec3 domeV(Vec3 pole, Vec3 u, Vec3 v, double p, double q) {
        return pole.scale(Math.cos(p)).add(u.scale(Math.sin(p) * Math.cos(q))).add(v.scale(Math.sin(p) * Math.sin(q)));
    }

    /** 反った角: base から d の方へ、途中で d2 へ曲がる。根元の太さ r */
    private static void horn(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 base, Vec3 d, Vec3 d2, float len, float r, float al, float[] col) {
        Vec3 mid = base.add(d.scale(len * 0.55)), tip = mid.add(d2.scale(len * 0.45));
        cone(m, vc, cam, base, mid, d, r, r * 0.5F, al, col);
        cone(m, vc, cam, mid, tip, d2, r * 0.5F, 0F, al, col);
    }

    private static void cone(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, Vec3 ax, float ra, float rb, float al, float[] col) {
        Vec3 ref = Math.abs(ax.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = ax.cross(ref).normalize(), v = ax.cross(u).normalize();
        double len = b.distanceTo(a);
        int n = 7;
        for (int i = 0; i < n; i++) {
            double t0 = i / (double) n * Math.PI * 2, t1 = (i + 1) / (double) n * Math.PI * 2;
            Vec3 d0 = u.scale(Math.cos(t0)).add(v.scale(Math.sin(t0))), d1 = u.scale(Math.cos(t1)).add(v.scale(Math.sin(t1)));
            Vec3 nrm = d0.add(d1).normalize().scale(len).add(ax.scale(ra - rb)).normalize();
            shadedQuad(m, vc, cam, a.add(d0.scale(ra)), a.add(d1.scale(ra)), b.add(d1.scale(rb)), b.add(d0.scale(rb)), nrm, col[0], col[1], col[2], al);
        }
    }

    /** 刃のひれ: 根元 r0-r1 から先端 tip への三角の板（厚み th、面の向き nf） */
    private static void fin(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 r0, Vec3 r1, Vec3 tip, Vec3 nf, float th, float al, float[] col) {
        Vec3 o = nf.scale(th);
        shadedQuad(m, vc, cam, r0.add(o), r1.add(o), tip, tip, nf, col[0], col[1], col[2], al);
        shadedQuad(m, vc, cam, r0.subtract(o), r1.subtract(o), tip, tip, nf.scale(-1), col[0], col[1], col[2], al);
        Vec3 e = tip.subtract(r1).cross(nf).normalize();
        shadedQuad(m, vc, cam, r1.add(o), r1.subtract(o), tip, tip, e, col[0] * 1.8F, col[1] * 1.8F, col[2] * 1.8F, al);
    }

    private static final Vec3 SUN = new Vec3(0.3, 1, -0.4).normalize();

    /** 陰影を付けた色の四角（nrm = 面の向き） */
    private static void shadedQuad(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 nrm,
                                   float r, float g, float bl, float al) {
        float k = 0.3F + 0.7F * (float) Math.max(0, nrm.dot(SUN));
        Vec3 mid = a.add(c).scale(0.5);
        Vec3 V = cam.subtract(mid).normalize();
        float nv = (float) nrm.dot(V);
        Vec3 n2 = nv < 0 ? nrm.scale(-1) : nrm;
        float rim = 1F - Math.abs(nv);
        rim = rim * rim * rim;
        float sp = (float) Math.pow(Math.max(0, n2.dot(SUN.add(V).normalize())), 24) * 0.75F;
        float cr = r * k + VR * 0.45F * rim + sp * 0.8F, cg = g * k + VG * 0.45F * rim + sp * 0.75F, cb = bl * k + VB * 0.45F * rim + sp * 0.95F;
        Vec3[] q = {a, b, c, d};
        for (Vec3 v : q) vc.vertex(m, (float) (v.x - cam.x), (float) (v.y - cam.y), (float) (v.z - cam.z)).color(Math.min(1F, cr), Math.min(1F, cg), Math.min(1F, cb), al).endVertex();
    }

    private static void armorTube(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, float ra, float rb, float bulge, float al, float r, float g, float bl) {
        Vec3 ax = b.subtract(a);
        double len = ax.length();
        if (len < 1e-3) return;
        Vec3 dir = ax.scale(1 / len);
        Vec3 ref = Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = dir.cross(ref).normalize(), v = dir.cross(u).normalize();
        int n = 16, seg = 5;
        for (int j = 0; j < seg; j++) {
            float f0 = j / (float) seg, f1 = (j + 1) / (float) seg;
            float r0 = (ra + (rb - ra) * f0) * (1F + bulge * Mth.sin(f0 * Mth.PI)), r1 = (ra + (rb - ra) * f1) * (1F + bulge * Mth.sin(f1 * Mth.PI));
            Vec3 c0 = a.add(ax.scale(f0)), c1 = a.add(ax.scale(f1));
            for (int i = 0; i < n; i++) {
                double t0 = i / (double) n * Math.PI * 2, t1 = (i + 1) / (double) n * Math.PI * 2;
                Vec3 d0 = u.scale(Math.cos(t0)).add(v.scale(Math.sin(t0))), d1 = u.scale(Math.cos(t1)).add(v.scale(Math.sin(t1)));
                Vec3 nrm = d0.add(d1).normalize();
                shadedQuad(m, vc, cam, c0.add(d0.scale(r0)), c0.add(d1.scale(r0)), c1.add(d1.scale(r1)), c1.add(d0.scale(r1)), nrm, r, g, bl, al);
            }
        }
    }

    private static void armorSphere(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 c, float R, float al, float r, float g, float bl) {
        int la = 10, lo = 16;
        for (int i = 0; i < la; i++) {
            double p0 = -Math.PI / 2 + Math.PI * i / la, p1 = -Math.PI / 2 + Math.PI * (i + 1) / la;
            for (int j = 0; j < lo; j++) {
                double q0 = Math.PI * 2 * j / lo, q1 = Math.PI * 2 * (j + 1) / lo;
                Vec3 a = sph(p0, q0), b = sph(p0, q1), cc = sph(p1, q1), d = sph(p1, q0);
                shadedQuad(m, vc, cam, c.add(a.scale(R)), c.add(b.scale(R)), c.add(cc.scale(R)), c.add(d.scale(R)), a.add(cc).normalize(), r, g, bl, al);
            }
        }
    }

    private static Vec3 sph(double p, double q) {
        return new Vec3(Math.cos(p) * Math.cos(q), Math.sin(p), Math.cos(p) * Math.sin(q));
    }

    private static void armorBox(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 c, Vec3 x, Vec3 y, Vec3 z, float hx, float hy, float hz,
                                 float al, float r, float g, float bl) {
        Vec3 X = x.scale(hx), Y = y.scale(hy), Z = z.scale(hz);
        Vec3[][] faces = {{X, Y, Z}, {X.scale(-1), Y, Z}, {Y, Z, X}, {Y.scale(-1), Z, X}, {Z, X, Y}, {Z.scale(-1), X, Y}};
        for (Vec3[] f : faces) {
            Vec3 o = c.add(f[0]);
            shadedQuad(m, vc, cam, o.subtract(f[1]).subtract(f[2]), o.add(f[1]).subtract(f[2]), o.add(f[1]).add(f[2]), o.subtract(f[1]).add(f[2]),
                    f[0].normalize(), r, g, bl, al);
        }
    }

    private static final net.minecraft.resources.ResourceLocation TITLE_JA = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/shinkoku_title_ja.png");
    private static final net.minecraft.resources.ResourceLocation TITLE_EN = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/shinkoku_title_en.png");
    private static final float TITLE_LEN = 42F;
    /** 文字と文字の境目（画像の横 0〜1） */
    private static final float[] SPLIT_JA = {0.25F, 0.495F, 0.789F};
    private static final float[] SPLIT_EN = {0.088F, 0.159F, 0.205F, 0.29F, 0.373F, 0.448F, 0.53F, 0.61F, 0.647F, 0.72F, 0.798F, 0.861F, 0.941F};

    private static void drawTitle(net.minecraft.client.gui.GuiGraphics g, int w, int h, float tt) {
        Minecraft mc = Minecraft.getInstance();
        boolean ja = mc.getLanguageManager().getSelected().startsWith("ja");
        net.minecraft.resources.ResourceLocation tex = ja ? TITLE_JA : TITLE_EN;
        float tw = ja ? 1087F : 1631F, th = ja ? 368F : 230F;
        float dh = h * (ja ? 0.2F : 0.11F), dw = dh * tw / th;
        if (dw > w * 0.86F) { dh *= w * 0.86F / dw; dw = w * 0.86F; }
        // 書き下ろした直後に少し大きく、すっと落ち着く
        float settle = Mth.clamp(tt / 6F, 0F, 1F);
        float sc = 1F + 0.06F * (1F - settle) * (1F - settle);
        dw *= sc; dh *= sc;
        float x0 = w / 2F - dw / 2F, y0 = h * 0.72F - dh / 2F;
        float reveal = Mth.clamp(tt / 5F, 0F, 1F), soft = 0.18F;

        mc.getTextureManager().getTexture(tex).setFilter(true, false);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexColorShader);
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, tex);
        Matrix4f m = g.pose().last().pose();
        com.mojang.blaze3d.vertex.BufferBuilder bb = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        bb.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        int cols = 56, rows = 14;
        float cw = dw / cols, ch = dh / rows;
        // 一文字ずつ、ゆっくり漂う（台本の時刻で動くので、スローの間は揺れもゆっくりになる）
        float[] split = ja ? SPLIT_JA : SPLIT_EN;
        int nc = split.length + 1;
        float[] fx = new float[nc], fy = new float[nc], fa = new float[nc], ccx = new float[nc];
        float amp = Mth.clamp(tt / 8F, 0F, 1F);
        for (int k = 0; k < nc; k++) {
            float l = k == 0 ? 0F : split[k - 1], r = k == nc - 1 ? 1F : split[k];
            ccx[k] = x0 + (l + r) / 2F * dw;
            fy[k] = Mth.sin(tt * 0.09F + k * 1.3F) * dh * 0.04F * amp;
            fx[k] = Mth.sin(tt * 0.05F + k * 2.7F) * dh * 0.015F * amp;
            fa[k] = Mth.sin(tt * 0.07F + k * 1.9F) * 0.05F * amp;
        }
        float ccy = y0 + dh / 2F;
        for (int j = 0; j < rows; j++) {
            for (int i = 0; i < cols; i++) {
                float u0 = i / (float) cols, u1 = (i + 1) / (float) cols, v0 = j / (float) rows, v1 = (j + 1) / (float) rows;
                // 左から右へ書き下ろす
                float xn = (i + 0.5F) / cols;
                float a = Mth.clamp((reveal * (1F + soft) - xn) / soft, 0F, 1F);
                if (a <= 0.003F) continue;
                float cx0 = x0 + i * cw, cx1 = cx0 + cw, cy0 = y0 + j * ch, cy1 = cy0 + ch;
                // 下から上へ洗い流される: 墨が上へ流れて伸び、薄れていく
                float yn = 1F - (j + 0.5F) / rows;
                float rnd = (float) (((i * 73856093L) ^ (j * 19349663L)) & 1023) / 1023F;
                float start = 24F + yn * 7F + rnd * 3F;
                float p = Mth.clamp((tt - start) / 7F, 0F, 1F);
                if (p > 0) {
                    float up = (float) Math.pow(p, 1.5) * dh * 0.9F;
                    float wob = Mth.sin(p * 6F + i * 0.7F) * p * cw * 0.6F;
                    cx0 += wob; cx1 += wob;
                    cy0 -= up + p * ch * 3F;
                    cy1 -= up * 0.7F;
                    a *= (float) Math.pow(1F - p, 1.6);
                    if (a <= 0.003F) continue;
                }
                int k = 0;
                while (k < split.length && xn > split[k]) k++;
                float co = Mth.cos(fa[k]), si = Mth.sin(fa[k]);
                float[][] q = {{cx0, cy1, u0, v1}, {cx1, cy1, u1, v1}, {cx1, cy0, u1, v0}, {cx0, cy0, u0, v0}};
                for (float[] v : q) {
                    float rx = v[0] - ccx[k], ry = v[1] - ccy;
                    float px = ccx[k] + rx * co - ry * si + fx[k], py = ccy + rx * si + ry * co + fy[k];
                    bb.vertex(m, px, py, 0).uv(v[2], v[3]).color(1F, 1F, 1F, a).endVertex();
                }
            }
        }
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(bb.end());
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /** 巨人のまわりの雷気: 紫の光の衣、肩と腕から弾ける放電、地面へ落ちる雷、舞い上がる光の粒 */
    private static void giantAura(PoseStack ps, VertexConsumer vc, Vec3 cam, ShinkokuPlan plan, Vec3 S, Vec3 E, Vec3 H, float t, long seed, float al) {
        if (al <= 0.01F) return;
        PoseStack.Pose pose = ps.last();
        float pulse = 0.85F + 0.15F * Mth.sin(t * 1.7F);
        // 光の衣（肩・肘・腕の中ほどに大きな紫の光）
        RaijuFx.orb(pose, vc, S.subtract(cam), 30F * pulse, seed + 90, 0.32F * al);
        RaijuFx.orb(pose, vc, S.add(E).scale(0.5).subtract(cam), 20F * pulse, seed + 91, 0.24F * al);
        RaijuFx.orb(pose, vc, E.subtract(cam), 16F * pulse, seed + 92, 0.26F * al);
        RaijuFx.orb(pose, vc, E.add(H).scale(0.5).subtract(cam), 15F * pulse, seed + 93, 0.22F * al);
        RaijuFx.orb(pose, vc, H.subtract(cam), 13F * pulse, seed + 94, 0.3F * al);
        long fl = (long) (t * 2.5F);
        java.util.Random r = new java.util.Random(seed * 13 + fl * 977);
        // 肩と腕から外へ弾ける放電
        for (int k = 0; k < 14; k++) {
            double f = r.nextDouble();
            Vec3 base = f < 0.4 ? S.add(rnd(r).scale(16)) : f < 0.7 ? S.add(E.subtract(S).scale(r.nextDouble())).add(rnd(r).scale(9))
                    : E.add(H.subtract(E).scale(r.nextDouble())).add(rnd(r).scale(8));
            Vec3 tip = base.add(rnd(r).scale(10 + r.nextDouble() * 16)).add(0, 4, 0);
            RaijuFx.bolt(pose, vc, base.subtract(cam), tip.subtract(cam), seed + fl * 31 + k, 0.12F, 8, 1.6F, 1F, 1F, 1F, al);
            RaijuFx.bolt(pose, vc, base.subtract(cam), tip.subtract(cam), seed + fl * 31 + k, 0.7F, 8, 1.6F, VR, VG, VB, 0.45F * al);
        }
        // 肩と拳を結ぶ太い放電
        for (int k = 0; k < 2; k++) {
            RaijuFx.bolt(pose, vc, S.add(0, 6, 0).subtract(cam), H.subtract(cam), seed + fl * 7 + k * 3, 0.2F, 14, 3F, 1F, 1F, 1F, 0.9F * al);
            RaijuFx.bolt(pose, vc, S.add(0, 6, 0).subtract(cam), H.subtract(cam), seed + fl * 7 + k * 3, 1.1F, 14, 3F, VR, VG, VB, 0.4F * al);
        }
        // 地面へ落ちる雷（振り下ろす前の溜め）
        if (t < ShinkokuPlan.SLASH) {
            for (int k = 0; k < 3; k++) {
                if (r.nextInt(3) != 0) continue;
                Vec3 from = S.add(E.subtract(S).scale(r.nextDouble() * 2));
                Vec3 to = new Vec3(from.x + r.nextGaussian() * 18, plan.center.y, from.z + r.nextGaussian() * 18);
                RaijuFx.bolt(pose, vc, from.subtract(cam), to.subtract(cam), seed + fl * 53 + k, 0.25F, 18, 4F, 1F, 1F, 1F, al);
                RaijuFx.bolt(pose, vc, from.subtract(cam), to.subtract(cam), seed + fl * 53 + k, 1.4F, 18, 4F, VR, VG, VB, 0.35F * al);
                RaijuFx.orb(pose, vc, to.subtract(cam), 4F, seed + fl + k, 0.6F * al);
            }
        }
        // 舞い上がる光の粒
        java.util.Random q = new java.util.Random(seed * 5 + 11);
        for (int k = 0; k < 40; k++) {
            float life = 14F + q.nextFloat() * 10F, ph = q.nextFloat() * life;
            float age = (t + ph) % life;
            Vec3 b0 = S.add(H.subtract(S).scale(q.nextDouble())).add(rnd(q).scale(12));
            Vec3 pp = b0.add(0, age * 1.3, 0).add(Mth.sin(age * 0.5F + k) * 2, 0, Mth.cos(age * 0.4F + k) * 2);
            float fa = Mth.sin(age / life * Mth.PI);
            RaijuFx.orb(pose, vc, pp.subtract(cam), 0.9F, seed + k, 0.8F * fa * al);
        }
    }

    private static Vec3 rnd(java.util.Random r) {
        return new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize();
    }

    /** 巨人の腕の一節（a から b へ、太さ ra→rb）: 半透明の紫の筒、光る輪郭、鎧の帯、まとわりつく雷 */
    private static void giantArm(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, float ra, float rb, float t, long seed, float al) {
        if (al <= 0.01F) return;
        Matrix4f m = ps.last().pose();
        Vec3 ax = b.subtract(a);
        double len = ax.length();
        Vec3 dir = ax.scale(1 / len);
        Vec3 ref = Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = dir.cross(ref).normalize(), v = dir.cross(u).normalize();
        // 光る輪郭（カメラから見た縁）
        Vec3 mid = a.add(ax.scale(0.5));
        Vec3 side = dir.cross(cam.subtract(mid).normalize()).normalize();
        glow(ps, vc, cam, a.add(side.scale(ra * 1.25)), b.add(side.scale(rb * 1.25)), seed, 0.5F, 0F, al);
        glow(ps, vc, cam, a.subtract(side.scale(ra * 1.25)), b.subtract(side.scale(rb * 1.25)), seed + 1, 0.5F, 0F, al);
        // まとわりつく雷
        long fl = (long) (t * 2);
        java.util.Random r = new java.util.Random(seed * 7 + fl * 131);
        for (int k = 0; k < 10; k++) {
            double f = r.nextDouble();
            double rr = (ra + (rb - ra) * f) * 1.3;
            double th = r.nextDouble() * Math.PI * 2;
            Vec3 p0 = a.add(ax.scale(f)).add(u.scale(Math.cos(th) * rr)).add(v.scale(Math.sin(th) * rr));
            Vec3 p1 = p0.add(dir.scale(r.nextGaussian() * 9)).add(new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).scale(5));
            RaijuFx.bolt(ps.last(), vc, p0.subtract(cam), p1.subtract(cam), seed + fl * 17 + k, 0.08F, 6, 1.2F, 1F, 1F, 1F, al);
            RaijuFx.bolt(ps.last(), vc, p0.subtract(cam), p1.subtract(cam), seed + fl * 17 + k, 0.4F, 6, 1.2F, VR, VG, VB, 0.35F * al);
        }
    }

    /**
     * 雷の刀身（打刀の形）。柄の位置 H から dir の方へ長さ L。edge = 刃の向き、N = 刀の平らな面の向き。
     * swingK = 振っている最中の強い光、crumble = 砕けて散る具合
     */
    private static void giantBlade(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 H, Vec3 dir, Vec3 edge, Vec3 N, float L, float t,
                                   long seed, float al, float swingK, float crumble) {
        if (L < 1F) return;
        Matrix4f m = ps.last().pose();
        float W = Math.max(1.2F, L * 0.034F);
        int n = 44;
        Vec3[] cs = new Vec3[n + 1], es = new Vec3[n + 1], bs = new Vec3[n + 1];
        for (int i = 0; i <= n; i++) {
            float s = i / (float) n;
            // 反り（切っ先へ向かって峰の側へ）と、切っ先の丸み
            Vec3 c = H.add(dir.scale(3 + s * L)).subtract(edge.scale(L * 0.028F * s * s));
            float hw = W * 0.5F * (1F - 0.3F * s);
            float tipK = s > 0.92F ? (float) Math.sqrt(Math.max(0F, (1F - s) / 0.08F)) : 1F;
            float eW = hw * tipK, bW = hw * (s > 0.92F ? Math.max(0F, 1F - (s - 0.92F) / 0.06F) : 1F);
            if (crumble > 0) {
                java.util.Random r = new java.util.Random(seed + i * 31L);
                c = c.add(new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).scale(crumble * 30));
            }
            cs[i] = c;
            es[i] = c.add(edge.scale(eW));
            bs[i] = c.subtract(edge.scale(bW));
        }
        float a = al * (1F - crumble);
        float bright = 1F + 0.6F * swingK;
        for (int i = 0; i < n; i++) {
            // 外のにじむ紫の光
            Vec3 e0 = es[i].add(edge.scale(W * 0.9)), e1 = es[i + 1].add(edge.scale(W * 0.9));
            Vec3 b0 = bs[i].subtract(edge.scale(W * 0.6)), b1 = bs[i + 1].subtract(edge.scale(W * 0.6));
            quadG(m, vc, cam, es[i], es[i + 1], e1, e0, new float[] {VR, VG, VB}, 0.28F * a * bright);
            quadG(m, vc, cam, bs[i], bs[i + 1], b1, b0, new float[] {VR, VG, VB}, 0.18F * a * bright);
            // 刀身（峰から刃へ、紫から白へ）
            quadV(m, vc, cam, bs[i], bs[i + 1], cs[i + 1], cs[i], 0.5F, 0.32F, 0.9F, 0.45F * a);
            quadV(m, vc, cam, cs[i], cs[i + 1], es[i + 1], es[i], 0.75F, 0.6F, 1F, 0.55F * a * bright);
            // 刃の白い光
            Vec3 h0 = es[i].subtract(edge.scale(W * 0.12)), h1 = es[i + 1].subtract(edge.scale(W * 0.12));
            quadV(m, vc, cam, h0, h1, es[i + 1], es[i], 1F, 1F, 1F, 0.9F * a);
            // 刃文（波打つ光の線）
            float s0 = i / (float) n, s1 = (i + 1) / (float) n;
            Vec3 m0 = cs[i].add(edge.scale(W * (0.12 + 0.08 * Mth.sin(s0 * 70F)))), m1 = cs[i + 1].add(edge.scale(W * (0.12 + 0.08 * Mth.sin(s1 * 70F))));
            quadV(m, vc, cam, m0.subtract(edge.scale(W * 0.04)), m1.subtract(edge.scale(W * 0.04)), m1.add(edge.scale(W * 0.04)), m0.add(edge.scale(W * 0.04)),
                    1F, 0.9F, 1F, 0.5F * a);
        }
        // 鍔と柄
        ringAt(ps, vc, cam, H.add(dir.scale(3)), edge, N, W * 1.1F, W * 0.12F, 0.9F * a);
        RaijuFx.orb(ps.last(), vc, H.subtract(cam), W * 0.9F, seed + 9, a);
        glow(ps, vc, cam, H.subtract(dir.scale(W * 2.5F)), H.add(dir.scale(3)), seed + 10, W * 0.25F, 0F, a);
        if (crumble > 0) return;
        // 刀身にまとわりつく雷
        long fl = (long) (t * 2);
        java.util.Random r = new java.util.Random(seed * 3 + fl * 977);
        for (int k = 0; k < 10; k++) {
            int i = r.nextInt(n);
            Vec3 p0 = r.nextBoolean() ? es[i] : bs[i];
            Vec3 p1 = p0.add(edge.scale((r.nextDouble() - 0.3) * W * 3)).add(dir.scale(r.nextGaussian() * W * 3)).add(N.scale(r.nextGaussian() * W));
            RaijuFx.bolt(ps.last(), vc, p0.subtract(cam), p1.subtract(cam), seed + fl * 13 + k, W * 0.02F + 0.05F, 6, W * 0.3F, 1F, 1F, 1F, a);
            RaijuFx.bolt(ps.last(), vc, p0.subtract(cam), p1.subtract(cam), seed + fl * 13 + k, W * 0.08F + 0.2F, 6, W * 0.3F, VR, VG, VB, 0.35F * a);
        }
        RaijuFx.bolt(ps.last(), vc, es[0].subtract(cam), es[n].subtract(cam), seed + fl * 7, W * 0.03F, 30, W * 0.25F, 1F, 0.95F, 1F, 0.6F * a);
    }

    /** 裂け目の幅の向き（線とカメラの両方に垂直） */
    private static Vec3 edgeNormal(ShinkokuPlan plan, Vec3 p, Vec3 cam, float t) {
        Vec3 d = plan.riftPoint(1, t).subtract(plan.riftPoint(0, t));
        if (d.lengthSqr() < 1e-6) d = plan.side;
        Vec3 n = d.cross(cam.subtract(p));
        if (n.lengthSqr() < 1e-6) n = d.cross(plan.fwd);
        return n.normalize();
    }

    /** 裂け目の中（黒い帯、縁ほど紫がかる） */
    private static void riftDark(PoseStack ps, VertexConsumer vc, Vec3 cam, ShinkokuPlan plan, float t) {
        float rw = ShinkokuPlan.riftWidth(t);
        if (rw <= 0.05F) return;
        Matrix4f m = ps.last().pose();
        int n = RIFT_N;
        Vec3 pp = null, pl = null, pr = null;
        for (int k = 0; k <= n; k++) {
            float u = k / (float) n;
            Vec3 p = plan.riftPoint(u, t);
            float w = riftHalfW(rw, u, t, k);
            Vec3 nn = edgeNormal(plan, p, cam, t);
            Vec3 L = p.add(nn.scale(w)), R = p.subtract(nn.scale(w));
            if (pp != null) {
                // 縁の近くだけ深い紫の闇。真ん中は向こうの世界が見える
                Vec3 pIL = pp.add(pl.subtract(pp).scale(0.6)), IL = p.add(L.subtract(p).scale(0.6));
                Vec3 pIR = pp.add(pr.subtract(pp).scale(0.6)), IR = p.add(R.subtract(p).scale(0.6));
                quad(m, vc, cam, pl, L, IL, pIL, 0.05F, 0.0F, 0.1F, 0.97F, 0.05F, 0F, 0.1F, 0F);
                quad(m, vc, cam, pIR, IR, R, pr, 0.05F, 0F, 0.1F, 0F, 0.05F, 0.0F, 0.1F, 0.97F);
            }
            pp = p;
            pl = L;
            pr = R;
        }
    }

    /** 裂け目の向こうに見える世界（0 歯車の剣の荒野 / 1 王の軍勢 / 2 天空の玉座 / 3 地獄）。奥義ごとにどれか */
    static int worldOf(ShinkokuPlan plan) {
        return (int) Math.floorMod(plan.seed >> 7, (long) RiftWorlds.COUNT);
    }

    /** 裂け目の形（向こうの世界を貼る窓）。真ん中ははっきり、縁ほど薄く */
    private static void portalStrip(PoseStack ps, com.mojang.blaze3d.vertex.BufferBuilder bb, Vec3 cam, ShinkokuPlan plan, float t) {
        float rw = ShinkokuPlan.riftWidth(t);
        float open = Mth.clamp((t - ShinkokuPlan.RIFT) / 8F, 0F, 1F);
        Matrix4f m = ps.last().pose();
        Vec3 pp = null, pl = null, pr = null;
        for (int k = 0; k <= RIFT_N; k++) {
            float u = k / (float) RIFT_N;
            Vec3 p = plan.riftPoint(u, t);
            float w = riftHalfW(rw, u, t, k);
            Vec3 nn = edgeNormal(plan, p, cam, t);
            Vec3 L = p.add(nn.scale(w)), R = p.subtract(nn.scale(w));
            if (pp != null) {
                float ae = 0.55F * open, ac = 1F * open;
                pv(bb, m, cam, pl, ae); pv(bb, m, cam, L, ae); pv(bb, m, cam, p, ac); pv(bb, m, cam, pp, ac);
                pv(bb, m, cam, pp, ac); pv(bb, m, cam, p, ac); pv(bb, m, cam, R, ae); pv(bb, m, cam, pr, ae);
            }
            pp = p;
            pl = L;
            pr = R;
        }
    }

    private static void pv(com.mojang.blaze3d.vertex.BufferBuilder bb, Matrix4f m, Vec3 cam, Vec3 v, float a) {
        // カメラから少し奥へずらす（裂け目の光や縁が手前に描かれるように）
        Vec3 d = v.subtract(cam);
        double l = d.length();
        Vec3 q = l > 1e-3 ? d.scale((l + 2.0) / l) : d;
        bb.vertex(m, (float) q.x, (float) q.y, (float) q.z).color(1F, 1F, 1F, a).endVertex();
    }

    /** a,b が色1、c,d が色2 の四角（裏表とも） */
    private static void quad(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                             float r1, float g1, float b1, float a1, float r2, float g2, float b2, float a2) {
        Vec3[] q = {a, b, c, d};
        float[][] col = {{r1, g1, b1, a1}, {r1, g1, b1, a1}, {r2, g2, b2, a2}, {r2, g2, b2, a2}};
        if (a == null || d == null) return;
        // 1枚目は a,b が外側、c,d が中（b→c が同じ側）
        int[] order = {0, 1, 2, 3, 3, 2, 1, 0};
        for (int i : order) {
            Vec3 v = q[i];
            vc.vertex(m, (float) (v.x - cam.x), (float) (v.y - cam.y), (float) (v.z - cam.z)).color(col[i][0], col[i][1], col[i][2], col[i][3]).endVertex();
        }
    }

    private static void renderClones(Minecraft mc, Cast c, float t, Vec3 cam, PoseStack ps, MultiBufferSource.BufferSource buf) {
        if (!(mc.level.getEntity(c.casterId) instanceof AbstractClientPlayer pl)) return;
        EntityRenderer<? super AbstractClientPlayer> r = mc.getEntityRenderDispatcher().getRenderer(pl);
        if (!(r instanceof PlayerRenderer pr)) return;
        PlayerModel<AbstractClientPlayer> model = pr.getModel();
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(pl.getSkinTextureLocation()));
        ShinkokuPlan plan = c.plan;
        boolean any = false;
        for (int i = 0; i < ShinkokuPlan.count(); i++) {
            Vec3 p = plan.clonePos(i, t);
            if (p == null) continue;
            any = true;
            float s = plan.startT[i];
            // 雷のように一瞬だけ現れ、振り抜いた姿でちらついて消える
            float gone = Mth.clamp(1F - (t - s - ShinkokuPlan.DASH) / 3F, 0F, 1F);
            float flick = (((int) (t * 3) + i) % 3 == 0) ? 0.45F : 1F;
            float alpha = 0.75F * gone * flick;
            boolean dashing = t < s + ShinkokuPlan.DASH;
            float yaw = plan.cloneYaw(i);
            if (dashing) {
                Vec3 gp = plan.clonePos(i, t - 0.6F);
                if (gp != null) RaieiClient.drawClone(ps, vc, model, pl, gp, yaw, cam, true, 1F, 0.75F, 0.3F, alpha * 0.3F);
            }
            RaieiClient.drawClone(ps, vc, model, pl, p, yaw, cam, dashing, 1F, 0.9F, 0.55F, alpha);
        }
        if (any) buf.endBatch(RenderType.entityTranslucentEmissive(pl.getSkinTextureLocation()));
    }

    // ------------------------------------------------------------------ カメラ

    private static Cast camCast;
    private static net.minecraft.world.entity.Marker cam;
    private static net.minecraft.client.CameraType savedType;
    private static float camEye = 1.62F;
    private static float cYaw, cPitch, cRoll, cFov = 70F;
    private static Vec3 smPos, smLook;
    private static float lastFrame = -1F;
    private static final int CAM_BACK = ShinkokuPlan.END - 14;

    private static void beginCamera(Cast c) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (camCast == null) savedType = mc.options.getCameraType();
        camCast = c;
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
        if (camCast == null) return;
        Minecraft mc = Minecraft.getInstance();
        camCast = null;
        cam = null;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (savedType != null) mc.options.setCameraType(savedType);
    }

    private record Shot(Vec3 pos, Vec3 look, float fov, float roll, float follow) {}

    private static Shot shot(ShinkokuPlan plan, float t) {
        Vec3 me = plan.caster, c = plan.center, f = plan.fwd, s = plan.side, up = new Vec3(0, 1, 0);
        if (t < 8) {
            // 正面から顔に寄る
            return new Shot(me.add(f.scale(2.6)).add(s.scale(0.8)).add(up.scale(1.5)), me.add(up.scale(1.5)), 60F, -2F, 0.35F);
        }
        if (t < ShinkokuPlan.STOP + 2) {
            // 大きく引いて、背中越しに空の時計を見上げる
            Vec3 cc = clockCenter(plan);
            return new Shot(me.subtract(f.scale(30)).add(s.scale(5)).add(up.scale(2)), cc.add(up.scale(-110)), 102F, -3F, 0.07F);
        }
        if (t < ShinkokuPlan.BURST) {
            // 止まった世界をゆっくり回る: 分身が次々に斬り抜けていく
            float u = (t - ShinkokuPlan.STOP) / (ShinkokuPlan.BURST - ShinkokuPlan.STOP);
            float a = plan.yaw * Mth.DEG_TO_RAD + Mth.PI * 0.5F + u * Mth.PI * 1.2F;
            Vec3 off = new Vec3(Mth.cos(a), 0, Mth.sin(a)).scale(44);
            return new Shot(c.add(off).add(up.scale(17)), c.add(up.scale(4)), 82F, 4F * Mth.sin(u * Mth.PI), 0.12F);
        }
        if (t < GATE_T) {
            // 真上から: 一斉に中心を斬り抜ける
            return new Shot(c.add(up.scale(26)).add(f.scale(-3)), c, 80F, 0F, 0.25F);
        }
        if (t < GATE_T + DEPLOY) {
            // 並んでいく門をなめるように: 敵の上から、門の現れる方角へ首を振っていく
            float u = Mth.clamp((t - GATE_T + 2) / (DEPLOY - 6), 0F, 1F);
            float az = gateAz(0) + (gateAz(GATE_N - 1) - gateAz(0)) * u;
            Vec3 dir = f.scale(Mth.cos(az)).add(s.scale(Mth.sin(az)));
            Vec3 pos = c.add(up.scale(34)).subtract(dir.scale(22));
            return new Shot(pos, c.add(dir.scale(85)).add(up.scale(72)), 88F, 3F * Mth.sin(u * Mth.TWO_PI), 0.18F);
        }
        if (t < CHAIN_T) {
            // 全体: 空一面の門が向きを揃え、極細の雷を一斉に撃つ
            return new Shot(me.subtract(f.scale(70)).add(up.scale(14)), c.add(up.scale(58)), 106F, 0F, 0.08F);
        }
        if (t < ShinkokuPlan.LIFT_T) {
            // 雷の鎖が四方から伸びて、敵を縛る
            return new Shot(c.subtract(f.scale(24)).add(s.scale(10)).add(up.scale(5)), c.add(up.scale(5)), 92F, 0F, 0.25F);
        }
        if (t < ShinkokuPlan.LIFT_T + ShinkokuPlan.LIFT_LEN) {
            // 鎖で吊り上げる: 地面の近くから、浮かび上がる敵を追って見上げる
            float u = Mth.clamp((t - ShinkokuPlan.LIFT_T) / ShinkokuPlan.LIFT_LEN, 0F, 1F);
            u = u * u * (3 - 2 * u);
            return new Shot(c.subtract(f.scale(30)).add(s.scale(12)).add(up.scale(3)), c.add(up.scale(3 + ShinkokuPlan.HOLD_H * u)), 90F, 0F, 0.2F);
        }
        if (t < ShinkokuPlan.SLASH - 12) {
            // 一呼吸: 宙に固定された敵と、その向こうの本体
            Vec3 h = plan.hold();
            return new Shot(h.add(f.scale(16)).add(s.scale(-14)).add(up.scale(-4)), h.add(f.scale(-10)), 78F, 2F, 0.06F);
        }
        if (t < ShinkokuPlan.SLASH + 10) {
            // 雷の巨人の肩越しに: 見えるのは巨人の腕と刀身。そのまま天から大地へ振り抜く
            Vec3 S = giantShoulder(plan);
            float u = Mth.clamp((t - (ShinkokuPlan.SLASH - 12)) / 22F, 0F, 1F);
            return new Shot(S.subtract(f.scale(26)).add(s.scale(-16)).add(up.scale(14)), plan.riftMid().add(up.scale(20 - 30 * u)), 104F, -3F, 0.15F);
        }
        if (t < ShinkokuPlan.RESUME) {
            // 遠く後ろから: 空から大地まで断ち割る
            return new Shot(me.subtract(f.scale(135)).add(s.scale(18)).add(up.scale(50)), plan.riftMid().add(up.scale(4)), 104F, 0F, 0.35F);
        }
        if (t < ShinkokuPlan.BOOM) {
            // 我々も吸い込まれる: 渦を描き、回転しながら亀裂の中心へ引き込まれていく（だんだん速く）
            float u = Mth.clamp((t - ShinkokuPlan.RESUME) / (ShinkokuPlan.BOOM - ShinkokuPlan.RESUME), 0F, 1F);
            // 初めはゆっくり、最後は一気に飲み込まれる（加速のイージング）
            float e = u * u * u * u * 0.35F + u * u * u * 0.65F;
            Vec3 mid = plan.riftMid();
            Vec3 v = me.subtract(f.scale(135)).add(s.scale(18)).add(up.scale(50)).subtract(mid);
            double d0 = v.length();
            Vec3 dir = v.scale(1 / d0);
            Vec3 a = dir.cross(up).normalize(), b = dir.cross(a).normalize();
            // 最後は亀裂の向こうの別世界へ飛び込む（亀裂の面のすぐ手前まで。画面が向こうの景色で埋まる）
            double dist = Math.max(1.2, d0 * (1 - e));
            double ang = Math.PI * 2 * 2.2 * e;
            double orbit = dist * 0.35 * Math.min(1, u * 4) * (1 - e * 0.7);
            Vec3 pos = mid.add(dir.scale(dist)).add(a.scale(Math.cos(ang) * orbit)).add(b.scale(Math.sin(ang) * orbit));
            return new Shot(pos, mid, 100F + 45F * e, -1260F * e * e, 0.3F + 0.65F * u);
        }
        // 大爆発: さらに引く
        return new Shot(me.subtract(f.scale(120)).add(up.scale(45)), new Vec3(plan.center.x, plan.center.y + 30, plan.center.z), 104F, 0F, 0.2F);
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
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || camCast == null || cam == null) return;
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null || mc.level == null || !CASTS.containsValue(camCast)) {
            endCamera();
            return;
        }
        float t = camCast.time(event.renderTickTime);
        if (t >= ShinkokuPlan.END || camCast.end != Long.MAX_VALUE && ClientKatanaState.clientTicks - camCast.end > 14) {
            endCamera();
            return;
        }
        if (mc.getCameraEntity() != cam) mc.setCameraEntity(cam);
        float dt = lastFrame < 0 ? 1F : Mth.clamp(t - lastFrame, 0F, 2F);
        // 爆ぜた瞬間（白飛び）に、吸い込まれていたカメラは一気に引いた画へ切り替わる
        boolean hardCut = lastFrame >= 0 && lastFrame < ShinkokuPlan.BOOM && t >= ShinkokuPlan.BOOM;
        lastFrame = t;
        ShinkokuPlan plan = camCast.plan;
        Vec3 anchor = plan.caster.add(0, 1.4, 0);
        Vec3 wantPos, wantLook;
        float wantFov, wantRoll, follow;
        if (t < CAM_BACK) {
            Shot s = shot(plan, t);
            wantPos = unclip(anchor, s.pos());
            wantLook = s.look();
            wantFov = s.fov();
            wantRoll = s.roll();
            follow = s.follow();
        } else {
            float u = Mth.clamp((t - CAM_BACK) / (ShinkokuPlan.END - CAM_BACK), 0F, 1F);
            u = u * u * (3 - 2 * u);
            Shot last = shot(plan, CAM_BACK - 0.01F);
            Vec3 eye = p.getEyePosition(event.renderTickTime);
            Vec3 lp = unclip(anchor, last.pos());
            wantPos = lp.add(eye.subtract(lp).scale(u));
            wantLook = last.look().add(eye.add(p.getViewVector(event.renderTickTime).scale(8)).subtract(last.look()).scale(u));
            wantFov = Mth.lerp(u, last.fov(), (float) (double) mc.options.fov().get());
            wantRoll = 0F;
            follow = 0.3F + 0.7F * u;
        }
        float k = 1F - (float) Math.pow(1F - follow, dt);
        if (hardCut) {
            smPos = wantPos;
            smLook = wantLook;
            cFov = wantFov;
            cRoll = wantRoll;
        }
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
        float shake = 0F;
        float a1 = t - ShinkokuPlan.SLASH, a2 = t - ShinkokuPlan.RESUME, a3 = t - ShinkokuPlan.BOOM;
        if (a1 >= 0 && a1 < 12) shake = 3.5F * (1F - a1 / 12F);
        float a0 = t - BIND_T;
        if (a0 >= 0 && a0 < 10) shake = Math.max(shake, 2.2F * (1F - a0 / 10F));
        if (a2 >= 0 && a2 < 10) shake = Math.max(shake, 2.5F * (1F - a2 / 10F));
        if (a2 >= 0 && t < ShinkokuPlan.BOOM) shake = Math.max(shake, 0.5F + 2.5F * Mth.clamp(a2 / (ShinkokuPlan.BOOM - ShinkokuPlan.RESUME), 0F, 1F));
        if (a3 >= 0 && a3 < 44) shake = Math.max(shake, 7F * (1F - a3 / 44F));
        if (shake > 0) {
            cYaw += (float) Math.sin(t * 7.3) * shake;
            cPitch += (float) Math.cos(t * 9.1) * shake;
        }
        cam.setYRot(cYaw);
        cam.setXRot(cPitch);
        cam.yRotO = cYaw;
        cam.xRotO = cPitch;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCameraAngles(net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles event) {
        if (camCast == null) return;
        event.setYaw(cYaw);
        event.setPitch(cPitch);
        event.setRoll(cRoll);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFov(net.minecraftforge.client.event.ViewportEvent.ComputeFov event) {
        if (camCast != null && event.usedConfiguredFov()) event.setFOV(cFov);
    }

    /** 演出のカメラ（自分以外の視点）で映している間は、自分の頭の上の名前を出さない */
    @SubscribeEvent
    public static void onNameTag(net.minecraftforge.client.event.RenderNameTagEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getEntity() == mc.player && mc.getCameraEntity() instanceof net.minecraft.world.entity.Marker)
            event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
    }

    @SubscribeEvent
    public static void onRenderHand(net.minecraftforge.client.event.RenderHandEvent event) {
        if (camCast != null) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onOverlay(net.minecraftforge.client.event.RenderGuiOverlayEvent.Pre event) {
        if (camCast != null) event.setCanceled(true);
    }

    /** 黒帯・閃光・技名 */
    @SubscribeEvent
    public static void onGuiPost(net.minecraftforge.client.event.RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        int w = event.getWindow().getGuiScaledWidth(), h = event.getWindow().getGuiScaledHeight();
        var g = event.getGuiGraphics();
        float partial = event.getPartialTick();
        // 閃光は近くにいる者みんなに
        float flash = 0F, stun = 0F;
        Vec3 cp = mc.gameRenderer.getMainCamera().getPosition();
        for (Cast c : CASTS.values()) {
            if (c != camCast && cp.distanceTo(c.plan.center) > 140) continue;
            float t = c.time(partial);
            float a = t - ShinkokuPlan.SLASH, b = t - ShinkokuPlan.RESUME, d = t - ShinkokuPlan.BOOM;
            if (a >= 0 && a < 6) flash = Math.max(flash, 0.8F * (1F - a / 6F));
            if (b >= 0 && b < 5) flash = Math.max(flash, 0.6F * (1F - b / 5F));
            // スタングレネードのような閃光: しばらく真っ白、それからゆっくり戻る
            if (d >= 0 && d < STUN_HOLD + STUN_FADE) {
                float k = d < STUN_HOLD ? 1F : 1F - (d - STUN_HOLD) / STUN_FADE;
                stun = Math.max(stun, k * k * (3 - 2 * k));
            }
        }
        if (camCast != null) {
            float t = camCast.time(partial);
            float bars = Mth.clamp(t / 6F, 0F, 1F) * Mth.clamp((ShinkokuPlan.END - t) / 8F, 0F, 1F);
            int bh = Math.round(h * 0.11F * bars);
            if (bh > 0) {
                g.fill(0, 0, w, bh, 0xFF000000);
                g.fill(0, h - bh, w, h, 0xFF000000);
            }
            // 金の縁
            float edge = Mth.clamp((t - ShinkokuPlan.STOP) / 8F, 0F, 1F) * bars;
            if (edge > 0) {
                int a = Math.round(80 * edge);
                int col = (a << 24) | 0x6A4A10;
                int ew = Math.max(4, w / 14);
                g.fillGradient(0, bh, w, bh + ew, col, 0x006A4A10);
                g.fillGradient(0, h - bh - ew, w, h - bh, 0x006A4A10, col);
            }
            // 技名（筆で書いた金の文字。書き下ろすように現れ、最後は上へ洗い流されて消える）
            float tt = t - ShinkokuPlan.SLASH - 4;
            if (tt >= 0 && tt < TITLE_LEN) drawTitle(g, w, h, tt);
        }
        if (flash > 0.01F) g.fill(0, 0, w, h, (Math.round(230 * Math.min(1F, flash)) << 24) | 0xFFF6E0);
        if (stun > 0.01F) {
            // 真っ白の中心から、縁だけわずかに灰色が戻ってくる
            g.fill(0, 0, w, h, (Math.round(255 * stun) << 24) | 0xFFFFFF);
            if (stun < 0.95F) {
                int a = Math.round(90 * stun);
                int ew = Math.max(6, w / 6);
                g.fillGradient(0, 0, w, ew, (a << 24) | 0xE8E8E8, 0x00FFFFFF);
                g.fillGradient(0, h - ew, w, h, 0x00FFFFFF, (a << 24) | 0xE8E8E8);
            }
        }
    }
}
