package luckytail.katanacraft.entity.raiju;

import luckytail.katanacraft.combat.CombatManager;
import luckytail.katanacraft.particle.FxParticleOptions;
import luckytail.katanacraft.registry.ModEntities;
import luckytail.katanacraft.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 雷獣（らいじゅう）。体長 5m ほどの四足の獣。紫の雷をまとい、一角と、蠍のような二又の尾を持つ。
 * 見た目とアニメーションは GeckoLib（assets/katanacraft/geo/entity/raiju.geo.json, animations/entity/raiju.animation.json）。
 *
 * ・磁力で地面と反発して浮いている（地面から数メートルまで）
 * ・磁鉄鉱の鎧を着ている。突進を 3 回弾かれる（刀の弾き・盾）と鎧がはがれて落ち、ダウンする（受けるダメージが増える）。
 *   起き上がると、磁力で鎧を呼び戻して着け直す。HP が半分を切っていれば、そのまま第二形態へ
 * ・HP が半分を切ると鎧を捨て、速く激しく攻める第二形態になり、実体の無い雷の幻影（RaijuPhantomEntity）を呼ぶ
 * ・水に完全に沈むと漏電して動けなくなる
 * ・敵がいない時は、鉄や銅などの鉱石を食べて体を直す
 */
public class RaijuEntity extends Monster implements GeoEntity {
    // ---- 状態 ----
    public static final int STATE_IDLE = 0;
    public static final int STATE_KICK = 1;
    public static final int STATE_CHARGE = 2;
    public static final int STATE_LIGHTNING = 3;
    public static final int STATE_TAIL_BEAM = 4;
    public static final int STATE_SHARDS = 5;
    public static final int STATE_RUSH = 6;
    public static final int STATE_PURGE = 7;
    public static final int STATE_STUN = 8;
    public static final int STATE_EAT = 9;
    public static final int STATE_SUMMON = 10;
    public static final int STATE_DOWN = 11;
    public static final int STATE_GETUP = 12;
    public static final int STATE_TAIL_SWEEP = 13;
    public static final int STATE_FIDGET = 14;

    // ---- 技の時間（tick）: アニメーションの長さと合わせてある ----
    public static final int KICK_LEN = 20, KICK_HIT = 10;
    public static final int CHARGE_WINDUP = 14, CHARGE_DASH = 16, CHARGE_LEN = 40;
    public static final int LIGHTNING_LEN = 55;
    /** 尾の雷: 0〜20 角で集電 / 20〜34 尾を掲げる / 34〜58 溜め / 54 で閃光（弾きの合図）/ 58 で撃つ */
    public static final int BEAM_HORN = 20, BEAM_RAISE = 34, BEAM_CUE = 54, BEAM_FIRE = 58, BEAM_LEN = 78;
    public static final int SHARDS_LEN = 70, SHARDS_SPAWN = 8;
    public static final int RUSH_PREP = 30, RUSH_EACH = 22;
    public static final int PURGE_LEN = 40, PURGE_BREAK = 24;
    public static final int SUMMON_LEN = 24, SUMMON_AT = 10;
    public static final int DOWN_LEN = 110, GETUP_LEN = 40, GETUP_RECALL = 8, GETUP_EQUIP = 30;
    /** 尾の回転薙ぎ払い: 0〜12 溜め（8 で合図）/ 12〜22 一回転 / 36 で終わり。届く半径 */
    public static final int SWEEP_WINDUP = 12, SWEEP_SPIN_END = 22, SWEEP_LEN = 36;
    public static final double SWEEP_RADIUS = 7.5;
    /** 待機の仕草（見回す / 体を震わせる / 尾の先で放電）の長さ */
    public static final int[] FIDGET_LEN = {60, 40, 50};
    /** 第二形態で幻影を呼び直す間隔 */
    public static final int SUMMON_INTERVAL = 400;
    /** 突進を何回弾かれたらダウンするか */
    public static final int DEFLECTS_TO_DOWN = 3;

    private static final EntityDataAccessor<Integer> DATA_STATE = SynchedEntityData.defineId(RaijuEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_PHASE2 = SynchedEntityData.defineId(RaijuEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_ARMOR_OFF = SynchedEntityData.defineId(RaijuEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_CHARGE = SynchedEntityData.defineId(RaijuEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> DATA_BEAM = SynchedEntityData.defineId(RaijuEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> DATA_VARIANT = SynchedEntityData.defineId(RaijuEntity.class, EntityDataSerializers.INT);

    private static final UUID ARMOR_PURGE_ID = UUID.fromString("6a3f0f9e-5f0a-4c1e-9b8f-2b6a1f7d0c01");
    private static final UUID SPEED_PURGE_ID = UUID.fromString("6a3f0f9e-5f0a-4c1e-9b8f-2b6a1f7d0c02");
    private static final UUID ARMOR_DOWN_ID = UUID.fromString("6a3f0f9e-5f0a-4c1e-9b8f-2b6a1f7d0c03");

    public static final int MAX_CHARGE = 100;
    public static final float HOVER = 2.6F;
    private static final int PURPLE = 0xB070FF;

    // ---- アニメーション ----
    private static final RawAnimation A_IDLE = RawAnimation.begin().thenLoop("animation.raiju.idle");
    private static final RawAnimation A_RUN = RawAnimation.begin().thenLoop("animation.raiju.run");
    private static final RawAnimation A_KICK = RawAnimation.begin().thenPlayAndHold("animation.raiju.kick");
    private static final RawAnimation A_CHARGE = RawAnimation.begin().thenPlayAndHold("animation.raiju.charge");
    private static final RawAnimation A_LIGHTNING = RawAnimation.begin().thenPlayAndHold("animation.raiju.lightning");
    private static final RawAnimation A_BEAM = RawAnimation.begin().thenPlayAndHold("animation.raiju.tail_beam");
    private static final RawAnimation A_SHARDS = RawAnimation.begin().thenPlayAndHold("animation.raiju.shards");
    private static final RawAnimation A_RUSH = RawAnimation.begin().thenPlay("animation.raiju.rush_prep").thenLoop("animation.raiju.rush_dash");
    private static final RawAnimation A_PURGE = RawAnimation.begin().thenPlayAndHold("animation.raiju.purge");
    private static final RawAnimation A_SUMMON = RawAnimation.begin().thenPlayAndHold("animation.raiju.summon");
    private static final RawAnimation A_STUN = RawAnimation.begin().thenLoop("animation.raiju.stun");
    private static final RawAnimation A_EAT = RawAnimation.begin().thenLoop("animation.raiju.eat");
    private static final RawAnimation A_DOWN = RawAnimation.begin().thenPlay("animation.raiju.down").thenLoop("animation.raiju.down_loop");
    private static final RawAnimation A_GETUP = RawAnimation.begin().thenPlayAndHold("animation.raiju.getup");
    private static final RawAnimation A_DEATH = RawAnimation.begin().thenPlayAndHold("animation.raiju.death");
    private static final RawAnimation A_SWEEP = RawAnimation.begin().thenPlayAndHold("animation.raiju.tail_sweep");
    private static final RawAnimation[] A_FIDGET = {
            RawAnimation.begin().thenPlay("animation.raiju.idle_look").thenLoop("animation.raiju.idle"),
            RawAnimation.begin().thenPlay("animation.raiju.idle_shake").thenLoop("animation.raiju.idle"),
            RawAnimation.begin().thenPlay("animation.raiju.idle_tail").thenLoop("animation.raiju.idle")};

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    private final ServerBossEvent bossEvent = new ServerBossEvent(Component.translatable("entity.katanacraft.raiju"),
            BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);

    private int stateTicks;
    private int cooldown = 40;
    private int summonTimer;
    private int stunWater;
    private BlockPos eatTarget;
    private int eatSearch, eatNear;
    private Vec3 dashDir = Vec3.ZERO;
    private final Set<Integer> hitThisDash = new HashSet<>();
    private boolean dashDeflected;
    private int deflects;
    private int lastDeflectTick = -9999;
    private final List<UUID> fallenArmor = new ArrayList<>();
    private int fidgetTimer = 100;
    /** 祭壇から呼ばれた時の祭壇の位置（倒されたら祭壇の光を消す） */
    private BlockPos altar;

    public void setAltar(BlockPos pos) { this.altar = pos; }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide && altar != null && level().isLoaded(altar)
                && level().getBlockEntity(altar) instanceof RaijuAltarBlockEntity be) {
            be.markSpent();
        }
    }
    private int stepTicks;
    private Vec3 stepGoal;

    /** クライアント: 第二形態の残像（位置・向き・作られた時刻・色の番号） */
    public record Ghost(Vec3 pos, float yaw, int tick, int hue) {}
    public final java.util.ArrayDeque<Ghost> trail = new java.util.ArrayDeque<>();
    private int ghostHue;
    public static final int GHOST_LIFE = 9;

    /** クライアント: 今の状態になった時の tickCount */
    public int clientStateStart;

    public RaijuEntity(EntityType<? extends RaijuEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.xpReward = 150;
        this.setMaxUpStep(1.5F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 420.0)
                .add(Attributes.ARMOR, 16.0)
                .add(Attributes.ARMOR_TOUGHNESS, 6.0)
                .add(Attributes.ATTACK_DAMAGE, 14.0)
                .add(Attributes.ATTACK_KNOCKBACK, 2.0)
                .add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.FLYING_SPEED, 0.6)
                .add(Attributes.FOLLOW_RANGE, 48.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_STATE, STATE_IDLE);
        this.entityData.define(DATA_PHASE2, false);
        this.entityData.define(DATA_ARMOR_OFF, false);
        this.entityData.define(DATA_CHARGE, 0);
        this.entityData.define(DATA_BEAM, new Vector3f());
        this.entityData.define(DATA_VARIANT, 0);
    }

    @Override
    protected void registerGoals() {
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, IronGolem.class, true));
    }

