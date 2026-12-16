package luckytail.katanacraft.entity.arachne;

import luckytail.katanacraft.entity.SlashWaveEntity;
import luckytail.katanacraft.meikai.MeikaiGateFeature;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CArachneWarnPacket;
import luckytail.katanacraft.network.S2CMeishiPacket;
import luckytail.katanacraft.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * アラクネ: 冥界の門の門番。蜘蛛の下半身と人の上半身を持ち、大鎌を振るう。
 * 糸を張り巡らせて宙を移動し、上からも攻めてくる。体力が半分を切ると第二形態（二本脚・背に蜘蛛脚の羽）になる。
 * 倒すと門の封印がほどける。冥糸の素材を落とす。
 */
public class ArachneEntity extends Monster implements software.bernie.geckolib.animatable.GeoEntity {
    // ---- 技 ----
    public static final int A_NONE = 0, A_LEG_SLASH = 1, A_VENOM = 2, A_SUMMON = 3, A_CHARGE = 4, A_DEATH_BLADE = 5,
            A_TRAP = 6, A_SNARE = 7, A_LEAP = 8, A_DROP = 9, A_COMBO = 10, A_SKY_DROP = 11, A_LINE_DASH = 12,
            A_SCYTHE = 13, A_WAVES = 14, A_FLURRY_ULT = 15, A_REEL = 16,
            A_COMBO_SPIN = 17, A_COMBO_SLAM = 18, A_TRANSFORM = 20;
    public static final int FLURRY_END = 124;
    /** 糸から落ちる攻撃の範囲 */
    private static final float DROP_R = 8.0F, SKY_DROP_R = 9.5F;

    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(ArachneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ATTACK = SynchedEntityData.defineId(ArachneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ATTACK_SEQ = SynchedEntityData.defineId(ArachneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> HANGING = SynchedEntityData.defineId(ArachneEntity.class, EntityDataSerializers.BOOLEAN);

    private static final DustParticleOptions BLACK = new DustParticleOptions(new Vector3f(0.05F, 0.0F, 0.07F), 1.6F);
    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.6F, 0.22F, 0.95F), 1.2F);

    private final ServerBossEvent bossEvent = new ServerBossEvent(Component.translatable("entity.katanacraft.arachne"),
            BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);

    // ---- サーバー側の状態 ----
    @Nullable
    private BlockPos gate;
    /** 戦う広間の中心（床） */
    @Nullable
    private BlockPos arena;
    private Direction.Axis gateAxis = Direction.Axis.X;
    private int attackTicks;
    private int cooldown = 40;
    private int lastAttack;
    private int hangAttacks;
    private int ultCooldown = 200;
    @Nullable
    private Vec3 hangPos, leapFrom, leapTo;
    private int leapT, leapDur;
    private Vec3 dashDir = Vec3.ZERO;
    private float dashLen = 16F;
    @Nullable
    private Vec3 aimPos;
    private final Set<Integer> hitOnce = new HashSet<>();
    private final List<Vec3> canopy = new ArrayList<>();

    private final software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache geoCache =
            software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    @Override
    public void registerControllers(software.bernie.geckolib.core.animation.AnimatableManager.ControllerRegistrar controllers) {
        // 動きは ArachneGeoModel が手続きで作る
    }

    @Override
    public software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    // ---- クライアント側（動きの時計） ----
    private int clientAttackStart, clientSeq = -1, clientTransformStart = -1000;

    public ArachneEntity(EntityType<? extends ArachneEntity> type, Level level) {
        super(type, level);
        this.xpReward = 300;
        this.setMaxUpStep(1.5F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 640.0)
                .add(Attributes.ARMOR, 10.0)
                .add(Attributes.ARMOR_TOUGHNESS, 4.0)
                .add(Attributes.ATTACK_DAMAGE, 10.0)
                .add(Attributes.MOVEMENT_SPEED, 0.27)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(PHASE, 1);
        entityData.define(ATTACK, A_NONE);
        entityData.define(ATTACK_SEQ, 0);
        entityData.define(HANGING, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                p -> !(p instanceof Player pl && (pl.isCreative() || pl.isSpectator())) && (gate == null || p.distanceToSqr(Vec3.atCenterOf(gate)) < 34 * 34)));
    }

    public void setGate(BlockPos pos, Direction.Axis axis) {
        this.gate = pos.immutable();
        this.gateAxis = axis;
    }

    public void setArena(BlockPos pos) {
        this.arena = pos.immutable();
    }

    private Vec3 arenaCenter() {
        if (arena != null) return Vec3.atBottomCenterOf(arena);
        if (gate != null) return Vec3.atBottomCenterOf(gate).add(0, 0, 6);
        return position();
    }

    // ------------------------------------------------------------------ 見た目用

    public int getPhase() {
        return entityData.get(PHASE);
    }

    public int getAttack() {
        return entityData.get(ATTACK);
    }

