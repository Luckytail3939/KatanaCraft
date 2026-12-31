package luckytail.katanacraft.entity.charon;

import luckytail.katanacraft.combat.CombatManager;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.registry.ModEntities;
import luckytail.katanacraft.registry.ModParticles;
import luckytail.katanacraft.particle.FxParticleOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * カロン（冥界の川の渡し守。冥海の船着き場の主）。
 * 灰色の長衣の老人。顔は頭巾の闇で、目だけが青白く光る。オールを持ち、死者の魂と冥界の水を操る。
 * <ul>
 *   <li>眠り: 岩屋の奥に立っている。近づくと、オールを掲げて小舟を呼び、乗って戦い始める。</li>
 *   <li>第一形態（小舟に乗る）: 床の上を滑るように動く。死者の手・追尾する髑髏・水牢・骨の突き出し・怨霊のビーム・地面に潜る。</li>
 *   <li>HP半分: 小舟が砕けて地面に降りる。オールに瘴気をまとって刃が青白く光り、腰から蛇の骨のような尾が生える。</li>
 *   <li>第二形態（地上・俊敏）: オールの連撃・尾の薙ぎ払い・尾を地面に刺して下から・壁に尾を刺して張りつき斜めに突進・大髑髏の砲台。</li>
 * </ul>
 * 動きの見た目は {@code CharonGeoModel} が、同期した「技の番号と始まった時刻」から手続きで作る。
 */
public class CharonEntity extends Monster implements software.bernie.geckolib.animatable.GeoEntity {
    // ---- 技（ACTION）
    public static final int A_IDLE = 0, A_SUMMON = 1, A_PALM = 2, A_SKULLS = 3, A_PRISON = 4, A_BONES = 5, A_BEAM = 6, A_DIVE = 7,
            A_TRANSFORM = 8, A_COMBO = 9, A_SWEEP = 10, A_STAB = 11, A_WALL = 12, A_TURRET = 13, A_STAGGER = 14, A_PALMS = 15,
            A_WSTAB = 16, A_OAR = 17;

