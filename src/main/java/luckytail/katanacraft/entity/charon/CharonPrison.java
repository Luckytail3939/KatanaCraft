package luckytail.katanacraft.entity.charon;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * 冥界の水の牢。相手の足もとに渦が巻き（FORM tick）、その間に出られなければ水の箱に閉じこめる。
 * 閉じこめている間は動けず、少しずつ息とHPが削られる。中から斬って壊せる（HOLD tick で自然に崩れる）。
 */
public class CharonPrison extends Entity {
    public static final int FORM = 22, HOLD = 90;
    private static final float HP = 20F;
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(CharonPrison.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> T0 = SynchedEntityData.defineId(CharonPrison.class, EntityDataSerializers.INT);
    @Nullable
    private CharonEntity owner;
    @Nullable
    private LivingEntity target;
    private float hp = HP;

    public CharonPrison(EntityType<? extends CharonPrison> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void setup(CharonEntity owner, LivingEntity target) {
        this.owner = owner;
        this.target = target;
        moveTo(target.getX(), target.getY(), target.getZ(), 0, 0);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(STATE, 0);
        entityData.define(T0, 0);
    }

    /** 0 = 渦（まだ閉じていない）, 1 = 閉じこめている, 2 = 崩れる */
    public int state() {
        return entityData.get(STATE);
    }

    public float stateTime(float partial) {
        return tickCount - entityData.get(T0) + partial;
    }

    private void set(int s) {
        entityData.set(STATE, s);
        entityData.set(T0, tickCount);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            clientFx();
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        int s = state();
        float e = stateTime(0);
        if (owner == null || !owner.isAlive() || target == null || !target.isAlive()) {
            if (s != 2) set(2);
            if (e > 12) discard();
            return;
        }
        if (s == 0 && e >= FORM) {
            Vec3 d = target.position().subtract(position());
            if (Math.hypot(d.x, d.z) < 1.7 && Math.abs(d.y) < 2.2) {
                set(1);
                playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 2F, 0.5F);
            } else {
                set(2);
            }
        }
        if (s == 1) {
            // 動けない（まん中へ引きもどす）
            if (target.position().distanceToSqr(position().add(0, 0.3, 0)) > 0.04) target.teleportTo(getX(), getY() + 0.3, getZ());
            target.setDeltaMovement(Vec3.ZERO);
            target.hurtMarked = true;
            target.setAirSupply(Math.max(-10, target.getAirSupply() - 6));
            if ((int) e % 20 == 10) target.hurt(damageSources().indirectMagic(this, owner), 3F);
            if ((int) e % 10 == 0) target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 3, false, false));
            if (e >= HOLD) burst(sl);
        }
        if (s == 2 && e > 12) discard();
    }

    private void burst(ServerLevel sl) {
        set(2);
        sl.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 1.4, getZ(), 80, 1.0, 1.2, 1.0, 0.3);
        sl.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY() + 1.4, getZ(), 16, 0.8, 1.0, 0.8, 0.03);
        playSound(SoundEvents.GENERIC_SPLASH, 2F, 0.6F);
    }

    private void clientFx() {
        var r = level().random;
        int s = state();
        if (s == 0) {
            float e = stateTime(0);
            for (int i = 0; i < 3; i++) {
                double a = r.nextDouble() * Math.PI * 2 + e * 0.4, d = 1.6 * (1 - e / FORM * 0.4);
                level().addParticle(ParticleTypes.FALLING_WATER, getX() + Math.cos(a) * d, getY() + 0.1, getZ() + Math.sin(a) * d, 0, 0, 0);
                level().addParticle(ParticleTypes.SOUL, getX() + Math.cos(a) * d, getY() + 0.1, getZ() + Math.sin(a) * d, 0, 0.04, 0);
            }
        } else if (s == 1 && r.nextInt(2) == 0) {
            level().addParticle(ParticleTypes.BUBBLE, getX() + r.nextGaussian() * 0.5, getY() + r.nextDouble() * 2.5, getZ() + r.nextGaussian() * 0.5, 0, 0.08, 0);
        }
    }

    @Override
    public boolean isPickable() {
        return state() == 1;
    }

    @Override
    public boolean hurt(DamageSource src, float amount) {
        if (state() != 1 || isInvulnerableTo(src)) return false;
        if (!level().isClientSide) {
            hp -= amount;
            playSound(SoundEvents.PLAYER_SPLASH, 1F, 1.2F);
            if (hp <= 0) burst((ServerLevel) level());
        }
        return true;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {
        discard();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {
    }
}