    /** 第二形態の羽は当たり判定より大きく広がるので、画面の端で消えないように */
    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(getPhase() >= 2 ? 3.5 : 2.0, 2.0, getPhase() >= 2 ? 3.5 : 2.0);
    }

    public boolean isHanging() {
        return entityData.get(HANGING);
    }

    /** 技を始めてからの tick（クライアント） */
    public float attackTime(float partial) {
        return tickCount - clientAttackStart + partial;
    }

    /** 変身の進み 0..1 */
    public float transformProgress(float partial) {
        float u = (tickCount - clientTransformStart + partial) / 60F;
        return u < 0 || u > 1 ? 0F : u;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == PHASE) refreshDimensions();
        if (level().isClientSide && (key == ATTACK_SEQ || key == ATTACK)) {
            int seq = entityData.get(ATTACK_SEQ);
            if (seq != clientSeq) {
                clientSeq = seq;
                clientAttackStart = tickCount;
                if (getAttack() == A_TRANSFORM) clientTransformStart = tickCount;
            }
        }
    }

    // ------------------------------------------------------------------ 毎tick

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (getPhase() >= 2 && random.nextInt(3) == 0) {
                level().addParticle(ParticleTypes.SOUL, getRandomX(0.8), getY(0.4 + random.nextDouble() * 0.6), getRandomZ(0.8), 0, 0.02, 0);
            }
            if (getAttack() == A_FLURRY_ULT && attackTime(0) < 50) {
                for (int i = 0; i < 3; i++) level().addParticle(ParticleTypes.REVERSE_PORTAL, getRandomX(3), getY(0.5), getRandomZ(3), 0, 0.05, 0);
            }
        }
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel sl = (ServerLevel) level();
        bossEvent.setProgress(getHealth() / getMaxHealth());
        if (ultCooldown > 0) ultCooldown--;
        LivingEntity t = getTarget();
        if (t != null && (!t.isAlive() || (t instanceof Player pl && (pl.isCreative() || pl.isSpectator()))
                || (gate != null && t.distanceToSqr(Vec3.atCenterOf(gate)) > 40 * 40))) {
            setTarget(null);
            t = null;
        }
        // 宙を移る・ぶら下がる
        if (leapTo != null) {
            tickLeap();
        } else if (isHanging() && hangPos != null) {
            setPos(hangPos.x, hangPos.y, hangPos.z);
            setDeltaMovement(Vec3.ZERO);
            fallDistance = 0;
        }
        // 第二形態へ
        if (getPhase() == 1 && getHealth() <= getMaxHealth() * 0.5F && getAttack() != A_TRANSFORM) {
            if (isHanging()) setHanging(false, null);
            startAttack(A_TRANSFORM);
        }
        if (getAttack() != A_NONE) {
            tickAttack(sl, t);
            attackTicks++;
            return;
        }
        if (t == null) {
            idle();
            return;
        }
        getLookControl().setLookAt(t, 30F, 30F);
        if (!isHanging()) {
            double d = distanceTo(t);
            if (d > 4.5) getNavigation().moveTo(t, getPhase() >= 2 ? 1.25 : 1.0);
            else getNavigation().stop();
        }
        if (--cooldown <= 0) chooseAttack(t);
    }

    /** 相手がいない: 門の前へ戻り、少しずつ傷を癒す */
    private void idle() {
        if (isHanging()) {
            setHanging(false, null);
        }
        if (gate != null || arena != null) {
            Vec3 home = arenaCenter().add(0, 0, 3);
            if (distanceToSqr(home) > 36 && getNavigation().isDone()) getNavigation().moveTo(home.x, home.y, home.z, 1.0);
        }
        if (tickCount % 20 == 0 && getHealth() < getMaxHealth()) heal(2F);
    }

    private void chooseAttack(LivingEntity t) {
        double d = distanceTo(t);
        List<Integer> pool = new ArrayList<>();
        if (getPhase() == 1) {
            if (isHanging()) {
                pool.add(A_VENOM);
                pool.add(A_DEATH_BLADE);
                pool.add(A_SUMMON);
                if (hangAttacks >= 2) {
                    pool.add(A_DROP);
                    pool.add(A_DROP);
                }
                if (hangAttacks >= 4) pool = new ArrayList<>(List.of(A_DROP));
            } else {
                if (d < 5.5) {
                    pool.add(A_LEG_SLASH);
                    pool.add(A_LEG_SLASH);
                    pool.add(A_TRAP);
                }
                if (d >= 4) {
                    pool.add(A_VENOM);
                    pool.add(A_CHARGE);
                    pool.add(A_SNARE);
                }
                pool.add(A_DEATH_BLADE);
                if (d < 14) pool.add(A_TRAP);
                pool.add(A_SUMMON);
                pool.add(A_LEAP);
            }
        } else {
            if (isHanging()) {
                pool.add(A_WAVES);
                pool.add(A_SKY_DROP);
                pool.add(A_SKY_DROP);
            } else {
                if (d < 6) {
                    pool.add(A_COMBO);
                    pool.add(A_SCYTHE);
                    pool.add(A_SCYTHE);
                }
                pool.add(A_WAVES);
                pool.add(A_LINE_DASH);
                pool.add(A_SKY_DROP);
                pool.add(A_SNARE);
                pool.add(A_REEL);
                if (d < 9) pool.add(A_COMBO);
                if (ultCooldown <= 0 && d < 10) {
                    pool.add(A_FLURRY_ULT);
                    pool.add(A_FLURRY_ULT);
                }
            }
        }
        List<Integer> pick = new ArrayList<>(pool);
        if (pick.stream().anyMatch(x -> x != lastAttack)) pick.removeIf(x -> x == lastAttack);
        startAttack(pick.get(random.nextInt(pick.size())));
    }

    private void startAttack(int a) {
        lastAttack = a;
        attackTicks = 0;
        hitOnce.clear();
        aimPos = getTarget() != null ? getTarget().position() : null;
        entityData.set(ATTACK, a);
        entityData.set(ATTACK_SEQ, entityData.get(ATTACK_SEQ) + 1);
        getNavigation().stop();
        if (isHanging()) hangAttacks++;
    }

    private void endAttack(int cool) {
        entityData.set(ATTACK, A_NONE);
        cooldown = cool + random.nextInt(10);
    }

    // ================================================================== 技

    private void tickAttack(ServerLevel sl, @Nullable LivingEntity t) {
        int at = attackTicks;
        int a = getAttack();
        if (t != null && a != A_CHARGE && a != A_LINE_DASH && a != A_FLURRY_ULT && a != A_COMBO_SPIN && !(a == A_COMBO_SLAM && at >= 16)) faceTo(t.position());
        switch (a) {
            case A_LEG_SLASH -> {
                if (at == 2) sound(SoundEvents.SPIDER_AMBIENT, 1.4F, 0.5F);
                if (at == 9 || at == 15) {
                    hitArc(4.8, 75, dmg(1.1F), 0.4);
                    moon(front(2.6).add(0, 1.0, 0), at == 9 ? 30F : 150F, 2.4F);
                    crackSector(position(), yBodyRot, 4.8F, 55F);
                    sound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.6F);
                }
                if (at >= 26) endAttack(14);
            }
            case A_VENOM -> {
                if (at == 4) sound(SoundEvents.SPIDER_AMBIENT, 1.2F, 1.3F);
                if (t != null && (at == 10 || at == 15 || at == 20)) {
                    ArachneVenom v = new ArachneVenom(sl, this);
                    Vec3 from = front(1.6).add(0, getPhase() == 1 ? 1.0 : 2.4, 0);
                    v.setPos(from.x, from.y, from.z);
                    Vec3 aim = t.position().add(t.getDeltaMovement().scale(8)).add(0, t.getBbHeight() * 0.4, 0).subtract(from);
                    double h = Math.sqrt(aim.x * aim.x + aim.z * aim.z);
                    v.shoot(aim.x, aim.y + h * 0.18, aim.z, 1.35F, 3F);
                    sl.addFreshEntity(v);
                    sound(SoundEvents.LLAMA_SPIT, 1.0F, 0.6F);
                }
                if (at >= 30) endAttack(16);
            }
            case A_SUMMON -> {
                if (at == 2) sound(SoundEvents.SPIDER_AMBIENT, 1.6F, 1.7F);
                if (at == 15 && t != null) {
                    summonSpiderlings(sl, t);
                    crackCircle(position(), 3.5F, 0.7F, 70);
                    sl.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.3, getZ(), 24, 1.6, 0.2, 1.6, 0.05);
                }
                if (at >= 30) endAttack(20);
            }
            case A_CHARGE -> {
                if (at == 0 && t != null) {
                    dashDir = flat(t.position().subtract(position()));
                    faceDir(dashDir);
                    warnLine(position(), dashDir, 16, 3.0F, 14);
                    sound(SoundEvents.RAVAGER_ROAR, 0.6F, 1.6F);
                }
                if (at >= 14 && at < 26) {
                    setDeltaMovement(dashDir.x * 1.3, getDeltaMovement().y, dashDir.z * 1.3);
                    hitBox(getBoundingBox().inflate(1.0), dmg(1.4F), 1.2);
                    if ((at - 14) % 3 == 0) crackLine(position().subtract(dashDir.scale(1.5)), dashDir, 4.5F, 2.6F);
                    if (horizontalCollision) {
                        attackTicks = 26;
                        crackCircle(position(), 3.0F, 1.0F, 80);
                        sound(SoundEvents.GENERIC_EXPLODE, 0.6F, 0.8F);
                    }
                    if (at % 2 == 0) sl.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 0.2, getZ(), 3, 0.6, 0.05, 0.6, 0.02);
                }
                if (at >= 30) endAttack(18);
            }
            case A_DEATH_BLADE -> {
                if (at == 2) sound(SoundEvents.SOUL_ESCAPE, 1.4F, 0.5F);
                if (at == 12 && t != null) {
                    wave(t.position().add(0, 0.5, 0), 0F, dmg(1.2F), 1.7F);
                    crackLine(position(), flat(t.position().subtract(position())), 8F, 1.8F);
                }
                if (at >= 28) endAttack(16);
            }
            case A_TRAP -> {
                if (at == 15 && t != null) {
                    trapWeb(sl, t.position());
                    crackCircle(t.position(), 2.2F, 0.4F, 60);
                }
                if (at >= 30) endAttack(18);
            }
            case A_SNARE -> {
                if (at == 12 && t != null) {
                    snareWeb(sl, t.position());
                    crackCircle(t.position(), 2.2F, 0.4F, 60);
                }
                if (at >= 26) endAttack(14);
            }
            case A_LEAP -> {
                if (at == 0) {
                    ensureCanopy(sl);
                    Vec3 hp = canopy.isEmpty() ? position().add(0, 12, 0) : canopy.get(random.nextInt(canopy.size()));
                    crackCircle(position(), 3.0F, 0.6F, 60);   // 跳んだ足もと
                    startLeap(hp, 14);
                    sound(SoundEvents.SPIDER_STEP, 2.0F, 0.5F);
                }
                if (at >= 16) {
                    hangAttacks = 0;
                    endAttack(10);
                }
            }
            case A_DROP -> {
                if (at == 0) warnCircle(groundBelow(position()), DROP_R, 12);
                if (at == 12) setHanging(false, null);
                if (at > 12 && onGround()) {
                    hitCircle(position(), DROP_R, dmg(1.2F), 0.9);
                    impact(sl, DROP_R);
                    crackCircle(position(), DROP_R, 1.5F, 130);
                    for (int i = 0; i < 8; i++) {
                        double ang = i * Math.PI / 4;
                        moon(position().add(Math.cos(ang) * 3.5, 0.8, Math.sin(ang) * 3.5), i * 45F + 90F, 2.4F);
                    }
                    endAttack(14);
                } else if (at > 60) endAttack(10);
            }
            case A_TRANSFORM -> tickTransform(sl, at);
            case A_COMBO -> tickCombo(sl, t, at);
            case A_COMBO_SPIN -> tickComboSpin(sl, t, at);
            case A_COMBO_SLAM -> tickComboSlam(sl, t, at);
            case A_SKY_DROP -> tickSkyDrop(sl, t, at);
            case A_LINE_DASH -> {
                if (at == 0 && t != null) {
                    dashDir = flat(t.position().subtract(position()));
                    faceDir(dashDir);
                    double len = clipLength(dashDir, 22);
                    warnLine(position(), dashDir, (float) len, 3.0F, 22);
                    dashLen = (float) len;
                    sound(SoundEvents.WITHER_SHOOT, 0.6F, 0.6F);
                }
                if (at == 22) {
                    crackLine(position(), dashDir, dashLen, 3.0F);
                    sound(SoundEvents.GENERIC_EXPLODE, 0.5F, 1.2F);
                }
                if (at >= 22 && at < 32) {
                    setNoGravity(true);
                    setDeltaMovement(dashDir.scale(2.3));
                    hitBox(getBoundingBox().inflate(1.2), dmg(1.6F), 1.5);
                    sl.sendParticles(BLACK, getX(), getY(1), getZ(), 6, 0.6, 0.8, 0.6, 0);
                    if (at % 2 == 0) moon(position().add(0, 1.5, 0), random.nextFloat() * 360F, 1.6F);
                }
                if (at == 32) {
                    setNoGravity(false);
                    setDeltaMovement(Vec3.ZERO);
                    crackCircle(groundBelow(position().add(0, 1, 0)), 3.5F, 1.0F, 90);
                }
                if (at >= 44) endAttack(14);
            }
            case A_SCYTHE -> {
                int k = at - 10;
                if (k >= 0 && k % 18 == 6 && k / 18 < 2) {
                    hitArc(5.6, 85, dmg(1.3F), 0.5);
                    moon(front(2.8).add(0, 1.8, 0), k / 18 == 0 ? 20F : 160F, 2.8F);
                    crackSector(position(), yBodyRot, 5.6F, 70F);
                    sound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.5F);
                }
                if (at >= 46) endAttack(12);
            }
            case A_WAVES -> {
                int k = at - 10;
                if (at == 0) sound(SoundEvents.SOUL_ESCAPE, 1.4F, 0.4F);
                if (k >= 0 && k % 10 == 3 && k / 10 < 5 && t != null) {
                    float spread = ((k / 10) % 2 == 0 ? 1 : -1) * (k / 10) * 4F;
                    wave(t.position().add(0, 0.5, 0), spread, dmg(1.0F), 1.5F);
                    crackLine(position(), flat(t.position().subtract(position())).yRot(spread * Mth.DEG_TO_RAD), 6F, 1.4F);
                }
                if (at >= 62) endAttack(16);
            }
            case A_FLURRY_ULT -> tickFlurryUlt(sl, t, at);
            case A_REEL -> tickReel(sl, at);
            default -> endAttack(10);
        }
    }

    // ---- 第二形態へ ----
    private void tickTransform(ServerLevel sl, int at) {
        setDeltaMovement(0, getDeltaMovement().y, 0);
        if (at == 0) {
            sound(SoundEvents.WITHER_SPAWN, 0.6F, 1.4F);
            sound(SoundEvents.SPIDER_DEATH, 1.6F, 0.5F);
        }
        if (at < 30 && at % 3 == 0) sl.sendParticles(BLACK, getX(), getY(1), getZ(), 20, 1.2, 1.2, 1.2, 0);
        if (at == 30) {
            entityData.set(PHASE, 2);
            refreshDimensions();
            crackCircle(position(), 7.0F, 1.6F, 160);
            sl.sendParticles(ParticleTypes.SOUL, getX(), getY(0.6), getZ(), 60, 1.5, 1.5, 1.5, 0.08);
            sl.sendParticles(VIOLET, getX(), getY(0.6), getZ(), 60, 2.0, 2.0, 2.0, 0);
            sound(SoundEvents.ENDER_DRAGON_GROWL, 0.8F, 1.6F);
            var sp = getAttribute(Attributes.MOVEMENT_SPEED);
            if (sp != null) sp.setBaseValue(0.32);
            // まわりを吹き飛ばす
            for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(5), this::isFoe)) {
                Vec3 d = flat(e.position().subtract(position()));
                e.knockback(1.5, -d.x, -d.z);
            }
            bossEvent.setColor(BossEvent.BossBarColor.RED);
            ultCooldown = 160;
        }
        if (at >= 60) endAttack(10);
    }

    // ---- 糸から落ちて円形の範囲を叩き割る ----
    private void tickSkyDrop(ServerLevel sl, @Nullable LivingEntity t, int at) {
        if (at == 0) {
            Vec3 base = t != null ? t.position() : position();
            Vec3 ceil = wallHit(base.add(0, 1, 0), new Vec3(0, 1, 0), 14);
            double hgt = ceil == null ? 12 : Math.max(4, ceil.y - base.y - 4.5);
            Vec3 up = base.add(0, hgt, 0);
            ensureCanopy(sl);
            startLeap(up, 12);
            sound(SoundEvents.SPIDER_STEP, 2.0F, 0.5F);
        }
        if (at == 14) {
            aimPos = groundBelow(t != null ? t.position() : position());
            warnCircle(aimPos, SKY_DROP_R, 24);
            sound(SoundEvents.WARDEN_SONIC_CHARGE, 0.7F, 1.2F);
        }
        if (at == 38 && aimPos != null) {
            setHanging(false, null);
            startLeap(aimPos, 6);
        }
        if (at == 44 && aimPos != null) {
            setPos(aimPos.x, aimPos.y, aimPos.z);
            unstuck();
            hitCircle(aimPos, SKY_DROP_R, dmg(2.0F), 1.3);
            impact(sl, SKY_DROP_R);
            crackCircle(aimPos, SKY_DROP_R, 2.0F, 160);
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6;
                moon(aimPos.add(Math.cos(a) * 4.5, 1.0, Math.sin(a) * 4.5), i * 30F + 90F, 3.0F);
            }
            sound(SoundEvents.WARDEN_SONIC_BOOM, 0.6F, 0.7F);
        }
        if (at >= 60) endAttack(14);
    }

    // ---- 長い溜めから羽で斬り刻み、背後に回って大鎌 ----
    private void tickFlurryUlt(ServerLevel sl, @Nullable LivingEntity t, int at) {
        Vec3 c = position();
        float r = 9F;
        setDeltaMovement(0, getDeltaMovement().y, 0);
        if (at == 0) {
            ultCooldown = 700;
            warnCircle(c, r, 50);
            sound(SoundEvents.WARDEN_SONIC_CHARGE, 1.0F, 0.6F);
            sound(SoundEvents.SOUL_ESCAPE, 1.6F, 0.3F);
        }
        if (at == 50) crackCircle(c, r, 1.2F, 140);
        if (at >= 50 && at < 100) {
            if (at % 2 == 0) {
                for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r, 4, r),
                        e -> isFoe(e) && e.distanceToSqr(c.x, e.getY(), c.z) < r * r)) {
                    e.invulnerableTime = 0;
                    e.hurt(damageSources().mobAttack(this), dmg(0.28F));
                    e.invulnerableTime = 0;
                }
            }
            for (int i = 0; i < 2; i++) {
                double ang = random.nextDouble() * Math.PI * 2, dd = Math.sqrt(random.nextDouble()) * r;
                moon(c.add(Math.cos(ang) * dd, 0.5 + random.nextDouble() * 2.5, Math.sin(ang) * dd), random.nextFloat() * 360F, 1.0F + random.nextFloat() * 1.6F);
            }
            if (at % 3 == 0) sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.9F, 1.2F + random.nextFloat() * 0.6F);
        }
        if (at == 100 && t != null) {
            // 背後に回る
            Vec3 behind = t.position().subtract(flat(t.getLookAngle()).scale(2.8));
            sl.sendParticles(BLACK, getX(), getY(1), getZ(), 30, 0.8, 1.2, 0.8, 0);
            teleportTo(behind.x, t.getY(), behind.z);
            faceTo(t.position());
            sl.sendParticles(BLACK, getX(), getY(1), getZ(), 30, 0.8, 1.2, 0.8, 0);
            sound(SoundEvents.ENDERMAN_TELEPORT, 1.0F, 0.6F);
            warnSector(position(), getYRot(), 5.5F, 100F, 10);
        }
        if (at == 110) {
            hitArc(5.5, 100, dmg(2.2F), 0.8);
            moon(front(2.8).add(0, 1.6, 0), 15F, 3.6F);
            moon(front(2.4).add(0, 1.0, 0), 165F, 3.0F);
            crackSector(position(), yBodyRot, 6.0F, 100F);
            sound(SoundEvents.PLAYER_ATTACK_STRONG, 1.4F, 0.5F);
            sound(SoundEvents.WITHER_BREAK_BLOCK, 0.5F, 1.4F);
        }
        if (at >= FLURRY_END) endAttack(20);
    }

    // ---- 糸を大鎌で巻き取り、引き寄せて刈る ----
    private void tickReel(ServerLevel sl, int at) {
        float r = 14F;
        setDeltaMovement(0, getDeltaMovement().y, 0);
        if (at == 0) {
            // まわりに糸を張り巡らせる
            for (int i = 0; i < 8; i++) {
                double ang = i * Math.PI / 4 + random.nextDouble() * 0.3;
                Vec3 from = position().add(0, 2.2, 0);
                Vec3 end = wallOrFar(from, new Vec3(Math.cos(ang), -0.05 + random.nextDouble() * 0.35, Math.sin(ang)), r + 6);
                ArachneStrand.spawn(sl, this, from, end, ArachneStrand.KIND_SNARE, 120);
            }
            warnCircle(position(), r, 26);
            sound(SoundEvents.WOOL_PLACE, 1.6F, 0.5F);
        }
        if (at >= 26 && at < 44) {
            // 糸を巻き取る
            for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r, 6, r), e -> isFoe(e) && e.distanceTo(this) < r + 1)) {
                Vec3 to = position().subtract(e.position());
                if (to.length() > 3.2) {
                    Vec3 v = to.normalize().scale(Math.min(1.3, 0.4 + to.length() * 0.12));
                    e.setDeltaMovement(v.x, Math.max(0.1, v.y), v.z);
                    e.hurtMarked = true;
                }
                if (at == 26) {
                    ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> this),
                            new S2CMeishiPacket(S2CMeishiPacket.THREAD, getId(), 1, e.getX(), e.getY(0.6), e.getZ(), 0, 0));
                }
            }
            if (at % 4 == 0) sound(SoundEvents.FISHING_BOBBER_RETRIEVE, 1.2F, 0.6F);
            for (ArachneStrand s : sl.getEntitiesOfClass(ArachneStrand.class, getBoundingBox().inflate(r + 4))) {
                if (at == 43) s.discard();
            }
        }
        if (at == 46) {
            hitCircle(position(), 5.8, dmg(1.8F), 0.8);
            crackCircle(position(), 5.8F, 1.2F, 100);
            for (int i = 0; i < 6; i++) moon(position().add(Math.cos(i * Math.PI / 3) * 3, 1.4, Math.sin(i * Math.PI / 3) * 3), i * 60F + 90F, 2.8F);
            sound(SoundEvents.PLAYER_ATTACK_STRONG, 1.5F, 0.5F);
        }
        if (at >= 66) endAttack(16);
    }

    // ------------------------------------------------------------------ 糸・子蜘蛛

    /** 方向 dir へ max まで伸ばして、ぶつかった地形の所（なければ null） */
    @Nullable
    private Vec3 wallHit(Vec3 from, Vec3 dir, double max) {
        HitResult hr = level().clip(new ClipContext(from, from.add(dir.normalize().scale(max)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        return hr.getType() == HitResult.Type.MISS ? null : hr.getLocation();
    }

    private Vec3 wallOrFar(Vec3 from, Vec3 dir, double max) {
        Vec3 h = wallHit(from, dir, max);
        return h != null ? h : from.add(dir.normalize().scale(max));
    }

    /**
     * 宙の足場: 広間の壁・天井・床に糸を張り付けて、縦横無尽に張り巡らせる。
     * 糸の途中（地面から離れた所）が、アラクネのぶら下がる場所・子蜘蛛の降りてくる場所になる。
     */
    private void ensureCanopy(ServerLevel sl) {
        canopy.removeIf(v -> sl.getEntitiesOfClass(ArachneStrand.class, new AABB(v, v).inflate(2.5)).isEmpty());
        if (canopy.size() >= 6) return;
        canopy.clear();
        Vec3 c = arenaCenter().add(0, 6, 0);
        List<Vec3> hits = new ArrayList<>();
        for (int i = 0; i < 48; i++) {
            double yaw = random.nextDouble() * Math.PI * 2, pitch = -0.25 + random.nextDouble() * 1.35;
            Vec3 d = new Vec3(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch));
            Vec3 h = wallHit(c, d, 30);
            if (h != null) hits.add(h);
        }
        int made = 0;
        if (hits.size() >= 8) {
            // 壁から壁へ、広間の真ん中を横切る糸
            for (int tries = 0; tries < 200 && made < 18; tries++) {
                Vec3 a = hits.get(random.nextInt(hits.size())), b = hits.get(random.nextInt(hits.size()));
                if (a.distanceTo(b) < 12) continue;
                Vec3 m = a.lerp(b, 0.5);
                if (ArachneStrand.segDist(c, a, b) > 9) continue;
                ArachneStrand.spawn(sl, this, a, b, ArachneStrand.KIND_ANCHOR, 3600);
                made++;
                for (double u : new double[] {0.3, 0.5, 0.7}) {
                    Vec3 p = a.lerp(b, u);
                    if (p.y - groundBelow(p).y > 4.5) canopy.add(p);
                }
                if (made % 4 == 0) ArachneStrand.spawn(sl, this, m, groundBelow(m), ArachneStrand.KIND_ANCHOR, 3600);
            }
        }
        if (canopy.isEmpty()) {
            // 開けた所: 宙に張る
            double y = c.y + 6;
            Vec3[] q = new Vec3[4];
            for (int i = 0; i < 4; i++) {
                double ang = i * Math.PI / 2 + Math.PI / 4;
                q[i] = wallOrFar(new Vec3(c.x, y, c.z), new Vec3(Math.cos(ang), 0.1, Math.sin(ang)), 13);
            }
            for (int i = 0; i < 4; i++) {
                ArachneStrand.spawn(sl, this, q[i], q[(i + 2) % 4], ArachneStrand.KIND_ANCHOR, 3600);
                ArachneStrand.spawn(sl, this, q[i], groundBelow(q[i]), ArachneStrand.KIND_ANCHOR, 3600);
                canopy.add(q[i].lerp(q[(i + 2) % 4], 0.5 + (i - 1.5) * 0.15));
            }
        }
        sound(SoundEvents.WOOL_PLACE, 1.6F, 0.6F);
    }

    private void summonSpiderlings(ServerLevel sl, LivingEntity t) {
        int near = sl.getEntitiesOfClass(Spider.class, getBoundingBox().inflate(24)).size();
        int n = Math.min(4, 9 - near);
        for (int i = 0; i < n; i++) {
            Vec3 from = !canopy.isEmpty() ? canopy.get(random.nextInt(canopy.size()))
                    : t.position().add(random.nextDouble() * 8 - 4, 9, random.nextDouble() * 8 - 4);
            CaveSpider s = net.minecraft.world.entity.EntityType.CAVE_SPIDER.create(sl);
            if (s == null) continue;
            s.moveTo(from.x, from.y - 1, from.z, random.nextFloat() * 360F, 0);
            s.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 80, 0, false, false));
            s.setTarget(t);
            sl.addFreshEntity(s);
            ArachneStrand.spawn(sl, this, from, groundBelow(from), ArachneStrand.KIND_DROP, 60);
        }
        sound(SoundEvents.SPIDER_AMBIENT, 1.5F, 1.9F);
    }

    /** 設置型の糸（触れるとダメージ）: 相手の足もとに、蜘蛛の巣の形に張る */
    private void trapWeb(ServerLevel sl, Vec3 at) {
        Vec3 c = groundBelow(at).add(0, 0.35, 0);
        Vec3[] rim = new Vec3[6];
        for (int i = 0; i < 6; i++) {
            double ang = i * Math.PI / 3 + random.nextDouble() * 0.3;
            rim[i] = groundBelow(c.add(Math.cos(ang) * 5, 1, Math.sin(ang) * 5)).add(0, 0.35, 0);
            ArachneStrand.spawn(sl, this, c, rim[i], ArachneStrand.KIND_TRAP, 400);
        }
        for (int i = 0; i < 6; i++) ArachneStrand.spawn(sl, this, rim[i], rim[(i + 1) % 6], ArachneStrand.KIND_TRAP, 400);
        sl.sendParticles(VIOLET, c.x, c.y, c.z, 30, 2.5, 0.1, 2.5, 0);
        sound(SoundEvents.WOOL_PLACE, 1.4F, 0.7F);
    }

    /** 行動阻害の糸: 相手のまわりに、壁や地面から壁へ、胸の高さあたりの糸を交差させて張る */
    private void snareWeb(ServerLevel sl, Vec3 at) {
        for (int i = 0; i < 5; i++) {
            double ang = i * Math.PI / 5 + random.nextDouble() * 0.5;
            Vec3 d = new Vec3(Math.cos(ang), (random.nextDouble() - 0.5) * 0.5, Math.sin(ang));
            Vec3 mid = at.add(0, 0.5 + random.nextDouble() * 1.4, 0);
            Vec3 a = wallOrFar(mid, d, 18), b = wallOrFar(mid, d.scale(-1), 18);
            ArachneStrand.spawn(sl, this, a, b, ArachneStrand.KIND_SNARE, 400);
        }
        sound(SoundEvents.WOOL_PLACE, 1.4F, 0.5F);
    }

    // ------------------------------------------------------------------ 動きの部品

    private void startLeap(Vec3 to, int dur) {
        leapFrom = position();
        leapTo = to;
        leapT = 0;
        leapDur = dur;
        setNoGravity(true);
        entityData.set(HANGING, false);
    }

    private void tickLeap() {
        leapT++;
        float u = Math.min(1F, leapT / (float) leapDur);
        Vec3 p = leapFrom.lerp(leapTo, u).add(0, Math.sin(u * Math.PI) * 3.0, 0);
        setDeltaMovement(Vec3.ZERO);
        setPos(p.x, p.y, p.z);
        fallDistance = 0;
        if (u >= 1F) {
            Vec3 end = leapTo;
            leapTo = null;
            BlockState below = level().getBlockState(BlockPos.containing(end).below());
            if (below.isAir()) setHanging(true, end);
            else {
                setNoGravity(false);
                unstuck();
            }
        }
    }

    private void setHanging(boolean h, @Nullable Vec3 at) {
        entityData.set(HANGING, h);
        hangPos = at;
        setNoGravity(h);
        if (!h) leapTo = null;
    }

    private void faceTo(Vec3 p) {
        faceDir(flat(p.subtract(position())));
    }

    private void faceDir(Vec3 d) {
        if (d.lengthSqr() < 1e-4) return;
        float yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
    }

    private float yawTo(Vec3 p) {
        Vec3 d = flat(p.subtract(position()));
        return (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 f = new Vec3(v.x, 0, v.z);
        return f.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : f.normalize();
    }

    private Vec3 front(double d) {
        float yaw = yBodyRot * Mth.DEG_TO_RAD;
        return position().add(-Mth.sin(yaw) * d, 0, Mth.cos(yaw) * d);
    }

    /**
     * 真下の地面の上面。足もとちょうどから撃つと、地面の上面をすり抜けて下のブロックに当たることがある
     * （その所へ移ると地面に埋まる）ので、少し上から撃つ。
     */
    private Vec3 groundBelow(Vec3 p) {
        Vec3 from = p.add(0, 0.6, 0);
        HitResult hr = level().clip(new ClipContext(from, from.add(0, -40.6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
        return hr.getType() == HitResult.Type.MISS ? p.add(0, -40, 0) : hr.getLocation();
    }

    /** ブロックにめり込んでいたら、上の空いている所まで押し上げる（最大6マス） */
    private void unstuck() {
        for (int i = 0; i < 6 && !level().noCollision(this, getBoundingBox().deflate(0.01)); i++) {
            setPos(getX(), Math.floor(getY()) + 1.0, getZ());
        }
    }

    private double clipLength(Vec3 dir, double max) {
        Vec3 from = position().add(0, 1, 0);
        HitResult hr = level().clip(new ClipContext(from, from.add(dir.scale(max)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        return hr.getType() == HitResult.Type.MISS ? max : Math.max(3, hr.getLocation().distanceTo(from) - 1);
    }

    private float dmg(float mul) {
        return (float) getAttributeValue(Attributes.ATTACK_DAMAGE) * mul;
    }

    private boolean isFoe(LivingEntity e) {
        if (e == this || !e.isAlive() || e.isSpectator() || e instanceof Spider || e instanceof ArachneEntity) return false;
        if (e instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        return e instanceof Player || e == getTarget() || (e instanceof net.minecraft.world.entity.Mob m && m.getTarget() == this)
                || e instanceof net.minecraft.world.entity.OwnableEntity;
    }

    private void hitArc(double r, double halfDeg, float dmg, double kb) {
        Vec3 c = position();
        float yaw = yBodyRot * Mth.DEG_TO_RAD;
        Vec3 f = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        double cos = Math.cos(Math.toRadians(halfDeg));
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r, 3, r), this::isFoe)) {
            Vec3 d = new Vec3(e.getX() - c.x, 0, e.getZ() - c.z);
            double len = d.length();
            if (len > r + e.getBbWidth() * 0.5) continue;
            if (len > 1.2 && d.scale(1 / len).dot(f) < cos) continue;
            strike(e, dmg, kb, d);
        }
    }

    private void hitCircle(Vec3 c, double r, float dmg, double kb) {
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r, 3, r), this::isFoe)) {
            Vec3 d = new Vec3(e.getX() - c.x, 0, e.getZ() - c.z);
            if (d.length() > r + e.getBbWidth() * 0.5) continue;
            strike(e, dmg, kb, d);
            e.setDeltaMovement(e.getDeltaMovement().add(0, 0.5 * kb, 0));
        }
    }

    /** 円の範囲。技の間に同じ相手へは1回だけ */
    private void hitCircleOnce(Vec3 c, double r, float dmg, double kb) {
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r, 3, r), this::isFoe)) {
            Vec3 d = new Vec3(e.getX() - c.x, 0, e.getZ() - c.z);
            if (d.length() > r + e.getBbWidth() * 0.5 || !hitOnce.add(e.getId())) continue;
            strike(e, dmg, kb, d);
            e.setDeltaMovement(e.getDeltaMovement().add(0, 0.55 * kb, 0));
        }
    }

    // ================================================================== 大鎌の三連撃と派生

    /** 三連撃: 1振りの長さ・振る前の溜め・当たる所（ArachneGeoModel と同じ） */
    public static final int COMBO_WIND = 8, COMBO_PER = 14, COMBO_HIT = 5, COMBO_END = COMBO_WIND + COMBO_PER * 3;

    /**
     * 三連撃（予告なし）: 走って間合いを詰めながら、前のめりに振りかぶって両手で斬る。1振りごとに踏み込む。
     * 3振り目のあと、そのまま「回転突進」か「叩きつけ」へつなげることがある。
     */
    private void tickCombo(ServerLevel sl, @Nullable LivingEntity t, int at) {
        int n = at < COMBO_WIND ? -1 : (at - COMBO_WIND) / COMBO_PER, k = at < COMBO_WIND ? at : (at - COMBO_WIND) % COMBO_PER;
        if (at == 0) sound(SoundEvents.SPIDER_AMBIENT, 1.2F, 1.4F);
        if (n < 3) {
            // 走る（振りの前半だけ。当たる直前に強く踏み込む）
            if (t != null && (n < 0 || k < COMBO_HIT)) {
                Vec3 to = flat(t.position().subtract(position()));
                double d = distanceTo(t);
                double sp = d > 3.0 ? (n < 0 ? 0.55 : 0.42) : 0.08;
                if (n >= 0 && k == COMBO_HIT - 1) sp = d > 2.0 ? 0.85 : 0.2;   // 踏み込み
                setDeltaMovement(to.scale(sp).add(0, getDeltaMovement().y, 0));
                if (d > 3.0 && tickCount % 3 == 0) sl.sendParticles(BLACK, getX(), getY() + 0.1, getZ(), 3, 0.3, 0.05, 0.3, 0.01);
            }
            if (n >= 0 && k == COMBO_HIT) {
                hitOnce.clear();
                hitArc(4.6, 80, dmg(1.2F), 0.5);
                moon(front(2.6).add(0, 1.4, 0), n % 2 == 0 ? 25F : 155F, 3.0F);
                crackSector(position(), yBodyRot, 5.0F, 60F);
                sound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.5F + n * 0.12F);
            }
        }
        if (at == COMBO_END - 2) {
            // 派生（相手が近くにいる時）
            double d = t != null ? distanceTo(t) : 99;
            float r = random.nextFloat();
            if (t != null && d < 16 && r < 0.38F) {
                startAttack(A_COMBO_SPIN);
                return;
            }
            if (t != null && d < 12 && r < 0.76F) {
                startAttack(A_COMBO_SLAM);
                return;
            }
        }
        if (at >= COMBO_END + 4) endAttack(14);
    }

    private Vec3 spinDir = Vec3.ZERO;

    /** 回転突進: 大鎌を水平に構えて独楽のように回り、相手を追いながら突っ込む（ArachneGeoModel: 10 から 40 まで回る） */
    private void tickComboSpin(ServerLevel sl, @Nullable LivingEntity t, int at) {
        if (at == 0) {
            spinDir = t != null ? flat(t.position().subtract(position())) : flat(front(1).subtract(position()));
            faceDir(spinDir);
            if (t != null) warnLine(position(), spinDir, (float) clipLength(spinDir, 14), 5.0F, 10);
            sound(SoundEvents.WITHER_SHOOT, 0.5F, 0.8F);
        }
        if (at < 10) {
            setDeltaMovement(spinDir.scale(-0.05).add(0, getDeltaMovement().y, 0));   // 少し下がって溜める
            if (at % 2 == 0) sl.sendParticles(VIOLET, getX(), getY() + 1.2, getZ(), 4, 0.8, 0.3, 0.8, 0);
        } else if (at < 40) {
            if (t != null) {
                // ゆっくり相手の方へ曲がる（すぐには追いつかない）
                Vec3 to = flat(t.position().subtract(position()));
                spinDir = spinDir.scale(0.93).add(to.scale(0.07)).normalize();
            }
            faceDir(spinDir);
            setDeltaMovement(spinDir.scale(0.72).add(0, getDeltaMovement().y, 0));
            if ((at - 10) % 8 == 0) hitOnce.clear();   // 回るたびに何度も当たる
            hitBox(getBoundingBox().inflate(2.4, 0.4, 2.4), dmg(0.7F), 0.7);
            if (at % 4 == 0) {
                sound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.6F + (at % 8) * 0.03F);
                moon(position().add(0, 1.0, 0), 90F, 2.6F);
            }
            if (at % 5 == 0) crackCircle(position(), 2.2F, 0.4F, 50);
            sl.sendParticles(ParticleTypes.SWEEP_ATTACK, getX(), getY() + 1.0, getZ(), 1, 1.2, 0.2, 1.2, 0);
            sl.sendParticles(BLACK, getX(), getY() + 0.8, getZ(), 6, 1.4, 0.3, 1.4, 0.02);
            if (horizontalCollision) {
                attackTicks = 39;
                crackCircle(position(), 3.0F, 1.0F, 80);
                sound(SoundEvents.GENERIC_EXPLODE, 0.6F, 0.9F);
            }
        } else {
            setDeltaMovement(getDeltaMovement().multiply(0.5, 1, 0.5));
        }
        if (at >= 52) endAttack(18);
    }

    private Vec3 slamDir = Vec3.ZERO;

    /**
     * 叩きつけ: 大きく跳んで頭上に振りかぶり、大鎌を地面に叩きつける。
     * 地面が一直線に割れ、衝撃波が地を走って次々に噴き上がる（ArachneGeoModel: 16 で叩きつける）。
     */
    private void tickComboSlam(ServerLevel sl, @Nullable LivingEntity t, int at) {
        if (at == 0) sound(SoundEvents.WITHER_SHOOT, 0.6F, 0.5F);
        if (at == 6) {
            // 跳ぶ
            Vec3 to = t != null ? flat(t.position().subtract(position())) : flat(front(1).subtract(position()));
            double d = t != null ? Math.min(6, distanceTo(t) - 2.5) : 2;
            setDeltaMovement(to.scale(Math.max(0, d) * 0.09).add(0, 0.55, 0));
            slamDir = to;
            if (t != null) warnLine(position(), to, (float) clipLength(to, 16), 3.6F, 10);
        }
        if (at == 16) {
            faceDir(slamDir);
            setDeltaMovement(getDeltaMovement().multiply(0.2, 1, 0.2).add(0, -1.2, 0));
        }
        if (at == 17) {
            Vec3 c = front(2.2);
            hitCircleOnce(c, 3.2, dmg(1.7F), 1.0);
            impact(sl, 3.5F);
            crackCircle(groundBelow(c.add(0, 1, 0)), 4.0F, 1.6F, 130);
            crackLine(position(), slamDir, 16F, 2.6F);
            sound(SoundEvents.GENERIC_EXPLODE, 1.2F, 0.6F);
            sound(SoundEvents.ANVIL_LAND, 1.0F, 0.5F);
        }
        // 衝撃波: 前へ走り、2マスごとに地面が噴き上がる
        if (at >= 18 && at <= 32 && (at - 18) % 2 == 0) {
            int i = (at - 18) / 2 + 1;
            Vec3 c = groundBelow(position().add(slamDir.scale(2.0 + i * 2.0)).add(0, 2, 0));
            hitCircleOnce(c, 1.9, dmg(1.1F), 0.9);
            sl.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y + 0.4, c.z, 1, 0.2, 0.1, 0.2, 0);
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y + 0.2, c.z, 14, 0.6, 0.2, 0.6, 0.08);
            sl.sendParticles(BLACK, c.x, c.y + 0.5, c.z, 10, 0.5, 0.6, 0.5, 0.02);
            crackCircle(c, 1.9F, 0.9F, 90);
            sound(SoundEvents.GENERIC_EXPLODE, 0.5F, 1.1F + i * 0.05F);
        }
        if (at >= 40) endAttack(16);
    }

    private void hitBox(AABB box, float dmg, double kb) {
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, box, this::isFoe)) {
            if (!hitOnce.add(e.getId())) continue;
            strike(e, dmg, kb, e.position().subtract(position()));
        }
    }

    private void strike(LivingEntity e, float dmg, double kb, Vec3 away) {
        e.invulnerableTime = 0;
        if (e.hurt(damageSources().mobAttack(this), dmg)) {
            Vec3 a = flat(away);
            e.knockback(kb, -a.x, -a.z);
        }
    }

    private void wave(Vec3 target, float spreadDeg, float dmg, float scale) {
        Vec3 from = position().add(0, getPhase() == 1 ? 0.8 : 0.5, 0);
        Vec3 dir = target.subtract(from).normalize();
        if (spreadDeg != 0) dir = dir.yRot(spreadDeg * Mth.DEG_TO_RAD);
        SlashWaveEntity w = new SlashWaveEntity(ModEntities.SLASH_WAVE.get(), level());
        w.setOwner(this);
        w.setDamage(dmg);
        w.setWaveScale(scale);
        w.setDeathBlade(getPhase() >= 2 ? 1 : 0);
        w.setPos(from.x + dir.x, from.y, from.z + dir.z);
        w.setDeltaMovement(dir.scale(SlashWaveEntity.SPEED * 0.6));
        level().addFreshEntity(w);
        sound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.3F, 0.4F);
        sound(SoundEvents.WITHER_SHOOT, 0.4F, 1.5F);
    }

    private void impact(ServerLevel sl, float r) {
        sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.2, getZ(), 3, r * 0.4, 0.1, r * 0.4, 0);
        sl.sendParticles(BLACK, getX(), getY() + 0.3, getZ(), 60, r * 0.5, 0.2, r * 0.5, 0);
        sl.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.3, getZ(), 20, r * 0.5, 0.2, r * 0.5, 0.04);
        sl.sendParticles(ParticleTypes.SONIC_BOOM, getX(), getY() + 0.6, getZ(), 1, 0, 0, 0, 0);
        for (int i = 0; i < 32; i++) {   // 縁から黒い炎が立つ
            double a = i * Math.PI / 16;
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX() + Math.cos(a) * r, getY() + 0.2, getZ() + Math.sin(a) * r, 2, 0.1, 0.1, 0.1, 0.03);
        }
        sound(SoundEvents.GENERIC_EXPLODE, 1.0F, 0.6F);
        sound(SoundEvents.ANVIL_LAND, 0.6F, 0.5F);
    }

    private void moon(Vec3 c, float roll, float size) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> this),
                new S2CMeishiPacket(S2CMeishiPacket.GETSURIN_SLASH, getId(), -1, c.x, c.y, c.z, roll, size));
    }

    private void warnCircle(Vec3 c, float r, int dur) {
        warn(S2CArachneWarnPacket.CIRCLE, c, 0, r, 0, dur);
    }

    private void warnLine(Vec3 from, Vec3 dir, float len, float width, int dur) {
        warn(S2CArachneWarnPacket.LINE, from, (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG), len, width, dur);
    }

    private void warnSector(Vec3 c, float yaw, float r, float halfDeg, int dur) {
        warn(S2CArachneWarnPacket.SECTOR, c, yaw, r, halfDeg, dur);
    }

    /** 地面の割れ（円）: power は土煙・衝撃の輪の強さ、life は残る tick */
    private void crackCircle(Vec3 c, float r, float power, int life) {
        warn(S2CArachneWarnPacket.CRACK, c, 0, r, power, life);
    }

    private void crackLine(Vec3 from, Vec3 dir, float len, float width) {
        warn(S2CArachneWarnPacket.CRACK_LINE, from, (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG), len, width, 90);
    }

    private void crackSector(Vec3 c, float yaw, float r, float halfDeg) {
        warn(S2CArachneWarnPacket.CRACK_SECTOR, c, yaw, r, halfDeg, 90);
    }

    private void warn(int shape, Vec3 at, float yaw, float a, float b, int dur) {
        Vec3 g = groundBelow(at.add(0, 1.0, 0));
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> this),
                new S2CArachneWarnPacket(shape, g.x, g.y, g.z, yaw, a, b, dur));
    }

    private void sound(SoundEvent s, float vol, float pitch) {
        level().playSound(null, getX(), getY(), getZ(), s, SoundSource.HOSTILE, vol, pitch);
    }

    // ------------------------------------------------------------------ 受ける・倒れる

    @Override
    public boolean hurt(DamageSource src, float amount) {
        if (getAttack() == A_TRANSFORM) return false;
        if (src.is(net.minecraft.tags.DamageTypeTags.IS_FALL) || src.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)) return false;
        return super.hurt(src, amount);
    }

    @Override
    public boolean canBeAffected(MobEffectInstance e) {
        return e.getEffect() != MobEffects.POISON && e.getEffect() != MobEffects.MOVEMENT_SLOWDOWN && super.canBeAffected(e);
    }

    @Override
    public void makeStuckInBlock(BlockState state, Vec3 mult) {
        // 蜘蛛の巣に足を取られない
        if (!state.is(net.minecraft.world.level.block.Blocks.COBWEB)) super.makeStuckInBlock(state, mult);
    }

    @Override
    public net.minecraft.world.entity.EntityDimensions getDimensions(net.minecraft.world.entity.Pose pose) {
        // 第二形態は人の背丈（およそ2メートル）
        return getPhase() >= 2 ? net.minecraft.world.entity.EntityDimensions.scalable(0.8F, 2.2F) : super.getDimensions(pose);
    }

    @Override
    public boolean shouldDespawnInPeaceful() {
        return false;
    }

    /**
     * アンデッド（冥界の住人）。アンデッド特効（聖なる力）がよく効き、治癒のポーションで傷つき、負傷のポーションで回復する。
     * 毒と再生は効かない（跳ね返した自分の毒液も、ダメージだけで毒にはならない）。
     */
    @Override
    public MobType getMobType() {
        return MobType.UNDEAD;
    }

    @Override
    public boolean causeFallDamage(float d, float m, DamageSource s) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double d) {
        return false;
    }

    @Override
    public boolean onClimbable() {
        return horizontalCollision && getPhase() == 1;
    }

    /** 倒れてから消えるまで（膝から崩れ落ち、膝立ちのまま黒い塵になって消える） */
    public static final int DEATH_TICKS = 70;

    @Override
    protected void tickDeath() {
        ++deathTime;
        setDeltaMovement(0, Math.min(0, getDeltaMovement().y), 0);
        if (level() instanceof ServerLevel sl) {
            if (deathTime == 6) sound(SoundEvents.ARMOR_EQUIP_NETHERITE, 1.2F, 0.5F);          // 膝をつく
            if (deathTime == 8) sl.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.1, getZ(), 12, 0.6, 0.05, 0.6, 0.02);
            if (deathTime == 34) sound(SoundEvents.SOUL_ESCAPE, 2.0F, 0.5F);
            if (deathTime > 34 && deathTime % 2 == 0) {
                // 下から黒い塵になって、魂が抜けていく
                double h = getBbHeight() * Math.min(1.0, (deathTime - 34) / 30.0);
                sl.sendParticles(BLACK, getX(), getY() + h, getZ(), 10, 0.45, 0.25, 0.45, 0.01);
                sl.sendParticles(ParticleTypes.SOUL, getX(), getY() + h, getZ(), 2, 0.3, 0.2, 0.3, 0.03);
                sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 0.1, getZ(), 2, 0.5, 0.05, 0.5, 0.01);
            }
        }
        if (deathTime >= DEATH_TICKS && !level().isClientSide() && !isRemoved()) {
            if (level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.SOUL, getX(), getY(0.5), getZ(), 40, 0.6, 0.8, 0.6, 0.05);
                sl.sendParticles(VIOLET, getX(), getY(0.5), getZ(), 40, 0.8, 1.0, 0.8, 0);
            }
            remove(Entity.RemovalReason.KILLED);
        }
    }

    @Override
    public void die(DamageSource src) {
        super.die(src);
        entityData.set(ATTACK, A_NONE);
        setHanging(false, null);
        setNoGravity(false);
        if (level() instanceof ServerLevel sl) {
            for (ArachneStrand s : sl.getEntitiesOfClass(ArachneStrand.class, getBoundingBox().inflate(40))) s.discard();
            if (gate != null) {
                MeikaiGateFeature.open(sl, gate, gateAxis);
                for (ServerPlayer p : sl.players()) {
                    if (p.distanceToSqr(this) < 64 * 64) p.displayClientMessage(Component.translatable("message.katanacraft.meikai_gate_open"), false);
                }
            }
            sl.sendParticles(ParticleTypes.SOUL, getX(), getY(0.5), getZ(), 80, 1.5, 1.5, 1.5, 0.06);
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.SPIDER_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource s) {
        return SoundEvents.SPIDER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SPIDER_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return 0.6F;
    }

    @Override
    protected float getSoundVolume() {
        return 1.6F;
    }

    @Override
    public void startSeenByPlayer(ServerPlayer p) {
        super.startSeenByPlayer(p);
        bossEvent.addPlayer(p);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer p) {
        super.stopSeenByPlayer(p);
        bossEvent.removePlayer(p);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (gate != null) tag.put("Gate", NbtUtils.writeBlockPos(gate));
        if (arena != null) tag.put("Arena", NbtUtils.writeBlockPos(arena));
        tag.putString("GateAxis", gateAxis.getName());
        tag.putInt("Phase", getPhase());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Gate")) gate = NbtUtils.readBlockPos(tag.getCompound("Gate"));
        if (tag.contains("Arena")) arena = NbtUtils.readBlockPos(tag.getCompound("Arena"));
        Direction.Axis ax = Direction.Axis.byName(tag.getString("GateAxis"));
        if (ax != null) gateAxis = ax;
        if (tag.getInt("Phase") >= 2) {
            entityData.set(PHASE, 2);
            var sp = getAttribute(Attributes.MOVEMENT_SPEED);
            if (sp != null) sp.setBaseValue(0.32);
            bossEvent.setColor(BossEvent.BossBarColor.RED);
        }
        if (hasCustomName()) bossEvent.setName(getDisplayName());
    }

    @Override
    public void setCustomName(@Nullable Component name) {
        super.setCustomName(name);
        bossEvent.setName(getDisplayName());
    }

    @SuppressWarnings("unused")
    private static boolean unused(Entity e) {
        return e != null;
    }
}
