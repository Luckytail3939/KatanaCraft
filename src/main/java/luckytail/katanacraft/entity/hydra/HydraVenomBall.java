package luckytail.katanacraft.entity.hydra;

import luckytail.katanacraft.registry.ModEntities;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.joml.Vector3f;

/**
 * ヒュドラが吐く毒の塊。弧を描いて飛び、当たった所で弾けて毒だまりを残す。
 * 矢返しなどで跳ね返されると、ヒュドラ自身（首）にも当たる。
 */
public class HydraVenomBall extends ThrowableProjectile {
    public static final DustParticleOptions VENOM = new DustParticleOptions(new Vector3f(0.7F, 0.3F, 1.0F), 2.0F);
    private float damage = 6F;

    public HydraVenomBall(EntityType<? extends HydraVenomBall> type, Level level) {
        super(type, level);
    }

    public HydraVenomBall(Level level, LivingEntity owner, float damage) {
        super(ModEntities.HYDRA_VENOM.get(), owner, level);
        this.damage = damage;
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected float getGravity() {
        return 0.035F;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            for (int i = 0; i < 2; i++) {
                level().addParticle(VENOM, getX() + (random.nextDouble() - 0.5) * 0.6, getY() + (random.nextDouble() - 0.5) * 0.6,
                        getZ() + (random.nextDouble() - 0.5) * 0.6, 0, 0, 0);
            }
            if (random.nextInt(3) == 0) level().addParticle(ParticleTypes.DRAGON_BREATH, getX(), getY(), getZ(), 0, -0.02, 0);
        } else if (tickCount > 200) {
            discard();
        }
    }

    @Override
    protected boolean canHitEntity(Entity e) {
        Entity o = getOwner();
        // 吐いたヒュドラ自身には当たらない（跳ね返されて持ち主が変われば当たる）
        if (o instanceof HydraEntity h && (e == h || (e instanceof HydraHeadPart p && p.getParent() == h))) return false;
        return super.canHitEntity(e);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        Entity e = hit.getEntity();
        e.hurt(damageSources().indirectMagic(this, getOwner()), damage);
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(VENOM, getX(), getY(), getZ(), 30, 1.2, 0.6, 1.2, 0);
            sl.sendParticles(ParticleTypes.DRAGON_BREATH, getX(), getY(), getZ(), 20, 1.0, 0.4, 1.0, 0.02);
            playSound(SoundEvents.SLIME_SQUISH, 2F, 0.5F);
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new AABB(position(), position()).inflate(2.5))) {
                if (le instanceof HydraEntity || le == getOwner()) continue;
                le.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 1));
            }
            AreaEffectCloud cloud = new AreaEffectCloud(sl, getX(), getY(), getZ());
            cloud.setRadius(2.8F);
            cloud.setRadiusPerTick(-0.01F);
            cloud.setDuration(120);
            cloud.setWaitTime(5);
            cloud.setFixedColor(0x9B4DE0);
            cloud.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 1));
            if (getOwner() instanceof LivingEntity le) cloud.setOwner(le);
            sl.addFreshEntity(cloud);
            discard();
        }
    }
}
