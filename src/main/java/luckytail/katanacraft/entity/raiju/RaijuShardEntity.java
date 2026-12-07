package luckytail.katanacraft.entity.raiju;

import luckytail.katanacraft.particle.FxParticleOptions;
import luckytail.katanacraft.registry.ModEntities;
import luckytail.katanacraft.registry.ModItems;
import luckytail.katanacraft.registry.ModParticles;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 雷獣が磁力で操る磁鉄鉱の欠片（厚みのある結晶。見た目は GeckoLib の raiju_shard）。
 *  1) 体からはがれて外へ離れる（0〜DETACH tick）
 *  2) 空中に浮かび、雷獣の周りを回る（〜hold）
 *  3) 一瞬止まって獲物に狙いを定め（光る）、飛んでくる
 *  burst: 鎧を捨てた時に、体から四方へ弾け飛ぶ
 */
public class RaijuShardEntity extends ThrowableItemProjectile implements GeoEntity {
    public static final int DETACH = 12;
    public static final int AIM = 6;
    private static final EntityDataAccessor<Integer> DATA_PHASE = SynchedEntityData.defineId(RaijuShardEntity.class, EntityDataSerializers.INT);
    public static final int PH_ORBIT = 0, PH_AIM = 1, PH_FLY = 2;

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private int index, count;
    private boolean burst;
    private float damage = 7F;
    private Vec3 startOffset = Vec3.ZERO;
    private int aimTicks;
    private Vec3 flyDir = Vec3.ZERO;

    public RaijuShardEntity(EntityType<? extends RaijuShardEntity> type, Level level) {
        super(type, level);
    }

    public RaijuShardEntity(Level level, RaijuEntity owner, int index, int count) {
        super(ModEntities.RAIJU_SHARD.get(), owner, level);
        this.index = index;
        this.count = count;
        this.damage = owner.isPhase2() ? 9F : 7F;
        // 体（鎧）の表面から出る
        double a = (index / (double) Math.max(1, count)) * Math.PI * 2;
        this.startOffset = new Vec3(Math.cos(a) * 1.4, 2.2 + (index % 2) * 0.8, Math.sin(a) * 1.4);
        this.setPos(owner.position().add(startOffset));
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_PHASE, PH_ORBIT);
    }

    public int phase() { return this.entityData.get(DATA_PHASE); }

    public void burst() {
        this.burst = true;
        this.entityData.set(DATA_PHASE, PH_FLY);
        this.setNoGravity(false);
        Entity o = getOwner();
        if (o != null) {
            double a = (index / (double) count) * Math.PI * 2;
            this.setPos(o.getX() + Math.cos(a) * 1.5, o.getY() + 2.0, o.getZ() + Math.sin(a) * 1.5);
            this.setDeltaMovement(Math.cos(a) * 0.9, 0.5 + random.nextDouble() * 0.3, Math.sin(a) * 0.9);
        }
        this.damage = 5F;
    }

    /** 回っている時の位置（雷獣の周り） */
    private Vec3 orbitPos(Entity o, int t) {
        double a = (index / (double) Math.max(1, count)) * Math.PI * 2 + t * 0.11;
        double r = 5.0 + Math.sin(t * 0.13 + index) * 0.4;
        double y = 3.2 + Math.sin(t * 0.17 + index * 1.7) * 0.6;
        return new Vec3(o.getX() + Math.cos(a) * r, o.getY() + y, o.getZ() + Math.sin(a) * r);
    }

    @Override
    protected Item getDefaultItem() {
        return ModItems.MAGNETITE_SHARD.get();
    }

    @Override
    public void tick() {
        Entity o = getOwner();
        if (!level().isClientSide && phase() != PH_FLY) {
            if (!(o instanceof RaijuEntity r) || !r.isAlive()) { discard(); return; }
            int hold = 34 + index * 4;
            if (phase() == PH_ORBIT) {
                Vec3 want;
                if (tickCount < DETACH) {
                    // 体から離れる
                    float k = tickCount / (float) DETACH;
                    want = o.position().add(startOffset).lerp(orbitPos(o, tickCount), k * k * (3 - 2 * k));
                } else {
                    want = orbitPos(o, tickCount);
                }
                this.setDeltaMovement(want.subtract(position()));
                if (tickCount >= hold) {
                    this.entityData.set(DATA_PHASE, PH_AIM);
                    aimTicks = 0;
                    this.playSound(SoundEvents.AMETHYST_BLOCK_HIT, 1.5F, 1.8F);
                }
            } else {
                // 一瞬止まって狙う（ここが弾きの合図）
                this.setDeltaMovement(this.getDeltaMovement().scale(0.3));
                LivingEntity target = r.getTarget();
                Vec3 aim = target != null ? target.getEyePosition().subtract(0, 0.3, 0).add(target.getDeltaMovement().scale(4))
                        : position().add(Vec3.directionFromRotation(0, r.getYRot()).scale(10));
                flyDir = aim.subtract(position()).normalize();
                lookAlong(flyDir);
                if (++aimTicks >= AIM) {
                    this.entityData.set(DATA_PHASE, PH_FLY);
                    this.setDeltaMovement(flyDir.scale(1.5));
                    this.playSound(SoundEvents.TRIDENT_THROW, 1.5F, 1.4F);
                }
            }
        }
        super.tick();
        if (phase() == PH_FLY || burst) lookAlong(this.getDeltaMovement());
        if (level().isClientSide) {
            int ph = phase();
            level().addParticle(ParticleTypes.ELECTRIC_SPARK, getX(), getY(), getZ(), 0, 0, 0);
            if (ph == PH_AIM) level().addParticle(FxParticleOptions.of(ModParticles.GLOW, 0xFFFFFF, 0.9F, 3), getX(), getY(), getZ(), 0, 0, 0);
            if (ph == PH_FLY) level().addParticle(FxParticleOptions.of(ModParticles.GLOW, 0xB070FF, 0.5F, 6), getX(), getY(), getZ(), 0, 0, 0);
        }
        if (tickCount > 200) discard();
    }

    private void lookAlong(Vec3 v) {
        if (v.lengthSqr() < 1.0E-6) return;
        this.setYRot((float) (Mth.atan2(v.x, v.z) * Mth.RAD_TO_DEG));
        this.setXRot((float) (Mth.atan2(v.y, v.horizontalDistance()) * Mth.RAD_TO_DEG));
    }

    @Override
    protected void updateRotation() {
        // 向きは自分で決める
    }

    @Override
    protected boolean canHitEntity(Entity e) {
        return super.canHitEntity(e) && !(e instanceof RaijuEntity) && phase() == PH_FLY;
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        Entity o = getOwner();
        hit.getEntity().hurt(damageSources().mobProjectile(this, o instanceof LivingEntity l ? l : null), damage);
    }

    @Override
    protected void onHit(HitResult hit) {
        if (phase() != PH_FLY) return; // 回っている間は何にも当たらない
        super.onHit(hit);
        if (!level().isClientSide) {
            if (level() instanceof ServerLevel sl) {
                sl.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(getDefaultItem())), getX(), getY(), getZ(), 10, 0.15, 0.15, 0.15, 0.12);
            }
            this.playSound(SoundEvents.CHAIN_BREAK, 1.0F, 1.2F);
            discard();
        }
    }

    @Override
    protected float getGravity() {
        return burst ? 0.05F : 0F;
    }

    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return geoCache; }
}
