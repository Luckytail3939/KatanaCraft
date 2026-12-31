package luckytail.katanacraft.entity.charon;

import luckytail.katanacraft.combat.CombatManager;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * カロンが投げたオール（くるくる回って飛ぶ）。
 * <ul>
 *   <li>相手に当たると、刺さって相手をその場に縫いとめる（しばらく動けない）。カロンはオールへ突っこんでくるので、それも当たる。</li>
 *   <li>弾く（パリィ）と、オールはあらぬ方へ飛んでいく。カロンはそれでもオールへ突っこむ。</li>
 *   <li>壁に当たるか、遠くまで飛ぶと、そこで止まる。</li>
 * </ul>
 */
public class CharonOar extends Entity implements software.bernie.geckolib.animatable.GeoEntity {
    public static final int PIN_TICKS = 40;
    private static final EntityDataAccessor<Boolean> STOPPED = SynchedEntityData.defineId(CharonOar.class, EntityDataSerializers.BOOLEAN);
    @Nullable
    private CharonEntity owner;
    @Nullable
    private LivingEntity pinned;
    private Vec3 vel = Vec3.ZERO, pinAt = Vec3.ZERO;
    private int pinT, flown;
    private boolean deflected;
    private final software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache geoCache =
            software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    public CharonOar(EntityType<? extends CharonOar> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void launch(CharonEntity owner, Vec3 from, Vec3 dir, double speed) {
        this.owner = owner;
        this.vel = dir.normalize().scale(speed);
        moveTo(from.x, from.y, from.z, 0, 0);
        face(vel);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(STOPPED, false);
    }

    /** 止まった（刺さった）か */
    public boolean stopped() {
        return entityData.get(STOPPED);
    }

    private void face(Vec3 d) {
        if (d.lengthSqr() < 1e-6) return;
        setYRot((float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90F);
        setXRot((float) -(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG));
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (!stopped()) level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY(), getZ(), 0, 0, 0);
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        if (owner == null || !owner.isAlive() || tickCount > 200) {
            discard();
            return;
        }
        // 縫いとめた相手は動けない
        if (pinned != null) {
            if (pinT-- > 0 && pinned.isAlive()) {
                if (pinned.position().distanceToSqr(pinAt) > 0.04) pinned.teleportTo(pinAt.x, pinAt.y, pinAt.z);
                pinned.setDeltaMovement(Vec3.ZERO);
                pinned.hurtMarked = true;
                setPos(pinned.getX(), pinned.getY() + pinned.getBbHeight() * 0.55, pinned.getZ());
            } else pinned = null;
        }
        if (stopped()) return;
        Vec3 next = position().add(vel);
        flown++;
        if (!deflected) {
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().expandTowards(vel).inflate(0.6),
                    x -> !(x instanceof CharonEntity) && !(x instanceof CharonTurret))) {
                boolean hurt = le.hurt(damageSources().mobProjectile(this, owner), 7F);
                if (!hurt && le instanceof ServerPlayer sp && CombatManager.get(sp).lastParryTick == sp.tickCount) {
                    // 弾かれた: あらぬ方へ
                    CombatManager.chipPostureAfterParry(sp, 0.05F);
                    Vec3 side = new Vec3(-vel.z, 0, vel.x).normalize().scale(random.nextBoolean() ? 1 : -1);
                    vel = vel.scale(-0.5).add(side.scale(1.1)).add(0, 0.5, 0).normalize().scale(1.3);
                    deflected = true;
                    playSound(SoundEvents.ANVIL_LAND, 1.2F, 1.6F);
                    break;
                }
                if (hurt) {
                    // 刺さって縫いとめる
                    pinned = le;
                    pinAt = le.position();
                    pinT = PIN_TICKS;
                    le.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, PIN_TICKS, 6, false, false));
                    entityData.set(STOPPED, true);
                    playSound(SoundEvents.TRIDENT_HIT, 2F, 0.6F);
                    sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, le.getX(), le.getY() + 1, le.getZ(), 16, 0.4, 0.5, 0.4, 0.04);
                    return;
                }
            }
        }
        BlockHitResult bh = level().clip(new ClipContext(position(), next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (bh.getType() != HitResult.Type.MISS) {
            Vec3 p = bh.getLocation().subtract(vel.normalize().scale(0.3));
            setPos(p.x, p.y, p.z);
            entityData.set(STOPPED, true);
            playSound(SoundEvents.TRIDENT_HIT_GROUND, 2F, 0.6F);
            return;
        }
        if (flown > 26) {
            entityData.set(STOPPED, true);
            return;
        }
        face(vel);
        setDeltaMovement(vel);
        setPos(next.x, next.y, next.z);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {
        discard();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {
    }

    @Override
    public void registerControllers(software.bernie.geckolib.core.animation.AnimatableManager.ControllerRegistrar c) {
    }

    @Override
    public software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }
}
