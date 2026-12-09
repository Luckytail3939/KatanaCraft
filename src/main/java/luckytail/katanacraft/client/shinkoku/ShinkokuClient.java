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
        float time(float partial) { return ClientKatanaState.clientTicks + partial - start; }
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
                luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, 0, ShinkokuPlan.END + 4);
                luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, "ult_tokitachi", 2);
                if (pl == mc.player) beginCamera(c);
            }
        } else {
            Cast c = CASTS.get(p.casterId);
            if (c != null && c.end == Long.MAX_VALUE) {
                c.end = now;
                if (mc.level != null && mc.level.getEntity(p.casterId) instanceof Player pl) ShinkokuFx.shatterKatana(pl);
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
                float f = Mth.clamp(t / ShinkokuPlan.STOP, 0F, 1F);
                radius = 1.3F * (1F - (1F - f) * (1F - f));
                invert = 0F;
            } else if (t < ShinkokuPlan.RESUME + 14) {
                float f = (t - ShinkokuPlan.RESUME) / 14F;
                radius = 1.3F * (1F - (1F - f) * (1F - f));
                invert = 1F;
            } else {
                continue;
            }
            float grow = Mth.clamp(t / ShinkokuPlan.STOP, 0F, 1F);
            grow = 1F - (1F - grow) * (1F - grow);
            float mirror = t < ShinkokuPlan.RESUME ? 1F : Math.max(0F, 1F - (t - ShinkokuPlan.RESUME) / 14F);
            Vec3 m = c.plan.caster;
            return new float[] {radius, invert, mirror, MIRROR_R * grow, (float) m.x, (float) m.y, (float) m.z, c.plan.yaw, t};
        }
        return null;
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
        float f = Mth.clamp(t / ShinkokuPlan.STOP, 0F, 1F);
        float in = f * f * (3 - 2 * f);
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
        if (best == null || str + rip <= 0.01F) return;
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

    // ------------------------------------------------------------------ 吸い込まれる粒

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || CASTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        long now = ClientKatanaState.clientTicks;
        CASTS.values().removeIf(c -> now - c.start > ShinkokuPlan.BOOM + 230 || (c.end != Long.MAX_VALUE && now - c.end > 200));
        var rnd = mc.level.random;
        for (Cast c : CASTS.values()) {
            float t = now - c.start;
            ShinkokuPlan plan = c.plan;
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
            // 門が開く音・撃ち出す音・地面に落ちる音（カメラが遠くても聞こえるように、聞く人の耳元で鳴らす）
            if (t >= RAIN_START - GATE_PRE - 1 && t <= ShinkokuPlan.SLASH + 6 && inside(c)) {
                int opens = 0, fires = 0, hits = 0;
                for (int k = 0; k < RAIN_N; k++) {
                    Object[] ray = rainRay(plan, k);
                    int ts = (int) Math.floor((float) ray[0]);
                    if (ts - (int) GATE_PRE == (int) t && opens < 2) {
                        mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                                luckytail.katanacraft.registry.ModSounds.GATE_OPEN.get(), 0.85F + rnd.nextFloat() * 0.35F, 0.45F));
                        opens++;
                    }
                    if (ts == (int) t && fires < 3) {
                        mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                                luckytail.katanacraft.registry.ModSounds.GATE_FIRE.get(), 0.8F + rnd.nextFloat() * 0.4F, 0.6F));
                        fires++;
                    }
                    if ((int) Math.floor((float) ray[0] + RAIN_FALL) == (int) t && hits < 2) {
                        Vec3 b = (Vec3) ray[2];
                        if (hits == 0) mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                                net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7F + rnd.nextFloat() * 0.5F, 0.5F));
                        for (int i = 0; i < 8; i++) mc.level.addParticle(ParticleTypes.END_ROD, b.x, b.y + 0.5, b.z, rnd.nextGaussian() * 0.25, 0.2 + rnd.nextDouble() * 0.4, rnd.nextGaussian() * 0.25);
                        hits++;
                    }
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
        float clockA = (1F - cut) * stopIn * fade * dim;
        if (t >= ShinkokuPlan.RESUME && t < ShinkokuPlan.RESUME + 40) clockShards(ps, vc, cam, plan, t, fade);
        float rk = rainK(t);
        if (clockA > 0.01F) magicCircle(ps, vc, cam, plan, t, clockA * (1F + 0.6F * rk), cut);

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

        // --- 天を貫く光の刀身
        Vec3 hilt = plan.caster.add(0, 2.2, 0);
        if (t >= ShinkokuPlan.RISE && t < ShinkokuPlan.SLASH + ShinkokuPlan.SLASH_LEN) {
            float u = Mth.clamp((t - ShinkokuPlan.RISE) / 14F, 0F, 1F);
            u = 1F - (1F - u) * (1F - u);
            if (t < ShinkokuPlan.SLASH) {
                float len = 140F * u;
                float w = 0.8F + 0.5F * u + 0.15F * Mth.sin(t * 1.3F);
                glow(ps, vc, cam, hilt, hilt.add(up.scale(len)), seed + 300, w, 0F, fade);
                RaijuFx.orb(ps.last(), vc, hilt.subtract(cam), 1.4F + u, seed + 301, 0.9F * fade);
                // 刀身にまとわりつく光
                for (int k = 0; k < 4; k++) {
                    float y0 = (t * 2.2F + k * 35F) % Math.max(1F, len);
                    Vec3 p0 = hilt.add(up.scale(y0));
                    glow(ps, vc, cam, p0, p0.add(up.scale(8)).add(Mth.cos(t + k) * 1.5, 0, Mth.sin(t + k) * 1.5), seed + 310 + k, 0.15F, 0.6F, 0.7F * fade);
                }
            }
        }

        // --- 超規模の刻断ち: 光の刀身が空から大地まで斜めに振り下ろされる
        float st = t - ShinkokuPlan.SLASH;
        if (st >= 0 && st < ShinkokuPlan.SLASH_LEN + 10) {
            float sweep = Mth.clamp(st / 3F, 0F, 1F);
            sweep = 1F - (1F - sweep) * (1F - sweep) * (1F - sweep);
            float al = st < ShinkokuPlan.SLASH_LEN ? 1F : 1F - (st - ShinkokuPlan.SLASH_LEN) / 10F;
            Vec3 tip = plan.riftA.add(plan.riftB.subtract(plan.riftA).scale(sweep));
            slash(ps, vc, cam, plan.riftA, tip, plan.fwd, 3.2F, al * fade);
            slash(ps, vc, cam, plan.riftA, tip, plan.fwd.scale(-1), 1.4F, al * 0.7F * fade);
            // 刀身そのもの（本体の手元から切っ先まで）と、振り抜いた跡に広がる光の扇
            if (st < 4) glow(ps, vc, cam, hilt, tip, seed + 401, 1.6F, 0F, (1F - st / 4F) * fade);
            {
                Matrix4f m = ps.last().pose();
                int n = 16;
                Vec3 prev = plan.riftA;
                for (int k = 1; k <= n; k++) {
                    Vec3 q = plan.riftA.add(tip.subtract(plan.riftA).scale(k / (float) n));
                    float fa = 0.22F * al * fade * (k / (float) n);
                    tri(m, vc, cam, hilt, prev, q, GR, GG, GB, fa * 0.25F, fa);
                    prev = q;
                }
            }
            // 刃に沿って弾ける稲妻
            for (int k = 0; k < 14; k++) {
                float u = (k + 0.5F) / 14F * sweep;
                Vec3 p = plan.riftA.add(plan.riftB.subtract(plan.riftA).scale(u));
                java.util.Random r = new java.util.Random(seed + 430 + k + (long) (st * 3));
                Vec3 off = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize().scale(8 + r.nextDouble() * 10);
                glow(ps, vc, cam, p, p.add(off), seed + 440 + k + (long) (st * 3), 0.25F, 1.6F, 0.8F * al * fade);
            }
            // 振り下ろした先（大地）: 光の柱と衝撃の輪
            if (sweep > 0.98F) {
                float it = Mth.clamp((st - 3) / 14F, 0F, 1F);
                float ia = (1F - it) * fade;
                Vec3 g = plan.riftB.add(0, 14, 0);
                Vec3 ground = new Vec3(g.x, plan.center.y + 0.2, g.z);
                glow(ps, vc, cam, ground, ground.add(0, 90, 0), seed + 460, 3.5F * (1F - it), 0F, ia);
                RaijuFx.orb(ps.last(), vc, ground.add(0, 2, 0).subtract(cam), 6F * (1F - it) + 2F, seed + 461, ia);
                ps.pushPose();
                ps.translate(ground.x - cam.x, ground.y - cam.y, ground.z - cam.z);
                RaijuFx.ring(ps.last(), vc, 5F + it * 60F, 1.6F, 0F, GR, GG, GB, ia);
                RaijuFx.ring(ps.last(), vc, 3F + it * 38F, 0.8F, 0F, 1F, 1F, 0.95F, ia);
                ps.popPose();
            }
        }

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

    // ---- 魔法陣から降りそそぐ光

    static final int RAIN_START = ShinkokuPlan.BURST + 8, RAIN_N = 90;

    /** 光の降りそそぐ強さ 0〜1（刻断ちに向けて強まる） */
    static float rainK(float t) {
        if (t < RAIN_START || t > ShinkokuPlan.SLASH + 6) return 0F;
        float u = Mth.clamp((t - RAIN_START) / (float) (ShinkokuPlan.SLASH - RAIN_START), 0F, 1F);
        float out = Mth.clamp(1F - (t - ShinkokuPlan.SLASH) / 6F, 0F, 1F);
        return (0.3F + 0.7F * u) * out;
    }

    /** k 本目の光: {出る時刻, 魔法陣の上の始点, 地面の落ちる点} */
    private static Object[] rainRay(ShinkokuPlan plan, int k) {
        java.util.Random r = new java.util.Random(plan.seed * 13 + k * 7919L);
        float span = ShinkokuPlan.SLASH - 24 - RAIN_START; // 撃ち出す音が鳴り終わってから無音になるように
        float ts = RAIN_START + (float) Math.pow(k / (float) RAIN_N, 0.75) * span + r.nextFloat() * 2F;
        Vec3[] e = clockAxes(plan);
        double ra = 95 * Math.sqrt(r.nextDouble()), aa = r.nextDouble() * Math.PI * 2;
        Vec3 from = clockCenter(plan).add(e[0].scale(Math.cos(aa) * ra)).add(e[1].scale(Math.sin(aa) * ra));
        double rb = 58 * Math.sqrt(r.nextDouble()), ab = r.nextDouble() * Math.PI * 2;
        Vec3 to = new Vec3(plan.center.x + Math.cos(ab) * rb, plan.center.y + 0.15, plan.center.z + Math.sin(ab) * rb);
        return new Object[] {ts, from, to, 0.5F + r.nextFloat() * 0.7F};
    }

    private static final float RAIN_FALL = 5F, RAIN_LIFE = 13F, GATE_PRE = 9F;

    /**
     * ゲートオブバビロンのような門: 空間に開く金の水面。中心から波紋が広がり、縁はうねって光り、
     * まわりの空間がにじむ。n = 門の向き（撃ち出す方向）
     */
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
        float k0 = rainK(t);
        if (t < RAIN_START - GATE_PRE - 2 || t > ShinkokuPlan.SLASH + 30) return;
        Vec3 cc = clockCenter(plan);
        // 魔法陣の中心から刀の切っ先へ注ぐ太い光（刀が光を受けて伸びる）
        float u = Mth.clamp((t - ShinkokuPlan.RISE) / 14F, 0F, 1F);
        if (t >= ShinkokuPlan.RISE && k0 > 0) {
            Vec3 tip = plan.caster.add(0, 2.2 + 140F * (1F - (1F - u) * (1F - u)), 0);
            glow(ps, vc, cam, cc, tip, plan.seed + 7000, 1.2F + 2.8F * k0, 0F, k0 * fade);
            for (int j = 0; j < 3; j++) glow(ps, vc, cam, cc, tip, plan.seed + 7001 + j + (long) (t * 2), 0.25F, 4F, 0.6F * k0 * fade);
        }
        for (int k = 0; k < RAIN_N; k++) {
            Object[] ray = rainRay(plan, k);
            float ts = (float) ray[0];
            float lt = t - ts;
            Vec3 a = (Vec3) ray[1], b = (Vec3) ray[2];
            float w = (float) ray[3];
            // 発射口: 波打つ金の門（ゲートオブバビロン）。撃つ少し前に開き、撃った後に閉じる
            if (lt >= -GATE_PRE && lt <= RAIN_LIFE + 4) {
                float go = lt < 0 ? 1F - (-lt / GATE_PRE) : (lt < RAIN_LIFE - 2 ? 1F : 1F - (lt - RAIN_LIFE + 2) / 6F);
                go = Mth.clamp(go, 0F, 1F);
                babylonGate(ps, vc, cam, a, b.subtract(a).normalize(), 4.5F + w * 4F, go * go * (3 - 2 * go), t, plan.seed + k * 131L, lt, fade);
            }
            if (lt < 0 || lt > RAIN_LIFE) continue;
            float hu = Mth.clamp(lt / RAIN_FALL, 0F, 1F);
            hu = hu * hu;
            float tu = Mth.clamp((lt - RAIN_FALL + 1) / (RAIN_LIFE - RAIN_FALL), 0F, 1F);
            Vec3 head = a.add(b.subtract(a).scale(hu)), tail = a.add(b.subtract(a).scale(tu * tu));
            float al = (lt < RAIN_LIFE - 4 ? 1F : (RAIN_LIFE - lt) / 4F) * fade;
            glow(ps, vc, cam, tail, head, plan.seed + 7100 + k, w, 0F, al);
            RaijuFx.bolt(ps.last(), vc, tail.subtract(cam), head.subtract(cam), plan.seed + 7200 + k + (long) (t * 2), w * 0.3F, 12, 1.2F, 1F, 1F, 0.9F, 0.6F * al);
            // 先端: 門から撃ち出された光の刃
            Vec3 dirv = b.subtract(a).normalize();
            if (hu < 1F) {
                slash(ps, vc, cam, head.subtract(dirv.scale(12 + 6 * w)), head, new Vec3(0, 1, 0), 0.9F + w, al);
                RaijuFx.orb(ps.last(), vc, head.subtract(cam), 0.8F + w, plan.seed + 7300 + k, al);
            }
            // 落ちた所: 光の玉、広がる輪、跳ねる光
            float it = lt - RAIN_FALL;
            if (it >= 0) {
                float ia = Mth.clamp(1F - it / 8F, 0F, 1F) * fade;
                RaijuFx.orb(ps.last(), vc, b.add(0, 0.8, 0).subtract(cam), 1.5F + 2F * w * ia, plan.seed + 7400 + k, ia);
                ps.pushPose();
                ps.translate(b.x - cam.x, b.y - cam.y, b.z - cam.z);
                RaijuFx.ring(ps.last(), vc, 1F + it * 1.6F, 0.35F, 0F, GR, GG, GB, ia);
                RaijuFx.ring(ps.last(), vc, 0.5F + it * 0.9F, 0.2F, 0F, 1F, 1F, 0.95F, ia);
                ps.popPose();
                glow(ps, vc, cam, b, b.add(0, 10 * ia + 2, 0), plan.seed + 7500 + k, w * 0.8F, 0F, ia);
            }
        }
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
        float stop = Mth.clamp(t / ShinkokuPlan.STOP, 0F, 1F);
        double spin = (1F - stop) * t * 0.5;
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
        if (t < ShinkokuPlan.RISE) {
            // 真上から: 一斉に中心を斬り抜ける
            return new Shot(c.add(up.scale(26)).add(f.scale(-3)), c, 80F, 0F, 0.25F);
        }
        if (t < ShinkokuPlan.SLASH) {
            // 足元から見上げる: 天を貫く光の刀身
            float u = (t - ShinkokuPlan.RISE) / (ShinkokuPlan.SLASH - ShinkokuPlan.RISE);
            // 斜め後ろの低い所から: 刀が伸び、魔法陣から光が降りそそぐ
            return new Shot(me.subtract(f.scale(30 + 8 * u)).add(s.scale(18)).add(up.scale(3)), plan.center.add(up.scale(40 + 10 * u)), 100F, -4F, 0.12F);
        }
        if (t < ShinkokuPlan.RESUME) {
            // 遠く後ろから: 空から大地まで断ち割る
            return new Shot(me.subtract(f.scale(135)).add(s.scale(18)).add(up.scale(50)), plan.riftMid().add(up.scale(-30)), 104F, 0F, 0.35F);
        }
        if (t < ShinkokuPlan.BOOM) {
            // 横から: 吸い込まれていく
            float u = (t - ShinkokuPlan.RESUME) / (ShinkokuPlan.BOOM - ShinkokuPlan.RESUME);
            return new Shot(me.subtract(f.scale(115 + 25 * u)).add(s.scale(-35)).add(up.scale(42)), plan.riftMid().add(up.scale(-25)), 102F, -2F, 0.15F);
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
        if (a2 >= 0 && a2 < 10) shake = Math.max(shake, 2.5F * (1F - a2 / 10F));
        if (a2 >= 0 && t < ShinkokuPlan.BOOM) shake = Math.max(shake, 0.5F);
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
            // 技名（断ち割った後、時が動き出すまで）
            float tt = t - ShinkokuPlan.SLASH - 4;
            if (tt >= 0 && tt < 40) {
                float al = Mth.clamp(tt / 4F, 0F, 1F) * Mth.clamp((40 - tt) / 6F, 0F, 1F);
                int a = Math.max(4, Math.round(255 * al));
                Component title = Component.translatable("gui.katanacraft.shinkoku.title");
                float sc = 3.2F + 0.15F * Mth.clamp(tt / 40F, 0F, 1F);
                var pose = g.pose();
                pose.pushPose();
                pose.translate(w / 2F, h * 0.72F, 0);
                pose.scale(sc, sc, 1F);
                int tw = mc.font.width(title);
                g.drawString(mc.font, title, -tw / 2, -4, (a << 24) | 0xFFE2A0, true);
                pose.popPose();
            }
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
