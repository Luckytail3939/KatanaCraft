package luckytail.katanacraft.entity.raiju;

import luckytail.katanacraft.particle.FxParticleOptions;
import luckytail.katanacraft.registry.ModParticles;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 雷でできた雷獣の幻影（第二形態で 3 体 1 組で呼ばれる）。実体が無いので、攻撃は当たらず、地形もすり抜ける。
 * 普段の攻撃は「突進」と「尾からの雷」。どちらも本体と同じ合図（光と音）があり、弾ける。
 *
 * 消える前の「終わりの大技」（3 体そろって）:
 *  1) 獲物の向こうの空に集まり、3 体が尾を空へ掲げる（0〜F_GATHER）
 *  2) 3 本の尾から雷が一か所へ流れ込み、雷の玉が大きくなっていく（〜F_CHARGE_END）
 *  3) 玉が脈打ち、閃光と音の合図（F_CUE）
 *  4) 玉から極太の雷のビームを撃ち、左から右へ 3 秒かけて地面を薙ぎ払う（F_BEAM〜）
 *  5) 3 体とも消える
 * 組の 0 番（リーダー）が玉とビームを受け持ち、ほかの 2 体はリーダーに合わせて動く。
 */
public class RaijuPhantomEntity extends Entity implements GeoEntity {
    public static final int S_HOVER = 0, S_CHARGE = 1, S_BEAM = 2, S_FINALE = 3;
    public static final int GROUP_SIZE = 3;
    /** 普段の攻撃をしている時間。この後に終わりの大技 */
    public static final int FINALE_AT = 220;
    // 終わりの大技の時間（大技を始めてからの tick）
    public static final int F_GATHER = 24, F_CHARGE_END = 90, F_CUE = 94, F_BEAM = 104, F_BEAM_LEN = 60, F_END = F_BEAM + F_BEAM_LEN + 20;
    /** 玉の高さ（獲物から）と、獲物から玉までの水平距離、薙ぎ払う幅（片側） */
    public static final double ORB_HEIGHT = 15, ORB_BACK = 12, SWEEP_HALF = 16;
    public static final float BEAM_RADIUS = 2.6F, BEAM_DAMAGE = 7F;
    public static final int LIFE = FINALE_AT + F_END + 10;

