package luckytail.katanacraft.entity.arachne;

import luckytail.katanacraft.registry.ModEntities;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.joml.Vector3f;

/** アラクネの毒液（下半身の蜘蛛の顔から吐く）。当たると毒、地面に毒だまりが残る */
public class ArachneVenom extends ThrowableProjectile {
    private static final DustParticleOptions VENOM = new DustParticleOptions(new Vector3f(0.45F, 0.9F, 0.35F), 1.4F);
    private static final DustParticleOptions DARK = new DustParticleOptions(new Vector3f(0.25F, 0.1F, 0.35F), 1.2F);

    public ArachneVenom(EntityType<? extends ArachneVenom> type, Level level) {
        super(type, level);
    }

    public ArachneVenom(Level level, LivingEntity owner) {
        super(ModEntities.ARACHNE_VENOM.get(), owner, level);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected float getGravity() {
        return 0.04F;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            for (int i = 0; i < 3; i++) {
                level().addParticle(i == 0 ? DARK : VENOM, getX() + (random.nextDouble() - 0.5) * 0.3, getY() + (random.nextDouble() - 0.5) * 0.3,
                        getZ() + (random.nextDouble() - 0.5) * 0.3, 0, 0, 0);
            }
            if (random.nextInt(2) == 0) level().addParticle(ParticleTypes.ITEM_SLIME, getX(), getY(), getZ(), 0, 0, 0);
        } else if (tickCount > 80) {
            discard();
        }
    }

    /** 跳ね返された（撃ったのがアラクネでなくなった）か */
    private boolean reflected() {
        return !(getOwner() instanceof ArachneEntity);
    }

    @Override
    protected boolean canHitEntity(Entity e) {
        if (!super.canHitEntity(e)) return false;
        // アラクネの毒はアラクネと蜘蛛には当たらない。矢返しで跳ね返されたら、アラクネにも当たる
        if (reflected()) return true;
        return !(e instanceof ArachneEntity) && !(e instanceof net.minecraft.world.entity.monster.Spider);
    }

    /** 弾かれた・防がれた（毒も毒だまりも残さない） */
    private boolean blocked;

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (hit.getEntity() instanceof LivingEntity t) {
            Entity o = getOwner();
            float dmg = reflected() ? 12.0F : 7.0F;
            if (t.hurt(damageSources().mobProjectile(this, o instanceof LivingEntity le ? le : null), dmg)) {
                t.addEffect(new MobEffectInstance(MobEffects.POISON, 120, 1, false, true));
            } else {
                blocked = true;   // 弾き・ガードで防がれた
            }
        }
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (blocked && level() instanceof ServerLevel sl) {
            // 弾かれて飛び散る
            sl.sendParticles(VENOM, getX(), getY(), getZ(), 20, 0.3, 0.3, 0.3, 0.05);
            sl.sendParticles(ParticleTypes.ITEM_SLIME, getX(), getY(), getZ(), 8, 0.3, 0.3, 0.3, 0.1);
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.HOSTILE, 1.0F, 1.4F);
            discard();
            return;
        }
        if (level() instanceof ServerLevel sl) {
            AreaEffectCloud cloud = new AreaEffectCloud(sl, getX(), getY(), getZ());
            cloud.setRadius(1.6F);
            cloud.setRadiusOnUse(-0.1F);
            cloud.setWaitTime(4);
            cloud.setDuration(70);
            cloud.setRadiusPerTick(-0.01F);
            cloud.setFixedColor(0x5FD64A);
            cloud.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 0));
            if (getOwner() instanceof LivingEntity le) cloud.setOwner(le);
            sl.addFreshEntity(cloud);
            sl.sendParticles(VENOM, getX(), getY(), getZ(), 16, 0.4, 0.2, 0.4, 0);
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1.0F, 0.6F);
            discard();
        }
    }
}
