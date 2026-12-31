package luckytail.katanacraft.client.raiei;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.KatanaAnimationHooks;
import luckytail.katanacraft.client.raiju.RaijuFx;
import luckytail.katanacraft.combat.RaieiPlan;
import luckytail.katanacraft.network.S2CRaieiPacket;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 紫電・雷影乱舞のクライアント側。
 *  - 本体と縛られた敵を、サーバーと同じ道すじで動かす
 *  - 雷の杭、半透明の紫の分身（体から抜け出し、敵を通り抜けて止まり、最後に一斉に斬りかかる）
 *  - 使用者の画面: 敵の背中越し（敵の視点）から、空の本体と斬り込んでくる分身を見るカメラワーク
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class RaieiClient {
    private RaieiClient() {}

    private static final class Cast {
        final int casterId;
        final RaieiPlan plan;
        final long start;
        final boolean local;
        int lastTick = -1;
        boolean animStopped;
        Cast(int casterId, RaieiPlan plan, long start, boolean local) {
            this.casterId = casterId;
            this.plan = plan;
            this.start = start;
            this.local = local;
        }
        float time(float partial) {
            return ClientKatanaState.clientTicks - start + partial;
        }
    }

    private static final Map<Integer, Cast> CASTS = new HashMap<>();

    public static void handle(S2CRaieiPacket p) {
        Minecraft mc = Minecraft.getInstance();
        boolean local = mc.player != null && mc.player.getId() == p.casterId;
        Cast c = new Cast(p.casterId, p.plan, ClientKatanaState.clientTicks, local);
        CASTS.put(p.casterId, c);
        if (local) beginCamera(c);
        if (mc.level != null && mc.level.getEntity(p.casterId) instanceof Player pl) {
            KatanaAnimationHooks.playNamed(pl, "raiei_leap", 2); // 屈んで溜めて、跳ぶ
            // 刀は、空で門を開く時に抜き、降り立って納める（raiei_fall の 26）
            luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, RaieiPlan.STAKE_FIRST - RaieiPlan.PORTAL_LEAD, p.plan.finalHit + 2 + 26);
        }
    }

    public static boolean localActive() {
        for (Cast c : CASTS.values()) if (c.local) return true;
        return false;
    }

    // ------------------------------------------------------------------ 毎tick

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            CASTS.clear();
            endCamera();
            return;
        }
        Iterator<Cast> it = CASTS.values().iterator();
        while (it.hasNext()) {
            Cast c = it.next();
            RaieiPlan plan = c.plan;
            int t = (int) c.time(0F);
            if (t > plan.total) {
                if (c.local) endCamera();
                if (!c.animStopped && level.getEntity(c.casterId) instanceof Player pl) KatanaAnimationHooks.stop(pl, 3);
                it.remove();
                continue;
            }
            int from = c.lastTick;
            c.lastTick = t;
            if (t != from) {
                fxEvents(c, level, from, t);
                events(c, level, from, t);
            }
            Entity caster = level.getEntity(c.casterId);
            if (t <= plan.landEnd && caster != null) {
                Vec3 now = plan.playerPos(t), prev = plan.playerPos(Math.max(0, t - 1));
                place(caster, now, prev, plan.facing(t));
            }
            Entity target = level.getEntity(plan.targetId);
            if (target != null && target.isAlive() && t <= plan.burst) place(target, plan.enemy, plan.enemy, null);
            // 分身が地面を滑る土煙
            for (int k = 0; k < RaieiPlan.CLONES; k++) {
                int s0 = RaieiPlan.cloneStart(k) + RaieiPlan.CLONE_APPEAR + RaieiPlan.CLONE_STRIKE;
                if (t >= s0 && t < s0 + RaieiPlan.CLONE_SLIDE) {
                    Vec3 cp = plan.clonePos(k, t);
                    if (cp != null) for (int q = 0; q < 3; q++) level.addParticle(ParticleTypes.CLOUD, cp.x, cp.y + 0.1, cp.z,
                            (level.random.nextDouble() - 0.5) * 0.15, 0.03, (level.random.nextDouble() - 0.5) * 0.15);
                }
            }
            // 縛られた敵のまわりで弾ける雷
            if (target != null && t >= RaieiPlan.stakeHit(0) && t < plan.finalHit && level.random.nextInt(2) == 0) {
                Vec3 cc = plan.center();
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, cc.x + (level.random.nextDouble() - 0.5) * 1.2,
                        cc.y + (level.random.nextDouble() - 0.5) * plan.enemyH, cc.z + (level.random.nextDouble() - 0.5) * 1.2, 0, 0, 0);
            }
        }
    }

    /** 見た目だけの出来事（誰の画面でも） */
    private static void fxEvents(Cast c, ClientLevel level, int from, int t) {
        RaieiPlan plan = c.plan;
        long tag = c.start * 37 + c.casterId;
        for (int k = 0; k < RaieiPlan.CLONES; k++) {
            // 分身が抜け出す瞬間: 光の殻が剥がれ、小さな雷が落ちる
            int s0 = RaieiPlan.cloneStart(k);
            if (from < s0 && t >= s0) {
                Vec3 p = plan.playerPos(s0).add(0, 1, 0);
                for (int q = 0; q < 24; q++) level.addParticle(ParticleTypes.END_ROD, p.x, p.y, p.z,
                        (level.random.nextDouble() - 0.5) * 0.5, (level.random.nextDouble() - 0.5) * 0.5, (level.random.nextDouble() - 0.5) * 0.5);
                level.playLocalSound(p.x, p.y, p.z, net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_IMPACT,
                        net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 1.6F + k * 0.08F, false);
            }
            // 滑った跡に、雷で焼けた線
            int se = RaieiPlan.slideEnd(k);
            if (from < se && t >= se) {
                // 敵の足元は大きな焦げ跡と重なるので、少し外から引く
                Vec3 dir = plan.end[k].subtract(plan.enemy).multiply(1, 0, 1).normalize();
                luckytail.katanacraft.client.ult.ScorchMarks.addPath(plan.enemy.add(dir.scale(1.6)), plan.end[k], tag, tag + k * 13L);
            }
            // 地面爆破（手前から順に）
            java.util.List<Vec3> pts = plan.eruptPoints(k);
            for (int j = 0; j < pts.size(); j++) {
                int et = RaieiPlan.eruptTick(k, j);
                if (from < et && t >= et) {
                    Vec3 q = pts.get(j);
                    for (int n = 0; n < 6; n++) level.addParticle(ParticleTypes.LARGE_SMOKE, q.x, q.y + 0.2, q.z,
                            (level.random.nextDouble() - 0.5) * 0.15, 0.12 + level.random.nextDouble() * 0.1, (level.random.nextDouble() - 0.5) * 0.15);
                    var state = level.getBlockState(net.minecraft.core.BlockPos.containing(q).below());
                    if (!state.isAir()) for (int n = 0; n < 8; n++) level.addParticle(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, state),
                            q.x, q.y + 0.1, q.z, (level.random.nextDouble() - 0.5) * 0.5, 0.4 + level.random.nextDouble() * 0.3, (level.random.nextDouble() - 0.5) * 0.5);
                }
            }
        }
        // 爆ぜた: 陣・杭・星が砕け散り、大きな焦げ跡
        if (from < plan.burst && t >= plan.burst) {
            Vec3 cc = plan.center();
            for (int q = 0; q < 80; q++) level.addParticle(ParticleTypes.END_ROD, cc.x, cc.y, cc.z,
                    (level.random.nextDouble() - 0.5) * 1.6, (level.random.nextDouble() - 0.2) * 1.0, (level.random.nextDouble() - 0.5) * 1.6);
            luckytail.katanacraft.client.ult.ScorchMarks.addRound(plan.enemy, 4.5, tag, tag + 99);
            luckytail.katanacraft.client.ult.ScorchMarks.ignite(tag);
        }
        // 遠雷
        if (t < plan.landEnd && level.random.nextInt(35) == 0) {
            Vec3 cc = plan.center();
            level.playLocalSound(cc.x + (level.random.nextDouble() - 0.5) * 60, cc.y + 20, cc.z + (level.random.nextDouble() - 0.5) * 60,
                    net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_THUNDER, net.minecraft.sounds.SoundSource.WEATHER, 0.35F, 0.6F + level.random.nextFloat() * 0.3F, false);
        }
    }

    private static void events(Cast c, ClientLevel level, int from, int t) {
        RaieiPlan plan = c.plan;
        if (!(level.getEntity(c.casterId) instanceof Player pl) || c.animStopped) return;
        // 刀を掲げて、空に門を開く
        int raise = RaieiPlan.STAKE_FIRST - RaieiPlan.PORTAL_LEAD - 2;
        if (from < raise && t >= raise) KatanaAnimationHooks.playNamed(pl, "raiei_raise", 2);
        for (int k = 0; k < RaieiPlan.CLONES; k++) {
            int s = RaieiPlan.cloneStart(k);
            if (from < s && t >= s) KatanaAnimationHooks.playNamed(pl, "raiei_summon", 1);
        }
        if (from < plan.finalStart && t >= plan.finalStart) KatanaAnimationHooks.playNamed(pl, "raiei_strike", 1);
        if (from < plan.finalHit + 2 && t >= plan.finalHit + 2) KatanaAnimationHooks.playNamed(pl, "raiei_fall", 2);
        if (from < plan.landEnd && t >= plan.landEnd) {
            c.animStopped = true; // 納刀まで raiei_fall の中で行う
        }
        // 降り立った所の焦げ跡
        if (from < plan.finalHit && t >= plan.finalHit) {
            long tag = c.start * 37 + c.casterId;
            luckytail.katanacraft.client.ult.ScorchMarks.addRound(plan.enemy, 2.4, tag, tag + 5);
            luckytail.katanacraft.client.ult.ScorchMarks.ignite(tag);
        }
    }

    private static void place(Entity e, Vec3 now, Vec3 prev, Vec3 facing) {
        e.setPos(now.x, now.y, now.z);
        e.xo = e.xOld = prev.x;
        e.yo = e.yOld = prev.y;
        e.zo = e.zOld = prev.z;
        e.setDeltaMovement(Vec3.ZERO);
        if (facing != null) {
            float yaw = (float) (Mth.atan2(-facing.x, facing.z) * Mth.RAD_TO_DEG);
            e.setYRot(yaw);
            e.yRotO = yaw;
            if (e instanceof Player pl) {
                pl.yBodyRot = pl.yBodyRotO = yaw;
                pl.yHeadRot = pl.yHeadRotO = yaw;
            }
        }
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!localActive()) return;
        var in = event.getInput();
        in.leftImpulse = 0;
        in.forwardImpulse = 0;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    // ------------------------------------------------------------------ 描く: 杭・分身

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (CASTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();

        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            for (Cast c : CASTS.values()) renderClones(mc, c, c.time(partial), cam, ps, buf);
            buf.endBatch();
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        // 杭の本体（帳の杭のような、頭が広く先が長い黒鉄の杭）
        VertexConsumer body = buf.getBuffer(RenderType.debugQuads());
        for (Cast c : CASTS.values()) {
            float t = c.time(partial);
            for (int i = 0; i < RaieiPlan.STAKES; i++) {
                Vec3 tip = c.plan.stakeTip(i, t);
                if (tip == null) continue;
                float fade = t > c.plan.finalHit ? Mth.clamp(1F - (t - c.plan.finalHit) / 4F, 0F, 1F) : 1F;
                if (fade <= 0.02F) continue;
                double vis = t < RaieiPlan.stakeThrow(i) ? tip.distanceTo(c.plan.portal[i]) : RaieiPlan.STAKE_LEN;
                StakeMesh.draw(ps.last().pose(), body, tip.subtract(cam), c.plan.stakeDirAt(i, t), RaieiPlan.STAKE_LEN, vis, fade);
            }
        }
        buf.endBatch(RenderType.debugQuads());
        VertexConsumer vc = buf.getBuffer(RenderType.lightning());
        for (Cast c : CASTS.values()) {
            RaieiPlan plan = c.plan;
            float t = c.time(partial);
            long seed = (long) (t * 0.75F) * 31L;
            renderSeals(plan, t, cam, ps, vc, seed);
            // 空の門（王の財宝のように、刀を掲げると開く）
            for (int i = 0; i < RaieiPlan.STAKES; i++) {
                float open = plan.portalOpen(i, t);
                if (open <= 0.01F) continue;
                Vec3 o = plan.portal[i];
                Vec3 dir = plan.stakeDir(i);
                ps.pushPose();
                ps.translate(o.x - cam.x, o.y - cam.y, o.z - cam.z);
                ps.mulPose(new org.joml.Quaternionf().rotationTo(0F, 1F, 0F, (float) dir.x, (float) dir.y, (float) dir.z));
                ps.mulPose(Axis.YP.rotation(t * 0.25F + i));
                float r = 0.9F * open;
                RaijuFx.ring(ps.last(), vc, r, 0.12F, 0F, 1F, 0.85F, 0.45F, 0.95F * open);
                RaijuFx.ring(ps.last(), vc, r * 1.35F, 0.05F, 0F, 0.75F, 0.5F, 1F, 0.8F * open);
                RaijuFx.ring(ps.last(), vc, r * 0.6F, 0.05F, 0F, 1F, 0.95F, 0.8F, 0.6F * open);
                ps.popPose();
                RaijuFx.orb(ps.last(), vc, o.subtract(cam), 0.45F * open, seed + i * 3L, 0.5F * open);
            }
            // 杭のまわりの雷（本体は StakeMesh）
            for (int i = 0; i < RaieiPlan.STAKES; i++) {
                Vec3 tip = plan.stakeTip(i, t);
                if (tip == null) continue;
                Vec3 dir = plan.stakeDirAt(i, t);
                double vis = t < RaieiPlan.stakeThrow(i) ? tip.distanceTo(plan.portal[i]) : RaieiPlan.STAKE_LEN;
                Vec3 tail = tip.subtract(dir.scale(Math.min(vis, RaieiPlan.STAKE_LEN * 0.75)));
                if (tail.distanceToSqr(tip) < 0.01) continue;
                boolean stuck = t >= RaieiPlan.stakeHit(i);
                float fade = t > plan.finalHit ? Mth.clamp(1F - (t - plan.finalHit) / 4F, 0F, 1F) : 1F;
                RaijuFx.glowBolt(ps.last(), vc, tail.subtract(cam), tip.subtract(cam), seed + i * 11L, 0.035F * fade, 6, stuck ? 0.08F : 0.2F, 0.6F * fade);
                if (!stuck && t >= RaieiPlan.stakeThrow(i)) {
                    // 飛んでいる間の弧の軌跡
                    float back = Math.max(RaieiPlan.stakeThrow(i), t - 2.5F);
                    Vec3 b0 = plan.stakeTip(i, back);
                    if (b0 != null && b0.distanceToSqr(tip) > 0.04)
                        RaijuFx.glowBolt(ps.last(), vc, b0.subtract(cam), tip.subtract(cam), seed + i * 13L, 0.08F, 8, 0.15F, 0.7F);
                }
                if (stuck) {
                    // 杭から敵へ伸びる雷の鎖
                    RaijuFx.glowBolt(ps.last(), vc, tip.subtract(cam), plan.center().subtract(cam), seed + i * 5L + 3, 0.04F * fade, 7, 0.35F, 0.7F * fade);
                } else {
                    RaijuFx.orb(ps.last(), vc, tip.subtract(cam), 0.35F, seed + i, 0.9F);
                }
            }
            // 分身の刀の光と、走った跡の雷
            for (int k = 0; k < RaieiPlan.CLONES; k++) {
                Vec3 p = plan.clonePos(k, t);
                if (p == null) continue;
                int s = RaieiPlan.cloneStart(k);
                boolean dashing = (t >= s + RaieiPlan.CLONE_APPEAR && t < s + RaieiPlan.CLONE_APPEAR + RaieiPlan.CLONE_DASH)
                        || (t >= plan.finalStart && t < plan.finalHit);
                if (dashing) {
                    Vec3 back = plan.clonePos(k, Math.max(s, t - 2.5F));
                    if (back != null) RaijuFx.glowBolt(ps.last(), vc, back.add(0, 1, 0).subtract(cam), p.add(0, 1, 0).subtract(cam), seed + k * 17L, 0.07F, 8, 0.3F, 0.85F);
                }
            }
            // 一斉攻撃の瞬間の大きな雷
            float ft = t - plan.finalHit;
            if (ft >= 0 && ft < 5) {
                float a = (1F - ft / 5F);
                a *= a;
                Vec3 cc = plan.center();
                RaijuFx.glowBolt(ps.last(), vc, cc.add(0, 30, 0).subtract(cam), cc.subtract(cam), seed + 501, 0.4F * a, 20, 2.4F, a * 1.5F);
                for (int k = 0; k < 8; k++) {
                    float ang = k / 8F * Mth.TWO_PI;
                    Vec3 end = cc.add(Mth.cos(ang) * 7, -0.8, Mth.sin(ang) * 7);
                    RaijuFx.glowBolt(ps.last(), vc, cc.subtract(cam), end.subtract(cam), seed + 31L * k, 0.1F * a, 12, 1.2F, a);
                }
                RaijuFx.orb(ps.last(), vc, cc.subtract(cam), 2.2F, seed + 9, a);
            }
        }
        buf.endBatch(RenderType.lightning());
    }

    /** 半透明の紫の分身（本体の姿で、刀を突き出して斬り込む） */
    private static void renderClones(Minecraft mc, Cast c, float t, Vec3 cam, PoseStack ps, MultiBufferSource.BufferSource buf) {
        if (!(mc.level.getEntity(c.casterId) instanceof AbstractClientPlayer pl)) return;
        EntityRenderer<? super AbstractClientPlayer> r = mc.getEntityRenderDispatcher().getRenderer(pl);
        if (!(r instanceof PlayerRenderer pr)) return;
        PlayerModel<AbstractClientPlayer> model = pr.getModel();
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(pl.getSkinTextureLocation()));
        RaieiPlan plan = c.plan;
        for (int k = 0; k < RaieiPlan.CLONES; k++) {
            Vec3 p = plan.clonePos(k, t);
            if (p == null) continue;
            int s = RaieiPlan.cloneStart(k);
            float appear = Mth.clamp((t - s) / RaieiPlan.CLONE_APPEAR, 0F, 1F);
            float gone = t > plan.finalHit ? Mth.clamp(1F - (t - plan.finalHit) / 2F, 0F, 1F) : 1F;
            float flicker = 0.85F + 0.15F * Mth.sin(t * 2.7F + k);
            float alpha = 0.55F * appear * gone * flicker;
            if (alpha <= 0.01F) continue;
            boolean dashing = t < s + RaieiPlan.CLONE_APPEAR + RaieiPlan.CLONE_DASH || t >= plan.finalStart;
            float yaw = plan.cloneYaw(k, t);
            // 斬り込み中: 後ろに色の移ろう残像の列
            if (dashing && t >= s + RaieiPlan.CLONE_APPEAR - 1) {
                for (int g = 4; g >= 1; g--) {
                    float tg = t - g * 0.7F;
                    Vec3 gp = plan.clonePos(k, tg);
                    if (gp == null) continue;
                    float[] col = GHOST_COL[(g + k) % GHOST_COL.length];
                    drawClone(ps, vc, model, pl, gp, plan.cloneYaw(k, tg), cam, true, col[0], col[1], col[2], alpha * 0.55F * (1F - g / 5F));
                }
            }

            drawClone(ps, vc, model, pl, p, yaw, cam, dashing, 0.72F, 0.48F, 1.0F, alpha);
        }
    }

    private static final float[][] GHOST_COL = {{0.35F, 1.0F, 0.55F}, {0.3F, 1.0F, 0.95F}, {0.62F, 0.48F, 1.0F}, {1.0F, 0.42F, 0.85F}};

    public static void drawClone(PoseStack ps, VertexConsumer vc, PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer pl,
                                  Vec3 p, float yaw, Vec3 cam, boolean dashing, float cr, float cg, float cb, float alpha) {
        {
            ps.pushPose();
            ps.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
            ps.mulPose(Axis.YP.rotationDegrees(180F - yaw));
            var clip = luckytail.katanacraft.client.ClipPose.first(dashing ? "clone_dash" : "clone_end");
            luckytail.katanacraft.client.ClipPose.body(ps, clip);
            ps.scale(-1F, -1F, 1F);
            ps.scale(0.9375F, 0.9375F, 0.9375F);
            ps.translate(0F, -1.501F, 0F);
            model.young = false;
            model.riding = false;
            model.crouching = false;
            model.attackTime = 0F;
            model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
            model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
            model.setupAnim(pl, 0F, 0F, pl.tickCount, 0F, 0F);
            // 斬り込む姿勢（刀の腕を前へ、反対の腕は後ろ、脚は前後に開く）／止まった後は振り抜いた姿勢
            if (clip != null) {
                luckytail.katanacraft.client.ClipPose.parts(model, clip);
            } else if (dashing) {
                model.rightArm.xRot = -1.75F;
                model.leftArm.xRot = 1.1F;
                model.leftArm.zRot = -0.4F;
                model.rightLeg.xRot = -0.9F;
                model.leftLeg.xRot = 0.9F;
            } else {
                model.rightArm.xRot = -0.3F;
                model.rightArm.zRot = 1.3F;
                model.leftArm.xRot = 0.4F;
                model.rightLeg.xRot = -0.5F;
                model.leftLeg.xRot = 0.5F;
            }
            if (clip == null) model.body.xRot = dashing ? 0.35F : 0.15F;
            copyOverlays(model);
            model.renderToBuffer(ps, vc, 0xF000F0, OverlayTexture.NO_OVERLAY, cr, cg, cb, alpha);
            ps.popPose();
        }
    }

    // ------------------------------------------------------------------ 陣・斬撃の弧・星・後から浮かぶ斬撃・衝撃波・地面爆破

    /** 地面に平たい帯（加算の雷の色） */
    private static void flatLine(PoseStack ps, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 cam, float w, float r, float g, float bl, float al) {
        Vec3 d = b.subtract(a);
        Vec3 n = new Vec3(-d.z, 0, d.x);
        if (n.lengthSqr() < 1e-6) return;
        n = n.normalize().scale(w * 0.5);
        org.joml.Matrix4f m = ps.last().pose();
        Vec3[] q = {a.add(n), a.subtract(n), b.subtract(n), b.add(n)};
        for (Vec3 v : q) vc.vertex(m, (float) (v.x - cam.x), (float) (v.y - cam.y), (float) (v.z - cam.z)).color(r, g, bl, al).endVertex();
    }

    private static void renderSeals(RaieiPlan plan, float t, Vec3 cam, PoseStack ps, VertexConsumer vc, long seed) {
        Vec3 base = plan.enemy.add(0, 0.09, 0); // 焦げ跡（〜0.07）より上
        float shatter = t >= plan.burst ? Mth.clamp(1F - (t - plan.burst) / 3F, 0F, 1F) : 1F;
        if (shatter <= 0F) return;
        // 縛りの陣: 杭が刺さるたびに八芒星の線が増え、3本で完成して光る
        int stakes = RaieiPlan.stakesIn(t);
        if (stakes > 0) {
            float rr = Math.max(1.6F, plan.enemyH * 0.9F) + 0.6F;
            float done = t >= RaieiPlan.stakeHit(RaieiPlan.STAKES - 1) ? 1F : 0F;
            float pulse = 0.75F + 0.25F * Mth.sin(t * 0.5F) + done * 0.3F;
            int lines = Math.min(8, Math.round(8F * stakes / RaieiPlan.STAKES));
            for (int i = 0; i < lines; i++) {
                double a0 = i / 8.0 * Math.PI * 2 + t * 0.01, a1 = (i + 3) / 8.0 * Math.PI * 2 + t * 0.01;
                double lift = i * 0.004; // 線どうしが重なってもちらつかないように
                Vec3 p0 = base.add(Math.cos(a0) * rr, lift, Math.sin(a0) * rr), p1 = base.add(Math.cos(a1) * rr, lift, Math.sin(a1) * rr);
                flatLine(ps, vc, p0, p1, cam, 0.12F, 0.8F, 0.5F, 1F, 0.8F * pulse * shatter);
            }
            ps.pushPose();
            ps.translate(base.x - cam.x, base.y - cam.y, base.z - cam.z);
            RaijuFx.ring(ps.last(), vc, rr, 0.1F, 0F, 0.8F, 0.5F, 1F, 0.8F * pulse * shatter);
            if (done > 0) RaijuFx.ring(ps.last(), vc, rr * 1.12F, 0.05F, 0F, 1F, 0.9F, 0.6F, 0.7F * pulse * shatter);
            ps.popPose();
        }
        // 止まった分身を結ぶ星形
        for (int i = 0; i < RaieiPlan.STAR.length; i++) {
            int a = RaieiPlan.STAR[i], b = RaieiPlan.STAR[(i + 1) % RaieiPlan.STAR.length];
            if (!plan.cloneStopped(a, t) || !plan.cloneStopped(b, t)) continue;
            double lift = 0.13 + i * 0.004;
            Vec3 pa = plan.end[a].add(0, lift, 0), pb = plan.end[b].add(0, lift, 0);
            flatLine(ps, vc, pa, pb, cam, 0.16F, 0.75F, 0.45F, 1F, 0.85F);
            RaijuFx.bolt(ps.last(), vc, pa.add(0, 1.0, 0).subtract(cam), pb.add(0, 1.0, 0).subtract(cam), seed + a * 7L + b, 0.02F, 8, 0.25F,
                    0.8F, 0.6F, 1F, 0.55F);
        }
        // 分身が通り抜けた瞬間: 三日月形の斬撃の弧
        Vec3 cc = plan.center();
        for (int k = 0; k < RaieiPlan.CLONES; k++) {
            float u = t - RaieiPlan.cloneHit(k);
            if (u < 0 || u > 5) continue;
            float al = 1F - u / 5F;
            Vec3 d = plan.end[k].subtract(plan.spawn[k]).normalize();
            Vec3 sideV = d.cross(new Vec3(0, 1, 0));
            if (sideV.lengthSqr() < 1e-4) sideV = new Vec3(1, 0, 0);
            sideV = sideV.normalize();
            Vec3 upV = sideV.cross(d).normalize();
            double tilt = (k % 2 == 0 ? 0.6 : -0.6);
            Vec3 ax = sideV.scale(Math.cos(tilt)).add(upV.scale(Math.sin(tilt)));
            Vec3 ay = d;
            float rad = Math.max(1.4F, plan.enemyH * 0.75F) * (1F + u * 0.06F);
            Vec3 prev = null;
            for (int j = 0; j <= 14; j++) {
                double ang = -1.25 + 2.5 * j / 14.0;
                Vec3 q = cc.add(ax.scale(Math.cos(ang) * rad * 0.0 + Math.sin(ang) * rad)).add(ay.scale(Math.cos(ang) * rad * 0.55));
                if (prev != null) {
                    float mid = 1F - Math.abs(j - 7) / 7F;
                    RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), seed + j, 0.03F + 0.09F * mid, 1, 0F, 1F, 0.92F, 1F, al);
                    RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), seed + j, 0.12F + 0.2F * mid, 1, 0F, 0.7F, 0.4F, 1F, al * 0.45F);
                }
                prev = q;
            }
        }
        // 地面爆破: 爆ぜた所から雷の柱が一瞬立つ
        for (int k = 0; k < RaieiPlan.CLONES; k++) {
            java.util.List<Vec3> pts = plan.eruptPoints(k);
            for (int j = 0; j < pts.size(); j++) {
                float u = t - RaieiPlan.eruptTick(k, j);
                if (u < 0 || u > 3) continue;
                float al = 1F - u / 3F;
                Vec3 q = pts.get(j);
                RaijuFx.glowBolt(ps.last(), vc, q.subtract(cam), q.add(0, 2.2 + j * 0.1, 0).subtract(cam), seed + k * 41L + j, 0.08F * al, 5, 0.3F, al);
            }
        }
        // 一斉攻撃の後: 敵の体に5本の斬撃の線が遅れて浮かび上がる
        float sl = t - (plan.finalHit + RaieiPlan.SLASH_SHOW);
        if (sl >= 0 && t < plan.burst + 1) {
            float grow = Mth.clamp(sl / 2F, 0F, 1F);
            float r = Math.max(1.3F, plan.enemyH * 0.75F);
            for (int k = 0; k < RaieiPlan.CLONES; k++) {
                double a = k / 5.0 * Math.PI + 0.3;
                Vec3 dir = new Vec3(Math.cos(a), Math.sin(a * 1.7) * 0.8, Math.sin(a)).normalize();
                Vec3 p0 = cc.subtract(dir.scale(r * grow)), p1 = cc.add(dir.scale(r * grow));
                RaijuFx.bolt(ps.last(), vc, p0.subtract(cam), p1.subtract(cam), seed + k, 0.05F, 1, 0F, 1F, 1F, 1F, 1F);
                RaijuFx.bolt(ps.last(), vc, p0.subtract(cam), p1.subtract(cam), seed + k, 0.16F, 1, 0F, 0.75F, 0.45F, 1F, 0.6F);
            }
        }
        // 爆ぜた瞬間: 地面を走る衝撃波の輪
        float sw = t - plan.burst;
        if (sw >= 0 && sw < 10) {
            float f = sw / 10F;
            float rr = 1F + 11F * (1F - (1F - f) * (1F - f));
            ps.pushPose();
            ps.translate(base.x - cam.x, base.y + 0.1 - cam.y, base.z - cam.z);
            RaijuFx.ring(ps.last(), vc, rr, 0.6F * (1F - f), 0F, 0.85F, 0.6F, 1F, (1F - f));
            RaijuFx.ring(ps.last(), vc, rr * 0.8F, 0.25F * (1F - f), 0.2F, 1F, 1F, 1F, 0.8F * (1F - f));
            ps.popPose();
        }
    }

    private static void copyOverlays(PlayerModel<?> m) {
        m.hat.copyFrom(m.head);
        m.jacket.copyFrom(m.body);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftPants.copyFrom(m.leftLeg);
        m.rightPants.copyFrom(m.rightLeg);
    }

    // ------------------------------------------------------------------ カメラ（敵の背中越し）

    private static Cast camCast;
    private static Marker cam;
    private static CameraType savedType;
    private static float camEye = 1.62F;
    private static float yaw, pitch, roll, fov = 70F;
    private static Vec3 smPos, smLook;
    private static float lastFrame = -1F;

    private static void beginCamera(Cast c) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (camCast == null) savedType = mc.options.getCameraType();
        camCast = c;
        camEye = mc.player.getEyeHeight();
        cam = new Marker(EntityType.MARKER, mc.level) {
            @Override
            protected float getEyeHeight(net.minecraft.world.entity.Pose pose, net.minecraft.world.entity.EntityDimensions dims) {
                return camEye;
            }
        };
        cam.refreshDimensions();
        smPos = mc.player.getEyePosition();
        smLook = smPos.add(mc.player.getViewVector(1F).scale(6));
        lastFrame = -1F;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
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

    private static float seg(float t, float a, float b) {
        return Mth.clamp((t - a) / (b - a), 0F, 1F);
    }

    private record Shot(Vec3 pos, Vec3 look, float fov, float roll, float follow) {}

    private static Shot shot(RaieiPlan plan, float t) {
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 e = plan.enemy;
        Vec3 h = new Vec3(plan.sky.x - e.x, 0, plan.sky.z - e.z).normalize(); // 敵 → 本体（水平）
        Vec3 side = new Vec3(-h.z, 0, h.x);
        float eh = plan.enemyH;
        Vec3 p = plan.playerPos(t).add(0, 1, 0);
        if (t < RaieiPlan.CLONE_FIRST) {
            // 敵の目の高さ・背中越しに、遠くの空の本体と、門から飛んでくる杭を見る
            Vec3 pos = e.subtract(h.scale(1.8 + eh * 0.3)).add(side.scale(0.9 + eh * 0.2)).add(up.scale(eh * 0.85 + 0.15));
            Vec3 look = plan.center().add(p.subtract(plan.center()).scale(0.8));
            return new Shot(pos, look, 62F, -2F, 0.35F);
        }
        if (t < plan.finalStart) {
            // 低い所から: 遠くの空から分身が飛んできて、敵を通り抜けて滑っていく
            float u = seg(t, RaieiPlan.CLONE_FIRST, plan.finalStart);
            Vec3 pos = e.subtract(h.scale(3.2 + eh * 0.4)).add(side.scale(-1.6 - eh * 0.2 + u * 3.2)).add(up.scale(eh * 0.55 + 0.3));
            Vec3 look = plan.center().add(p.subtract(plan.center()).scale(0.3));
            return new Shot(pos, look, 76F, 2F, 0.3F);
        }
        if (t < plan.finalHit + 6) {
            // 引いて、遠くから本体と分身が一斉に飛び込む所
            Vec3 pos = e.subtract(h.scale(6.5 + eh * 0.5)).add(side.scale(3.0)).add(up.scale(eh * 0.8 + 0.6));
            return new Shot(pos, plan.center().add(up.scale(0.6)), 74F, 0F, 0.4F);
        }
        // 降り立った本体を、敵の向こうから
        Vec3 l = plan.land.add(0, 1.2, 0);
        Vec3 pos = l.add(h.scale(3.2)).add(side.scale(1.6)).add(up.scale(0.6));
        return new Shot(pos, l, 60F, 0F, 0.4F);
    }

    private static Vec3 unclip(Vec3 anchor, Vec3 want) {
        Minecraft mc = Minecraft.getInstance();
        BlockHitResult hit = mc.level.clip(new ClipContext(anchor, want, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cam));
        if (hit.getType() == HitResult.Type.MISS) return want;
        Vec3 dir = want.subtract(anchor);
        double len = dir.length();
        return len < 1e-4 ? want : anchor.add(dir.scale(Math.max(0.2, hit.getLocation().distanceTo(anchor) - 0.25) / len));
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || camCast == null || cam == null) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        if (mc.getCameraEntity() != cam) mc.setCameraEntity(cam);
        RaieiPlan plan = camCast.plan;
        float t = camCast.time(event.renderTickTime);
        float dt = lastFrame < 0 ? 1F : Mth.clamp(t - lastFrame, 0F, 2F);
        lastFrame = t;

        Vec3 wantPos, wantLook;
        float wantFov, wantRoll, follow;
        if (t < plan.landEnd) {
            Shot s = shot(plan, t);
            wantPos = unclip(plan.center(), s.pos());
            wantLook = s.look();
            wantFov = s.fov();
            wantRoll = s.roll();
            follow = s.follow();
        } else {
            float u = seg(t, plan.landEnd, plan.total);
            u = u * u * (3 - 2 * u);
            Shot last = shot(plan, plan.landEnd - 0.01F);
            Vec3 eye = p.getEyePosition(event.renderTickTime);
            wantPos = last.pos().add(eye.subtract(last.pos()).scale(u));
            wantLook = last.look().add(eye.add(p.getViewVector(event.renderTickTime).scale(8)).subtract(last.look()).scale(u));
            wantFov = Mth.lerp(u, last.fov(), (float) (double) mc.options.fov().get());
            wantRoll = 0F;
            follow = 1F;
        }
        float k = 1F - (float) Math.pow(1F - follow, dt);
        smPos = smPos.add(wantPos.subtract(smPos).scale(k));
        smLook = smLook.add(wantLook.subtract(smLook).scale(Math.min(1F, k * 1.4F)));
        fov = Mth.lerp(Math.min(1F, k), fov, wantFov);
        roll = Mth.lerp(Math.min(1F, k), roll, wantRoll);

        double feetY = smPos.y - camEye;
        cam.setPos(smPos.x, feetY, smPos.z);
        cam.xo = cam.xOld = smPos.x;
        cam.yo = cam.yOld = feetY;
        cam.zo = cam.zOld = smPos.z;
        Vec3 d = smLook.subtract(smPos);
        double hz = Math.sqrt(d.x * d.x + d.z * d.z);
        yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        pitch = (float) (-Mth.atan2(d.y, hz) * Mth.RAD_TO_DEG);
        // 杭が刺さる・分身が斬る・一斉攻撃の揺れ
        float shake = 0F;
        for (int i = 0; i < RaieiPlan.STAKES; i++) {
            float s = t - RaieiPlan.stakeHit(i);
            if (s >= 0 && s < 5) shake = Math.max(shake, 1.6F * (1F - s / 5F));
        }
        for (int i = 0; i < RaieiPlan.CLONES; i++) {
            float s = t - RaieiPlan.cloneHit(i);
            if (s >= 0 && s < 4) shake = Math.max(shake, 1.0F * (1F - s / 4F));
        }
        float fs = t - plan.finalHit;
        if (fs >= 0 && fs < 12) shake = Math.max(shake, 4F * (1F - fs / 12F));
        if (shake > 0) {
            yaw += (float) Math.sin(t * 7.3) * shake;
            pitch += (float) Math.cos(t * 9.1) * shake;
        }
        cam.setYRot(yaw);
        cam.setXRot(pitch);
        cam.yRotO = yaw;
        cam.xRotO = pitch;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (camCast == null) return;
        event.setYaw(yaw);
        event.setPitch(pitch);
        event.setRoll(roll);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (camCast != null && event.usedConfiguredFov()) event.setFOV(fov);
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (camCast != null) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onOverlay(RenderGuiOverlayEvent.Pre event) {
        if (camCast != null) event.setCanceled(true);
    }

    /** 映画の黒帯と、一斉攻撃の閃光 */
    @SubscribeEvent
    public static void onGuiPost(RenderGuiEvent.Post event) {
        if (camCast == null) return;
        RaieiPlan plan = camCast.plan;
        float t = camCast.time(event.getPartialTick());
        int w = event.getWindow().getGuiScaledWidth(), h = event.getWindow().getGuiScaledHeight();
        // 周りが暗い紫に沈む
        float dark = darkness(plan, t);
        if (dark > 0) event.getGuiGraphics().fill(0, 0, w, h, ((int) (255 * 0.32F * dark) << 24) | 0x140A24);
        float ft = t - plan.finalHit;
        if (ft >= 0 && ft < 5) {
            float a = 1F - ft / 5F;
            event.getGuiGraphics().fill(0, 0, w, h, ((int) (255 * 0.8F * a * a) << 24) | 0xF2E6FF);
        }
        float in = seg(t, 0, 8);
        float out = 1F - seg(t, plan.total - 8, plan.total);
        int bar = Math.round(h * 0.11F * Math.min(in, out));
        if (bar <= 0) return;
        event.getGuiGraphics().fill(0, 0, w, bar, 0xFF000000);
        event.getGuiGraphics().fill(0, h - bar, w, h, 0xFF000000);
    }

    /** 0〜1: 周りの暗さ（始まりと終わりはなめらかに） */
    private static float darkness(RaieiPlan plan, float t) {
        return Mth.clamp(t / 12F, 0F, 1F) * Mth.clamp((plan.landEnd + 8 - t) / 10F, 0F, 1F);
    }

    /** 近くで雷影乱舞が使われている間、空と霧も暗い紫に寄せる */
    @SubscribeEvent
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (CASTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float best = 0F;
        for (Cast c : CASTS.values()) {
            if (c.plan.center().distanceToSqr(mc.player.position()) > 64 * 64) continue;
            best = Math.max(best, darkness(c.plan, c.time((float) event.getPartialTick())));
        }
        if (best <= 0F) return;
        float k = 0.65F * best;
        event.setRed(Mth.lerp(k, event.getRed(), 0.10F));
        event.setGreen(Mth.lerp(k, event.getGreen(), 0.05F));
        event.setBlue(Mth.lerp(k, event.getBlue(), 0.18F));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CASTS.clear();
        camCast = null;
        cam = null;
    }
}