    // ------------------------------------------------------------------ GeckoLib

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 3, this::animate));
    }

    private PlayState animate(AnimationState<RaijuEntity> s) {
        if (this.isDeadOrDying()) return s.setAndContinue(A_DEATH);
        RawAnimation a = switch (getState()) {
            case STATE_KICK -> A_KICK;
            case STATE_CHARGE -> A_CHARGE;
            case STATE_LIGHTNING -> A_LIGHTNING;
            case STATE_TAIL_BEAM -> A_BEAM;
            case STATE_SHARDS -> A_SHARDS;
            case STATE_RUSH -> A_RUSH;
            case STATE_PURGE -> A_PURGE;
            case STATE_SUMMON -> A_SUMMON;
            case STATE_STUN -> A_STUN;
            case STATE_EAT -> A_EAT;
            case STATE_DOWN -> A_DOWN;
            case STATE_GETUP -> A_GETUP;
            case STATE_TAIL_SWEEP -> A_SWEEP;
            case STATE_FIDGET -> A_FIDGET[Mth.clamp(this.entityData.get(DATA_VARIANT), 0, 2)];
            default -> this.getDeltaMovement().horizontalDistanceSqr() > 0.04 ? A_RUN : A_IDLE;
        };
        return s.setAndContinue(a);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    // ------------------------------------------------------------------ 状態の読み書き

    public int getState() { return this.entityData.get(DATA_STATE); }
    public boolean isPhase2() { return this.entityData.get(DATA_PHASE2); }
    /** 鎧を着ていない（第二形態、またははがされている） */
    public boolean isArmorOff() { return isPhase2() || this.entityData.get(DATA_ARMOR_OFF); }
    public int getCharge() { return this.entityData.get(DATA_CHARGE); }
    public Vec3 getBeamEnd() { Vector3f v = this.entityData.get(DATA_BEAM); return new Vec3(v.x(), v.y(), v.z()); }

    public float stateTime(float partial) {
        return this.level().isClientSide ? (this.tickCount - clientStateStart + partial) : stateTicks;
    }

    private void setState(int s) {
        this.entityData.set(DATA_STATE, s);
        this.stateTicks = 0;
        this.hitThisDash.clear();
        this.dashDeflected = false;
    }

    private void setCharge(int c) { this.entityData.set(DATA_CHARGE, Mth.clamp(c, 0, MAX_CHARGE)); }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_STATE.equals(key)) this.clientStateStart = this.tickCount;
    }

    // ------------------------------------------------------------------ 浮遊（磁気浮上）

    private boolean grounded() {
        int s = getState();
        return s == STATE_STUN || s == STATE_DOWN || (s == STATE_GETUP && stateTicks < 16);
    }

    @Override
    public void travel(Vec3 input) {
        if (this.isEffectiveAi() || this.isControlledByLocalInstance()) {
            if (grounded()) this.setDeltaMovement(this.getDeltaMovement().add(0, -0.06, 0));
            this.move(MoverType.SELF, this.getDeltaMovement());
            this.setDeltaMovement(this.getDeltaMovement().scale(grounded() ? 0.75 : 0.91));
        }
        this.calculateEntityAnimation(false);
    }

    @Override
    public boolean causeFallDamage(float dist, float mult, DamageSource src) { return false; }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {}

    @Override
    public boolean onClimbable() { return false; }

    /** 真下の地面の高さ（葉や水面も地面とみなす） */
    public double groundBelow(double x, double y, double z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        for (int i = 0; i < 24; i++) {
            BlockState st = level().getBlockState(p);
            if (!st.getCollisionShape(level(), p).isEmpty() || !st.getFluidState().isEmpty()) return p.getY() + 1.0;
            p.move(0, -1, 0);
        }
        return y - 24;
    }

    private void steer(Vec3 goal, double speed) {
        Vec3 to = goal.subtract(this.position());
        double len = to.length();
        Vec3 want = len > speed ? to.scale(speed / len) : to;
        Vec3 v = this.getDeltaMovement();
        this.setDeltaMovement(v.add(want.subtract(v).scale(0.18)));
    }

    private double hoverY(double x, double z, double fromY) {
        return groundBelow(x, fromY + 1, z) + HOVER + Math.sin(this.tickCount * 0.08) * 0.35;
    }

    /** 体はいつも顔と同じ向き（バニラは動く向きへ体をねじるが、大きな四足なので止める） */
    @Override
    protected float tickHeadTurn(float yaw, float dist) {
        this.yBodyRot = this.getYRot();
        this.yHeadRot = this.getYRot();
        return dist;
    }

    @Override
    public void setYHeadRot(float rot) {
        super.setYHeadRot(this.getYRot());
    }

    private void faceTowards(Vec3 p, float maxTurn) {
        double dx = p.x - getX(), dz = p.z - getZ();
        if (dx * dx + dz * dz < 2.5 * 2.5) return; // 真下や体の中にいる時は向きを変えない（くるくる回らないように）
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90F;
        this.setYRot(Mth.approachDegrees(this.getYRot(), yaw, maxTurn));
        this.yBodyRot = this.getYRot();
        this.yHeadRot = this.getYRot();
    }

    private double speedAttr() { return this.getAttributeValue(Attributes.MOVEMENT_SPEED); }

    // ------------------------------------------------------------------ 毎 tick

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) clientFx();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        stateTicks++;
        if (bossEvent.isVisible()) bossEvent.setProgress(this.getHealth() / this.getMaxHealth());

        if (this.isUnderWater() && getState() != STATE_STUN && getState() != STATE_DOWN) {
            setState(STATE_STUN);
            playSound(SoundEvents.FIRE_EXTINGUISH, 3.0F, 0.6F);
        }
        if (getState() == STATE_STUN) { tickStun(); return; }

        int st = getState();
        if (!isPhase2() && this.getHealth() <= this.getMaxHealth() * 0.5F
                && st != STATE_PURGE && st != STATE_DOWN && st != STATE_GETUP) {
            setState(STATE_PURGE);
        }

        LivingEntity target = this.getTarget();
        if (target != null && (!target.isAlive() || (target instanceof Player pl && (pl.isCreative() || pl.isSpectator())))) {
            this.setTarget(null);
            target = null;
        }

        if (target != null && getState() != STATE_RUSH && this.tickCount % 3 == 0) setCharge(getCharge() + (isPhase2() ? 2 : 1));
        if (isPhase2() && getState() == STATE_IDLE && target != null) summonTimer--;

        breakLeavesInTheWay();

        switch (getState()) {
            case STATE_KICK -> tickKick(target);
            case STATE_CHARGE -> tickCharge(target);
            case STATE_LIGHTNING -> tickLightning(target);
            case STATE_TAIL_BEAM -> tickTailBeam(target);
            case STATE_SHARDS -> tickShards(target);
            case STATE_RUSH -> tickRush(target);
            case STATE_PURGE -> tickPurge();
            case STATE_SUMMON -> tickSummon(target);
            case STATE_EAT -> tickEat();
            case STATE_DOWN -> tickDown();
            case STATE_GETUP -> tickGetup();
            case STATE_TAIL_SWEEP -> tickTailSweep(target);
            case STATE_FIDGET -> tickFidget(target);
            default -> tickIdle(target);
        }
    }

    // ---- 待機・移動・技選び ----

    private void tickIdle(LivingEntity target) {
        if (target == null) {
            Vec3 drift = this.position().add(Math.sin(tickCount * 0.01) * 4, 0, Math.cos(tickCount * 0.013) * 4);
            steer(new Vec3(drift.x, hoverY(drift.x, drift.z, getY()), drift.z), 0.06);
            if (--fidgetTimer <= 0) {
                fidgetTimer = 160 + random.nextInt(200);
                this.entityData.set(DATA_VARIANT, random.nextInt(3));
                setState(STATE_FIDGET);
                return;
            }
            if (--eatSearch <= 0) {
                eatSearch = 100;
                if (this.getHealth() < this.getMaxHealth() || random.nextInt(4) == 0) {
                    eatTarget = findOre();
                    if (eatTarget != null) { eatNear = 0; setState(STATE_EAT); }
                }
            }
            return;
        }
        double dist = this.distanceTo(target);
        if (isPhase2()) {
            // 第二形態: 獲物の周りを素早く跳び回る（残像が残る）
            if (stepGoal == null || --stepTicks <= 0 || this.position().distanceTo(stepGoal) < 1.2) {
                double a = Math.atan2(getZ() - target.getZ(), getX() - target.getX()) + (random.nextBoolean() ? 1 : -1) * (0.9 + random.nextDouble() * 1.3);
                double rad = 5 + random.nextDouble() * 5;
                double gx = target.getX() + Math.cos(a) * rad, gz = target.getZ() + Math.sin(a) * rad;
                stepGoal = new Vec3(gx, Math.max(hoverY(gx, gz, target.getY() + 2), target.getY() + 1.2), gz);
                stepTicks = 14 + random.nextInt(14);
                playSound(SoundEvents.TRIDENT_RIPTIDE_1, 1.2F, 1.8F);
            }
            steer(stepGoal, 1.25);
        } else {
            float keep = 9F;
            Vec3 away = this.position().subtract(target.position()).multiply(1, 0, 1);
            if (away.lengthSqr() < 1.0E-4) away = new Vec3(1, 0, 0);
            away = away.normalize();
            Vec3 side = new Vec3(-away.z, 0, away.x).scale(Math.sin(tickCount * 0.03) * 4);
            Vec3 goalXZ = target.position().add(away.scale(keep)).add(side);
            double gy = Math.max(hoverY(goalXZ.x, goalXZ.z, target.getY() + 2), target.getY() + 1.2);
            steer(new Vec3(goalXZ.x, gy, goalXZ.z), speedAttr() * 1.4);
        }
        faceTowards(target.position(), isPhase2() ? 25F : 12F);

        if (--cooldown > 0) return;
        cooldown = isPhase2() ? 14 : 30;

        if (isPhase2() && summonTimer <= 0 && RaijuPhantomEntity.count(this) == 0) {
            setState(STATE_SUMMON);
            return;
        }
        if (getCharge() >= MAX_CHARGE) { setState(STATE_RUSH); roar(); return; }
        int r = random.nextInt(100);
        if (dist < 5.5) {
            setState(r < 35 ? STATE_KICK : r < 65 ? STATE_TAIL_SWEEP : r < 88 ? STATE_CHARGE : STATE_LIGHTNING);
        } else if (dist < SWEEP_RADIUS && r < 40) {
            setState(STATE_TAIL_SWEEP);
        } else if (dist < 18) {
            setState(r < 35 ? STATE_CHARGE : r < 55 ? STATE_SHARDS : r < 78 ? STATE_LIGHTNING : STATE_TAIL_BEAM);
        } else {
            setState(r < 40 ? STATE_TAIL_BEAM : r < 70 ? STATE_SHARDS : STATE_LIGHTNING);
        }
        if (getState() == STATE_LIGHTNING) roar();
    }

    private void roar() {
        playSound(SoundEvents.RAVAGER_ROAR, 3.0F, 0.75F + random.nextFloat() * 0.1F);
    }

    // ---- 蹴り ----

    private void tickKick(LivingEntity target) {
        if (target != null) {
            faceTowards(target.position(), 20F);
            if (stateTicks < 8) steer(target.position().add(0, 1.0, 0), speedAttr() * 1.6);
        }
        this.setDeltaMovement(this.getDeltaMovement().scale(0.85));
        if (stateTicks == KICK_HIT) {
            Vec3 fwd = forward();
            AABB box = this.getBoundingBox().move(fwd.scale(2.5)).inflate(1.5, 0.5, 1.5);
            for (LivingEntity e : victims(box)) {
                if (e.hurt(this.damageSources().mobAttack(this), (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE))) {
                    e.knockback(2.0, -fwd.x, -fwd.z);
                    e.push(0, 0.5, 0);
                }
            }
            playSound(SoundEvents.IRON_GOLEM_ATTACK, 2.0F, 0.6F);
        }
        if (stateTicks >= KICK_LEN) setState(STATE_IDLE);
    }

    // ---- 尾の回転薙ぎ払い ----

    private void tickTailSweep(LivingEntity target) {
        this.setDeltaMovement(this.getDeltaMovement().scale(0.75));
        if (stateTicks < SWEEP_WINDUP && target != null) {
            faceTowards(target.position(), 15F);
            if (stateTicks < 6) steer(target.position().add(0, 1.0, 0), speedAttr());
        }
        if (stateTicks == 2) playSound(SoundEvents.RAVAGER_STEP, 2.5F, 0.7F);
        if (stateTicks == SWEEP_WINDUP - 4) cue();
        if (stateTicks == SWEEP_WINDUP) playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 4.0F, 0.5F);
        if (stateTicks > SWEEP_WINDUP && stateTicks <= SWEEP_SPIN_END) {
            AABB box = this.getBoundingBox().inflate(SWEEP_RADIUS, 1.0, SWEEP_RADIUS);
            for (LivingEntity e : victims(box)) {
                double dx = e.getX() - getX(), dz = e.getZ() - getZ();
                if (dx * dx + dz * dz > SWEEP_RADIUS * SWEEP_RADIUS || e.getY() > getY() + 3.5 || e.getY() < getY() - 3.5) continue;
                if (!hitThisDash.add(e.getId())) continue;
                if (e.hurt(this.damageSources().mobAttack(this), (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.1F)) {
                    Vec3 out = new Vec3(dx, 0, dz).normalize();
                    e.knockback(2.2, -out.x, -out.z);
                    e.push(0, 0.35, 0);
                }
            }
            if (level() instanceof ServerLevel sl && stateTicks % 2 == 0) {
                double a = (stateTicks - SWEEP_WINDUP) / (double) (SWEEP_SPIN_END - SWEEP_WINDUP) * Math.PI * 2 - this.getYRot() * Mth.DEG_TO_RAD;
                for (int i = 0; i < 6; i++) {
                    double rr = 2 + i;
                    sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX() + Math.sin(a) * rr, getY() + 1.2, getZ() + Math.cos(a) * rr, 2, 0.2, 0.2, 0.2, 0.1);
                }
            }
        }
        if (stateTicks >= SWEEP_LEN) setState(STATE_IDLE);
    }

    // ---- 待機の仕草 ----

    private void tickFidget(LivingEntity target) {
        this.setDeltaMovement(this.getDeltaMovement().scale(0.85));
        int v = this.entityData.get(DATA_VARIANT);
        if (v == 1 && stateTicks == 10) playSound(SoundEvents.RAVAGER_AMBIENT, 2.0F, 0.9F);
        if (v == 1 && stateTicks > 10 && stateTicks < 28 && level() instanceof ServerLevel sl && stateTicks % 2 == 0) {
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 3, getZ(), 10, 1.6, 1.0, 1.6, 0.5);
        }
        if (v == 2 && stateTicks % 6 == 0 && stateTicks > 14 && stateTicks < 38) playSound(SoundEvents.BEEHIVE_WORK, 1.0F, 2.0F);
        if (target != null || stateTicks >= FIDGET_LEN[Mth.clamp(v, 0, 2)]) setState(STATE_IDLE);
    }

    // ---- 突進（弾かれると跳ね返される。3 回でダウン） ----

    private void tickCharge(LivingEntity target) {
        if (stateTicks < CHARGE_WINDUP) {
            this.setDeltaMovement(this.getDeltaMovement().scale(0.7));
            if (target != null) {
                faceTowards(target.position(), 25F);
                dashDir = target.position().add(0, 0.6, 0).subtract(this.position()).normalize();
            }
            if (stateTicks == 1) playSound(SoundEvents.RAVAGER_STEP, 2.5F, 0.6F);
            if (stateTicks == CHARGE_WINDUP - 4) cue();
        } else if (stateTicks < CHARGE_WINDUP + CHARGE_DASH && !dashDeflected) {
            this.setDeltaMovement(dashDir.scale(isPhase2() ? 1.9 : 1.4));
            dashHits(1.0F, false);
        } else {
            this.setDeltaMovement(this.getDeltaMovement().scale(0.75));
            if (stateTicks >= CHARGE_LEN) setState(STATE_IDLE);
        }
    }

    /** 弾きの合図: 角が光って甲高い音 */
    private void cue() {
        playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 3.0F, 1.6F);
        if (level() instanceof ServerLevel sl) {
            Vec3 h = hornTip();
            sl.sendParticles(FxParticleOptions.of(ModParticles.GLOW, 0xFFFFFF, 2.2F, 6), h.x, h.y, h.z, 1, 0, 0, 0, 0);
            sl.sendParticles(ParticleTypes.FLASH, h.x, h.y, h.z, 1, 0, 0, 0, 0);
        }
    }

    private void dashHits(float mult, boolean discharge) {
        AABB box = this.getBoundingBox().inflate(0.6);
        for (LivingEntity e : victims(box)) {
            if (!hitThisDash.add(e.getId())) continue;
            DamageSource src = this.damageSources().mobAttack(this);
            boolean shield = e instanceof Player p && p.isBlocking() && p.isDamageSourceBlocked(src);
            boolean hit = e.hurt(src, (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.2F * mult);
            boolean parried = !hit && e instanceof ServerPlayer sp && CombatManager.get(sp).lastParryTick == sp.tickCount;
            if (shield || parried) {
                onDashDeflected(e);
                return;
            }
            if (hit) {
                e.knockback(2.5, -dashDir.x, -dashDir.z);
                e.push(0, 0.4, 0);
                playSound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 2.0F, 0.5F);
            }
        }
        if (discharge && stateTicks % 3 == 0) {
            for (LivingEntity e : victims(this.getBoundingBox().inflate(3.5))) {
                e.hurt(this.damageSources().lightningBolt(), 6.0F);
            }
            if (level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 2, getZ(), 30, 2.0, 1.5, 2.0, 0.4);
            }
        }
    }

    /** 突進を弾かれた: 跳ね返される。弾かれた回数が溜まるとダウン */
    private void onDashDeflected(LivingEntity by) {
        dashDeflected = true;
        Vec3 back = this.position().subtract(by.position()).multiply(1, 0, 1).normalize();
        this.setDeltaMovement(back.scale(1.1).add(0, 0.3, 0));
        playSound(SoundEvents.ANVIL_LAND, 3.0F, 0.7F);
        playSound(SoundEvents.SHIELD_BLOCK, 3.0F, 0.6F);
        if (level() instanceof ServerLevel sl) {
            Vec3 m = this.position().add(by.position()).scale(0.5).add(0, 1.5, 0);
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, m.x, m.y, m.z, 40, 0.5, 0.5, 0.5, 0.6);
            sl.sendParticles(ParticleTypes.FLASH, m.x, m.y, m.z, 1, 0, 0, 0, 0);
        }
        if (this.tickCount - lastDeflectTick > 600) deflects = 0;
        lastDeflectTick = this.tickCount;
        deflects++;
        if (deflects >= DEFLECTS_TO_DOWN) {
            deflects = 0;
            startDown();
        } else if (getState() == STATE_RUSH) {
            setCharge(0);
            setState(STATE_IDLE);
            cooldown = 25;
        } else {
            stateTicks = Math.max(stateTicks, CHARGE_WINDUP + CHARGE_DASH);
        }
    }

    // ---- ダウン（鎧がはがれて地面に落ちる） ----

    private void startDown() {
        setState(STATE_DOWN);
        playSound(SoundEvents.ANVIL_DESTROY, 4.0F, 0.5F);
        playSound(SoundEvents.RAVAGER_STUNNED, 4.0F, 0.6F);
        if (!isArmorOff()) {
            this.entityData.set(DATA_ARMOR_OFF, true);
            AttributeInstance armor = this.getAttribute(Attributes.ARMOR);
            if (armor != null && armor.getModifier(ARMOR_DOWN_ID) == null) {
                armor.addTransientModifier(new AttributeModifier(ARMOR_DOWN_ID, "raiju armor off", -1.0, AttributeModifier.Operation.MULTIPLY_TOTAL));
            }
            fallenArmor.clear();
            for (int i = 0; i < RaijuArmorPieceEntity.TYPES; i++) {
                RaijuArmorPieceEntity piece = new RaijuArmorPieceEntity(ModEntities.RAIJU_ARMOR_PIECE.get(), level());
                piece.launchFrom(this, i);
                level().addFreshEntity(piece);
                fallenArmor.add(piece.getUUID());
            }
        }
    }

    private void tickDown() {
        if (stateTicks >= DOWN_LEN) {
            setState(STATE_GETUP);
            playSound(SoundEvents.RAVAGER_ROAR, 3.0F, 0.7F);
        }
    }

    private void tickGetup() {
        boolean toPhase2 = !isPhase2() && this.getHealth() <= this.getMaxHealth() * 0.5F;
        if (stateTicks == GETUP_RECALL) {
            if (toPhase2) {
                // そのまま第二形態へ: 鎧は戻さず砕く
                for (RaijuArmorPieceEntity p : armorPieces()) p.shatter();
            } else if (!isPhase2()) {
                // 磁力で鎧を呼び戻す
                playSound(SoundEvents.BEACON_ACTIVATE, 3.0F, 1.4F);
                for (RaijuArmorPieceEntity p : armorPieces()) p.recall();
            }
        }
        if (stateTicks == GETUP_EQUIP && !toPhase2 && !isPhase2()) {
            this.entityData.set(DATA_ARMOR_OFF, false);
            AttributeInstance armor = this.getAttribute(Attributes.ARMOR);
            if (armor != null) armor.removeModifier(ARMOR_DOWN_ID);
            playSound(SoundEvents.ARMOR_EQUIP_IRON, 4.0F, 0.6F);
            for (RaijuArmorPieceEntity p : armorPieces()) p.discard();
            fallenArmor.clear();
        }
        if (stateTicks >= GETUP_LEN) {
            if (toPhase2) {
                fallenArmor.clear();
                becomePhase2();
                setState(STATE_SUMMON);
            } else {
                setState(STATE_IDLE);
                cooldown = 20;
            }
        }
    }

    private List<RaijuArmorPieceEntity> armorPieces() {
        List<RaijuArmorPieceEntity> out = new ArrayList<>();
        if (level() instanceof ServerLevel sl) {
            for (UUID id : fallenArmor) {
                if (sl.getEntity(id) instanceof RaijuArmorPieceEntity p) out.add(p);
            }
        }
        return out;
    }

    // ---- 落雷 ----

    private void tickLightning(LivingEntity target) {
        this.setDeltaMovement(this.getDeltaMovement().scale(0.8));
        if (target != null) faceTowards(target.position(), 15F);
        int[] times = isPhase2() ? new int[]{12, 17, 22, 27, 32, 37} : new int[]{14, 22, 30, 38};
        for (int t : times) {
            if (stateTicks == t && target != null) {
                Vec3 lead = target.position().add(target.getDeltaMovement().scale(12));
                spawnBolt(lead, 14);
                for (int i = 0; i < (isPhase2() ? 2 : 1); i++) {
                    double a = random.nextDouble() * Math.PI * 2, r = 3 + random.nextDouble() * 6;
                    spawnBolt(target.position().add(Math.cos(a) * r, 0, Math.sin(a) * r), 18);
                }
            }
        }
        if (stateTicks >= LIGHTNING_LEN) setState(STATE_IDLE);
    }

    public void spawnBolt(Vec3 at, int delay) {
        double gy = groundBelow(at.x, at.y + 3, at.z);
        RaijuBoltEntity b = new RaijuBoltEntity(ModEntities.RAIJU_BOLT.get(), level());
        b.setup(this, at.x, gy, at.z, delay, isPhase2() ? 14F : 11F);
        level().addFreshEntity(b);
    }

    // ---- 角で集電 → 尾を掲げて溜める → 二又の尾から雷 ----

    private void tickTailBeam(LivingEntity target) {
        this.setDeltaMovement(this.getDeltaMovement().scale(0.8));
        if (target != null) faceTowards(target.position(), stateTicks < BEAM_CUE ? 8F : 2F);
        if (stateTicks == 1) playSound(SoundEvents.BEACON_ACTIVATE, 3.0F, 1.6F);
        if (stateTicks == BEAM_HORN) playSound(SoundEvents.TRIDENT_RIPTIDE_1, 3.0F, 0.7F);
        if (stateTicks == BEAM_RAISE) playSound(SoundEvents.BEACON_AMBIENT, 4.0F, 2.0F);
        if (stateTicks == BEAM_CUE) cue();
        if (stateTicks == BEAM_FIRE && target != null) {
            Vec3 end = fireBeam(this, tailTip(), target, isPhase2() ? 20F : 16F, this.damageSources().mobAttack(this));
            this.entityData.set(DATA_BEAM, new Vector3f((float) end.x, (float) end.y, (float) end.z));
        }
        if (stateTicks >= BEAM_LEN) setState(STATE_IDLE);
    }

    /**
     * 尾からの雷（雷獣と幻影で共通）。線の上の最初の一体に当たり、当たった所に落雷する。
     * 刀の弾きや盾で防げる（防いだら落雷も起きない）。終点を返す。
     */
    static Vec3 fireBeam(Entity from, Vec3 start, LivingEntity target, float damage, DamageSource src) {
        Level level = from.level();
        Vec3 aim = target.getEyePosition().add(target.getDeltaMovement().scale(4)).subtract(0, 0.4, 0);
        Vec3 dir = aim.subtract(start).normalize();
        Vec3 end = start.add(dir.scale(48));
        end = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from)).getLocation();
        LivingEntity first = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(1.5), RaijuEntity::isVictim)) {
            var c = e.getBoundingBox().inflate(0.8).clip(start, end);
            if (c.isPresent()) {
                double d = c.get().distanceToSqr(start);
                if (d < best) { best = d; first = e; }
            }
        }
        boolean blocked = false;
        if (first != null) {
            end = first.getBoundingBox().getCenter();
            boolean hit = first.hurt(src, damage);
            blocked = !hit && first instanceof Player;
        }
        if (!blocked) {
            Entity owner = from instanceof RaijuPhantomEntity ph ? ph.owner() : from;
            if (owner instanceof RaijuEntity r) r.spawnBolt(end, 3);
        }
        level.playSound(null, start.x, start.y, start.z, SoundEvents.TRIDENT_THUNDER, from.getSoundSource(), 4.0F, 1.3F);
        return end;
    }

    /** 二又の尾の先（尾を掲げた時。だいたい） */
    public Vec3 tailTip() {
        return this.position().add(new Vec3(0, 7.2, 0.2).yRot(-this.yBodyRot * Mth.DEG_TO_RAD));
    }

    /** 角の先（だいたい） */
    public Vec3 hornTip() {
        boolean up = getState() == STATE_TAIL_BEAM && stateTime(0) < BEAM_HORN + 6;
        Vec3 local = up ? new Vec3(0, 9.0, 2.6) : new Vec3(0, 7.4, 4.5);
        return this.position().add(local.yRot(-this.yBodyRot * Mth.DEG_TO_RAD));
    }

    // ---- 磁力の欠片 ----

    private void tickShards(LivingEntity target) {
        this.setDeltaMovement(this.getDeltaMovement().scale(0.8));
        if (target != null) faceTowards(target.position(), 15F);
        int n = isPhase2() ? 9 : 6;
        if (stateTicks == SHARDS_SPAWN) {
            playSound(SoundEvents.ANVIL_PLACE, 1.5F, 1.8F);
            playSound(SoundEvents.BEACON_POWER_SELECT, 2.0F, 1.6F);
            for (int i = 0; i < n; i++) level().addFreshEntity(new RaijuShardEntity(level(), this, i, n));
        }
        if (stateTicks >= SHARDS_LEN) setState(STATE_IDLE);
    }

    // ---- 鬣に溜め切った雷を放ちながらの三連突進 ----

    private void tickRush(LivingEntity target) {
        if (stateTicks < RUSH_PREP) {
            this.setDeltaMovement(this.getDeltaMovement().scale(0.7));
            if (target != null) faceTowards(target.position(), 15F);
            if (stateTicks == 2) playSound(SoundEvents.BEACON_ACTIVATE, 4.0F, 0.6F);
            if (level() instanceof ServerLevel sl && stateTicks % 2 == 0) {
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 4, getZ(), 12, 1.2, 0.6, 1.2, 0.3);
            }
            return;
        }
        int k = stateTicks - RUSH_PREP;
        int n = k / RUSH_EACH, t = k % RUSH_EACH;
        if (n >= 3) {
            setCharge(0);
            setState(STATE_IDLE);
            cooldown = 30;
            return;
        }
        if (t == 0) { hitThisDash.clear(); dashDeflected = false; }
        if (t < 6) {
            this.setDeltaMovement(this.getDeltaMovement().scale(0.6));
            if (target != null) {
                faceTowards(target.position(), 40F);
                dashDir = target.position().add(0, 0.6, 0).subtract(this.position()).normalize();
            }
            if (t == 1) { playSound(SoundEvents.TRIDENT_THUNDER, 3.0F, 0.8F + n * 0.15F); cue(); }
        } else if (t < 18 && !dashDeflected) {
            this.setDeltaMovement(dashDir.scale(isPhase2() ? 2.3 : 1.9));
            dashHits(1.3F, true);
        } else {
            this.setDeltaMovement(this.getDeltaMovement().scale(0.6));
        }
        if (getState() == STATE_RUSH) setCharge(MAX_CHARGE - (k * MAX_CHARGE) / (3 * RUSH_EACH));
    }

    // ---- 鎧を捨てる（第二形態へ） ----

    private void tickPurge() {
        this.setDeltaMovement(this.getDeltaMovement().scale(0.7));
        if (stateTicks == 1) playSound(SoundEvents.RAVAGER_ROAR, 4.0F, 0.5F);
        if (stateTicks == PURGE_BREAK) {
            boolean hadArmor = !isArmorOff();
            becomePhase2();
            playSound(SoundEvents.ANVIL_DESTROY, 4.0F, 0.6F);
            playSound(SoundEvents.GENERIC_EXPLODE, 3.0F, 1.2F);
            if (hadArmor) {
                for (int i = 0; i < 12; i++) {
                    RaijuShardEntity s = new RaijuShardEntity(level(), this, i, 12);
                    s.burst();
                    level().addFreshEntity(s);
                }
            }
            for (LivingEntity e : victims(this.getBoundingBox().inflate(4))) {
                Vec3 d = e.position().subtract(position()).normalize();
                if (e.hurt(this.damageSources().mobAttack(this), 8F)) e.knockback(2.0, -d.x, -d.z);
            }
        }
        if (stateTicks >= PURGE_LEN) setState(STATE_SUMMON);
    }

    private void becomePhase2() {
        this.entityData.set(DATA_PHASE2, true);
        this.entityData.set(DATA_ARMOR_OFF, true);
        AttributeInstance armor = this.getAttribute(Attributes.ARMOR);
        if (armor != null) {
            armor.removeModifier(ARMOR_DOWN_ID);
            if (armor.getModifier(ARMOR_PURGE_ID) == null) {
                armor.addPermanentModifier(new AttributeModifier(ARMOR_PURGE_ID, "raiju purge", -1.0, AttributeModifier.Operation.MULTIPLY_TOTAL));
            }
        }
        AttributeInstance tough = this.getAttribute(Attributes.ARMOR_TOUGHNESS);
        if (tough != null) tough.setBaseValue(0);
        AttributeInstance speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(SPEED_PURGE_ID) == null) {
            speed.addPermanentModifier(new AttributeModifier(SPEED_PURGE_ID, "raiju purge", 0.9, AttributeModifier.Operation.MULTIPLY_BASE));
        }
        bossEvent.setColor(BossEvent.BossBarColor.PINK);
    }

    // ---- 雷の幻影を呼ぶ ----

    private void tickSummon(LivingEntity target) {
        this.setDeltaMovement(this.getDeltaMovement().scale(0.7));
        if (target != null) faceTowards(target.position(), 15F);
        if (stateTicks == SUMMON_AT) {
            playSound(SoundEvents.ILLUSIONER_MIRROR_MOVE, 4.0F, 0.6F);
            playSound(SoundEvents.LIGHTNING_BOLT_THUNDER, 2.0F, 1.6F);
            // 3 体で 1 組。消える前に 3 体で大技（RaijuPhantomEntity の「終わりの大技」）を放つ
            if (RaijuPhantomEntity.count(this) == 0) {
                int group = this.tickCount;
                for (int i = 0; i < RaijuPhantomEntity.GROUP_SIZE; i++) {
                    RaijuPhantomEntity ph = new RaijuPhantomEntity(ModEntities.RAIJU_PHANTOM.get(), level());
                    double a = this.getYRot() * Mth.DEG_TO_RAD + Math.PI / 2 + i * (Math.PI * 2 / RaijuPhantomEntity.GROUP_SIZE);
                    ph.setup(this, new Vec3(getX() + Math.cos(a) * 5, getY(), getZ() + Math.sin(a) * 5), i * 25, group, i);
                    level().addFreshEntity(ph);
                }
            }
        }
        if (stateTicks >= SUMMON_LEN) {
            summonTimer = SUMMON_INTERVAL;
            setState(STATE_IDLE);
        }
    }

    // ---- 漏電（水没） ----

    private void tickStun() {
        if (this.isUnderWater()) stunWater = 40;
        else stunWater--;
        if (stateTicks % 10 == 0) {
            for (LivingEntity e : victims(this.getBoundingBox().inflate(6))) {
                if (e.isInWater()) e.hurt(this.damageSources().lightningBolt(), 4F);
            }
            if (level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1.5, getZ(), 30, 2.5, 1.0, 2.5, 0.6);
                sl.sendParticles(ParticleTypes.BUBBLE, getX(), getY() + 1.5, getZ(), 20, 2.0, 1.0, 2.0, 0.2);
            }
            playSound(SoundEvents.FIRE_EXTINGUISH, 1.0F, 1.6F);
        }
        if (stateTicks % 20 == 0) this.hurt(this.damageSources().drown(), 3.0F);
        if (stunWater <= 0) {
            setState(STATE_IDLE);
            cooldown = 20;
        }
    }

    // ---- 鉱石を食べる ----

    private BlockPos findOre() {
        if (!level().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return null;
        BlockPos c = this.blockPosition();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-10, -8, -10), c.offset(10, 3, 10))) {
            if (isFood(level().getBlockState(p))) {
                double d = p.distSqr(c);
                if (d < bd) { bd = d; best = p.immutable(); }
            }
        }
        return best;
    }

    private static boolean isFood(BlockState st) {
        return st.is(Tags.Blocks.ORES_IRON) || st.is(Tags.Blocks.ORES_COPPER) || st.is(Blocks.RAW_IRON_BLOCK) || st.is(Tags.Blocks.ORES_GOLD);
    }

    private void tickEat() {
        if (this.getTarget() != null || eatTarget == null || !isFood(level().getBlockState(eatTarget)) || stateTicks > 400) {
            eatTarget = null;
            setState(STATE_IDLE);
            return;
        }
        Vec3 c = Vec3.atCenterOf(eatTarget);
        Vec3 near = new Vec3(c.x, c.y + 1.5, c.z);
        faceTowards(c, 10F);
        if (this.position().distanceTo(near) > 3.0) {
            steer(near, 0.15);
            eatNear = 0;
            return;
        }
        eatNear++;
        this.setDeltaMovement(this.getDeltaMovement().scale(0.7));
        if (eatNear % 8 == 0) playSound(SoundEvents.GENERIC_EAT, 1.5F, 0.5F);
        if (level() instanceof ServerLevel sl && eatNear % 4 == 0) {
            sl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, level().getBlockState(eatTarget)),
                    c.x, c.y + 0.5, c.z, 8, 0.3, 0.3, 0.3, 0.1);
        }
        if (eatNear >= 40) {
            level().destroyBlock(eatTarget, false, this);
            this.heal(40.0F);
            setCharge(getCharge() + 20);
            playSound(SoundEvents.PLAYER_BURP, 2.0F, 0.5F);
            eatTarget = null;
            setState(STATE_IDLE);
        }
    }

    private void breakLeavesInTheWay() {
        if (!(this.horizontalCollision || this.verticalCollision) || grounded()) return;
        if (!level().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
        AABB box = this.getBoundingBox().inflate(0.3);
        for (BlockPos p : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ),
                Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
            if (level().getBlockState(p).is(BlockTags.LEAVES)) level().destroyBlock(p, false, this);
        }
        if (this.horizontalCollision) this.setDeltaMovement(this.getDeltaMovement().add(0, 0.12, 0));
    }

    // ------------------------------------------------------------------ 当たり

    private Vec3 forward() { return Vec3.directionFromRotation(0, this.getYRot()); }

    static boolean isVictim(LivingEntity e) {
        return e.isAlive() && !(e instanceof RaijuEntity) && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    private List<LivingEntity> victims(AABB box) {
        return level().getEntitiesOfClass(LivingEntity.class, box, RaijuEntity::isVictim);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypes.LIGHTNING_BOLT) || source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING)) return false;
        if (source.getEntity() instanceof RaijuEntity || source.getDirectEntity() instanceof RaijuPhantomEntity) return false;
        int st = getState();
        if (st == STATE_PURGE && stateTicks < PURGE_BREAK) amount *= 0.3F;
        if (st == STATE_STUN) amount *= 1.5F;
        if (st == STATE_DOWN || (st == STATE_GETUP && stateTicks < GETUP_EQUIP)) amount *= 1.6F; // ダウン中は無防備
        boolean r = super.hurt(source, amount);
        if (r && source.getEntity() instanceof Player) this.setPersistenceRequired();
        return r;
    }

    @Override public boolean isPushable() { return false; }
    @Override protected void pushEntities() {}
    @Override public boolean canBeLeashed(Player player) { return false; }

    @Override
    protected void tickDeath() {
        // 倒れるアニメーション（1 秒）を見せてから消える
        ++this.deathTime;
        if (this.deathTime >= 24 && !this.level().isClientSide()) {
            this.level().broadcastEntityEvent(this, (byte) 60);
            this.remove(RemovalReason.KILLED);
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide) for (RaijuArmorPieceEntity p : armorPieces()) p.discard();
        super.remove(reason);
    }

    // ------------------------------------------------------------------ ボスバー

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossEvent.removePlayer(player);
    }

    @Override
    public void setCustomName(Component name) {
        super.setCustomName(name);
        bossEvent.setName(this.getDisplayName());
    }

    // ------------------------------------------------------------------ 音

    @Override protected SoundEvent getAmbientSound() { return SoundEvents.RAVAGER_AMBIENT; }
    @Override protected SoundEvent getHurtSound(DamageSource src) { return isArmorOff() ? SoundEvents.RAVAGER_HURT : SoundEvents.IRON_GOLEM_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.RAVAGER_DEATH; }
    @Override public float getVoicePitch() { return 0.65F; }
    @Override protected float getSoundVolume() { return 2.5F; }

    // ------------------------------------------------------------------ 保存

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Phase2", isPhase2());
        tag.putInt("Charge", getCharge());
        if (altar != null) tag.putLong("Altar", altar.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.getBoolean("Phase2")) {
            this.entityData.set(DATA_PHASE2, true);
            this.entityData.set(DATA_ARMOR_OFF, true);
            bossEvent.setColor(BossEvent.BossBarColor.PINK);
        }
        setCharge(tag.getInt("Charge"));
        if (tag.contains("Altar")) altar = BlockPos.of(tag.getLong("Altar"));
        if (this.hasCustomName()) bossEvent.setName(this.getDisplayName());
    }

    // ------------------------------------------------------------------ 自然に湧く条件

    public static boolean checkSpawn(EntityType<RaijuEntity> type, LevelAccessor level, MobSpawnType reason, BlockPos pos, RandomSource random) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return false;
        if (reason == MobSpawnType.SPAWNER || reason == MobSpawnType.SPAWN_EGG || reason == MobSpawnType.COMMAND) return true;
        if (random.nextInt(8) != 0) return false;
        if (pos.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) - 1) return false;
        if (!level.getBlockState(pos.below()).isSolid()) return false;
        return level.getEntitiesOfClass(RaijuEntity.class, new AABB(pos).inflate(96), e -> true).isEmpty();
    }

    // ------------------------------------------------------------------ クライアントの見た目（粒子）

    private void clientFx() {
        // 第二形態: 速く動くと残像が残る
        while (!trail.isEmpty() && this.tickCount - trail.peekFirst().tick() > GHOST_LIFE) trail.pollFirst();
        if (isPhase2() && !isDeadOrDying()) {
            Vec3 d = this.position().subtract(this.xo, this.yo, this.zo);
            if (d.lengthSqr() > 0.12 * 0.12) {
                trail.addLast(new Ghost(this.position(), this.yBodyRot, this.tickCount, ghostHue++));
                if (trail.size() > 10) trail.pollFirst();
            }
        }
        RandomSource r = this.random;
        int st = getState();
        boolean p2 = isPhase2();
        if (this.isDeadOrDying()) return;
        // 帯電のパリパリという音
        float elec = electrified(0);
        if (elec > 0.45F && this.tickCount % Math.max(3, (int) (9 - elec * 6)) == 0) {
            level().playLocalSound(getX(), getY() + 2, getZ(), SoundEvents.FIREWORK_ROCKET_TWINKLE, getSoundSource(),
                    0.35F + elec * 0.4F, 1.5F + r.nextFloat() * 0.4F, false);
        }
        for (int i = 0; i < (p2 ? 3 : 1); i++) {
            double x = getX() + (r.nextDouble() - 0.5) * 3.2, y = getY() + 0.8 + r.nextDouble() * 3.0, z = getZ() + (r.nextDouble() - 0.5) * 3.2;
            level().addParticle(FxParticleOptions.of(ModParticles.GLOW, PURPLE, 0.25F + r.nextFloat() * 0.25F, 6 + r.nextInt(6)), x, y, z, 0, 0.01, 0);
        }
        if (r.nextInt(p2 ? 2 : 5) == 0) {
            level().addParticle(ParticleTypes.ELECTRIC_SPARK, getX() + (r.nextDouble() - 0.5) * 3, getY() + 1 + r.nextDouble() * 3, getZ() + (r.nextDouble() - 0.5) * 3, 0, 0, 0);
        }
        if (!grounded() && tickCount % 3 == 0) {
            double a = r.nextDouble() * Math.PI * 2;
            level().addParticle(FxParticleOptions.of(ModParticles.MIST, 0x6A3AC0, 1.2F, 18), getX() + Math.cos(a) * 1.5, getY() - 0.2, getZ() + Math.sin(a) * 1.5, 0, -0.02, 0);
        }
        float t = stateTime(0);
        if (st == STATE_TAIL_BEAM) beamChargeFx(this, t, hornTip(), tailTip());
        if (st == STATE_FIDGET && this.entityData.get(DATA_VARIANT) == 2 && t > 14 && t < 38 && r.nextInt(2) == 0) {
            Vec3 tip = this.position().add(new Vec3(0, 6.6, -0.6).yRot(-this.yBodyRot * Mth.DEG_TO_RAD));
            level().addParticle(ParticleTypes.ELECTRIC_SPARK, tip.x, tip.y, tip.z, (r.nextDouble() - 0.5) * 0.3, 0.05, (r.nextDouble() - 0.5) * 0.3);
            level().addParticle(FxParticleOptions.of(ModParticles.GLOW, 0xFF8AE8, 0.5F, 3), tip.x, tip.y, tip.z, 0, 0, 0);
        }
        float charge = getCharge() / (float) MAX_CHARGE;
        if (charge > 0.5F && r.nextFloat() < charge * 0.6F) {
            Vec3 mane = this.position().add(new Vec3((r.nextDouble() - 0.5) * 1.2, 4.5, 0.7).yRot(-this.yBodyRot * Mth.DEG_TO_RAD));
            level().addParticle(FxParticleOptions.of(ModParticles.GLOW, 0xC890FF, 0.35F, 6), mane.x, mane.y, mane.z, 0, 0.05, 0);
        }
        if (st == STATE_CHARGE) {
            // 突進: 溜めで体に雷が集まり、駆ける間は全身から火花を散らす
            boolean dash = t >= CHARGE_WINDUP && t < CHARGE_WINDUP + CHARGE_DASH;
            int n = dash ? 4 : (int) (t / 4);
            for (int i = 0; i < n; i++) {
                double x = getX() + (r.nextDouble() - 0.5) * 3.4, y = getY() + 0.6 + r.nextDouble() * 3.2, z = getZ() + (r.nextDouble() - 0.5) * 3.4;
                level().addParticle(ParticleTypes.ELECTRIC_SPARK, x, y, z, (r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.4);
                if (dash) level().addParticle(FxParticleOptions.of(ModParticles.GLOW, 0xC080FF, 0.5F + r.nextFloat() * 0.4F, 8), x, y, z, 0, 0, 0);
            }
        }
        if (st == STATE_RUSH) {
            for (int i = 0; i < 3; i++) {
                level().addParticle(ParticleTypes.ELECTRIC_SPARK, getX() + (r.nextDouble() - 0.5) * 5, getY() + 0.5 + r.nextDouble() * 4, getZ() + (r.nextDouble() - 0.5) * 5,
                        (r.nextDouble() - 0.5) * 0.6, (r.nextDouble() - 0.5) * 0.6, (r.nextDouble() - 0.5) * 0.6);
            }
        }
        if (st == STATE_DOWN && r.nextInt(3) == 0) {
            level().addParticle(ParticleTypes.ELECTRIC_SPARK, getX() + (r.nextDouble() - 0.5) * 3, getY() + 0.5 + r.nextDouble(), getZ() + (r.nextDouble() - 0.5) * 3, 0, 0.1, 0);
        }
        if (st == STATE_PURGE && t > 20 && t < 28) {
            for (int i = 0; i < 12; i++) {
                level().addParticle(ParticleTypes.LARGE_SMOKE, getX() + (r.nextDouble() - 0.5) * 3, getY() + 1 + r.nextDouble() * 3, getZ() + (r.nextDouble() - 0.5) * 3,
                        (r.nextDouble() - 0.5) * 0.5, 0.1, (r.nextDouble() - 0.5) * 0.5);
            }
        }
    }

    /** 帯電の強さ 0〜1（体のまわりの小さな雷の数と音に使う） */
    public float electrified(float partial) {
        if (isDeadOrDying()) return 0F;
        int st = getState();
        float t = stateTime(partial);
        float k = Mth.clamp((getCharge() / (float) MAX_CHARGE - 0.4F) / 0.6F, 0F, 1F);
        if (isPhase2()) k = Math.max(k, 0.3F);
        if (st == STATE_CHARGE) k = Math.max(k, Math.min(1F, t / CHARGE_WINDUP));
        if (st == STATE_RUSH || st == STATE_PURGE || st == STATE_STUN) k = 1F;
        if (st == STATE_TAIL_BEAM && t >= BEAM_HORN && t < BEAM_FIRE + 6) k = Math.max(k, Mth.clamp((t - BEAM_HORN) / (BEAM_FIRE - BEAM_HORN), 0.3F, 1F));
        if (st == STATE_TAIL_SWEEP && t < SWEEP_SPIN_END) k = Math.max(k, 0.6F);
        return k;
    }

    /** 尾の雷の溜め: 角へ粒子が集まり → 体を伝って尾へ → 尾の先の間に雷の玉が育つ（雷獣と幻影で共通） */
    static void beamChargeFx(Entity e, float t, Vec3 horn, Vec3 tail) {
        RandomSource r = e.level().random;
        if (t < BEAM_HORN + 4) {
            for (int i = 0; i < 4; i++) {
                Vec3 from = horn.add((r.nextDouble() - 0.5) * 10, (r.nextDouble() - 0.3) * 8, (r.nextDouble() - 0.5) * 10);
                Vec3 v = horn.subtract(from).scale(0.09);
                e.level().addParticle(FxParticleOptions.of(ModParticles.GLOW, 0xD8C0FF, 0.2F, 11), from.x, from.y, from.z, v.x, v.y, v.z);
            }
        } else if (t < BEAM_FIRE) {
            if (t < BEAM_RAISE + 4) {
                for (int i = 0; i < 2; i++) {
                    Vec3 p = horn.lerp(tail, r.nextDouble());
                    e.level().addParticle(FxParticleOptions.of(ModParticles.GLOW, 0xB070FF, 0.3F, 5), p.x, p.y, p.z, 0, 0, 0);
                }
            }
            if (t >= BEAM_RAISE) {
                float grow = Mth.clamp((t - BEAM_RAISE) / (BEAM_FIRE - BEAM_RAISE), 0F, 1F);
                for (int i = 0; i < 1 + (int) (grow * 4); i++) {
                    Vec3 from = tail.add((r.nextDouble() - 0.5) * 6, (r.nextDouble() - 0.5) * 6, (r.nextDouble() - 0.5) * 6);
                    Vec3 v = tail.subtract(from).scale(0.12);
                    e.level().addParticle(FxParticleOptions.of(ModParticles.GLOW, 0xE0C8FF, 0.18F, 8), from.x, from.y, from.z, v.x, v.y, v.z);
                }
                e.level().addParticle(FxParticleOptions.of(ModParticles.GLOW, 0xFF8AE8, 0.4F + grow * 1.4F, 3), tail.x, tail.y, tail.z, 0, 0, 0);
                if (r.nextFloat() < 0.5F) {
                    e.level().addParticle(ParticleTypes.ELECTRIC_SPARK, tail.x, tail.y, tail.z,
                            (r.nextDouble() - 0.5) * 0.5, (r.nextDouble() - 0.5) * 0.5, (r.nextDouble() - 0.5) * 0.5);
                }
            }
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 128 * 128;
    }
}
