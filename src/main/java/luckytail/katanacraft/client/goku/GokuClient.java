package luckytail.katanacraft.client.goku;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.raiju.RaijuFx;
import luckytail.katanacraft.combat.GokuPlan;
import luckytail.katanacraft.network.S2CGokuPacket;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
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
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 紫電・極磁雷葬のクライアント側。
 *  - 使用者と串刺しの敵を、サーバーと同じ道すじで動かす（遅れずに見えるように）
 *  - 狙った敵の印と、雷の道筋
 *  - 地面に刺さった刀、刀から敵へ流れる雷、引き戻される刀
 *  - 使用者の画面: 別視点のカメラワークと映画の黒帯
 *
 * カメラのショット（GokuPlan の時間割）
 *  1. 構え       肩越しの低い位置から、最初の敵へ寄る
 *  2. 突進       横から並走して追う。敵ごとに左右を入れ替える
 *  3. 打ち上げ   地面すれすれから見上げる
 *  4. 空中       まわりを回り込む
 *  5. 叩きつけ   高い所から見下ろす（着地で揺れる）
 *  6. 跳び退き・雷  横から、使用者と刺さった刀の両方が入るように
 *  7. 引き戻し   肩越しに刀が飛んでくるのを見る → いつもの視点へ
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class GokuClient {
    private GokuClient() {}

    private static final class Cast {
        final int casterId;
        final GokuPlan plan;
        final long start;
        final boolean local;
        // 足跡
        int lastTick = -1;
        boolean animStopped, vfx;
        net.minecraft.world.level.block.state.BlockState debrisBlock;
        Cast(int casterId, GokuPlan plan, long start, boolean local) {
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

    public static void handle(S2CGokuPacket p) {
        Minecraft mc = Minecraft.getInstance();
        boolean local = mc.player != null && mc.player.getId() == p.casterId;
        Cast c = new Cast(p.casterId, p.plan, ClientKatanaState.clientTicks, local);
        CASTS.put(p.casterId, c);
        if (mc.level != null) {
            var bp = net.minecraft.core.BlockPos.containing(p.plan.stops[p.plan.stopCount() - 1]).below();
            var st = mc.level.getBlockState(bp);
            c.debrisBlock = st.isAir() || !st.canOcclude() ? net.minecraft.world.level.block.Blocks.STONE.defaultBlockState() : st;
        }
        if (local) beginCamera(c);
        if (mc.level != null && mc.level.getEntity(p.casterId) instanceof Player pl) {
            // 刀を鞘に納めたまま、柄に手を掛けて低く構える（居合）→ 踏み込みの瞬間に抜く
            // 納刀突進: 最初の敵に当たる直前まで、刀は鞘の中
            luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, p.plan.segEnd[0] - 1, p.plan.sheatheClick);
            luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, "goku_iai", 3);
        }
    }

    // ------------------------------------------------------------------ 手動のロックオン（シフトを押すたびに、狙った敵を付け外し）

    public static final int MAX_LOCKS = 6;
    private static final java.util.List<Integer> LOCKS = new java.util.ArrayList<>();
    private static boolean prevShift;
    private static long lockFlash = -1000;
    private static int removedThisPress = -1;

    private static boolean justRemoved(int id) {
        return removedThisPress == id;
    }

    public static int[] lockIds() {
        return LOCKS.stream().mapToInt(Integer::intValue).toArray();
    }

    public static void clearLocks() {
        LOCKS.clear();
    }

    /** 手動のロックオンを使う技を選んでいるか（極磁雷葬: 6体まで / 雷影乱舞: 1体） */
    private static boolean gokuSelected(Minecraft mc) {
        var t = ClientKatanaState.selectedTech();
        return mc.player != null && mc.screen == null && !localActive() && !luckytail.katanacraft.client.raiei.RaieiClient.localActive()
                && mc.player.getMainHandItem().getItem() instanceof luckytail.katanacraft.item.KatanaItem
                && t == luckytail.katanacraft.soul.KatanaTechnique.GOKUJIRAISOU;
    }

    private static int maxLocks() {
        return MAX_LOCKS;
    }

    /** 照準の先（少しの角度のずれは許す）で見えている生き物 */
    private static net.minecraft.world.entity.LivingEntity aimTarget(LocalPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getViewVector(1F);
        net.minecraft.world.entity.LivingEntity best = null;
        double bestAng = Double.MAX_VALUE;
        double r = luckytail.katanacraft.combat.GokuManager.LOCK_RANGE;
        for (net.minecraft.world.entity.LivingEntity e : p.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                p.getBoundingBox().inflate(r), e -> e != p && e.isAlive() && !(e instanceof Player) && !e.isInvisible())) {
            Vec3 c = e.getBoundingBox().getCenter();
            Vec3 d = c.subtract(eye);
            double dist = d.length();
            if (dist > r || dist < 0.5) continue;
            double ang = Math.acos(Mth.clamp(d.scale(1 / dist).dot(look), -1, 1));
            double allow = Math.max(Math.toRadians(4), Math.atan((e.getBbWidth() * 0.5 + 0.3) / dist));
            if (ang > allow || ang >= bestAng) continue;
            var hit = p.level().clip(new ClipContext(eye, c, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (hit.getType() != HitResult.Type.MISS && hit.getLocation().distanceToSqr(eye) < dist * dist - 0.5) continue;
            bestAng = ang;
            best = e;
        }
        return best;
    }

    @SubscribeEvent
    public static void onLockTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        if (!gokuSelected(mc)) {
            if (!localActive()) LOCKS.clear();
            prevShift = mc.options.keyShift.isDown();
            return;
        }
        LocalPlayer p = mc.player;
        boolean shift = mc.options.keyShift.isDown();
        if (shift && !prevShift) {
            net.minecraft.world.entity.LivingEntity e = aimTarget(p);
            if (e != null) {
                if (LOCKS.remove((Integer) e.getId())) {
                    removedThisPress = e.getId();
                    p.playSound(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_HIT, 0.7F, 0.7F);
                } else {
                    if (maxLocks() == 1) LOCKS.clear(); // 1体だけの技は、狙い直すと入れ替わる
                }
                if (!LOCKS.contains(e.getId()) && LOCKS.size() < maxLocks() && !justRemoved(e.getId())) {
                    LOCKS.add(e.getId());
                    lockFlash = ClientKatanaState.clientTicks;
                    p.playSound(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.2F + LOCKS.size() * 0.12F);
                }
            }
        }
        prevShift = shift;
        removedThisPress = -1;
        while (LOCKS.size() > maxLocks()) LOCKS.remove(LOCKS.size() - 1);
        double r = luckytail.katanacraft.combat.GokuManager.LOCK_RANGE + 8;
        LOCKS.removeIf(id -> !(p.level().getEntity(id) instanceof net.minecraft.world.entity.LivingEntity le) || !le.isAlive()
                || le.distanceToSqr(p) > r * r);
    }

    /** ロックオンした敵を、突進する順（近い順につなぐ）に並べる */
    private static java.util.List<Entity> lockOrder(Minecraft mc) {
        java.util.List<Entity> cand = new java.util.ArrayList<>();
        for (int id : LOCKS) {
            Entity e = mc.level.getEntity(id);
            if (e != null) cand.add(e);
        }
        java.util.List<Entity> out = new java.util.ArrayList<>();
        Vec3 at = mc.player.position();
        while (!cand.isEmpty()) {
            Entity best = null;
            double bd = Double.MAX_VALUE;
            for (Entity e : cand) {
                double d = e.position().distanceToSqr(at);
                if (d < bd) { bd = d; best = e; }
            }
            out.add(best);
            cand.remove(best);
            at = best.position();
        }
        return out;
    }

    public static boolean localActive() {
        return localCast() != null;
    }

    private static Cast localCast() {
        for (Cast c : CASTS.values()) if (c.local) return c;
        return null;
    }

    // ------------------------------------------------------------------ 毎tick: 使用者と串刺しの敵を動かす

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
            int t = (int) c.time(0F);
            GokuPlan plan = c.plan;
            if (t > plan.total) {
                if (c.local) endCamera();
                if (!c.animStopped && level.getEntity(c.casterId) instanceof Player pl) luckytail.katanacraft.client.KatanaAnimationHooks.stop(pl, 3);
                it.remove();
                continue;
            }
            boolean newTick = t != c.lastTick;
            int prevTick = c.lastTick;
            c.lastTick = t;
            if (newTick) events(c, level, prevTick, t);
            // サンデヴィスタンのような残像（動いている間、道すじに沿って細かく置く）
            if (t >= GokuPlan.PREP && t <= plan.backEnd && level.getEntity(c.casterId) instanceof Player gp) {
                Vec3 a0 = plan.playerPos(t - 1), a1 = plan.playerPos(t);
                if (a0.distanceToSqr(a1) > 0.04) {
                    for (int k = 0; k < 3; k++) {
                        float u = (t - 1) + k / 3F - 0.4F; // 体より少し後ろ
                        Vec3 at = plan.playerPos(u);
                        Vec3 f = plan.facing(u);
                        float yaw = (float) (Mth.atan2(-f.x, f.z) * Mth.RAD_TO_DEG);
                        luckytail.katanacraft.client.jinrai.JinraiClient.ghostAt(gp, at, yaw, ClientKatanaState.clientTicks);
                    }
                }
            }
            if (t <= plan.recallEnd) {
                Entity caster = level.getEntity(c.casterId);
                if (caster != null) place(caster, plan.playerPos(t), plan.playerPos(Math.max(0, t - 1)), plan.facing(t));
                for (int i = 0; i < plan.count(); i++) {
                    Vec3 now = plan.carriedPos(i, t);
                    if (now == null) continue;
                    Entity e = level.getEntity(plan.targetIds[i]);
                    if (e == null || !e.isAlive()) continue;
                    Vec3 prev = plan.carriedPos(i, t - 1);
                    place(e, now, prev != null ? prev : now, null);
                }
            }
            // 突進の雷の尾・刺さった刀から散る火花
            if (t >= GokuPlan.PREP && t < plan.dashEnd) {
                Vec3 p = plan.playerPos(t).add(0, 1, 0);
                for (int k = 0; k < 3; k++) level.addParticle(ParticleTypes.ELECTRIC_SPARK,
                        p.x + (level.random.nextDouble() - 0.5), p.y + (level.random.nextDouble() - 0.5), p.z + (level.random.nextDouble() - 0.5), 0, 0, 0);
            }
            if (t > plan.slamEnd && t < plan.dischargeEnd && level.random.nextInt(2) == 0) {
                Vec3 b = plan.bladePos();
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, b.x, b.y + 0.4, b.z,
                        (level.random.nextDouble() - 0.5) * 0.3, 0.1, (level.random.nextDouble() - 0.5) * 0.3);
            }
        }
    }

    /** tick ごとの出来事: 足跡・焦げ跡・体の動き・VFX */
    private static void events(Cast c, ClientLevel level, int from, int t) {
        GokuPlan plan = c.plan;
        long tag = c.start * 31 + c.casterId;
        Entity caster = level.getEntity(c.casterId);
        // ドンと踏み込む（溜めの終わり）
        if (from < GokuPlan.PREP && t >= GokuPlan.PREP) {
            Vec3 f = plan.facing(GokuPlan.PREP);
            Vec3 side = new Vec3(-f.z, 0, f.x);
            luckytail.katanacraft.client.ult.ScorchMarks.addFootprint(plan.start.add(side.scale(0.22)).add(f.scale(0.2)), f, 0.4, tag);
            luckytail.katanacraft.client.ult.ScorchMarks.addFootprint(plan.start.subtract(side.scale(0.22)).subtract(f.scale(0.5)), f, 0.4, tag);
            for (int q = 0; q < 12; q++) level.addParticle(ParticleTypes.CLOUD, plan.start.x, plan.start.y + 0.1, plan.start.z,
                    (level.random.nextDouble() - 0.5) * 0.4, 0.02, (level.random.nextDouble() - 0.5) * 0.4);
        }
        // 踏み込むたびに、飛び出す動きを最初から
        if (caster instanceof Player pl && !c.animStopped) {
            for (int k = 0; k < plan.stopCount(); k++) {
                int s0 = plan.segStart(k);
                int e0 = plan.segEnd[k];
                // 納刀突進（霹靂一閃風）: 鞘に納めたまま柄に手を掛け、低く滑るように飛ぶ
                int glide = k == 0 ? s0 : s0 + 2;
                if (glide < e0 - 2 && from < glide && t >= glide) {
                    luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, "goku_dash", k == 0 ? 1 : 2);
                    // また鞘に納め、次に当たる直前に抜く
                    luckytail.katanacraft.client.ClientDrawState.forceDraw(pl, (e0 - 1) - glide, plan.sheatheClick - glide);
                }
                // 当たる瞬間だけ抜いて斬る（横一文字と斬り上げを交互に）
                if (from < e0 - 2 && t >= e0 - 2) luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, k % 2 == 0 ? "goku_slash" : "goku_slash_b", 1);
            }
        }
        // 打ち上げ → 屈む → 跳ぶ → 叩きつけ
        if (caster instanceof Player pl2 && !c.animStopped) {
            if (from < plan.dashEnd && t >= plan.dashEnd) luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl2, "goku_upswing", 1);
            if (from < plan.upEnd && t >= plan.upEnd) luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl2, "goku_crouch", 2);
            if (from < plan.crouchEnd && t >= plan.crouchEnd) luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl2, "goku_jump", 1);
            if (from < plan.hangEnd && t >= plan.hangEnd) luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl2, "goku_downswing", 1);
        }
        // 踏み込んだ瞬間だけ、焦げた足跡（前足と後ろ足）
        for (int k = 0; k < plan.stopCount(); k++) {
            if (from < plan.segEnd[k] && t >= plan.segEnd[k]) {
                Vec3 f = plan.facing(plan.segEnd[k] - 0.5F);
                Vec3 side = new Vec3(-f.z, 0, f.x);
                Vec3 at = plan.stops[k];
                luckytail.katanacraft.client.ult.ScorchMarks.addFootprint(at.add(f.scale(0.25)).add(side.scale(0.2)), f, 0.36, tag);
                luckytail.katanacraft.client.ult.ScorchMarks.addFootprint(at.subtract(f.scale(0.55)).subtract(side.scale(0.2)), f, 0.36, tag);
                for (int q = 0; q < 4; q++) level.addParticle(ParticleTypes.SMOKE, at.x, at.y + 0.1, at.z,
                        (level.random.nextDouble() - 0.5) * 0.1, 0.04, (level.random.nextDouble() - 0.5) * 0.1);
            }
        }
        // 叩きつけの焦げ跡と、放射状の地割れ
        if (from < plan.slamEnd && t >= plan.slamEnd) {
            luckytail.katanacraft.client.ult.ScorchMarks.addRound(plan.slamPos, 3.0, tag, tag + 7);
            for (int k = 0; k < GokuPlan.CRACKS; k++) {
                java.util.List<Vec3> pts = plan.crackPoints(k);
                if (pts.size() < 2) continue;
                luckytail.katanacraft.client.ult.ScorchMarks.addPath(pts.get(0), pts.get(pts.size() - 1), tag, tag + 100 + k);
            }
            luckytail.katanacraft.client.ult.ScorchMarks.ignite(tag);
            // 浮いていたかけらが砕け散る
            for (int q = 0; q < 60; q++) level.addParticle(
                    new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.DEEPSLATE.defaultBlockState()),
                    plan.slamPos.x + (level.random.nextDouble() - 0.5) * 3, plan.slamPos.y + 0.5, plan.slamPos.z + (level.random.nextDouble() - 0.5) * 3,
                    (level.random.nextDouble() - 0.5) * 0.6, 0.3 + level.random.nextDouble() * 0.4, (level.random.nextDouble() - 0.5) * 0.6);
        }
        // 地割れが中心から外へ順に爆ぜる
        for (int k = 0; k < GokuPlan.CRACKS; k++) {
            java.util.List<Vec3> pts = plan.crackPoints(k);
            for (int j = 0; j < pts.size(); j++) {
                int et = plan.crackTick(k, j);
                if (from < et && t >= et) {
                    Vec3 q = pts.get(j);
                    for (int n = 0; n < 5; n++) level.addParticle(ParticleTypes.LARGE_SMOKE, q.x, q.y + 0.2, q.z,
                            (level.random.nextDouble() - 0.5) * 0.15, 0.12 + level.random.nextDouble() * 0.1, (level.random.nextDouble() - 0.5) * 0.15);
                    var state = level.getBlockState(net.minecraft.core.BlockPos.containing(q).below());
                    if (!state.isAir()) for (int n = 0; n < 6; n++) level.addParticle(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, state),
                            q.x, q.y + 0.1, q.z, (level.random.nextDouble() - 0.5) * 0.5, 0.4 + level.random.nextDouble() * 0.3, (level.random.nextDouble() - 0.5) * 0.5);
                }
            }
        }
        // 納刀
        if (from < plan.recallEnd && t >= plan.recallEnd && caster instanceof Player plr) {
            luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(plr, "goku_sheathe", 1); // 飛んできた刀を掴み、勢いを流して納める
        }
        // 刀を残して後ろへ跳び、手をかざして雷を流し込み、刀を呼び戻す
        if (from < plan.slamEnd + 1 && t >= plan.slamEnd + 1) {
            if (caster instanceof Player pl && !c.animStopped) {
                c.animStopped = true;
                luckytail.katanacraft.client.KatanaAnimationHooks.playNamed(pl, "goku_back", 1);
            }
        }
        // 放電: Effekseer のエフェクト（assets/katanacraft/effeks/gokujiraisou_discharge.efkefc）があれば使う
        if (from < plan.backEnd && t >= plan.backEnd) {
            Vec3 f = plan.pileFacing();
            float yaw = (float) (Mth.atan2(-f.x, f.z) * Mth.RAD_TO_DEG);
            c.vfx = luckytail.katanacraft.client.ult.VfxBridge.play("gokujiraisou_discharge", plan.bladePos(), yaw, 1F);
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
            e.setXRot(0F);
            e.xRotO = 0F;
            if (e instanceof Player pl) {
                pl.yBodyRot = pl.yBodyRotO = yaw;
                pl.yHeadRot = pl.yHeadRotO = yaw;
            }
        }
    }

    /** 使用者は自分で動けない */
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

    // ------------------------------------------------------------------ 刀を手から消す（刺さっている間）

    private static ItemStack hidden = ItemStack.EMPTY;
    private static int hiddenSlot = -1;

    private static boolean swordAway(Cast c, float t) {
        return t >= c.plan.slamEnd && t < c.plan.recallEnd;
    }

    /** 今描いているプレイヤーの、手から離れている刀（離れていなければ空） */
    public static ItemStack awaySword(Player p) {
        return hiddenSlot >= 0 && CASTS.containsKey(p.getId()) ? hidden : ItemStack.EMPTY;
    }

    @SubscribeEvent
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Cast c = CASTS.get(event.getEntity().getId());
        if (c == null || !swordAway(c, c.time(event.getPartialTick()))) return;
        Player p = event.getEntity();
        hiddenSlot = p.getInventory().selected;
        hidden = p.getInventory().items.get(hiddenSlot);
        p.getInventory().items.set(hiddenSlot, ItemStack.EMPTY);
    }

    @SubscribeEvent
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        if (hiddenSlot < 0) return;
        event.getEntity().getInventory().items.set(hiddenSlot, hidden);
        hiddenSlot = -1;
        hidden = ItemStack.EMPTY;
    }

    // ------------------------------------------------------------------ 描く: 印・雷の道筋・刺さった刀・雷

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || (CASTS.isEmpty() && LOCKS.isEmpty())) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buf.getBuffer(RenderType.lightning());

        // ロックオンの印と、突進する順の雷の道筋
        if (!LOCKS.isEmpty()) {
            float now = ClientKatanaState.clientTicks + partial;
            java.util.List<Entity> order = lockOrder(mc);
            Vec3 prev = mc.player.getPosition(partial).add(0, 1, 0);
            for (int i = 0; i < order.size(); i++) {
                Entity e = order.get(i);
                Vec3 at = e.getPosition(partial);
                boolean big = e instanceof net.minecraft.world.entity.LivingEntity le && !luckytail.katanacraft.combat.GokuManager.carriableClient(le);
                float pop = Math.max(0F, 1F - (now - lockFlash) / 6F);
                float r = e.getBbWidth() * 0.75F + 0.35F;
                ps.pushPose();
                ps.translate(at.x - cam.x, at.y - cam.y + 0.05, at.z - cam.z);
                ps.mulPose(Axis.YP.rotation(now * 0.12F + i));
                RaijuFx.ring(ps.last(), vc, r * (1F + 0.4F * pop), 0.09F, 0F, big ? 1F : 0.75F, 0.45F, big ? 0.45F : 1F, 0.95F);
                // 順番の数だけ小さな輪
                for (int k = 0; k <= i; k++) RaijuFx.ring(ps.last(), vc, r * 0.3F, 0.04F, 0.15F + k * 0.12F, 1F, 0.9F, 1F, 0.8F);
                ps.popPose();
                Vec3 to = at.add(0, e.getBbHeight() * 0.5, 0);
                RaijuFx.glowBolt(ps.last(), vc, prev.subtract(cam), to.subtract(cam), (long) (now * 0.5F) * 17L + i, 0.025F, 10, 0.35F, 0.55F);
                prev = to;
            }
        }

        for (Cast c : CASTS.values()) {
            GokuPlan plan = c.plan;
            float t = c.time(partial);
            long seed = (long) (t * 0.75F) * 31L;

            // 狙った敵の印（刺すまで）
            if (t < plan.dashEnd) {
                for (int i = 0; i < plan.count(); i++) {
                    if (t >= plan.firstHit[i]) continue;
                    Entity e = level.getEntity(plan.targetIds[i]);
                    Vec3 at = e != null ? e.getPosition(partial) : plan.start;
                    float in = Mth.clamp((t - i * 1.5F) / 4F, 0F, 1F);
                    if (in <= 0F) continue;
                    float r = (e != null ? e.getBbWidth() : 0.8F) * 0.75F + 0.35F;
                    ps.pushPose();
                    ps.translate(at.x - cam.x, at.y - cam.y + 0.05, at.z - cam.z);
                    ps.mulPose(Axis.YP.rotation(t * 0.15F + i));
                    boolean big = !plan.carriable[i];
                    float cr = big ? 1.0F : 0.75F, cg = big ? 0.45F : 0.45F, cb = big ? 0.45F : 1.0F;
                    RaijuFx.ring(ps.last(), vc, r * (1.6F - 0.6F * in), 0.09F, 0F, cr, cg, cb, 0.9F * in);
                    RaijuFx.ring(ps.last(), vc, r * 0.55F, 0.05F, 0F, 1F, 0.9F, 1F, 0.7F * in);
                    ps.popPose();
                }
            }
            // 雷の道筋（構えの間に、つながっていく）
            if (t < GokuPlan.PREP + 2) {
                float fade = t < GokuPlan.PREP ? 1F : 1F - (t - GokuPlan.PREP) / 2F;
                Vec3 from = plan.start.add(0, 1, 0);
                for (int i = 0; i < plan.stopCount(); i++) {
                    float grow = Mth.clamp((t - i * 1.6F) / 3F, 0F, 1F);
                    if (grow <= 0F) break;
                    Vec3 to = plan.stops[i].add(0, 1, 0);
                    Vec3 end = from.add(to.subtract(from).scale(grow));
                    RaijuFx.glowBolt(ps.last(), vc, from.subtract(cam), end.subtract(cam), seed + i * 7L, 0.05F, 12, 0.5F, 0.8F * fade);
                    from = to;
                }
            }
            // 突進中: 体と刀から紫電が迸る
            if (t >= GokuPlan.PREP - 4 && t < plan.dashEnd + 1) {
                Vec3 body = plan.playerPos(t).add(0, 1.0, 0);
                Vec3 f = plan.facing(t);
                Vec3 tip = body.add(f.scale(1.6)).add(0, 0.2, 0);
                long s2 = (long) (t * 2F) * 131L;
                java.util.Random r = new java.util.Random(s2);
                for (int k = 0; k < 6; k++) {
                    Vec3 from = k < 3 ? tip : body.add((r.nextDouble() - 0.5) * 0.6, (r.nextDouble() - 0.5) * 1.4, (r.nextDouble() - 0.5) * 0.6);
                    Vec3 out = from.add((r.nextDouble() - 0.5) * 3.2, (r.nextDouble() - 0.4) * 2.2, (r.nextDouble() - 0.5) * 3.2)
                            .subtract(f.scale(k < 3 ? 0 : 1.2));
                    RaijuFx.glowBolt(ps.last(), vc, from.subtract(cam), out.subtract(cam), s2 + k * 7L, 0.035F, 6, 0.45F, 0.95F);
                }
                // 刀の先から前へ伸びる雷
                RaijuFx.glowBolt(ps.last(), vc, tip.subtract(cam), tip.add(f.scale(2.2)).subtract(cam), s2 + 99, 0.05F, 6, 0.3F, 0.9F);
            }
            // 突進の雷の尾
            if (t >= GokuPlan.PREP && t < plan.dashEnd + 2) {
                Vec3 a = plan.playerPos(Math.max(GokuPlan.PREP, t - 3F)).add(0, 1, 0);
                Vec3 b = plan.playerPos(t).add(0, 1, 0);
                if (a.distanceToSqr(b) > 0.04) RaijuFx.glowBolt(ps.last(), vc, a.subtract(cam), b.subtract(cam), seed, 0.12F, 8, 0.4F, 0.9F);
            }
            // 刀から流れる雷（大きな放電）
            if (t > plan.backEnd && t < plan.dischargeEnd + 2) {
                Vec3 blade = plan.bladePos();
                // 雷は一瞬: 迸った瞬間に最大の明るさ、すぐ消える
                float ft = t - plan.flashTick();
                float flash = ft < 0 ? 0F : ft > GokuPlan.FLASH_LEN ? 0F : (1F - ft / GokuPlan.FLASH_LEN);
                flash = flash * flash;
                float life = flash * 1.6F;
                float pulse = 1F;
                if (!c.vfx && life > 0.01F) {
                    // 空から刀へ落ちる太い雷の柱
                    Vec3 sky = blade.add((level.random.nextFloat() - 0.5) * 2, 34, (level.random.nextFloat() - 0.5) * 2);
                    RaijuFx.glowBolt(ps.last(), vc, sky.subtract(cam), blade.subtract(cam), seed + 501, 0.42F * life, 22, 2.6F, life * pulse);
                    RaijuFx.glowBolt(ps.last(), vc, sky.add(3, 0, -2).subtract(cam), blade.subtract(cam), seed + 777, 0.16F * life, 18, 3.4F, life * 0.7F);
                    // 地面を四方へ走る雷（枝分かれ付き）
                    for (int k = 0; k < 10; k++) {
                        float ang = k / 10F * Mth.TWO_PI + (seed % 7) * 0.3F;
                        double len = GokuPlan.DISCHARGE_RADIUS + 3 + ((seed + k * 17) % 5);
                        Vec3 end = blade.add(Mth.cos(ang) * len, -0.7, Mth.sin(ang) * len);
                        RaijuFx.glowBolt(ps.last(), vc, blade.subtract(cam), end.subtract(cam), seed + 31L * k, 0.11F * life, 14, 1.4F, life * pulse);
                        Vec3 mid = blade.add(end.subtract(blade).scale(0.55));
                        Vec3 br = mid.add(Mth.cos(ang + 0.9F) * 3, 0.4, Mth.sin(ang + 0.9F) * 3);
                        RaijuFx.glowBolt(ps.last(), vc, mid.subtract(cam), br.subtract(cam), seed + 53L * k, 0.06F * life, 8, 0.9F, life * 0.8F);
                    }
                    // 刀のまわりの雷の玉
                    RaijuFx.orb(ps.last(), vc, blade.subtract(cam), 1.6F + 0.4F * pulse, seed + 9, life * 0.9F);
                }
                // 刺さった敵の内側から噴き出す雷（迸った瞬間だけ）
                for (int i = 0; i < plan.count() && life > 0.01F; i++) {
                    Entity e = level.getEntity(plan.targetIds[i]);
                    if (e == null || (!plan.carriable[i] && e.distanceToSqr(blade) > GokuPlan.DISCHARGE_RADIUS * GokuPlan.DISCHARGE_RADIUS)) continue;
                    Vec3 mid = e.getPosition(partial).add(0, e.getBbHeight() * 0.5, 0);
                    for (int k = 0; k < 4; k++) {
                        Vec3 out = mid.add((level.random.nextFloat() - 0.5) * e.getBbWidth() * 4, (level.random.nextFloat() - 0.2) * e.getBbHeight() * 2,
                                (level.random.nextFloat() - 0.5) * e.getBbWidth() * 4);
                        RaijuFx.glowBolt(ps.last(), vc, blade.subtract(cam), mid.subtract(cam), seed + i * 13L, 0.09F * life, 7, 0.4F, life);
                        RaijuFx.glowBolt(ps.last(), vc, mid.subtract(cam), out.subtract(cam), seed + i * 13L + k, 0.06F * life, 6, 0.5F, life * 0.9F);
                    }
                }
                // 刀と使用者を結ぶ磁力の線
                Vec3 hand = plan.backPos.add(0, 1.1, 0);
                RaijuFx.bolt(ps.last(), vc, hand.subtract(cam), blade.subtract(cam), seed + 99, 0.015F, 10, 0.15F, 0.6F, 0.75F, 1F, 0.5F);
            }
        }
        for (Cast c : CASTS.values()) renderExtra(mc, c, c.time(partial), cam, ps, vc, buf);
        buf.endBatch(RenderType.lightning());
        buf.endBatch(RenderType.debugQuads());

        // 刺さった刀・引き戻される刀
        for (Cast c : CASTS.values()) {
            float t = c.time(partial);
            if (!swordAway(c, t)) continue;
            Entity caster = level.getEntity(c.casterId);
            if (!(caster instanceof Player pl)) continue;
            ItemStack sword = pl.getMainHandItem();
            if (hiddenSlot >= 0 && pl.getInventory().selected == hiddenSlot) sword = hidden;
            if (sword.isEmpty()) continue;
            GokuPlan plan = c.plan;
            Vec3 f = plan.pileFacing();
            Vec3 at = plan.bladePos();
            float spin = 0F;
            float tilt = 35F;
            if (t > plan.dischargeEnd) {
                float u = Mth.clamp((t - plan.dischargeEnd) / GokuPlan.RECALL, 0F, 1F);
                u = u * u;
                Vec3 hand = plan.backPos.add(0, 1.1, 0).add(f.scale(0.4));
                at = at.add(hand.subtract(at).scale(u));
                spin = u * 720F;
                tilt = Mth.lerp(u, 35F, 90F);
            }
            ps.pushPose();
            ps.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
            ps.mulPose(Axis.YP.rotationDegrees((float) (-Mth.atan2(f.z, f.x) * Mth.RAD_TO_DEG)));
            ps.mulPose(Axis.ZP.rotationDegrees(-tilt - 45F + spin)); // 刃先を下へ、少し前に倒して突き立てる
            ps.scale(1.6F, 1.6F, 1.6F);
            mc.getItemRenderer().renderStatic(sword, ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    ps, buf, level, 0);
            ps.popPose();
        }
        buf.endBatch();
    }

    // ------------------------------------------------------------------ カメラ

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

    private record Shot(Vec3 pos, Vec3 look, float fov, float roll, float follow) {}

    private static float seg(float t, float a, float b) {
        return Mth.clamp((t - a) / (b - a), 0F, 1F);
    }

    /** 納刀: 跳び退いた本人を横から寄りで */
    private static Shot sheatheShot(GokuPlan plan) {
        Vec3 f = plan.slamPos.subtract(plan.backPos).multiply(1, 0, 1).normalize();
        Vec3 r = new Vec3(-f.z, 0, f.x);
        Vec3 at = plan.backPos.add(0, 1.2, 0);
        return new Shot(at.add(r.scale(2.4)).subtract(f.scale(0.8)).add(0, 0.3, 0), at.add(f.scale(1.5)), 55F, 0F, 0.35F);
    }

    private static Shot shot(GokuPlan plan, float t) {
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 p = plan.playerPos(t);
        Vec3 f = plan.facing(t);
        Vec3 r = new Vec3(-f.z, 0, f.x);
        if (t < GokuPlan.PREP) {
            float u = seg(t, 0, GokuPlan.PREP);
            Vec3 pos = p.subtract(f.scale(2.6 - 0.8 * u)).add(r.scale(0.9)).add(up.scale(1.5));
            return new Shot(pos, plan.stops[0].add(0, 1, 0), 62F - 6F * u, 0F, 0.35F);
        }
        if (t < plan.dashEnd) {
            int i = Math.max(0, plan.segmentAt(t));
            double side = (i % 2 == 0) ? 1 : -1;
            Vec3 pos = p.add(r.scale(4.2 * side)).subtract(f.scale(1.6)).add(up.scale(1.3));
            return new Shot(pos, p.add(f.scale(2.5)).add(up.scale(1.0)), 84F, (float) (4 * side), 0.45F);
        }
        if (t < plan.launchEnd) {
            // 地面すれすれから見上げる（打ち上げた敵と、跳ぶ自分）
            Vec3 base = plan.stops[plan.stopCount() - 1];
            Vec3 pos = base.subtract(f.scale(7.0)).add(r.scale(3.0)).add(up.scale(0.4));
            float u = seg(t, plan.dashEnd, plan.launchEnd);
            Vec3 look = p.add(up.scale(1.0)).add(plan.top().subtract(p).scale(0.35 + 0.4 * u));
            return new Shot(pos, look, 76F, -6F, 0.45F);
        }
        if (t < plan.hangEnd) {
            float u = seg(t, plan.launchEnd, plan.hangEnd);
            double ang = Mth.lerp(u, -0.9F, 0.6F);
            Vec3 dir = f.scale(-Math.cos(ang)).add(r.scale(Math.sin(ang)));
            return new Shot(p.add(dir.scale(5.0)).add(up.scale(1.6)), p.add(up.scale(0.9)), 66F, 0F, 0.4F);
        }
        if (t < plan.slamEnd + 6) {
            Vec3 at = plan.slamPos;
            Vec3 pos = at.add(up.scale(11)).subtract(f.scale(7)).add(r.scale(5));
            return new Shot(pos, at.add(up.scale(0.5)), 72F, 0F, 0.35F);
        }
        Vec3 blade = plan.bladePos();
        if (t < plan.dischargeEnd) {
            Vec3 mid = plan.backPos.add(blade).scale(0.5);
            Vec3 pf = plan.pileFacing();
            Vec3 pr = new Vec3(-pf.z, 0, pf.x);
            float u = seg(t, plan.slamEnd + 6, plan.dischargeEnd);
            double sep = plan.backPos.distanceTo(blade);
            Vec3 pos = mid.add(pr.scale(Math.max(8.0, sep * 1.05) - 1.5 * u)).add(up.scale(2.6 + sep * 0.12)).subtract(pf.scale(1.0));
            return new Shot(pos, mid.add(up.scale(1.4)), 66F - 6F * u, 0F, 0.3F);
        }
        Vec3 toBlade = blade.subtract(plan.backPos);
        Vec3 tf = new Vec3(toBlade.x, 0, toBlade.z).normalize();
        Vec3 tr = new Vec3(-tf.z, 0, tf.x);
        Vec3 pos = plan.backPos.subtract(tf.scale(2.2)).add(tr.scale(0.9)).add(up.scale(1.8));
        return new Shot(pos, blade, 56F, 0F, 0.5F);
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
        GokuPlan plan = camCast.plan;
        float t = camCast.time(event.renderTickTime);
        float dt = lastFrame < 0 ? 1F : Mth.clamp(t - lastFrame, 0F, 2F);
        lastFrame = t;

        Vec3 wantPos, wantLook;
        float wantFov, wantRoll, follow;
        if (t < plan.sheatheClick + 4) {
            Shot s = t < plan.recallEnd ? shot(plan, t) : sheatheShot(plan);
            wantPos = unclip(plan.playerPos(Math.min(t, plan.recallEnd)).add(0, 1.5, 0), s.pos());
            wantLook = s.look();
            wantFov = s.fov();
            wantRoll = s.roll();
            follow = s.follow();
        } else {
            // いつもの視点へ
            float u = seg(t, plan.sheatheClick + 4, plan.total);
            u = u * u * (3 - 2 * u);
            Shot last = sheatheShot(plan);
            Vec3 eye = p.getEyePosition(event.renderTickTime);
            wantPos = last.pos().add(eye.subtract(last.pos()).scale(u));
            wantLook = last.look().add(eye.add(p.getViewVector(event.renderTickTime).scale(8)).subtract(last.look()).scale(u));
            wantFov = Mth.lerp(u, last.fov(), (float) (double) mc.options.fov().get());
            wantRoll = 0F;
            follow = 1F;
        }
        // なめらかに追う（ショットが切り替わる時も急に飛ばない）
        // 踏み込みの「ドン」と、斬った瞬間はカメラが一瞬止まる（ヒットストップ）
        boolean hold = t >= GokuPlan.PREP && t < GokuPlan.PREP + 3;
        for (int i = 0; i < plan.stopCount() && !hold; i++) hold = t >= plan.segEnd[i] && t < plan.segEnd[i] + 2;
        if (hold) follow = 0F;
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
        double h = Math.sqrt(d.x * d.x + d.z * d.z);
        yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        pitch = (float) (-Mth.atan2(d.y, h) * Mth.RAD_TO_DEG);
        // 刺した瞬間・叩きつけ・引き戻しの揺れ
        float shake = 0F;
        for (int i = 0; i < plan.stopCount(); i++) {
            float s = t - plan.segEnd[i];
            if (s >= 0 && s < 4) shake = Math.max(shake, 1.2F * (1F - s / 4F));
        }
        float sl = t - plan.slamEnd;
        if (sl >= 0 && sl < 12) shake = Math.max(shake, 4F * (1F - sl / 12F));
        float rc = t - (plan.recallEnd - 3);
        if (rc >= 0 && rc < 6) shake = Math.max(shake, 1.5F * (1F - rc / 6F));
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

    /** 映画の黒帯 */
    @SubscribeEvent
    public static void onGuiPost(RenderGuiEvent.Post event) {
        if (camCast == null) return;
        GokuPlan plan = camCast.plan;
        float t = camCast.time(event.getPartialTick());
        float in = seg(t, 0, 8);
        float out = 1F - seg(t, plan.total - 8, plan.total);
        int w = event.getWindow().getGuiScaledWidth(), h = event.getWindow().getGuiScaledHeight();
        var g = event.getGuiGraphics();
        // 雷雲が集まり、周りが暗い紫に沈む
        float dark = Mth.clamp(t / 10F, 0F, 1F) * Mth.clamp((plan.sheatheClick + 6 - t) / 8F, 0F, 1F);
        if (dark > 0) g.fill(0, 0, w, h, ((int) (255 * 0.3F * dark) << 24) | 0x140A24);
        // 抜刀の閃光（時が止まったような一瞬）
        float df = t - GokuPlan.PREP;
        if (df >= 0 && df < 4) g.fill(0, 0, w, h, ((int) (255 * 0.8F * (1F - df / 4F) * (1F - df / 4F)) << 24) | 0xFFFFFF);
        // 斬った瞬間の小さな閃光
        for (int i = 0; i < plan.stopCount(); i++) {
            float sf = t - plan.segEnd[i];
            if (sf >= 0 && sf < 2) g.fill(0, 0, w, h, ((int) (255 * 0.25F * (1F - sf / 2F)) << 24) | 0xE8D8FF);
        }
        // 雷が迸った瞬間: 真っ白になり、敵の影だけが黒く浮かぶ
        float ft = t - plan.flashTick();
        if (ft >= 0 && ft < GokuPlan.FLASH_LEN) {
            float a = (1F - ft / GokuPlan.FLASH_LEN);
            int al = (int) (255 * Math.min(1F, 1.15F * a));
            g.fill(0, 0, w, h, (al << 24) | 0xFAF6FF);
            if (a > 0.35F) silhouettes(g, plan, w, h, event.getPartialTick());
        }
        // 納刀の「カチン」
        float cf = t - plan.sheatheClick;
        if (cf >= 0 && cf < 4) g.fill(0, 0, w, h, ((int) (255 * 0.6F * (1F - cf / 4F)) << 24) | 0xF2E6FF);
        int bar = Math.round(h * 0.11F * Math.min(in, out));
        if (bar <= 0) return;
        event.getGuiGraphics().fill(0, 0, w, bar, 0xFF000000);
        event.getGuiGraphics().fill(0, h - bar, w, h, 0xFF000000);
    }


    // ------------------------------------------------------------------ 雷雲・抜刀・斬撃・刀の雷・かけら・地割れ・納刀

    private static void renderExtra(Minecraft mc, Cast c, float t, Vec3 cam, PoseStack ps, VertexConsumer vc, MultiBufferSource.BufferSource buf) {
        vc = buf.getBuffer(RenderType.lightning());
        GokuPlan plan = c.plan;
        long seed = (long) (t * 0.75F) * 31L + c.casterId;
        // 1. 頭上に雷雲の渦が集まる
        float cloud = Mth.clamp(t / 6F, 0F, 1F) * Mth.clamp((GokuPlan.PREP + 10 - t) / 6F, 0F, 1F);
        Vec3 sky = plan.start.add(0, 9, 0);
        if (cloud > 0) {
            VertexConsumer dq = buf.getBuffer(RenderType.debugQuads());
            for (int layer = 0; layer < 4; layer++) {
                float r = (2.5F + layer * 1.6F) * (0.6F + 0.4F * cloud);
                float rot = t * (0.06F - layer * 0.012F);
                disk(ps, dq, sky.add(0, layer * 0.25, 0), cam, r, rot, 0.16F, 0.08F, 0.26F, 0.5F * cloud);
            }
            vc = buf.getBuffer(RenderType.lightning()); // 別の描き方を挟んだので取り直す
            for (int k = 0; k < 3; k++) {
                double a = seed * 0.37 + k * 2.1;
                Vec3 p0 = sky.add(Math.cos(a) * 1.5, 0.1, Math.sin(a) * 1.5), p1 = sky.add(Math.cos(a + 1.4) * 4.5, 0.2, Math.sin(a + 1.4) * 4.5);
                RaijuFx.glowBolt(ps.last(), vc, p0.subtract(cam), p1.subtract(cam), seed + k, 0.04F, 6, 0.5F, 0.6F * cloud);
            }
        }
        // 踏み込みの「ドン」: 渦の中心から雷が落ちる
        float db = t - GokuPlan.PREP;
        if (db >= 0 && db < 4) {
            float a = 1F - db / 4F;
            RaijuFx.glowBolt(ps.last(), vc, sky.subtract(cam), plan.start.add(0, 0.2, 0).subtract(cam), seed + 7, 0.25F * a, 14, 1.2F, a * 1.4F);
            // 2. 抜刀の軌跡（体の前の三日月）
            Vec3 f = plan.facing(GokuPlan.PREP);
            arc(ps, vc, cam, plan.start.add(0, 1.0, 0).add(f.scale(0.8)), f, new Vec3(-f.z, 0, f.x), 1.7F, a, seed);
        }
        // 4. 斬るたびに雷の球が弾け、衝撃波の輪が広がる
        for (int i = 0; i < plan.stopCount(); i++) {
            float u = t - plan.segEnd[i];
            if (u < 0 || u > 6) continue;
            float a = 1F - u / 6F;
            Vec3 at = plan.stops[i].add(plan.facing(plan.segEnd[i] - 0.5F).scale(0.9)).add(0, 1.0, 0);
            RaijuFx.orb(ps.last(), vc, at.subtract(cam), 0.6F + u * 0.25F, seed + i, a);
            ps.pushPose();
            ps.translate(at.x - cam.x, plan.stops[i].y + 0.1 - cam.y, at.z - cam.z);
            RaijuFx.ring(ps.last(), vc, 0.8F + u * 0.9F, 0.25F * a, 0F, 0.85F, 0.6F, 1F, a);
            ps.popPose();
        }
        // 5. 串刺しの敵が増えるほど、刀身の雷が太く明るく
        if (t >= GokuPlan.PREP && t < plan.slamEnd + 2) {
            int carried = 0;
            for (int i = 0; i < plan.count(); i++) if (plan.carriable[i] && t >= plan.firstHit[i]) carried++;
            Vec3 f = plan.facing(t);
            Vec3 hand = plan.playerPos(t).add(0, 1.1, 0).add(f.scale(0.5));
            Vec3 tip = hand.add(f.scale(1.4 + carried * 0.25));
            float wdt = 0.03F + carried * 0.025F;
            RaijuFx.glowBolt(ps.last(), vc, hand.subtract(cam), tip.subtract(cam), seed + 3, wdt, 6, 0.08F + carried * 0.04F, 0.6F + carried * 0.08F);
            for (int k = 0; k < carried; k++) {
                Vec3 o = tip.add((Math.sin(seed + k) * 0.8), Math.cos(seed * 1.3 + k) * 0.6, Math.sin(seed * 0.7 + k * 2) * 0.8);
                RaijuFx.glowBolt(ps.last(), vc, tip.subtract(cam), o.subtract(cam), seed + 11L * k, 0.03F, 4, 0.3F, 0.8F);
            }
        }
        // 8. 地割れから雷が噴き上がる
        for (int k = 0; k < GokuPlan.CRACKS; k++) {
            java.util.List<Vec3> pts = plan.crackPoints(k);
            for (int j = 0; j < pts.size(); j++) {
                float u = t - plan.crackTick(k, j);
                if (u < 0 || u > 3) continue;
                float a = 1F - u / 3F;
                Vec3 q = pts.get(j);
                RaijuFx.glowBolt(ps.last(), vc, q.subtract(cam), q.add(0, 2.0 + j * 0.15, 0).subtract(cam), seed + k * 41L + j, 0.08F * a, 5, 0.3F, a);
            }
        }
        // 11. 納刀の「カチン」: 残った敵が一斉に爆ぜる
        float cf = t - plan.sheatheClick;
        if (cf >= 0 && cf < 6) {
            float a = 1F - cf / 6F;
            Minecraft m = Minecraft.getInstance();
            for (int i = 0; i < plan.count(); i++) {
                Entity e = m.level.getEntity(plan.targetIds[i]);
                if (e == null) continue;
                Vec3 mid = e.position().add(0, e.getBbHeight() * 0.5, 0);
                RaijuFx.orb(ps.last(), vc, mid.subtract(cam), 1.0F + cf * 0.3F, seed + i, a);
                for (int k = 0; k < 5; k++) {
                    double ang = k * 1.256 + i;
                    Vec3 o = mid.add(Math.cos(ang) * 2.2, (k % 3 - 1) * 1.0, Math.sin(ang) * 2.2);
                    RaijuFx.glowBolt(ps.last(), vc, mid.subtract(cam), o.subtract(cam), seed + i * 13L + k, 0.06F * a, 6, 0.4F, a);
                }
            }
        }
        // 7. 磁力で浮き上がる岩（ゴツゴツした磁鉄の岩。ひびの中を紫の雷が走る）
        if (t >= plan.upEnd && t < plan.slamEnd) {
            for (int i = 0; i < GokuPlan.DEBRIS; i++) {
                Vec3 p = plan.debrisPos(i, t);
                if (p == null) continue;
                float sz = 0.45F + (i * 5 % 6) * 0.13F; // 半径（だいたい 0.45〜1.1 ブロック）
                int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(mc.level, net.minecraft.core.BlockPos.containing(p));
                float glow = 0.55F + 0.45F * Mth.sin(t * 0.7F + i);
                ps.pushPose();
                ps.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
                ps.mulPose(Axis.YP.rotation(t * 0.08F + i));
                ps.mulPose(Axis.XP.rotation(t * 0.05F + i * 0.7F));
                ps.scale(sz, sz, sz);
                MagnetRocks.render(ps, buf, i, light, glow);
                ps.popPose();
                // かけらと刀を結ぶ磁力の線
                if (t < plan.hangEnd && (i + (int) t) % 3 == 0) {
                    vc = buf.getBuffer(RenderType.lightning());
                    Vec3 blade = plan.top().add(0, 2.4, 0);
                    RaijuFx.bolt(ps.last(), vc, p.subtract(cam), blade.subtract(cam), seed + i, 0.012F, 6, 0.15F, 0.6F, 0.75F, 1F, 0.5F);
                }
            }
        }
    }

    /** 平たい円盤（雷雲の層） */
    private static void disk(PoseStack ps, VertexConsumer vc, Vec3 c, Vec3 cam, float r, float rot, float cr, float cg, float cb, float al) {
        org.joml.Matrix4f m = ps.last().pose();
        int n = 20;
        for (int i = 0; i < n; i++) {
            double a0 = rot + i / (double) n * Math.PI * 2, a1 = rot + (i + 1) / (double) n * Math.PI * 2;
            // 渦らしく、外へ行くほど薄く・少しずつ欠ける
            float gap = (i % 5 == 0) ? 0.4F : 1F;
            float x = (float) (c.x - cam.x), y = (float) (c.y - cam.y), z = (float) (c.z - cam.z);
            vc.vertex(m, x, y, z).color(cr, cg, cb, al * gap).endVertex();
            vc.vertex(m, x, y, z).color(cr, cg, cb, al * gap).endVertex();
            vc.vertex(m, x + (float) (Math.cos(a1) * r), y, z + (float) (Math.sin(a1) * r)).color(cr, cg, cb, 0F).endVertex();
            vc.vertex(m, x + (float) (Math.cos(a0) * r), y, z + (float) (Math.sin(a0) * r)).color(cr, cg, cb, 0F).endVertex();
        }
    }

    /** 三日月形の光の弧 */
    private static void arc(PoseStack ps, VertexConsumer vc, Vec3 cam, Vec3 c, Vec3 ax, Vec3 ay, float rad, float al, long seed) {
        Vec3 prev = null;
        for (int j = 0; j <= 14; j++) {
            double ang = -1.3 + 2.6 * j / 14.0;
            Vec3 q = c.add(ay.scale(Math.sin(ang) * rad)).add(ax.scale(Math.cos(ang) * rad * 0.5)).add(0, Math.sin(ang) * 0.4, 0);
            if (prev != null) {
                float mid = 1F - Math.abs(j - 7) / 7F;
                RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), seed + j, 0.03F + 0.1F * mid, 1, 0F, 1F, 0.95F, 1F, al);
                RaijuFx.bolt(ps.last(), vc, prev.subtract(cam), q.subtract(cam), seed + j, 0.14F + 0.2F * mid, 1, 0F, 0.7F, 0.4F, 1F, al * 0.45F);
            }
            prev = q;
        }
    }

    // ------------------------------------------------------------------ 9. 真っ白の中に、敵の影だけを黒く

    private static void silhouettes(net.minecraft.client.gui.GuiGraphics g, GokuPlan plan, int w, int h, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || cam == null) return;
        Vec3 camPos = cam.getEyePosition(partial);
        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
        Vec3 fwd = new Vec3(-Math.sin(yr) * Math.cos(pr), -Math.sin(pr), Math.cos(yr) * Math.cos(pr));
        Vec3 right = new Vec3(-Math.cos(yr), 0, -Math.sin(yr));
        Vec3 up = right.cross(fwd);
        double tanHalf = Math.tan(Math.toRadians(fov) / 2);
        java.util.Set<Integer> ids = new java.util.HashSet<>();
        for (int id : plan.targetIds) ids.add(id);
        java.util.List<net.minecraft.world.entity.LivingEntity> list = new java.util.ArrayList<>();
        for (int id : ids) if (mc.level.getEntity(id) instanceof net.minecraft.world.entity.LivingEntity le) list.add(le);
        if (mc.level.getEntity(camCast.casterId) instanceof net.minecraft.world.entity.LivingEntity me) list.add(me);
        RenderSystem.setShaderColor(0F, 0F, 0F, 1F);
        for (net.minecraft.world.entity.LivingEntity e : list) {
            Vec3 feet = e.getPosition(partial);
            Vec3 v = feet.subtract(camPos);
            double z = v.dot(fwd);
            if (z < 0.5) continue;
            double sx = w / 2.0 + (v.dot(right) / z) / tanHalf * (h / 2.0);
            double sy = h / 2.0 - (v.dot(up) / z) / tanHalf * (h / 2.0);
            int scale = (int) Math.max(2, (h / 2.0) / (z * tanHalf));
            org.joml.Quaternionf pose = new org.joml.Quaternionf().rotateZ((float) Math.PI).rotateX((float) -pr).rotateY((float) yr);
            try {
                net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventory(g, (int) sx, (int) sy, scale, pose, null, e);
            } catch (Throwable ignored) {
            }
        }
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CASTS.clear();
        camCast = null;
        cam = null;
    }
}