    private static final EntityDataAccessor<Integer> DATA_STATE = SynchedEntityData.defineId(RaijuPhantomEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> DATA_BEAM = SynchedEntityData.defineId(RaijuPhantomEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> DATA_ORB = SynchedEntityData.defineId(RaijuPhantomEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> DATA_INDEX = SynchedEntityData.defineId(RaijuPhantomEntity.class, EntityDataSerializers.INT);

    private static final RawAnimation A_IDLE = RawAnimation.begin().thenLoop("animation.raiju.idle");
    private static final RawAnimation A_RUN = RawAnimation.begin().thenLoop("animation.raiju.run");
    private static final RawAnimation A_CHARGE = RawAnimation.begin().thenPlayAndHold("animation.raiju.charge");
    private static final RawAnimation A_BEAM = RawAnimation.begin().thenPlayAndHold("animation.raiju.tail_beam");
    private static final RawAnimation A_FINALE = RawAnimation.begin().thenPlay("animation.raiju.finale").thenLoop("animation.raiju.finale_hold");

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private UUID ownerId;
    private int group;
    private int stateTicks;
    private int cooldown;
    private Vec3 dashDir = Vec3.ZERO;
    private final Set<Integer> hit = new HashSet<>();
    private double orbitAngle;
    public int clientStateStart;

    // 終わりの大技（リーダーが決める）
    private Vec3 orb, sweepCenter, sweepLeft, facing;
    private Vec3 slot;
    private final Map<Integer, Integer> beamHitTick = new HashMap<>();

    public RaijuPhantomEntity(EntityType<? extends RaijuPhantomEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public void setup(RaijuEntity owner, Vec3 pos, int delay, int group, int index) {
        this.ownerId = owner.getUUID();
        this.group = group;
        this.entityData.set(DATA_INDEX, index);
        this.setPos(pos);
        this.setYRot(owner.getYRot());
        this.cooldown = 20 + delay;
        this.orbitAngle = index * (Math.PI * 2 / GROUP_SIZE);
    }

    public static int count(RaijuEntity owner) {
        return owner.level().getEntitiesOfClass(RaijuPhantomEntity.class, owner.getBoundingBox().inflate(128),
                p -> owner.getUUID().equals(p.ownerId)).size();
    }

    public RaijuEntity owner() {
        if (ownerId == null || !(level() instanceof ServerLevel sl)) return null;
        return sl.getEntity(ownerId) instanceof RaijuEntity r ? r : null;
    }

    public int getState() { return this.entityData.get(DATA_STATE); }
    public int index() { return this.entityData.get(DATA_INDEX); }
    public boolean isLeader() { return index() == 0; }
    public Vec3 getBeamEnd() { Vector3f v = this.entityData.get(DATA_BEAM); return new Vec3(v.x(), v.y(), v.z()); }
    public Vec3 getOrb() { Vector3f v = this.entityData.get(DATA_ORB); return new Vec3(v.x(), v.y(), v.z()); }

    /** 現れる・消える時の透け具合 0〜1 */
    public float fade(float partial) {
        float age = this.tickCount + partial;
        float in = age / 12F;
        float out = getState() == S_FINALE ? (F_END - stateTime(partial)) / 16F : 1F;
        return Mth.clamp(Math.min(in, out), 0F, 1F);
    }

    public float stateTime(float partial) {
        return level().isClientSide ? (tickCount - clientStateStart + partial) : stateTicks;
    }

    private void setState(int s) {
        this.entityData.set(DATA_STATE, s);
        this.stateTicks = 0;
        this.hit.clear();
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_STATE, S_HOVER);
        this.entityData.define(DATA_BEAM, new Vector3f());
        this.entityData.define(DATA_ORB, new Vector3f());
        this.entityData.define(DATA_INDEX, 0);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_STATE.equals(key)) this.clientStateStart = this.tickCount;
    }

    private List<RaijuPhantomEntity> groupMembers() {
        return level().getEntitiesOfClass(RaijuPhantomEntity.class, this.getBoundingBox().inflate(128),
                p -> p.group == this.group && p.ownerId != null && p.ownerId.equals(this.ownerId));
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) { clientFx(); return; }
        stateTicks++;
        RaijuEntity o = owner();
        if (o == null || !o.isAlive() || tickCount >= LIFE || (getState() == S_FINALE && stateTicks >= F_END)) {
            vanish();
            return;
        }
        LivingEntity target = o.getTarget();

        // 終わりの大技を始める（リーダーが組全員に号令をかける）
        if (isLeader() && getState() != S_FINALE && tickCount >= FINALE_AT) {
            if (target == null) { for (RaijuPhantomEntity p : groupMembers()) p.vanish(); return; }
            beginFinale(o, target);
        }

        Vec3 v = getDeltaMovement();
        switch (getState()) {
            case S_FINALE -> v = tickFinale(v, target);
            case S_CHARGE -> {
                if (stateTicks < RaijuEntity.CHARGE_WINDUP) {
                    v = v.scale(0.6);
                    if (target != null) {
                        face(target.position(), 30F);
                        dashDir = target.position().add(0, 0.6, 0).subtract(position()).normalize();
                    }
                    if (stateTicks == RaijuEntity.CHARGE_WINDUP - 4) cue();
                } else if (stateTicks < RaijuEntity.CHARGE_WINDUP + RaijuEntity.CHARGE_DASH) {
                    v = dashDir.scale(2.0);
                    for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.4), RaijuEntity::isVictim)) {
                        if (hit.add(e.getId()) && e.hurt(src(), 9F)) e.knockback(1.8, -dashDir.x, -dashDir.z);
                    }
                } else {
                    v = v.scale(0.75);
                    if (stateTicks >= RaijuEntity.CHARGE_LEN) setState(S_HOVER);
                }
            }
            case S_BEAM -> {
                v = v.scale(0.7);
                if (target != null) face(target.position(), stateTicks < RaijuEntity.BEAM_CUE ? 8F : 2F);
                if (stateTicks == RaijuEntity.BEAM_CUE) cue();
                if (stateTicks == RaijuEntity.BEAM_FIRE && target != null) {
                    Vec3 end = RaijuEntity.fireBeam(this, tailTip(), target, 10F, src());
                    this.entityData.set(DATA_BEAM, new Vector3f((float) end.x, (float) end.y, (float) end.z));
                }
                if (stateTicks >= RaijuEntity.BEAM_LEN) setState(S_HOVER);
            }
            default -> {
                if (target != null) {
                    orbitAngle += 0.025;
                    Vec3 goal = target.position().add(Math.cos(orbitAngle) * 9, 2.6, Math.sin(orbitAngle) * 9);
                    Vec3 to = goal.subtract(position());
                    double len = to.length();
                    Vec3 want = len > 0.6 ? to.scale(0.6 / len) : to;
                    v = v.add(want.subtract(v).scale(0.2));
                    face(target.position(), 12F);
                    // 大技の少し前からは新しい攻撃を始めない
                    if (--cooldown <= 0 && tickCount < FINALE_AT - RaijuEntity.BEAM_LEN) {
                        cooldown = 30 + random.nextInt(30);
                        setState(random.nextInt(100) < 55 ? S_CHARGE : S_BEAM);
                    }
                } else {
                    Vec3 goal = o.position().add(Math.cos(orbitAngle) * 6, 0, Math.sin(orbitAngle) * 6);
                    orbitAngle += 0.02;
                    v = v.add(goal.subtract(position()).scale(0.02)).scale(0.9);
                }
            }
        }
        this.setDeltaMovement(v);
        this.setPos(position().add(v));
    }

    // ------------------------------------------------------------------ 終わりの大技

    /** リーダー: 玉の位置と薙ぎ払う向きを決めて、組全員に始めさせる */
    private void beginFinale(RaijuEntity o, LivingEntity target) {
        Vec3 t = target.position();
        Vec3 dir = t.subtract(o.position()).multiply(1, 0, 1);
        if (dir.lengthSqr() < 1.0) dir = t.subtract(position()).multiply(1, 0, 1);
        if (dir.lengthSqr() < 1.0E-4) dir = new Vec3(0, 0, 1);
        dir = dir.normalize();
        Vec3 orbPos = t.subtract(dir.scale(ORB_BACK)).add(0, ORB_HEIGHT, 0);
        List<RaijuPhantomEntity> members = groupMembers();
        for (RaijuPhantomEntity p : members) p.joinFinale(orbPos, dir, t);
        level().playSound(null, orbPos.x, orbPos.y, orbPos.z, SoundEvents.ILLUSIONER_PREPARE_MIRROR, SoundSource.HOSTILE, 5.0F, 0.6F);
        level().playSound(null, orbPos.x, orbPos.y, orbPos.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 4.0F, 0.6F);
    }

    private void joinFinale(Vec3 orbPos, Vec3 dir, Vec3 targetPos) {
        this.orb = orbPos;
        this.facing = dir;
        this.sweepCenter = targetPos;
        this.sweepLeft = new Vec3(dir.z, 0, -dir.x); // 玉から見て左
        double a = index() * (Math.PI * 2 / GROUP_SIZE) + Math.PI / 2;
        Vec3 ring = new Vec3(Math.cos(a), 0, Math.sin(a)).scale(6.5);
        // 掲げた尾の先（体から 9.4 ブロック上）が玉の少し下に来る高さ
        this.slot = orbPos.add(ring).subtract(0, 12.0, 0);
        this.entityData.set(DATA_ORB, new Vector3f((float) orbPos.x, (float) orbPos.y, (float) orbPos.z));
        this.entityData.set(DATA_BEAM, new Vector3f((float) orbPos.x, (float) orbPos.y, (float) orbPos.z));
        this.beamHitTick.clear();
        setState(S_FINALE);
    }

    private Vec3 tickFinale(Vec3 v, LivingEntity target) {
        int t = stateTicks;
        if (slot != null) {
            Vec3 to = slot.subtract(position());
            double len = to.length();
            Vec3 want = len > 1.2 ? to.scale(1.2 / len) : to;
            v = v.add(want.subtract(v).scale(0.25)).scale(t < F_GATHER ? 1.0 : 0.6);
        }
        if (facing != null) {
            float yaw = (float) (Mth.atan2(facing.z, facing.x) * Mth.RAD_TO_DEG) - 90F;
            this.setYRot(Mth.approachDegrees(this.getYRot(), yaw, 15F));
        }
        if (!isLeader() || orb == null) return v;

        // ---- ここからリーダーだけ: 音・合図・ビーム ----
        if (t >= F_GATHER && t < F_CHARGE_END && t % 10 == 0) {
            float k = (t - F_GATHER) / (float) (F_CHARGE_END - F_GATHER);
            level().playSound(null, orb.x, orb.y, orb.z, SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 5.0F, 0.6F + k * 1.4F);
        }
        if (t == F_CHARGE_END && target != null) {
            // 撃つ直前に、薙ぎ払う線を獲物の今の位置に合わせ直す
            sweepCenter = target.position();
        }
        if (t == F_CUE) {
            level().playSound(null, orb.x, orb.y, orb.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 6.0F, 0.8F);
            level().playSound(null, orb.x, orb.y, orb.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 6.0F, 0.5F);
            if (level() instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.FLASH, orb.x, orb.y, orb.z, 3, 0.5, 0.5, 0.5, 0);
        }
        if (t >= F_BEAM && t < F_BEAM + F_BEAM_LEN) {
            float s = (t - F_BEAM) / (float) (F_BEAM_LEN - 1);
            Vec3 aim = sweepCenter.add(sweepLeft.scale(Mth.lerp(s, (float) SWEEP_HALF, (float) -SWEEP_HALF)));
            Vec3 dir = aim.subtract(orb).normalize();
            Vec3 far = orb.add(dir.scale(80));
            Vec3 end = level().clip(new ClipContext(orb, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this)).getLocation();
            this.entityData.set(DATA_BEAM, new Vector3f((float) end.x, (float) end.y, (float) end.z));
            if (t == F_BEAM) {
                level().playSound(null, orb.x, orb.y, orb.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 6.0F, 0.5F);
                level().playSound(null, orb.x, orb.y, orb.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 6.0F, 0.6F);
            }
            if (t % 6 == 0) level().playSound(null, end.x, end.y, end.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 4.0F, 0.6F + random.nextFloat() * 0.3F);
            beamDamage(orb, end);
            if (level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.EXPLOSION, end.x, end.y + 0.3, end.z, 1, 0.6, 0.2, 0.6, 0);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y + 0.3, end.z, 25, 1.5, 0.3, 1.5, 0.6);
            }
        }
        return v;
    }

    /** 極太のビームの当たり: 線のまわり BEAM_RADIUS に入った者に、同じ相手へは 4 tick おきに */
    private void beamDamage(Vec3 a, Vec3 b) {
        AABB box = new AABB(a, b).inflate(BEAM_RADIUS + 1);
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        RaijuEntity o = owner();
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, box, RaijuEntity::isVictim)) {
            Vec3 c = e.getBoundingBox().getCenter();
            double k = len2 < 1.0E-6 ? 0 : Mth.clamp(c.subtract(a).dot(ab) / len2, 0, 1);
            Vec3 near = a.add(ab.scale(k));
            if (near.distanceToSqr(c) > (BEAM_RADIUS + e.getBbWidth() * 0.5) * (BEAM_RADIUS + e.getBbWidth() * 0.5)) continue;
            Integer last = beamHitTick.get(e.getId());
            if (last != null && stateTicks - last < 4) continue;
            beamHitTick.put(e.getId(), stateTicks);
            DamageSource src = new DamageSource(level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.LIGHTNING_BOLT), this, o);
            e.invulnerableTime = 0;
            if (e.hurt(src, BEAM_DAMAGE)) {
                e.setRemainingFireTicks(Math.max(e.getRemainingFireTicks(), 40));
                Vec3 push = c.subtract(near).multiply(1, 0, 1);
                if (push.lengthSqr() > 1.0E-4) e.knockback(0.8, -push.x, -push.z);
            }
        }
    }

    private void vanish() {
        if (level() instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 2, getZ(), 40, 1.5, 1.5, 1.5, 0.5);
        playSound(SoundEvents.ILLUSIONER_MIRROR_MOVE, 1.5F, 1.4F);
        discard();
    }

    // ------------------------------------------------------------------

    /** 幻影の攻撃: 直接の当たりは幻影、原因は本体 */
    private DamageSource src() {
        return new DamageSource(level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.MOB_PROJECTILE), this, owner());
    }

    private void cue() {
        playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 2.5F, 1.8F);
        if (level() instanceof ServerLevel sl) {
            Vec3 h = hornTip();
            sl.sendParticles(FxParticleOptions.of(ModParticles.GLOW, 0xFFFFFF, 2.0F, 6), h.x, h.y, h.z, 1, 0, 0, 0, 0);
        }
    }

    private void face(Vec3 p, float maxTurn) {
        double dx = p.x - getX(), dz = p.z - getZ();
        if (dx * dx + dz * dz < 2.5 * 2.5) return;
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90F;
        this.setYRot(Mth.approachDegrees(this.getYRot(), yaw, maxTurn));
    }

    public Vec3 tailTip() {
        return position().add(new Vec3(0, 7.2, 0.2).yRot(-getYRot() * Mth.DEG_TO_RAD));
    }

    /** 大技で空へまっすぐ掲げた尾の先 */
    public Vec3 raisedTailTip() {
        return position().add(new Vec3(0, 9.1, -2.3).yRot(-getYRot() * Mth.DEG_TO_RAD));
    }

    public Vec3 hornTip() {
        boolean up = getState() == S_BEAM && stateTime(0) < RaijuEntity.BEAM_HORN + 6;
        Vec3 local = up ? new Vec3(0, 9.0, 2.6) : new Vec3(0, 7.4, 4.5);
        return position().add(local.yRot(-getYRot() * Mth.DEG_TO_RAD));
    }

    private void clientFx() {
        RandomSource r = random;
        if (r.nextInt(2) == 0) {
            level().addParticle(ParticleTypes.ELECTRIC_SPARK, getX() + (r.nextDouble() - 0.5) * 3, getY() + 1 + r.nextDouble() * 3,
                    getZ() + (r.nextDouble() - 0.5) * 3, 0, 0, 0);
        }
        if (getState() == S_BEAM) RaijuEntity.beamChargeFx(this, stateTime(0), hornTip(), tailTip());
        if (getState() == S_FINALE) {
            float t = stateTime(0);
            Vec3 orbPos = getOrb();
            if (t >= F_GATHER && t < F_BEAM) {
                // 周りの空気から玉へ吸い込まれる光
                for (int i = 0; i < 3; i++) {
                    Vec3 from = orbPos.add((r.nextDouble() - 0.5) * 18, (r.nextDouble() - 0.5) * 14, (r.nextDouble() - 0.5) * 18);
                    Vec3 vel = orbPos.subtract(from).scale(0.07);
                    level().addParticle(FxParticleOptions.of(ModParticles.GLOW, 0xD8C0FF, 0.35F, 14), from.x, from.y, from.z, vel.x, vel.y, vel.z);
                }
                Vec3 tip = raisedTailTip();
                level().addParticle(FxParticleOptions.of(ModParticles.GLOW, 0xFF8AE8, 0.7F, 3), tip.x, tip.y, tip.z, 0, 0, 0);
            }
            if (isLeader() && t >= F_BEAM && t < F_BEAM + F_BEAM_LEN) {
                Vec3 end = getBeamEnd();
                for (int i = 0; i < 6; i++) {
                    level().addParticle(ParticleTypes.ELECTRIC_SPARK, end.x + (r.nextDouble() - 0.5) * 4, end.y + 0.2, end.z + (r.nextDouble() - 0.5) * 4,
                            (r.nextDouble() - 0.5) * 0.8, r.nextDouble() * 0.8, (r.nextDouble() - 0.5) * 0.8);
                }
                level().addParticle(ParticleTypes.LARGE_SMOKE, end.x, end.y + 0.5, end.z, 0, 0.15, 0);
            }
        }
    }

    // ---- 実体が無い ----
    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean isAttackable() { return false; }
    @Override public boolean hurt(DamageSource s, float a) { return false; }
    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 160 * 160; }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}

    // ---- GeckoLib ----
    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 3, this::animate));
    }

    private PlayState animate(AnimationState<RaijuPhantomEntity> s) {
        RawAnimation a = switch (getState()) {
            case S_CHARGE -> A_CHARGE;
            case S_BEAM -> A_BEAM;
            case S_FINALE -> A_FINALE;
            default -> getDeltaMovement().horizontalDistanceSqr() > 0.04 ? A_RUN : A_IDLE;
        };
        return s.setAndContinue(a);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return geoCache; }
}