    // ---- 技ごとの時間（tick）。CharonGeoModel と同じ値を使う
    public static final int SUMMON_T = 60;
    /** 右腕を突き出し、大きな手を一本まっすぐ飛ばす */
    public static final int PALM_FIRE = 15, PALM_T = 40;
    /** 少し屈んで両手を掲げ、背中から無数の手を弧を描いて飛ばす */
    public static final int PALMS_START = 14, PALMS_GAP = 3, PALMS_T = 72;
    public static final int SKULLS_T = 44;
    public static final int PRISON_T = 50;
    public static final int BONES_T = 60;
    public static final int BEAM_CHARGE = 44, BEAM_FIRE = 60, BEAM_T = BEAM_CHARGE + BEAM_FIRE + 16;
    public static final int DIVE_SINK = 20, DIVE_MOVE = 36, DIVE_RISE = 18, DIVE_T = DIVE_SINK + DIVE_MOVE + DIVE_RISE;
    public static final int TRANSFORM_T = 80;
    /** オールの連撃（両手持ち）: 振りかぶって溜め → 振り下ろし・横薙ぎ・突き */
    public static final int COMBO_DASH = 22, COMBO_HIT1 = 36, COMBO_HIT2 = 66, COMBO_HIT3 = 98, COMBO_T = 124;
    public static final int SWEEP_WIND = 16, SWEEP_HIT = 22, SWEEP_T = 40;
    public static final int STAB_DIVE = 12, STAB_GAP = 16, STAB_N = 3, STAB_T = STAB_DIVE + STAB_GAP * STAB_N + 24;
    /** 尾を刺す（CROUCH の間に尾が伸びて刺さる）→ 尾に引かれる（FLY）→ 張りつく（CLING）→ 突っこむ。3連続まで */
    public static final int WALL_CROUCH = 14, WALL_FLY = 16, WALL_CLING = 26, WALL_DIVE_MAX = 22, WALL_T = WALL_CROUCH + WALL_FLY + WALL_CLING + WALL_DIVE_MAX + 40;
    /** 突っこみながら、相手の手前で振りかぶって（UP）、斬る（HIT）。END で振り抜き終わり */
    public static final int SLASH_UP = 6, SLASH_HIT = 10, SLASH_END = 16;
    public static final int WALL_CHAIN = 3;
    /** 張りついてオールを刺し、尾で乱れ突き */
    public static final int WSTAB_PLANT = 16, WSTAB_START = WALL_CROUCH + WALL_FLY + WSTAB_PLANT, WSTAB_N = 8, WSTAB_GAP = 5,
            WSTAB_END = WSTAB_START + WSTAB_N * WSTAB_GAP, WSTAB_T = WSTAB_END + 16;
    public static final double WSTAB_REACH = 26;
    /** 張りついてオールを投げ、オールへ突っこんで取り返す */
    public static final int OAR_THROW = WALL_CROUCH + WALL_FLY + 24, OAR_DASH = OAR_THROW + 36, OAR_DASH_MAX = 24, OAR_T = OAR_DASH + OAR_DASH_MAX + 14;
    public static final int TURRET_T = 40;
    public static final int STAGGER_T = 26;
    public static final int DEATH_TICKS = 60;

    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(CharonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(CharonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACT_T0 = SynchedEntityData.defineId(CharonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(CharonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> AIM_YAW = SynchedEntityData.defineId(CharonEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> AIM_PITCH = SynchedEntityData.defineId(CharonEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Vector3f> WALL = SynchedEntityData.defineId(CharonEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Boolean> OAR_OUT = SynchedEntityData.defineId(CharonEntity.class, EntityDataSerializers.BOOLEAN);
    /** 張りつく時に足をつける所と、その面の向き（外向き） */
    private static final EntityDataAccessor<Vector3f> FOOT = SynchedEntityData.defineId(CharonEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> FOOT_N = SynchedEntityData.defineId(CharonEntity.class, EntityDataSerializers.VECTOR3);
    /** 突っこみの斬りを始めた時刻（ゲーム時刻） */
    private static final EntityDataAccessor<Integer> SLASH_T = SynchedEntityData.defineId(CharonEntity.class, EntityDataSerializers.INT);

    private final ServerBossEvent bossEvent = new ServerBossEvent(Component.translatable("entity.katanacraft.charon"), BossEvent.BossBarColor.BLUE,
            BossEvent.BossBarOverlay.NOTCHED_10);
    private final software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache geoCache =
            software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    @Nullable
    private BlockPos home;
    private int cooldown = 40;
    private int lastAction = -1;
    private Vec3 diveTo = Vec3.ZERO, wallFrom = Vec3.ZERO, diveDir = Vec3.ZERO, diveStart = Vec3.ZERO;
    private double diveMax = 12;
    private final Set<Integer> hitOnce = new HashSet<>();
    private final Vec3[] stabAt = new Vec3[STAB_N];
    private double strafe = 1;
    /** ビームの薙ぎ払い（片側の角度: 第一形態・第二形態） */
    private static final float[] SWEEP_HALF = {55F, 70F};
    private float sweepCenter;
    private int sweepDir = 1;
    /** 潜って出直すのを続けすぎないように */
    private int rescueCool;
    /** 尾を刺してぶら下がる所 */
    private Vec3 clingPos = Vec3.ZERO;
    /** 壁からの突っこみの何回目か */
    private int wallChain = 1;
    /** 突っこみで、斬りを始めた／着いた経過時間（まだなら -1） */
    private int slashE = -1, landE = -1;

    public CharonEntity(EntityType<? extends CharonEntity> type, Level level) {
        super(type, level);
        this.xpReward = 400;
        this.setMaxUpStep(1.2F);
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 700.0)
                .add(Attributes.ARMOR, 10.0)
                .add(Attributes.ARMOR_TOUGHNESS, 4.0)
                .add(Attributes.ATTACK_DAMAGE, 9.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(PHASE, 0);
        entityData.define(ACTION, A_IDLE);
        entityData.define(ACT_T0, 0);
        entityData.define(TARGET, -1);
        entityData.define(AIM_YAW, 0F);
        entityData.define(AIM_PITCH, 0F);
        entityData.define(WALL, new Vector3f());
        entityData.define(OAR_OUT, false);
        entityData.define(FOOT, new Vector3f());
        entityData.define(FOOT_N, new Vector3f(0, 1, 0));
        entityData.define(SLASH_T, -1000);
    }

    @Override
    public void registerControllers(software.bernie.geckolib.core.animation.AnimatableManager.ControllerRegistrar controllers) {
        // 動きは CharonGeoModel が手続きで作る
    }

    @Override
    public software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    // ================================================================== 見た目のための値（クライアントでも使う）

    public int getPhase() {
        return entityData.get(PHASE);
    }

    public int action() {
        return entityData.get(ACTION);
    }

    /** 技が始まってからの時間（partial 込み） */
    public float actionTime(float partial) {
        return (float) (level().getGameTime() - entityData.get(ACT_T0)) + partial;
    }

    public float aimYaw() {
        return entityData.get(AIM_YAW);
    }

    public float aimPitch() {
        return entityData.get(AIM_PITCH);
    }

    public Vec3 wallPoint() {
        Vector3f v = entityData.get(WALL);
        return new Vec3(v.x, v.y, v.z);
    }

    public Vec3 footPoint() {
        Vector3f v = entityData.get(FOOT);
        return new Vec3(v.x, v.y, v.z);
    }

    public Vec3 footNormal() {
        Vector3f v = entityData.get(FOOT_N);
        return new Vec3(v.x, v.y, v.z);
    }

    /** 突っこみの斬りを始めてからの時間（始めていなければ -1） */
    public float slashAge(float partial) {
        int s = entityData.get(SLASH_T);
        if (s < entityData.get(ACT_T0)) return -1;
        return (float) (level().getGameTime() - s) + partial;
    }

    /** オールを投げて手もとにない */
    public boolean oarOut() {
        return entityData.get(OAR_OUT);
    }

    @Nullable
    public LivingEntity syncedTarget() {
        int id = entityData.get(TARGET);
        return id >= 0 && level().getEntity(id) instanceof LivingEntity le ? le : null;
    }

    /** 小舟に乗っているか */
    public boolean onBoat() {
        return getPhase() == 1 || (getPhase() == 2 && action() == A_TRANSFORM && actionTime(0) < 6);
    }

    /** 地面に潜っている深さ（0..1） */
    public float sink(float partial) {
        if (action() != A_DIVE) return 0;
        float e = actionTime(partial);
        if (e < DIVE_SINK) return e / DIVE_SINK;
        if (e < DIVE_SINK + DIVE_MOVE) return 1;
        return Mth.clamp(1 - (e - DIVE_SINK - DIVE_MOVE) / DIVE_RISE, 0, 1);
    }

    /** ビームの出口（胸の前・オールの先のあたり）とその向き */
    public Vec3 beamOrigin(float partial) {
        Vec3 p = getPosition(partial);
        float yaw = aimYaw() * Mth.DEG_TO_RAD;
        Vec3 f = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        return p.add(f.scale(1.6)).add(0, onBoat() ? 2.6 : 2.3, 0);
    }

    public Vec3 beamDir() {
        float yaw = aimYaw() * Mth.DEG_TO_RAD, pitch = aimPitch() * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
    }

    /** ビームが出ているか（溜めの後） */
    public boolean beamFiring(float partial) {
        if (action() != A_BEAM) return false;
        float e = actionTime(partial);
        return e >= BEAM_CHARGE && e < BEAM_CHARGE + BEAM_FIRE;
    }

    // ================================================================== 動き

    /** 張りつく・突っこむ間は、自分の大きな骨をすり抜ける（引っかからない） */
    @Override
    public boolean canCollideWith(net.minecraft.world.entity.Entity o) {
        if (o instanceof CharonBoneSeg) {
            int a = action();
            if (a == A_WALL || a == A_WSTAB || a == A_OAR || a == A_DIVE || a == A_COMBO) return false;
        }
        return super.canCollideWith(o);
    }

    @Override
    public boolean isNoGravity() {
        int a = action();
        float e = actionTime(0);
        if (a == A_WSTAB) return e >= WALL_CROUCH && e < WSTAB_END;
        if (a == A_OAR) return e >= WALL_CROUCH && e < OAR_DASH + OAR_DASH_MAX;
        return getPhase() <= 1 || a == A_DIVE || (a == A_WALL && e >= WALL_CROUCH && e < WALL_CROUCH + WALL_FLY + WALL_CLING);
    }

    @Override
    public boolean causeFallDamage(float dist, float mult, DamageSource src) {
        return false;
    }

    @Override
    public MobType getMobType() {
        return MobType.UNDEAD;
    }

    @Override
    public boolean removeWhenFarAway(double d) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    // ---- 歩き（描画用。実際に進んだ距離から、脚の運びの位相を進める。足がすべらないように）
    private float gait, gaitO, gaitAmt, gaitAmtO;

    /** 脚の運びの位相（ラジアン。2π で左右1歩ずつ） */
    public float gait(float partial) {
        return Mth.lerp(partial, gaitO, gait);
    }

    /** 歩きの強さ（0 = 止まっている, 1 = 走っている） */
    public float gaitAmount(float partial) {
        return Mth.lerp(partial, gaitAmtO, gaitAmt);
    }

    /** 足運びの速さ（1 = 足がすべらない速さ。小さいほどゆったり大股に見える） */
    public static final float GAIT_CADENCE = 0.58F;

    /** 太ももの振り幅（ラジアン）: ゆっくりなら小さく、走ると大きく */
    public static float gaitSwing(float amt) {
        return 0.32F + 0.34F * amt;
    }

    private void updateGait() {
        gaitO = gait;
        gaitAmtO = gaitAmt;
        double dx = getX() - xo, dz = getZ() - zo;
        double d = Math.sqrt(dx * dx + dz * dz);
        int a = action();
        boolean walking = getPhase() >= 2 && !onBoat() && onGround() && a != A_WALL && a != A_WSTAB && a != A_OAR && a != A_DIVE && d > 0.01;
        float want = walking ? (float) Math.min(1.0, d / 0.32) : 0F;
        gaitAmt += (want - gaitAmt) * (want > gaitAmt ? 0.35F : 0.2F);
        if (walking) {
            // 1歩の長さ ≈ 2 × 脚の長さ(1.125) × sin(振り幅)。2歩で 2π
            // ゆったり見せるため、実際の歩幅より遅い足運びにする（体の速さはそのまま）
            double step = 2 * 1.125 * Math.sin(gaitSwing(gaitAmt)) + 0.15;
            float before = gait;
            gait += (float) (d / (2 * step) * Mth.TWO_PI * GAIT_CADENCE);
            // 足が着いた（脚がいちばん前に出た）所に、魂の足あと
            if (Math.floor((gait - Mth.HALF_PI) / Mth.PI) != Math.floor((before - Mth.HALF_PI) / Mth.PI) && gaitAmt > 0.25F) footstep(Mth.sin(gait) > 0);
        } else if (gaitAmt < 0.05F) {
            // 止まったら、足をそろえる所（位相 0 か π）へ寄せる
            float target = Math.round(gait / Mth.PI) * Mth.PI;
            gait += (target - gait) * 0.25F;
        }
    }

    private void footstep(boolean right) {
        var r = level().random;
        Vec3 f = Vec3.directionFromRotation(0, yBodyRot), side = new Vec3(-f.z, 0, f.x);
        Vec3 p = position().add(f.scale(0.5)).add(side.scale(right ? -0.18 : 0.18)).add(0, 0.05, 0);
        level().addParticle(mist(DEEP, 0.9F, 16), p.x, p.y, p.z, 0, 0.01, 0);
        for (int i = 0; i < 3; i++)
            level().addParticle(glow(SOUL, 0.12F + r.nextFloat() * 0.1F, 10 + r.nextInt(8)), p.x + r.nextGaussian() * 0.15, p.y, p.z + r.nextGaussian() * 0.15,
                    r.nextGaussian() * 0.02, 0.03 + r.nextFloat() * 0.03, r.nextGaussian() * 0.02);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            // 体の向きは、同期した向きにそろえる（歩きの自動の向きに引っぱられないように）
            yBodyRot = getYRot();
            updateGait();
            clientFx();
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        if (home == null) home = blockPosition();
        LivingEntity t = pickTarget();
        entityData.set(TARGET, t == null ? -1 : t.getId());
        bossEvent.setProgress(getHealth() / getMaxHealth());
        updateBossBar();
        int phase = getPhase();
        if (phase == 0) {
            dormant(t);
            return;
        }
        if (t != null) {
            double dx = t.getX() - getX(), dz = t.getZ() - getZ();
            float want = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90F;
            if (canTurn()) {
                setYRot(Mth.rotLerp(0.25F, getYRot(), want));
                yBodyRot = getYRot();
                yHeadRot = getYRot();
            }
        }
        // HP半分で形が変わる
        if (phase == 1 && getHealth() <= getMaxHealth() * 0.5F && action() != A_DIVE) {
            begin(A_TRANSFORM);
            entityData.set(PHASE, 2);
        }
        runAction(sl, t);
        // 投げたオールが手もとに戻らないまま技が変わったら、手もとへ戻す
        if (oarOut() && action() != A_OAR) {
            if (thrown != null) thrown.discard();
            thrown = null;
            entityData.set(OAR_OUT, false);
        }
        if (phase == 1) glide(t);
        else if (action() == A_IDLE || action() == A_COMBO && actionTime(0) < COMBO_DASH) walk(t);
        // 壁に埋まった・（第二形態で）水に落ちた時は、潜って地面へ出直す
        if (rescueCool > 0) rescueCool--;
        if (phase == 2 && rescueCool == 0 && action() != A_DIVE && action() != A_TRANSFORM && !clinging() && (isInWall() || isInWater())) {
            Vec3 to = t != null ? diveSpot(t) : homeSpot();
            log("rescue (" + (isInWall() ? "in wall" : "in water") + ") -> " + fmt(to));
            setPos(to.x, to.y, to.z);
            setDeltaMovement(Vec3.ZERO);
            rescueCool = 60;
            endAction(10);
        }
        // 相手から離れすぎたら、潜って近くへ出る
        if (t != null && phase >= 1 && rescueCool == 0 && action() == A_IDLE && distanceToSqr(t) > 28 * 28) {
            diveTo = diveSpot(t);
            rescueCool = 120;
            log("too far from target -> dive to " + fmt(diveTo));
            begin(A_DIVE);
        }
        // 家から離れすぎたら、潜って戻る
        if (home != null && rescueCool == 0 && action() == A_IDLE && distanceToSqr(Vec3.atCenterOf(home)) > 48 * 48) {
            rescueCool = 120;
            log("too far from home -> dive home");
            diveTo = Vec3.atBottomCenterOf(home);
            begin(A_DIVE);
        }
    }

    private boolean canTurn() {
        int a = action();
        if (a == A_WALL || a == A_WSTAB || a == A_OAR) return actionTime(0) < WALL_CROUCH;
        if (a == A_COMBO) return actionTime(0) < COMBO_HIT3 - 6;
        return a != A_SWEEP && a != A_DIVE && a != A_STAGGER;
    }

    @Nullable
    private LivingEntity pickTarget() {
        LivingEntity cur = getTarget();
        if (cur != null && cur.isAlive() && !(cur instanceof Player p && (p.isCreative() || p.isSpectator())) && distanceToSqr(cur) < 56 * 56) return cur;
        Player best = null;
        double bd = 40 * 40;
        for (Player p : level().players()) {
            if (p.isCreative() || p.isSpectator() || !p.isAlive()) continue;
            double d = distanceToSqr(p);
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        setTarget(best);
        return best;
    }

    private void updateBossBar() {
        if (getPhase() == 0 || !isAlive()) {
            bossEvent.removeAllPlayers();
            return;
        }
        Set<ServerPlayer> want = new HashSet<>();
        for (ServerPlayer sp : ((ServerLevel) level()).players()) if (sp.distanceToSqr(this) < 64 * 64) want.add(sp);
        for (ServerPlayer sp : new ArrayList<>(bossEvent.getPlayers())) if (!want.contains(sp)) bossEvent.removePlayer(sp);
        for (ServerPlayer sp : want) bossEvent.addPlayer(sp);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer p) {
        super.stopSeenByPlayer(p);
        bossEvent.removePlayer(p);
    }

    /** 岩屋の奥で眠っている。近づくと目を覚まし、小舟を呼ぶ */
    private void dormant(@Nullable LivingEntity t) {
        setDeltaMovement(0, getDeltaMovement().y, 0);
        if (action() == A_SUMMON) {
            runAction((ServerLevel) level(), t);
            return;
        }
        if (t != null && distanceToSqr(t) < 18 * 18 && hasLineOfSight(t)) {
            begin(A_SUMMON);
            playSound(SoundEvents.SOUL_ESCAPE, 3F, 0.5F);
        }
    }

    /** 第一形態: 小舟で床（か水）の上を滑る。相手とほどよい間をとって、ゆっくり回りこむ */
    private void glide(@Nullable LivingEntity t) {
        if (action() == A_DIVE) return;
        double floor = floorBelow(position());
        Vec3 want = position();
        if (t != null && (action() == A_IDLE || action() == A_SKULLS || action() == A_PALMS)) {
            Vec3 away = position().subtract(t.position()).multiply(1, 0, 1);
            if (away.lengthSqr() < 1e-3) away = new Vec3(1, 0, 0);
            away = away.normalize();
            if (random.nextInt(120) == 0) strafe = -strafe;
            Vec3 side = new Vec3(-away.z, 0, away.x).scale(strafe * 3);
            want = t.position().add(away.scale(9.5)).add(side);
        }
        Vec3 d = want.subtract(position()).multiply(1, 0, 1);
        double len = d.length();
        Vec3 v = len > 0.4 ? d.scale(Math.min(0.22, len * 0.08) / len) : Vec3.ZERO;
        double vy = (floor + 0.35 - getY()) * 0.25;
        Vec3 cur = getDeltaMovement();
        setDeltaMovement(cur.x * 0.6 + v.x * 0.4, vy, cur.z * 0.6 + v.z * 0.4);
    }

    /** 第二形態: 地面を素早く歩いて詰める */
    private void walk(@Nullable LivingEntity t) {
        if (t == null) return;
        Vec3 d = t.position().subtract(position()).multiply(1, 0, 1);
        double len = d.length();
        double keep = action() == A_COMBO ? 2.4 : 5.0;
        if (len > keep) {
            Vec3 v = d.scale(0.44 / len);
            setDeltaMovement(v.x, getDeltaMovement().y, v.z);
            if (horizontalCollision && onGround()) jumpFromGround();
        } else {
            setDeltaMovement(getDeltaMovement().multiply(0.5, 1, 0.5));
        }
    }

    /** 下の床（水面も床とみなす）の高さ */
    private double floorBelow(Vec3 p) {
        BlockHitResult bh = level().clip(new ClipContext(p.add(0, 1.5, 0), p.add(0, -10, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
        return bh.getType() == HitResult.Type.MISS ? p.y : bh.getLocation().y;
    }

    // ================================================================== 技の選び方

    private void begin(int a) {
        if (a != A_IDLE) log("begin action " + a);
        entityData.set(ACTION, a);
        entityData.set(ACT_T0, (int) level().getGameTime());
        hitOnce.clear();
        slashE = -1;
        landE = -1;
        if (a == A_WALL || a == A_WSTAB || a == A_OAR) initCling(getTarget());
        if (a != A_IDLE) lastAction = a;
    }

    private int elapsed() {
        return (int) (level().getGameTime() - entityData.get(ACT_T0));
    }

    private void endAction(int cool) {
        begin(A_IDLE);
        cooldown = cool;
    }

    private void choose(@Nullable LivingEntity t) {
        if (t == null) return;
        if (--cooldown > 0) return;
        double d = distanceTo(t);
        List<Integer> pool = new ArrayList<>();
        if (getPhase() == 1) {
            add(pool, A_PALM, 2);
            add(pool, A_PALMS, d < 18 ? 2 : 1);
            add(pool, A_SKULLS, 2);
            add(pool, A_PRISON, d < 20 ? 2 : 0);
            add(pool, A_BONES, 2);
            add(pool, A_BEAM, d > 6 ? 2 : 1);
            add(pool, A_DIVE, d < 5 ? 3 : 1);
        } else {
            boolean bone = giantBone(t) != null;
            add(pool, A_COMBO, d < 12 ? 5 : 3);
            add(pool, A_WALL, bone ? 6 : 4);
            add(pool, A_WSTAB, bone ? 4 : 3);
            add(pool, A_OAR, bone ? 4 : 3);
            add(pool, A_SWEEP, d < 6 ? 3 : 0);
            add(pool, A_STAB, 2);
            add(pool, A_BONES, bone ? 1 : 3);
            add(pool, A_TURRET, turrets() < 2 ? 1 : 0);
            add(pool, A_PALM, 1);
            add(pool, A_PALMS, 1);
            add(pool, A_SKULLS, 1);
        }
        pool.removeIf(a -> a == lastAction && random.nextInt(3) != 0);
        if (pool.isEmpty()) return;
        int a = pool.get(random.nextInt(pool.size()));
        if (a == A_DIVE) diveTo = diveSpot(t);
        if (a == A_WALL) wallChain = 1;
        begin(a);
    }

    private static void add(List<Integer> pool, int a, int w) {
        for (int i = 0; i < w; i++) pool.add(a);
    }

    private int turrets() {
        return level().getEntitiesOfClass(CharonTurret.class, getBoundingBox().inflate(48), e -> e.isAlive()).size();
    }

    // ================================================================== 技

    private void runAction(ServerLevel sl, @Nullable LivingEntity t) {
        int e = elapsed();
        switch (action()) {
            case A_IDLE -> {
                // 技を選んだら、その tick のうちに始める（技の最初の tick = e 0 の処理がとばされないように）
                choose(t);
                if (action() != A_IDLE) runAction(sl, t);
            }
            case A_SUMMON -> summon(sl, e);
            case A_PALM -> palm(sl, t, e);
            case A_PALMS -> palms(sl, t, e);
            case A_SKULLS -> skulls(sl, t, e);
            case A_PRISON -> prison(sl, t, e);
            case A_BONES -> bones(sl, t, e);
            case A_BEAM -> beam(sl, t, e);
            case A_DIVE -> dive(sl, t, e);
            case A_TRANSFORM -> transform(sl, e);
            case A_COMBO -> combo(sl, t, e);
            case A_SWEEP -> sweep(sl, t, e);
            case A_STAB -> stab(sl, t, e);
            case A_WALL -> wall(sl, t, e);
            case A_WSTAB -> wallStab(sl, t, e);
            case A_OAR -> oarThrow(sl, t, e);
            case A_TURRET -> turret(sl, t, e);
            case A_STAGGER -> {
                if (e >= STAGGER_T) endAction(16);
            }
            default -> endAction(20);
        }
    }

    /** 目を覚ます: オールを掲げ、水の中から小舟を呼ぶ */
    private void summon(ServerLevel sl, int e) {
        if (e == 10) playSound(SoundEvents.BELL_RESONATE, 3F, 0.5F);
        if (e >= 16 && e < 46 && e % 2 == 0) {
            sl.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.2, getZ(), 30, 2.2, 0.2, 2.2, 0.3);
            sl.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.4, getZ(), 6, 1.8, 0.3, 1.8, 0.02);
        }
        if (e == 30) {
            playSound(SoundEvents.GENERIC_SPLASH, 3F, 0.5F);
            sl.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY() + 0.5, getZ(), 20, 2.2, 0.3, 2.2, 0.03);
        }
        if (e == 34) entityData.set(PHASE, 1);
        if (e >= SUMMON_T) endAction(20);
    }

    /** 前（向いている方）と右 */
    private Vec3 fwd() {
        return Vec3.directionFromRotation(0, getYRot());
    }

    /** 右腕を突き出し、開いた大きな手を一本まっすぐ飛ばす（張り手） */
    private void palm(ServerLevel sl, @Nullable LivingEntity t, int e) {
        if (e == 4) playSound(SoundEvents.SOUL_ESCAPE, 2F, 0.5F);
        if (e == PALM_FIRE) {
            Vec3 f = fwd();
            Vec3 from = position().add(f.scale(1.6)).add(0, onBoat() ? 2.4 : 2.1, 0);
            Vec3 aim = t == null ? from.add(f) : t.position().add(t.getDeltaMovement().multiply(8, 0, 8)).add(0, t.getBbHeight() * 0.5, 0);
            CharonPalm p = new CharonPalm(ModEntities.CHARON_PALM.get(), sl);
            p.straight(this, t, aim, getPhase() == 2 ? 1.3 : 1.1, 26);
            sl.addFreshEntity(p);
            playSound(SoundEvents.WARDEN_ATTACK_IMPACT, 2F, 0.7F);
            sl.sendParticles(ParticleTypes.SCULK_SOUL, from.x, from.y, from.z, 14, 0.4, 0.4, 0.4, 0.06);
        }
        if (e >= PALM_T) endAction(getPhase() == 2 ? 10 : 16);
    }

    /** 少し屈んで両手を掲げ、背中から無数の手を弧を描いて飛ばす */
    private void palms(ServerLevel sl, @Nullable LivingEntity t, int e) {
        if (e == 2) playSound(SoundEvents.SCULK_SHRIEKER_SHRIEK, 2F, 0.7F);
        int n = getPhase() == 2 ? 16 : 12;
        int k = e - PALMS_START;
        if (t != null && k >= 0 && k % PALMS_GAP == 0 && k / PALMS_GAP < n) {
            int i = k / PALMS_GAP;
            Vec3 f = fwd(), side = new Vec3(-f.z, 0, f.x);
            double sx = (i % 2 == 0 ? -1 : 1) * (1.0 + random.nextDouble() * 1.2);
            // 背中から出て、横・上へふくらんで、相手のいる所へ
            Vec3 from = position().subtract(f.scale(0.7)).add(side.scale(sx * 0.7)).add(0, (onBoat() ? 3.0 : 2.7) + random.nextDouble() * 0.8, 0);
            Vec3 to = t.position().add(t.getDeltaMovement().multiply(6, 0, 6)).add(random.nextGaussian() * 1.1, t.getBbHeight() * 0.5 + random.nextGaussian() * 0.4, random.nextGaussian() * 1.1);
            double dist = from.distanceTo(to);
            Vec3 mid = from.lerp(to, 0.45);
            Vec3 ctrl = mid.add(side.scale(sx * (3 + dist * 0.35))).add(0, 3 + random.nextDouble() * 4 + dist * 0.15, 0);
            CharonPalm p = new CharonPalm(ModEntities.CHARON_PALM.get(), sl);
            p.arc(this, sx < 0 ? CharonPalm.FROM_BACK_L : CharonPalm.FROM_BACK_R, ctrl, to, (int) Mth.clamp(dist / 0.85, 14, 40));
            sl.addFreshEntity(p);
            if (i % 3 == 0) playSound(SoundEvents.SOUL_ESCAPE, 1.4F, 0.6F + random.nextFloat() * 0.4F);
        }
        if (e >= PALMS_T) endAction(getPhase() == 2 ? 14 : 22);
    }

    /** 浮かぶ髑髏を呼ぶ（少し漂ってから、追いかけて突っこむ） */
    private void skulls(ServerLevel sl, @Nullable LivingEntity t, int e) {
        if (e == 12) {
            int n = getPhase() == 2 ? 6 : 5;
            for (int i = 0; i < n; i++) {
                CharonSkull s = new CharonSkull(ModEntities.CHARON_SKULL.get(), sl);
                double a = (getYRot() + 90 + (i - (n - 1) / 2.0) * 32) * Mth.DEG_TO_RAD;
                Vec3 at = position().add(Math.cos(a) * 2.6, 3.2 + (i % 2) * 0.8, Math.sin(a) * 2.6);
                s.setup(this, t, at, 18 + i * 5);
                sl.addFreshEntity(s);
                sl.sendParticles(ParticleTypes.SOUL, at.x, at.y, at.z, 8, 0.2, 0.2, 0.2, 0.02);
            }
            playSound(SoundEvents.SOUL_ESCAPE, 2.5F, 0.4F);
        }
        if (e >= SKULLS_T) endAction(18);
    }

    /** 冥界の水の牢: 相手の足もとに渦ができ、間に合わなければ閉じこめる */
    private void prison(ServerLevel sl, @Nullable LivingEntity t, int e) {
        if (e == 8 && t != null) {
            CharonPrison p = new CharonPrison(ModEntities.CHARON_PRISON.get(), sl);
            p.setup(this, t);
            sl.addFreshEntity(p);
            playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 2.5F, 0.6F);
        }
        if (e >= PRISON_T) endAction(10);
    }

    /**
     * 地面から骨を突き出す: 自分から相手へ一列、相手のまわりの広い範囲にばらばらと（第二形態は輪も）。
     * ときどき、乗れるくらい大きくて長い骨も斜めに突き出す（第二形態は2本）。
     */
    private void bones(ServerLevel sl, @Nullable LivingEntity t, int e) {
        if (e == 8 && t != null) {
            Vec3 from = position(), to = t.position();
            Vec3 d = to.subtract(from).multiply(1, 0, 1);
            double len = Math.max(2, d.length());
            Vec3 dir = d.normalize();
            int n = (int) Math.min(18, len / 1.6 + 4);
            for (int i = 1; i <= n; i++) spike(sl, from.add(dir.scale(i * 1.6)), 12 + i * 2, CharonSpike.BONE);
            // 広い範囲にばらばらと（少し間をあけて、遅れて次々に）
            List<Vec3> field = new ArrayList<>();
            int want = getPhase() == 2 ? 22 : 16;
            for (int k = 0; k < want * 4 && field.size() < want; k++) {
                double a = random.nextDouble() * Math.PI * 2, r = 2 + Math.sqrt(random.nextDouble()) * 11;
                Vec3 p = to.add(Math.cos(a) * r, 0, Math.sin(a) * r);
                boolean ok = true;
                for (Vec3 q : field) if (q.distanceToSqr(p) < 2.6 * 2.6) ok = false;
                if (ok) field.add(p);
            }
            for (int k = 0; k < field.size(); k++) spike(sl, field.get(k), 16 + random.nextInt(26), CharonSpike.BONE);
            if (getPhase() == 2) {
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    spike(sl, to.add(Math.cos(a) * 2.6, 0, Math.sin(a) * 2.6), 22, CharonSpike.BONE);
                }
            }
            int giants = getPhase() == 2 ? 3 + random.nextInt(3) : 2 + random.nextInt(2);
            List<Vec3> bases = new ArrayList<>();
            for (int g = 0; g < giants; g++) giant(sl, to, bases);
            playSound(SoundEvents.SKELETON_AMBIENT, 2.5F, 0.4F);
        }
        if (e >= BONES_T) endAction(16);
    }

    /** 乗れるくらい大きな骨を、相手の近くに斜めに突き出す */
    private void giant(ServerLevel sl, Vec3 near, List<Vec3> bases) {
        for (int k = 0; k < 16; k++) {
            double a = random.nextDouble() * Math.PI * 2, r = 4 + random.nextDouble() * 9;
            Vec3 p = near.add(Math.cos(a) * r, 0, Math.sin(a) * r);
            boolean apart = true;
            for (Vec3 q : bases) if (q.distanceToSqr(p) < 5.5 * 5.5) apart = false;
            if (!apart) continue;
            BlockHitResult bh = level().clip(new ClipContext(p.add(0, 4, 0), p.add(0, -8, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (bh.getType() == HitResult.Type.MISS) continue;
            Vec3 base = bh.getLocation();
            // 上が開いていること
            if (!level().getBlockState(BlockPos.containing(base).above(6)).isAir()) continue;
            // 相手のほうへ傾く
            Vec3 lean = near.subtract(base).multiply(1, 0, 1);
            float yaw = (float) (Mth.atan2(lean.z, lean.x) * Mth.RAD_TO_DEG) - 90F + (random.nextFloat() - 0.5F) * 50F;
            CharonGiantBone g = new CharonGiantBone(ModEntities.CHARON_GIANT_BONE.get(), sl);
            g.setup(this, base, yaw, 30 + random.nextFloat() * 15);
            sl.addFreshEntity(g);
            bases.add(p);
            return;
        }
    }

    /** 乗れる大きな骨（相手から 5〜22 ブロック、まだしばらく崩れないもの） */
    @Nullable
    private CharonGiantBone giantBone(@Nullable LivingEntity t) {
        CharonGiantBone best = null;
        double bd = 1e9;
        for (CharonGiantBone g : level().getEntitiesOfClass(CharonGiantBone.class, getBoundingBox().inflate(26), CharonGiantBone::usable)) {
            Vec3 top = g.perch();
            double dt = t == null ? 10 : top.distanceTo(t.position());
            if (dt < 5 || dt > 22) continue;
            double score = distanceToSqr(top);
            if (score < bd) {
                bd = score;
                best = g;
            }
        }
        return best;
    }

    private void spike(ServerLevel sl, Vec3 at, int delay, int variant) {
        double y = floorBelow(at.add(0, 1, 0));
        CharonSpike s = new CharonSpike(ModEntities.CHARON_SPIKE.get(), sl);
        s.setup(this, new Vec3(at.x, y, at.z), delay, variant);
        sl.addFreshEntity(s);
    }

    /** 怨霊を集めて押し固め、ビームを放つ（ゆっくり相手を追う） */
    private void beam(ServerLevel sl, @Nullable LivingEntity t, int e) {
        // 溜めの間は相手を向く。撃つ時は、相手の片側から反対側へ、横に薙ぎ払う
        if (e < BEAM_CHARGE && t != null) {
            Vec3 o = beamOrigin(0);
            Vec3 to = t.position().add(0, t.getBbHeight() * 0.4, 0).subtract(o);
            float wantYaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90F;
            float wantPitch = (float) -(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
            entityData.set(AIM_YAW, approachAngle(aimYaw(), wantYaw, 10F));
            entityData.set(AIM_PITCH, Mth.approach(aimPitch(), wantPitch, 10F));
            if (e == BEAM_CHARGE - 1) {
                // 薙ぎ払う向きと幅を決める
                sweepDir = random.nextBoolean() ? 1 : -1;
                sweepCenter = wantYaw;
                entityData.set(AIM_YAW, wantYaw - sweepDir * SWEEP_HALF[getPhase() == 2 ? 1 : 0]);
            }
            setYRot(aimYaw());
            yBodyRot = getYRot();
        }
        if (e >= BEAM_CHARGE && e < BEAM_CHARGE + BEAM_FIRE) {
            float half = SWEEP_HALF[getPhase() == 2 ? 1 : 0];
            float k = (e - BEAM_CHARGE) / (float) (BEAM_FIRE - 1);
            k = k * k * (3 - 2 * k);
            entityData.set(AIM_YAW, sweepCenter + sweepDir * half * (2 * k - 1));
            setYRot(aimYaw());
            yBodyRot = getYRot();
        }
        if (e == 2) playSound(SoundEvents.SCULK_SHRIEKER_SHRIEK, 2.5F, 0.5F);
        if (e == BEAM_CHARGE) playSound(SoundEvents.WARDEN_SONIC_BOOM, 3F, 0.6F);
        if (e >= BEAM_CHARGE && e < BEAM_CHARGE + BEAM_FIRE) {
            Vec3 o = beamOrigin(0), dir = beamDir();
            Vec3 far = o.add(dir.scale(48));
            BlockHitResult bh = level().clip(new ClipContext(o, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            Vec3 end = bh.getType() == HitResult.Type.MISS ? far : bh.getLocation();
            if (e % 4 == 0) {
                for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(o, end).inflate(1.5), x -> x != this)) {
                    if (le.getBoundingBox().inflate(0.6).clip(o, end).isPresent()) le.hurt(damageSources().indirectMagic(this, this), 5F);
                }
            }
            if (e % 3 == 0) sl.sendParticles(ParticleTypes.SCULK_SOUL, end.x, end.y, end.z, 4, 0.4, 0.4, 0.4, 0.05);
        }
        if (e >= BEAM_T) endAction(24);
    }

    private static float approachAngle(float cur, float want, float max) {
        return cur + Mth.clamp(Mth.wrapDegrees(want - cur), -max, max);
    }

    /** 地面に潜って移動し、別の所から出てくる（潜っている間は攻撃が効かない）。出る時、まわりに骨が突き出る */
    private void dive(ServerLevel sl, @Nullable LivingEntity t, int e) {
        setDeltaMovement(Vec3.ZERO);
        if (e == 0) playSound(SoundEvents.GENERIC_SPLASH, 2.5F, 0.5F);
        if (e < DIVE_SINK && e % 2 == 0) sl.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY() + 0.3, getZ(), 6, 1.0, 0.1, 1.0, 0.02);
        if (e >= DIVE_SINK && e < DIVE_SINK + DIVE_MOVE) {
            if (e == DIVE_SINK && t != null && diveTo.equals(Vec3.ZERO)) diveTo = diveSpot(t);
            double k = 1.0 / Math.max(1, DIVE_SINK + DIVE_MOVE - e);
            Vec3 p = position().add(diveTo.subtract(position()).multiply(k, 0, k));
            setPos(p.x, (e == DIVE_SINK + DIVE_MOVE - 1 ? diveTo.y : floorBelow(p.add(0, 1.5, 0))) + (getPhase() == 1 ? 0.35 : 0), p.z);
            if (e % 2 == 0) sl.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.1, getZ(), 3, 0.6, 0.05, 0.6, 0.01);
        }
        if (e == DIVE_SINK + DIVE_MOVE) {
            playSound(SoundEvents.GENERIC_SPLASH, 2.5F, 0.6F);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4;
                spike(sl, position().add(Math.cos(a) * 3.0, 0, Math.sin(a) * 3.0), 10, CharonSpike.BONE);
            }
        }
        if (e >= DIVE_T) {
            diveTo = Vec3.ZERO;
            endAction(14);
        }
    }

    /** 潜った先: 相手から少し離れた、床のある所 */
    private Vec3 diveSpot(LivingEntity t) {
        for (int k = 0; k < 24; k++) {
            double a = random.nextDouble() * Math.PI * 2, r = (getPhase() == 1 ? 8 + random.nextDouble() * 4 : 5 + random.nextDouble() * 3) * (k < 12 ? 1 : 0.5);
            Vec3 p = t.position().add(Math.cos(a) * r, 0, Math.sin(a) * r);
            if (home != null && p.distanceToSqr(Vec3.atCenterOf(home)) > 40 * 40) continue;
            ClipContext.Fluid fl = getPhase() == 1 ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE;
            BlockHitResult bh = level().clip(new ClipContext(p.add(0, 2, 0), p.add(0, -6, 0), ClipContext.Block.COLLIDER, fl, this));
            if (bh.getType() == HitResult.Type.MISS) continue;
            if (getPhase() == 2 && !level().getFluidState(BlockPos.containing(bh.getLocation()).above()).isEmpty()) continue;   // 水の底はだめ
            if (level().noCollision(this, getBoundingBox().move(bh.getLocation().subtract(position())).move(0, 0.2, 0)))
                return bh.getLocation();
        }
        return homeSpot();
    }

    /** HP半分: 小舟が砕けて地面に降りる。オールに瘴気がまとわり、腰から骨の尾が生える */
    private void transform(ServerLevel sl, int e) {
        setDeltaMovement(getDeltaMovement().multiply(0, 1, 0));
        if (e == 0) {
            playSound(SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, 3F, 0.5F);
            playSound(SoundEvents.WOOD_BREAK, 3F, 0.6F);
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DARK_OAK_PLANKS.defaultBlockState()), getX(), getY() + 0.5, getZ(), 160, 2.2, 0.5, 2.2, 0.3);
            sl.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.3, getZ(), 80, 2.5, 0.2, 2.5, 0.3);
        }
        if (e == 24) {
            playSound(SoundEvents.WITHER_SPAWN, 2.5F, 0.6F);
            // 尾が生える: 足もとから魂の衝撃波、立ちのぼる瘴気の柱
            impact(sl, position(), new Vec3(0, 1, 0), 2.2F);
            shockRing(sl, position().add(0, 0.3, 0), new Vec3(0, 1, 0), 40, 0.9, glow(SOUL, 0.5F, 16));
        }
        if (e >= 24 && e < 60) {
            for (int i = 0; i < 3; i++) {
                double a = random.nextDouble() * Math.PI * 2, r = 0.6 + random.nextDouble() * 1.4;
                for (int k = 0; k < 4; k++)
                    sl.sendParticles(cinder(random), getX() + Math.cos(a) * r, getY() + 0.2 + random.nextDouble() * 0.5, getZ() + Math.sin(a) * r, 0,
                            random.nextGaussian() * 0.15, 1, random.nextGaussian() * 0.15, 0.1 + random.nextDouble() * 0.15);
            }
            sl.sendParticles(glow(SOUL, 0.3F, 14), getX(), getY() + 1.5, getZ(), 3, 0.8, 1.2, 0.8, 0.04);
        }
        if (e == 32) sl.sendParticles(glow(PALE, 6F, 6), getX(), getY() + 2.2, getZ(), 1, 0, 0, 0, 0);
        if (e >= 24 && e < 56 && e % 2 == 0) {
            sl.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY() + 1.6, getZ(), 6, 0.7, 1.0, 0.7, 0.03);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1.0, getZ() + 0.6, 4, 0.3, 0.3, 0.6, 0.02);
        }
        if (e == 44) {
            spawnTurret(sl);
            spawnTurret(sl);
        }
        if (e >= TRANSFORM_T) {
            endAction(10);
            if (!onFirmGround()) {
                LivingEntity t = getTarget();
                diveTo = t != null ? diveSpot(t) : home != null ? Vec3.atBottomCenterOf(home) : position();
                begin(A_DIVE);
            }
        }
    }

    /** 家（岩屋の奥）の床 */
    private Vec3 homeSpot() {
        return home != null ? Vec3.atBottomCenterOf(home) : position();
    }

    // ================================================================== 飾り（粒子）

    /** 冥界の色: 青白い魂・淡い水色・暗い瘴気 */
    static final int SOUL = 0x7FD8FF, PALE = 0xCFEFFF, MIASMA = 0x1C2638, DEEP = 0x3A5BA8, CINDER = 0x2B2B30, CINDER_L = 0x6A6A70;

    /** 細かい灰（暗い灰色に、ときどき明るい粒） */
    static FxParticleOptions cinder(net.minecraft.util.RandomSource r) {
        return ash(r.nextInt(4) == 0 ? CINDER_L : CINDER, 0.05F + r.nextFloat() * 0.06F, 30 + r.nextInt(20));
    }

    static FxParticleOptions glow(int rgb, float size, int life) {
        return FxParticleOptions.of(ModParticles.GLOW, rgb, size, life);
    }

    static FxParticleOptions mist(int rgb, float size, int life) {
        return FxParticleOptions.of(ModParticles.MIST, rgb, size, life);
    }

    static FxParticleOptions ash(int rgb, float size, int life) {
        return FxParticleOptions.of(ModParticles.ASH, rgb, size, life);
    }

    /** 面（法線 n）に沿って広がる輪の衝撃波 */
    private void shockRing(ServerLevel sl, Vec3 c, Vec3 n, int count, double speed, net.minecraft.core.particles.ParticleOptions opt) {
        Vec3 t1 = n.cross(Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize(), t2 = n.cross(t1).normalize();
        for (int i = 0; i < count; i++) {
            double a = i * Math.PI * 2 / count;
            Vec3 d = t1.scale(Math.cos(a)).add(t2.scale(Math.sin(a)));
            Vec3 p = c.add(d.scale(0.3));
            sl.sendParticles(opt, p.x, p.y, p.z, 0, d.x, d.y, d.z, speed);
        }
    }

    /** 面を割る: そのブロックのかけら＋青白い輪＋瘴気 */
    private void impact(ServerLevel sl, Vec3 c, Vec3 n, float power) {
        BlockPos bp = BlockPos.containing(c.subtract(n.scale(0.3)));
        var st = level().getBlockState(bp);
        if (!st.isAir()) sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), c.x, c.y, c.z, (int) (20 * power), 0.4 * power, 0.4 * power, 0.4 * power, 0.25);
        shockRing(sl, c.add(n.scale(0.1)), n, (int) (14 + 10 * power), 0.35 * power, glow(SOUL, 0.35F, 10));
        shockRing(sl, c.add(n.scale(0.2)), n, 10, 0.18 * power, mist(DEEP, 1.6F * power, 18));
        sl.sendParticles(glow(PALE, 1.8F * power, 4), c.x, c.y, c.z, 1, 0, 0, 0, 0);
    }

    // ---- 調べるための記録（latest.log に出る）
    private static final boolean DEBUG = false;

    private void log(String msg) {
        if (DEBUG && !level().isClientSide)
            luckytail.katanacraft.Katanacraft.LOGGER.info("[Charon] t={} phase={} hp={} pos={} {}", tickCount, getPhase(), (int) getHealth(), fmt(position()), msg);
    }

    private static String fmt(Vec3 v) {
        return String.format("(%.1f, %.1f, %.1f)", v.x, v.y, v.z);
    }

    /** しっかりした地面の上か（水の上・水の中・宙ではない） */
    private boolean onFirmGround() {
        if (isInWater()) return false;
        BlockHitResult bh = level().clip(new ClipContext(position().add(0, 0.5, 0), position().add(0, -3, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
        return bh.getType() != HitResult.Type.MISS && level().getFluidState(bh.getBlockPos()).isEmpty();
    }

    /** オールの連撃: 詰めて、薙ぎ・返し・突き */
    private void combo(ServerLevel sl, @Nullable LivingEntity t, int e) {
        if (e < COMBO_DASH && t != null) {
            if (distanceTo(t) < 3.4) entityData.set(ACT_T0, (int) level().getGameTime() - COMBO_DASH);   // 届いたら、すぐ振る
            return;
        }
        int k = e - COMBO_DASH;
        if (hasEffect(ModEffects.GUARD_BREAK.get())) {
            // 弾かれた: のけぞって連撃が止まる
            removeEffect(ModEffects.GUARD_BREAK.get());
            begin(A_STAGGER);
            return;
        }
        // 振りかぶって溜める（瘴気が刃に集まる）
        if (k == 2) playSound(SoundEvents.SOUL_ESCAPE, 1.5F, 0.5F);
        if (k > 2 && k < COMBO_HIT1 - 6) {
            // 頭上に振りかぶった刃へ、魂が集まる
            Vec3 f = Vec3.directionFromRotation(0, getYRot());
            Vec3 up = position().add(f.scale(-0.9)).add(0, 4.4, 0);
            Vec3 d = new Vec3(random.nextGaussian(), random.nextGaussian() * 0.6, random.nextGaussian()).normalize().scale(2.2);
            Vec3 p = up.add(d);
            sl.sendParticles(glow(SOUL, 0.3F, 9), p.x, p.y, p.z, 0, -d.x, -d.y, -d.z, 0.1);
        }
        if (k == COMBO_HIT1 - 4 || k == COMBO_HIT2 - 6) playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.5F, 0.5F);
        if (k == COMBO_HIT3 - 10) playSound(SoundEvents.TRIDENT_RIPTIDE_1, 1.5F, 0.7F);
        if (k == COMBO_HIT1) {
            // 両手で振り下ろす
            if (t != null) lunge(t, 0.7);
            arcHit(sl, 4.8, 70, 11F, 0.3);
            playSound(SoundEvents.GENERIC_EXPLODE, 0.8F, 1.2F);
            // 振り下ろした刃が地面を割る
            Vec3 f = Vec3.directionFromRotation(0, getYRot());
            impact(sl, position().add(f.scale(3.6)).add(0, 0.1, 0), new Vec3(0, 1, 0), 1.2F);
        }
        if (k == COMBO_HIT2) {
            arcHit(sl, 4.4, 140, 9F, 0.5);
            if (t != null) lunge(t, 0.5);
        }
        if (k == COMBO_HIT3) {
            if (t != null) lunge(t, 1.1);
            arcHit(sl, 6.0, 40, 12F, 0.6);
        }
        if (k >= COMBO_T) endAction(14);
    }

    private void lunge(LivingEntity t, double s) {
        Vec3 d = t.position().subtract(position()).multiply(1, 0, 1).normalize().scale(s);
        setDeltaMovement(d.x, getDeltaMovement().y, d.z);
    }

    /** 前方の扇の中を打つ */
    private void arcHit(ServerLevel sl, double range, double deg, float dmg, double knock) {
        Vec3 f = Vec3.directionFromRotation(0, getYRot());
        for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(range), x -> x != this)) {
            Vec3 d = le.position().subtract(position()).multiply(1, 0, 1);
            if (d.length() > range + le.getBbWidth() / 2 || Math.abs(le.getY() - getY()) > 3) continue;
            double ang = Math.toDegrees(Math.acos(Mth.clamp(d.normalize().dot(f), -1, 1)));
            if (d.lengthSqr() > 1 && ang > deg / 2) continue;
            if (strike(le, dmg, true)) le.push(f.x * knock, 0.2, f.z * knock);
        }
        Vec3 tip = position().add(f.scale(range * 0.7)).add(0, 1.2, 0);
        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, tip.x, tip.y, tip.z, 12, 0.8, 0.4, 0.8, 0.05);
    }

    /** 尾の薙ぎ払い: ぐるりと一回転（跳べばかわせる） */
    private void sweep(ServerLevel sl, @Nullable LivingEntity t, int e) {
        setDeltaMovement(getDeltaMovement().multiply(0.3, 1, 0.3));
        if (e == 4) playSound(SoundEvents.SKELETON_STEP, 2F, 0.4F);
        if (e == SWEEP_WIND) playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.5F, 0.4F);
        if (e >= SWEEP_WIND && e <= SWEEP_HIT) {
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(7, 1, 7), x -> x != this)) {
                double d = Math.hypot(le.getX() - getX(), le.getZ() - getZ());
                if (d > 7.0 || hitOnce.contains(le.getId())) continue;
                // 跳んでいれば当たらない（尾は腰の高さを低く払う）
                if (le.getY() > getY() + 1.0) continue;
                hitOnce.add(le.getId());
                if (strike(le, 10F, false)) {
                    Vec3 out = le.position().subtract(position()).multiply(1, 0, 1).normalize();
                    le.push(out.x * 1.0, 0.35, out.z * 1.0);
                }
            }
            sl.sendParticles(ParticleTypes.SWEEP_ATTACK, getX(), getY() + 0.6, getZ(), 3, 3.5, 0.1, 3.5, 0);
        }
        if (e >= SWEEP_T) endAction(14);
    }

    /** 尾を地面に刺し、相手の足もとから突き上げる（3回） */
    private void stab(ServerLevel sl, @Nullable LivingEntity t, int e) {
        setDeltaMovement(getDeltaMovement().multiply(0.2, 1, 0.2));
        if (e == STAB_DIVE - 2) {
            playSound(SoundEvents.ROOTED_DIRT_BREAK, 3F, 0.5F);
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level().getBlockState(blockPosition().below())), getX(), getY() + 0.1, getZ() + 1.5,
                    30, 0.5, 0.1, 0.5, 0.2);
        }
        for (int i = 0; i < STAB_N; i++) {
            if (e == STAB_DIVE + i * STAB_GAP && t != null) spike(sl, t.position().add(t.getDeltaMovement().multiply(4, 0, 4)), 14, CharonSpike.TAIL);
        }
        if (e >= STAB_T) endAction(16);
    }

    /** 張りつく技の途中か（尾で引かれる・張りついている） */
    private boolean clinging() {
        int a = action();
        return a == A_WALL || a == A_WSTAB || a == A_OAR;
    }

    /** 張りつく技を始める: 尾を刺す所と、体を置く所を決める */
    private void initCling(@Nullable LivingEntity t) {
        Vec3[] a = pickAnchor(t);
        entityData.set(WALL, new Vector3f((float) a[0].x, (float) a[0].y, (float) a[0].z));
        clingPos = a[1];
        entityData.set(FOOT, new Vector3f((float) a[2].x, (float) a[2].y, (float) a[2].z));
        entityData.set(FOOT_N, new Vector3f((float) a[3].x, (float) a[3].y, (float) a[3].z));
        wallFrom = position();
        playSound(SoundEvents.SKELETON_AMBIENT, 2F, 0.4F);
        log("cling: anchor " + fmt(a[0]) + " body " + fmt(a[1]));
    }

    /**
     * 尾を刺して（CROUCH の間に尾が伸びる）、尾に引かれて体が寄っていき（FLY）、張りつく。
     * 引かれていく途中で相手にぶつかれば、打つ。張りついている間は相手を向く。
     */
    private void cling(ServerLevel sl, @Nullable LivingEntity t, int e, int clingEnd) {
        if (e == 2) playSound(SoundEvents.TRIDENT_THROW, 1.6F, 0.6F);
        if (e == WALL_CROUCH - 1) {
            playSound(SoundEvents.TRIDENT_HIT, 1.6F, 0.5F);
            // 尾が刺さる
            impact(sl, wallPoint(), footNormal(), 0.8F);
        }
        if (e == WALL_CROUCH + WALL_FLY - 1) {
            // 足が面に着く
            impact(sl, footPoint(), footNormal(), 0.7F);
            playSound(SoundEvents.STONE_BREAK, 1.6F, 0.6F);
        }
        if (e >= WALL_CROUCH && e < WALL_CROUCH + WALL_FLY) {
            float k = (e - WALL_CROUCH + 1) / (float) WALL_FLY;
            k = k * k;   // 尾が縮むにつれて、ぐんと引かれる
            Vec3 p = wallFrom.lerp(clingPos, k).add(0, Math.sin(k * Math.PI) * 1.2, 0);
            setDeltaMovement(Vec3.ZERO);
            boolean last = e == WALL_CROUCH + WALL_FLY - 1;
            if (last) p = clingPos;
            if (free(p) || last) setPos(p.x, p.y, p.z);
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(1.2), x -> x != this && !(x instanceof CharonTurret))) {
                if (hitOnce.add(le.getId()) && strike(le, 8F, true)) {
                    Vec3 d = clingPos.subtract(wallFrom).normalize();
                    le.push(d.x * 0.7, 0.4, d.z * 0.7);
                }
            }
        }
        if (e >= WALL_CROUCH + WALL_FLY && e < clingEnd) {
            setDeltaMovement(Vec3.ZERO);
            if (t != null) {
                Vec3 d = t.position().subtract(position());
                setYRot((float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90F);
                yBodyRot = getYRot();
            }
        }
    }

    /** ここから相手を通り抜けて、少し先の地面まで突っこむ準備 */
    private void aimDive(@Nullable LivingEntity t, Vec3 at) {
        Vec3 aim = t == null ? position().add(0, -4, 0) : at;
        diveDir = aim.subtract(position()).normalize();
        diveStart = position();
        diveMax = aim.distanceTo(position()) + 3.5;
    }

    /** 突っこむ（1 tick 分）。止まったら true */
    private boolean diving(ServerLevel sl, double speed, float dmg) {
        setDeltaMovement(diveDir.scale(speed));
        if (action() == A_WALL) {
            Vec3 c = position().add(0, getBbHeight() * 0.5, 0);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y, c.z, 4, 0.8, 0.6, 0.8, 0.02);
        }
        if (dmg > 0) {
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(1.4), x -> x != this && !(x instanceof CharonTurret))) {
                if (hitOnce.add(le.getId()) && strike(le, dmg, true)) le.push(diveDir.x * 0.8, 0.4, diveDir.z * 0.8);
            }
        }
        boolean far = position().distanceTo(diveStart) > diveMax;
        if ((onGround() || horizontalCollision) && position().distanceTo(diveStart) > 1.5 || far) {
            setDeltaMovement(0, Math.min(0, getDeltaMovement().y), 0);
            playSound(SoundEvents.GENERIC_EXPLODE, 1.5F, 0.7F);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 0.2, getZ(), 40, 1.5, 0.1, 1.5, 0.1);
            impact(sl, position(), new Vec3(0, 1, 0), 1.3F);
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(3.2, 1, 3.2), x -> x != this && !(x instanceof CharonTurret))) {
                if (hitOnce.add(le.getId())) strike(le, 6F, false);
            }
            return true;
        }
        return false;
    }

    /** 壁・天井・大きな骨に尾を刺して張りつき、相手→地面へ斜めに突っこむ。着いたらすぐ次の所へ尾を刺す（3連続まで） */
    private void wall(ServerLevel sl, @Nullable LivingEntity t, int e) {
        if (clingPos.equals(Vec3.ZERO)) {
            endAction(10);
            return;
        }
        int clingEnd = WALL_CROUCH + WALL_FLY + WALL_CLING;
        cling(sl, t, e, clingEnd);
        // 足を曲げて力をためる（足もとの壁が軋む）
        if (e >= WALL_CROUCH + WALL_FLY && e < clingEnd) {
            float q = (e - WALL_CROUCH - WALL_FLY) / (float) WALL_CLING;
            Vec3 c = position().add(0, getBbHeight() * 0.5, 0);
            // まわりの魂が吸い寄せられて、体に溜まっていく
            for (int i = 0; i < 1 + (int) (q * 3); i++) {
                Vec3 d = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize().scale(2.5 + random.nextDouble() * 2);
                Vec3 p = c.add(d);
                sl.sendParticles(glow(SOUL, 0.25F + 0.2F * q, 9), p.x, p.y, p.z, 0, -d.x, -d.y, -d.z, 0.11);
            }
            if (e % 3 == 0) {
                Vec3 f = footPoint();
                sl.sendParticles(mist(DEEP, 1.2F, 14), f.x, f.y, f.z, 1, 0.3, 0.3, 0.3, 0.01);
            }
        }
        if (e == clingEnd - 8) playSound(SoundEvents.TRIDENT_RIPTIDE_3, 2.5F, 0.6F);
        if (e == clingEnd - 1) aimDive(t, t == null ? position() : t.position().add(t.getDeltaMovement().multiply(5, 0, 5)).add(0, 0.6, 0));
        if (e == clingEnd) {
            // 壁を蹴る
            Vec3 f = footPoint();
            impact(sl, f, footNormal(), 1.6F);
            shockRing(sl, f.add(footNormal().scale(0.2)), footNormal(), 28, 0.7, glow(PALE, 0.4F, 8));
            playSound(SoundEvents.GENERIC_EXPLODE, 1.0F, 1.4F);
        }
        int de = e - clingEnd;
        if (de >= 0 && landE < 0) {
            // 相手に届くころに斬り終わるよう、手前で振りかぶる
            if (slashE < 0 && t != null && distanceTo(t) <= DIVE_SPEED * (SLASH_HIT + 1)) startSlash(e);
            if (diving(sl, DIVE_SPEED, 0F) || de >= WALL_DIVE_MAX - 1) {
                landE = e;
                if (slashE < 0) startSlash(e);
            }
        }
        if (landE >= 0) setDeltaMovement(getDeltaMovement().multiply(0.4, 1, 0.4));
        if (slashE >= 0 && e == slashE + SLASH_HIT) slashHit(sl);
        if (landE >= 0 && e >= Math.max(landE + 6, slashE + SLASH_END + 6)) {
            // 振り抜いたら、すぐ次の所へ尾を刺して（引き寄せられながら打って）また突っこむ
            if (wallChain < WALL_CHAIN && t != null && t.isAlive()) {
                wallChain++;
                begin(A_WALL);
                return;
            }
            if (e >= Math.max(landE, slashE + SLASH_END) + 18) {
                clingPos = Vec3.ZERO;
                wallChain = 1;
                endAction(14);
                return;
            }
        }
        if (e >= WALL_T) {
            clingPos = Vec3.ZERO;
            wallChain = 1;
            endAction(14);
        }
    }

    private static final double DIVE_SPEED = 1.35;

    private void startSlash(int e) {
        slashE = e;
        hitOnce.clear();
        entityData.set(SLASH_T, (int) level().getGameTime());
        playSound(SoundEvents.SOUL_ESCAPE, 2F, 0.5F);
    }

    /** 突っこみの斬り: 体のまわりを広く */
    private void slashHit(ServerLevel sl) {
        playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.5F, 0.5F);
        Vec3 c = position().add(0, 1.4, 0);
        sl.sendParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 3, 1.2, 0.5, 1.2, 0);
        // 斜めに走る斬撃の三日月
        Vec3 f = Vec3.directionFromRotation(0, getYRot()), rt = new Vec3(-f.z, 0, f.x);
        for (int i = 0; i <= 16; i++) {
            double a = (i / 16.0 - 0.5) * Math.PI * 0.9;
            Vec3 p = c.add(f.scale(Math.cos(a) * 3.2)).add(rt.scale(Math.sin(a) * 3.2)).add(0, -Math.sin(a) * 1.2, 0);
            sl.sendParticles(glow(i % 3 == 0 ? PALE : SOUL, 0.45F, 7), p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0);
        }
        sl.sendParticles(mist(DEEP, 2.0F, 16), c.x, c.y, c.z, 6, 1.2, 0.6, 1.2, 0.02);
        for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(4.2, 2.5, 4.2), x -> x != this && !(x instanceof CharonTurret))) {
            if (le.position().add(0, le.getBbHeight() * 0.5, 0).distanceTo(c) > 4.8) continue;
            if (hitOnce.add(le.getId()) && strike(le, 13F, true)) {
                Vec3 d = le.position().subtract(position()).multiply(1, 0, 1).normalize();
                le.push(d.x * 0.9, 0.45, d.z * 0.9);
            }
        }
    }

    /** 張りついてオールを壁に刺し、尾を相手へ向けて乱れ突き */
    private void wallStab(ServerLevel sl, @Nullable LivingEntity t, int e) {
        if (clingPos.equals(Vec3.ZERO)) {
            endAction(10);
            return;
        }
        cling(sl, t, e, WSTAB_END);
        if (e == WALL_CROUCH + WALL_FLY + 4) {
            // オールを壁に突き刺す
            playSound(SoundEvents.TRIDENT_HIT, 2F, 0.5F);
            Vec3 w = wallPoint();
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, w.x, w.y, w.z, 12, 0.3, 0.3, 0.3, 0.03);
        }
        if (e >= WSTAB_START && e < WSTAB_END && t != null) {
            int q = (e - WSTAB_START) % WSTAB_GAP;
            if (q == 0) playSound(SoundEvents.TRIDENT_THROW, 1.2F, 0.8F + random.nextFloat() * 0.3F);
            if (q == 2) {
                // 尾の先が伸びきった所: 相手のほう、届く長さまで
                Vec3 root = tailRoot();
                Vec3 to = t.position().add(0, t.getBbHeight() * 0.5, 0);
                Vec3 d = to.subtract(root);
                double reach = Math.min(d.length() + 1.0, WSTAB_REACH);   // 少し突き抜けるまで
                Vec3 tip = root.add(d.normalize().scale(reach));
                sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, tip.x, tip.y, tip.z, 4, 0.2, 0.2, 0.2, 0.02);
                for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(root, tip).inflate(2.0), x -> x != this && !(x instanceof CharonTurret))) {
                    Vec3 c = le.position().add(0, le.getBbHeight() * 0.5, 0);
                    if (c.distanceTo(tip) < 1.8 || distToSegment(c, root, tip) < 1.1) {
                        if (strike(le, 7F, true)) le.push(d.x * 0.03, 0.15, d.z * 0.03);
                    }
                }
            }
        }
        if (e == WSTAB_END) playSound(SoundEvents.SKELETON_STEP, 1.5F, 0.5F);
        if (e >= WSTAB_T) {
            clingPos = Vec3.ZERO;
            endAction(16);
        }
    }

    /** 尾の付け根（腰の後ろ）の、世界での位置 */
    private Vec3 tailRoot() {
        if (action() == A_WSTAB && elapsed() >= WALL_CROUCH + WALL_FLY) {
            // 面に足をつけている: 腰は足もとから、面の外（少し相手寄り）へ
            LivingEntity t = getTarget();
            Vec3 foot = footPoint(), n = footNormal();
            Vec3 to = t == null ? n : t.position().add(0, t.getBbHeight() * 0.5, 0).subtract(foot).normalize();
            return foot.add(n.add(to.scale(0.6)).normalize().scale(1.1));
        }
        Vec3 f = Vec3.directionFromRotation(0, getYRot());
        return position().subtract(f.scale(0.3)).add(0, 1.3, 0);
    }

    @Nullable
    private CharonOar thrown;

    /** 張りついてオールを相手へ投げ、オールへ突っこんで取り返す。当たっていれば相手は動けず、突っこみも当たる */
    private void oarThrow(ServerLevel sl, @Nullable LivingEntity t, int e) {
        if (clingPos.equals(Vec3.ZERO)) {
            endAction(10);
            return;
        }
        cling(sl, t, e, OAR_DASH);
        if (e == OAR_THROW - 8) playSound(SoundEvents.TRIDENT_RIPTIDE_2, 1.6F, 0.6F);
        if (e == OAR_THROW && t != null) {
            Vec3 f = Vec3.directionFromRotation(0, getYRot()), right = new Vec3(-f.z, 0, f.x);
            Vec3 from = position().add(f.scale(0.8)).add(right.scale(0.5)).add(0, 2.4, 0);
            Vec3 to = t.position().add(t.getDeltaMovement().multiply(6, 0, 6)).add(0, t.getBbHeight() * 0.55, 0);
            CharonOar o = new CharonOar(ModEntities.CHARON_OAR.get(), sl);
            o.launch(this, from, to.subtract(from), 1.5);
            sl.addFreshEntity(o);
            thrown = o;
            entityData.set(OAR_OUT, true);
            playSound(SoundEvents.TRIDENT_THROW, 2F, 0.5F);
        }
        // オールが止まったら、すぐ突っこむ
        if (e > OAR_THROW && e < OAR_DASH && thrown != null && (thrown.stopped() || !thrown.isAlive())) {
            entityData.set(ACT_T0, (int) level().getGameTime() - OAR_DASH);
            e = OAR_DASH;
        }
        if (e == OAR_DASH) {
            Vec3 at = thrown != null && thrown.isAlive() ? thrown.position() : (t != null ? t.position() : position());
            diveDir = at.subtract(position()).normalize();
            diveStart = position();
            diveMax = at.distanceTo(position()) + 1.0;
            playSound(SoundEvents.TRIDENT_RIPTIDE_3, 2.5F, 0.7F);
        }
        int de = e - OAR_DASH;
        if (de >= 0 && de < OAR_DASH_MAX) {
            boolean got = thrown == null || !thrown.isAlive() || position().add(0, 1.2, 0).distanceTo(thrown.position()) < 2.0;
            if (thrown != null && thrown.isAlive()) diveDir = thrown.position().subtract(position().add(0, 1.0, 0)).normalize();
            boolean stop = diving(sl, 1.7, 11F);
            if (got || stop || de == OAR_DASH_MAX - 1) {
                // オールを取り返す
                if (thrown != null) thrown.discard();
                thrown = null;
                entityData.set(OAR_OUT, false);
                playSound(SoundEvents.TRIDENT_RETURN, 2F, 0.6F);
                setDeltaMovement(0, Math.min(0, getDeltaMovement().y), 0);
                entityData.set(ACT_T0, (int) level().getGameTime() - (OAR_DASH + OAR_DASH_MAX));
            }
        }
        if (e >= OAR_T) {
            clingPos = Vec3.ZERO;
            if (thrown != null) thrown.discard();
            thrown = null;
            entityData.set(OAR_OUT, false);
            endAction(16);
        }
    }

    /** そこに体が入るか（ブロックにも、大きな骨の当たりにも埋まらない） */
    private boolean free(Vec3 p) {
        return level().noCollision(this, getBoundingBox().move(p.subtract(position())));
    }

    /** 体が入る所まで、from へ向かって少しずつ寄せる。だめなら null */
    @Nullable
    private Vec3 safe(Vec3 want, Vec3 from) {
        Vec3 d = from.subtract(want);
        double len = d.length();
        for (double s = 0; s <= Math.min(5, len); s += 0.5) {
            Vec3 p = len < 1e-3 ? want : want.add(d.scale(s / len));
            if (free(p)) return p;
        }
        return null;
    }

    /**
     * 尾を刺す所と、ぶら下がる所を選ぶ: 大きな骨の先・天井・壁。
     * [0] = 尾を刺す点, [1] = 体の置き場所
     */
    private Vec3[] pickAnchor(@Nullable LivingEntity t) {
        List<Vec3[]> bone = new ArrayList<>(), ceil = new ArrayList<>(), wall = new ArrayList<>();
        Vec3 me = position();
        Vec3 tc = t == null ? me.add(0, 1, 0) : t.position().add(0, t.getBbHeight() * 0.5, 0);
        // 大きな骨の先のほう（相手を向いた側の面に足をつける。尾は骨の根もと寄りに刺す）
        for (CharonGiantBone g : level().getEntitiesOfClass(CharonGiantBone.class, getBoundingBox().inflate(26), CharonGiantBone::usable)) {
            Vec3 tip = g.tip(), dir = g.dir();
            if (t != null && (tip.distanceTo(t.position()) < 4 || tip.distanceTo(t.position()) > 24)) continue;
            Vec3 axis = tip.subtract(dir.scale(2.0));
            Vec3 to = tc.subtract(axis);
            Vec3 n = to.subtract(dir.scale(to.dot(dir)));
            n = n.lengthSqr() < 1e-3 ? new Vec3(1, 0, 0) : n.normalize();
            Vec3 foot = axis.add(n.scale(0.7));
            Vec3 c = bodyFor(foot, n);
            if (c != null) bone.add(new Vec3[]{axis.subtract(dir.scale(1.8)).add(n.scale(0.3)), c, foot, n});
        }
        // 天井（相手のまわりの上）: 足を天井につけて、逆さにぶら下がる
        if (t != null) {
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4 + random.nextDouble() * 0.5, r = 4 + random.nextDouble() * 5;
                Vec3 p = t.position().add(Math.cos(a) * r, 1.5, Math.sin(a) * r);
                BlockHitResult bh = level().clip(new ClipContext(p, p.add(0, 16, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
                if (bh.getType() == HitResult.Type.MISS || bh.getLocation().y - t.getY() < 5) continue;
                Vec3 n = new Vec3(0, -1, 0), foot = bh.getLocation().add(0, -0.02, 0);
                Vec3 c = bodyFor(foot, n);
                if (c != null && c.y - t.getY() > 1.5) ceil.add(new Vec3[]{foot.add(tangentAway(foot, n, tc).scale(1.4)).add(0, 0.3, 0), c, foot, n});
            }
        }
        // 壁: 足を壁につけて、横向きにしゃがむ
        Vec3 eye = me.add(0, 4, 0);
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8;
            Vec3 far = eye.add(Math.cos(a) * 16, 2, Math.sin(a) * 16);
            BlockHitResult bh = level().clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (bh.getType() == HitResult.Type.MISS || bh.getLocation().distanceTo(eye) < 4) continue;
            net.minecraft.core.Direction dn = bh.getDirection();
            Vec3 n = new Vec3(dn.getStepX(), dn.getStepY(), dn.getStepZ());
            Vec3 foot = bh.getLocation().add(n.scale(0.02));
            Vec3 c = bodyFor(foot, n);
            if (c != null) wall.add(new Vec3[]{foot.add(tangentAway(foot, n, tc).scale(1.4)).subtract(n.scale(0.3)), c, foot, n});
        }
        // 乱れ突きは、尾が相手まで届く所だけ
        if (action() == A_WSTAB && t != null) {
            double lim = WSTAB_REACH - 4;
            bone.removeIf(a -> a[2].distanceTo(tc) > lim);
            ceil.removeIf(a -> a[2].distanceTo(tc) > lim);
            wall.removeIf(a -> a[2].distanceTo(tc) > lim);
        }
        // 骨 3 : 天井 2 : 壁 1 の割合で選ぶ
        List<List<Vec3[]>> pool = new ArrayList<>();
        if (!bone.isEmpty()) for (int k = 0; k < 3; k++) pool.add(bone);
        if (!ceil.isEmpty()) for (int k = 0; k < 2; k++) pool.add(ceil);
        if (!wall.isEmpty()) pool.add(wall);
        if (pool.isEmpty()) {
            // どこにも刺せない: 真上へ跳ぶ（足もとは地面のまま）
            Vec3 c = safe(me.add(0, 6, 0), me);
            if (c == null) c = me;
            return new Vec3[]{c.add(0, 3, 0), c, c, new Vec3(0, 1, 0)};
        }
        List<Vec3[]> pick = pool.get(random.nextInt(pool.size()));
        return pick.get(random.nextInt(pick.size()));
    }

    /** 面に足をつけた時の、体（当たり箱）の置き場所。入らなければ null */
    @Nullable
    private Vec3 bodyFor(Vec3 foot, Vec3 n) {
        double h = getBbHeight() * 0.5;
        Vec3 want = foot.add(n.scale(h + 0.15)).add(0, -h, 0);
        if (n.y < -0.5) want = foot.add(0, -getBbHeight() - 0.05, 0);
        return safe(want, want.add(n.scale(3)));
    }

    /** 面の上で、相手から離れる向き（尾を刺す所。体の後ろ） */
    private static Vec3 tangentAway(Vec3 foot, Vec3 n, Vec3 tc) {
        Vec3 d = foot.subtract(tc);
        Vec3 tg = d.subtract(n.scale(d.dot(n)));
        if (tg.lengthSqr() < 1e-3) tg = Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        return tg.normalize();
    }

    /** 地面から大きな髑髏を呼ぶ（相手を狙ってレーザーを撃つ砲台） */
    private void turret(ServerLevel sl, @Nullable LivingEntity t, int e) {
        setDeltaMovement(getDeltaMovement().multiply(0.3, 1, 0.3));
        if (e == 14) spawnTurret(sl);
        if (e >= TURRET_T) endAction(14);
    }

    private void spawnTurret(ServerLevel sl) {
        Vec3 at = null;
        for (int k = 0; k < 14; k++) {
            double a = random.nextDouble() * Math.PI * 2, r = 6 + random.nextDouble() * 5;
            Vec3 p = position().add(Math.cos(a) * r, 0, Math.sin(a) * r);
            BlockHitResult bh = level().clip(new ClipContext(p.add(0, 3, 0), p.add(0, -6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (bh.getType() != HitResult.Type.MISS && level().getBlockState(BlockPos.containing(bh.getLocation()).above()).isAir()
                    && level().getFluidState(BlockPos.containing(bh.getLocation()).above()).isEmpty()) {
                at = bh.getLocation();
                break;
            }
        }
        if (at == null) at = position();
        CharonTurret tu = new CharonTurret(ModEntities.CHARON_TURRET.get(), sl);
        tu.moveTo(at.x, at.y, at.z, getYRot(), 0);
        tu.setOwner(this);
        sl.addFreshEntity(tu);
        playSound(SoundEvents.WITHER_SKELETON_AMBIENT, 3F, 0.4F);
        // 地面を割って、大髑髏がせり上がる
        impact(sl, at, new Vec3(0, 1, 0), 1.6F);
        for (int k = 0; k < 40; k++)
            sl.sendParticles(cinder(random), at.x + random.nextGaussian() * 0.9, at.y + 0.3 + random.nextDouble(), at.z + random.nextGaussian() * 0.9, 0,
                    random.nextGaussian() * 0.2, 1, random.nextGaussian() * 0.2, 0.06 + random.nextDouble() * 0.1);
    }

    // ================================================================== 当たり

    /** 当てる。弾かれたら false */
    private boolean strike(LivingEntity le, float dmg, boolean melee) {
        DamageSource src = melee ? damageSources().mobAttack(this) : damageSources().indirectMagic(this, this);
        boolean hurt = le.hurt(src, dmg);
        if (!hurt && le instanceof ServerPlayer sp && CombatManager.get(sp).lastParryTick == sp.tickCount) {
            if (!melee) CombatManager.chipPostureAfterParry(sp, 0.04F);
            return false;
        }
        return hurt;
    }

    private static double distToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double l = ab.lengthSqr();
        if (l < 1e-6) return p.distanceTo(a);
        double k = Mth.clamp(p.subtract(a).dot(ab) / l, 0, 1);
        return p.distanceTo(a.add(ab.scale(k)));
    }

    @Override
    public boolean hurt(DamageSource src, float amount) {
        // /kill や奈落は、どんな時でも効く
        if (src.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(src, amount);
        int a = action();
        // 眠っている間・潜っている間・形が変わる間は効かない
        if (getPhase() == 0 || a == A_SUMMON || a == A_TRANSFORM || (a == A_DIVE && sink(0) > 0.5F)) {
            if (src.getEntity() instanceof Player && getPhase() == 0 && !level().isClientSide && a != A_SUMMON) begin(A_SUMMON);
            return false;
        }
        // 第一形態のまま半分を越えて削り切られないように
        if (getPhase() == 1 && getHealth() - amount < getMaxHealth() * 0.5F) amount = Math.max(0, getHealth() - getMaxHealth() * 0.5F + 0.01F);
        return super.hurt(src, amount);
    }

    @Override
    protected void tickDeath() {
        ++deathTime;
        setDeltaMovement(Vec3.ZERO);
        if (level() instanceof ServerLevel sl && deathTime % 3 == 0) {
            sl.sendParticles(ParticleTypes.SOUL, getX(), getY() + 1.5, getZ(), 6, 0.6, 1.0, 0.6, 0.03);
            sl.sendParticles(ParticleTypes.ASH, getX(), getY() + 1.5, getZ(), 12, 0.7, 1.2, 0.7, 0.01);
            // 体から魂がほどけて、天へ昇っていく
            sl.sendParticles(glow(SOUL, 0.35F, 30), getX(), getY() + 1.5, getZ(), 8, 0.6, 1.2, 0.6, 0.0);
            for (int k = 0; k < 10; k++)
                sl.sendParticles(cinder(random), getX() + random.nextGaussian() * 0.6, getY() + 0.5 + random.nextDouble() * 2.5, getZ() + random.nextGaussian() * 0.6, 0,
                        random.nextGaussian() * 0.1, 1, random.nextGaussian() * 0.1, 0.03 + random.nextDouble() * 0.05);
        }
        if (deathTime == DEATH_TICKS - 2 && level() instanceof ServerLevel sl) {
            sl.sendParticles(glow(PALE, 7F, 8), getX(), getY() + 1.8, getZ(), 1, 0, 0, 0, 0);
            shockRing(sl, position().add(0, 0.4, 0), new Vec3(0, 1, 0), 48, 0.8, glow(SOUL, 0.5F, 18));
            for (int i = 0; i < 24; i++)
                sl.sendParticles(glow(SOUL, 0.4F, 40), getX() + random.nextGaussian() * 0.6, getY() + 1 + random.nextDouble() * 2, getZ() + random.nextGaussian() * 0.6, 0, 0, 1, 0, 0.25 + random.nextDouble() * 0.3);
        }
        if (deathTime == 1) playSound(SoundEvents.WITHER_DEATH, 2F, 0.6F);
        if (deathTime >= DEATH_TICKS && !level().isClientSide) {
            bossEvent.removeAllPlayers();
            dropExperience();
            remove(RemovalReason.KILLED);
        }
    }

    // ================================================================== クライアントの飾り

    private void clientFx() {
        var r = level().random;
        int a = action();
        float e = actionTime(0);
        // 第二形態: オールの刃から瘴気が立つ
        if (getPhase() == 2 && a != A_TRANSFORM && r.nextInt(3) == 0) {
            Vec3 f = Vec3.directionFromRotation(0, yBodyRot);
            Vec3 tip = position().add(f.scale(0.6)).add(new Vec3(-f.z, 0, f.x).scale(-0.6)).add(0, 0.3, 0);
            level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, tip.x + r.nextGaussian() * 0.2, tip.y + r.nextDouble() * 0.6, tip.z + r.nextGaussian() * 0.2, 0, 0.02, 0);
        }
        if (getPhase() == 2 && deathTime <= 0) {
            // 長衣の裾から、暗い瘴気が地を這う
            for (int k = 0; k < 2; k++) {
                double ang = r.nextDouble() * Math.PI * 2, rr = 0.4 + r.nextDouble() * 0.4;
                level().addParticle(cinder(r), getX() + Math.cos(ang) * rr, getY() + 0.1 + r.nextDouble() * 0.8, getZ() + Math.sin(ang) * rr,
                        Math.cos(ang) * 0.015 + r.nextGaussian() * 0.01, 0.01 + r.nextDouble() * 0.015, Math.sin(ang) * 0.015 + r.nextGaussian() * 0.01);
            }
            // まわりをただよう、小さな魂
            if (r.nextInt(4) == 0) {
                double ang = tickCount * 0.05 + r.nextDouble() * Math.PI * 2, rr = 1.2 + r.nextDouble() * 1.2;
                level().addParticle(glow(SOUL, 0.1F + r.nextFloat() * 0.08F, 24), getX() + Math.cos(ang) * rr, getY() + 0.6 + r.nextDouble() * 2.6, getZ() + Math.sin(ang) * rr,
                        -Math.sin(ang) * 0.03, 0.01, Math.cos(ang) * 0.03);
            }
        }
        if (getPhase() == 1 && onBoat() && r.nextInt(3) == 0) {
            // 舳先の角灯から、青い火の粉
            Vec3 f = Vec3.directionFromRotation(0, yBodyRot);
            Vec3 l = position().add(f.scale(2.3)).add(0, 2.6, 0);
            level().addParticle(glow(SOUL, 0.15F, 18), l.x + r.nextGaussian() * 0.1, l.y, l.z + r.nextGaussian() * 0.1, 0, 0.02, 0);
        }
        // 小舟のまわりの冥界の水
        if (onBoat() && r.nextInt(2) == 0) {
            level().addParticle(ParticleTypes.SCULK_SOUL, getX() + r.nextGaussian() * 1.6, getY() + 0.1, getZ() + r.nextGaussian() * 1.6, 0, 0.01, 0);
        }
        // ビームの溜め: まわりの怨霊が集まって押し固められる
        if (a == A_BEAM && e < BEAM_CHARGE) {
            Vec3 o = beamOrigin(0);
            for (int i = 0; i < 4; i++) {
                double th = r.nextDouble() * Math.PI * 2, ph = r.nextDouble() * Math.PI, d = 3 + r.nextDouble() * 4;
                Vec3 p = o.add(Math.sin(ph) * Math.cos(th) * d, Math.cos(ph) * d, Math.sin(ph) * Math.sin(th) * d);
                Vec3 v = o.subtract(p).scale(0.09);
                level().addParticle(i % 2 == 0 ? ParticleTypes.SCULK_SOUL : ParticleTypes.SOUL, p.x, p.y, p.z, v.x, v.y, v.z);
            }
        }
        // 潜っている間: 水面のような波紋が動く
        if (a == A_DIVE && sink(0) > 0.6F) {
            for (int i = 0; i < 3; i++)
                level().addParticle(ParticleTypes.SOUL, getX() + r.nextGaussian() * 0.8, getY() + 0.1, getZ() + r.nextGaussian() * 0.8, 0, 0.02, 0);
        }
    }

    // ================================================================== 保存

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("CharonPhase", getPhase());
        if (home != null) t.putLong("Home", home.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        entityData.set(PHASE, t.getInt("CharonPhase"));
        if (t.contains("Home")) home = BlockPos.of(t.getLong("Home"));
        if (hasCustomName()) bossEvent.setName(getDisplayName());
    }

    public void setHome(BlockPos p) {
        home = p;
    }
}
