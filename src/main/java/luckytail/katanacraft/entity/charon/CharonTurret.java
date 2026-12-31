package luckytail.katanacraft.entity.charon;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * 地面からせり上がる大きな髑髏（カロンの第二形態の砲台）。
 * 相手のほうを向き、目に光を溜めて（CHARGE）レーザーを撃つ（FIRE）。壊せる。しばらくすると地面へ沈む。
 */
public class CharonTurret extends PathfinderMob implements software.bernie.geckolib.animatable.GeoEntity {
    public static final int RISE = 30, CYCLE = 84, CHARGE = 32, FIRE = 30, LIFE = 620, SINK = 30;
    /** 薙ぎ払う片側の角度 */
    private static final float SWEEP_HALF = 50F;
    private float sweepCenter;
    private int sweepDir = 1;
    private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(CharonTurret.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> AIM_YAW = SynchedEntityData.defineId(CharonTurret.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> AIM_PITCH = SynchedEntityData.defineId(CharonTurret.class, EntityDataSerializers.FLOAT);
    @Nullable
    private CharonEntity owner;
    private final software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache geoCache =
            software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    public CharonTurret(EntityType<? extends CharonTurret> type, Level level) {
        super(type, level);
        setNoAi(true);
        xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 50.0)
                .add(Attributes.ARMOR, 6.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    public void setOwner(CharonEntity owner) {
        this.owner = owner;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(TARGET, -1);
        entityData.define(AIM_YAW, 0F);
        entityData.define(AIM_PITCH, 0F);
    }

    public float aimYaw() {
        return entityData.get(AIM_YAW);
    }

    public float aimPitch() {
        return entityData.get(AIM_PITCH);
    }

    /** せり上がり / 沈み（0 = 地面の下, 1 = 出ている） */
    public float up(float partial) {
        float t = tickCount + partial;
        if (t < RISE) return t / RISE;
        if (t > LIFE) return Math.max(0, 1 - (t - LIFE) / SINK);
        return 1;
    }

    /** 今の周期の中の時間（RISE の後から） */
    public float cycle(float partial) {
        float t = tickCount + partial - RISE;
        return t < 0 || tickCount > LIFE ? -1 : t % CYCLE;
    }

    public boolean firing(float partial) {
        float c = cycle(partial);
        return c >= CHARGE && c < CHARGE + FIRE;
    }

    /** 目（ビームの出口） */
    public Vec3 eye(float partial) {
        float yaw = aimYaw() * Mth.DEG_TO_RAD;
        Vec3 f = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        return getPosition(partial).add(f.scale(1.2)).add(0, 2.1 - (1 - up(partial)) * 3.5, 0);
    }

    public Vec3 beamDir() {
        float yaw = aimYaw() * Mth.DEG_TO_RAD, pitch = aimPitch() * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (level().isClientSide) {
            yBodyRot = aimYaw();
            float c = cycle(0);
            if (c >= 0 && c < CHARGE && random.nextInt(2) == 0) {
                Vec3 o = eye(0);
                level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, o.x + random.nextGaussian() * 0.6, o.y + random.nextGaussian() * 0.6, o.z + random.nextGaussian() * 0.6,
                        0, 0, 0);
            }
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        if (tickCount == 1) playSound(SoundEvents.ROOTED_DIRT_BREAK, 3F, 0.4F);
        if (tickCount < RISE && tickCount % 3 == 0)
            sl.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.2, getZ(), 10, 1.4, 0.1, 1.4, 0.02);
        if (tickCount > LIFE + SINK || owner == null || !owner.isAlive()) {
            discard();
            return;
        }
        LivingEntity t = owner.getTarget();
        float c = cycle(0);
        // 溜めの間は相手を向く。撃つ時は、相手の片側から反対側へ薙ぎ払う
        if (t != null && c >= 0 && c < CHARGE) {
            Vec3 d = t.position().add(0, t.getBbHeight() * 0.4, 0).subtract(eye(0));
            float wy = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90F;
            float wp = (float) -(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG);
            entityData.set(AIM_YAW, aimYaw() + Mth.clamp(Mth.wrapDegrees(wy - aimYaw()), -6F, 6F));
            entityData.set(AIM_PITCH, Mth.approach(aimPitch(), wp, 6F));
            if ((int) c == CHARGE - 1) {
                sweepDir = random.nextBoolean() ? 1 : -1;
                sweepCenter = wy;
                entityData.set(AIM_YAW, wy - sweepDir * SWEEP_HALF);
            }
            setYRot(aimYaw());
            yBodyRot = aimYaw();
        }
        if ((int) c == 2) playSound(SoundEvents.BEACON_POWER_SELECT, 2F, 1.4F);
        if ((int) c == CHARGE) playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.6F, 1.3F);
        if (c >= CHARGE && c < CHARGE + FIRE) {
            float k = (c - CHARGE) / (FIRE - 1);
            k = k * k * (3 - 2 * k);
            entityData.set(AIM_YAW, sweepCenter + sweepDir * SWEEP_HALF * (2 * k - 1));
            setYRot(aimYaw());
            yBodyRot = aimYaw();
            if ((int) c % 3 == 0) {
                Vec3 o = eye(0), far = o.add(beamDir().scale(40));
                BlockHitResult bh = level().clip(new ClipContext(o, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
                Vec3 end = bh.getType() == HitResult.Type.MISS ? far : bh.getLocation();
                for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new AABB(o, end).inflate(1.2), x -> !(x instanceof CharonEntity) && x != this)) {
                    if (le.getBoundingBox().inflate(0.5).clip(o, end).isPresent()) le.hurt(damageSources().indirectMagic(this, owner), 4F);
                }
            }
        }
    }

    @Override
    public boolean hurt(DamageSource src, float amount) {
        if (up(0) < 0.6F) return false;
        if (src.getEntity() instanceof CharonEntity) return false;
        return super.hurt(src, amount);
    }

    @Override
    public MobType getMobType() {
        return MobType.UNDEAD;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isNoGravity() {
        return true;
    }

    @Override
    protected void tickDeath() {
        if (level() instanceof ServerLevel sl && deathTime == 0) {
            sl.sendParticles(ParticleTypes.SOUL, getX(), getY() + 1.5, getZ(), 30, 1.2, 1.2, 1.2, 0.05);
            playSound(SoundEvents.SKELETON_DEATH, 2F, 0.4F);
        }
        if (++deathTime >= 10 && !level().isClientSide) remove(RemovalReason.KILLED);
    }

    @Override
    public boolean removeWhenFarAway(double d) {
        return true;
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        discard();
    }

    @Override
    public void registerControllers(software.bernie.geckolib.core.animation.AnimatableManager.ControllerRegistrar c) {
    }

    @Override
    public software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }
}
