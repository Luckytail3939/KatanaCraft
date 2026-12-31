package luckytail.katanacraft.entity.charon;

import luckytail.katanacraft.combat.CombatManager;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * 地面から突き出る骨（BONE）と、地中を通ってきたカロンの尾の切っ先（TAIL）。
 * 地面に光るひびが出て（delay tick）、そのあと突き上げる。
 */
public class CharonSpike extends Entity implements software.bernie.geckolib.animatable.GeoEntity {
    public static final int BONE = 0, TAIL = 1;
    public static final int RISE = 4, STAY = 18, SINK = 8;
    /** 尾の切っ先は一気に突き上げる */
    private int rise() {
        return variant() == TAIL ? 2 : RISE;
    }
    private static final EntityDataAccessor<Integer> DELAY = SynchedEntityData.defineId(CharonSpike.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> VARIANT = SynchedEntityData.defineId(CharonSpike.class, EntityDataSerializers.INT);
    @Nullable
    private CharonEntity owner;
    private final software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache geoCache =
            software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    public CharonSpike(EntityType<? extends CharonSpike> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void setup(CharonEntity owner, Vec3 at, int delay, int variant) {
        this.owner = owner;
        moveTo(at.x, at.y, at.z, owner.getRandom().nextFloat() * 360F, 0);
        entityData.set(DELAY, delay);
        entityData.set(VARIANT, variant);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DELAY, 12);
        entityData.define(VARIANT, BONE);
    }

    public int delay() {
        return entityData.get(DELAY);
    }

    public int variant() {
        return entityData.get(VARIANT);
    }

    /** 突き出ている高さ（0..1） */
    public float rise(float partial) {
        float e = tickCount + partial - delay();
        if (e < 0) return 0;
        int r = rise();
        if (e < r) return e / r;
        if (e < r + STAY) return 1;
        return Math.max(0, 1 - (e - r - STAY) / SINK);
    }

    /** 予告のひびの濃さ（0..1） */
    public float warn(float partial) {
        float e = tickCount + partial;
        return e < delay() ? Math.min(1, e / 5F) : Math.max(0, 1 - (e - delay()) / 6F);
    }

    @Override
    public void tick() {
        super.tick();
        int d = delay();
        if (level().isClientSide) {
            if (tickCount < d && random.nextInt(2) == 0)
                level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, getX() + random.nextGaussian() * 0.4, getY() + 0.05, getZ() + random.nextGaussian() * 0.4, 0, 0.03, 0);
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        if (tickCount == d) {
            boolean tail = variant() == TAIL;
            float dmg = tail ? 11F : 7F;
            double r = tail ? 1.4 : 1.1;
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level().getBlockState(blockPosition().below())), getX(), getY() + 0.2, getZ(), 16, 0.4, 0.1, 0.4, 0.2);
            playSound(tail ? SoundEvents.TRIDENT_HIT : SoundEvents.SKELETON_HURT, 1.4F, tail ? 0.6F : 0.5F);
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new AABB(getX() - r, getY() - 0.5, getZ() - r, getX() + r, getY() + (tail ? 5.0 : 2.8), getZ() + r),
                    x -> !(x instanceof CharonEntity))) {
                boolean hurt = le.hurt(damageSources().indirectMagic(this, owner), dmg);
                if (!hurt && le instanceof ServerPlayer sp && CombatManager.get(sp).lastParryTick == sp.tickCount) {
                    CombatManager.chipPostureAfterParry(sp, 0.03F);
                    continue;
                }
                if (hurt) le.push(0, tail ? 1.1 : 0.7, 0);
            }
        }
        if (tickCount > d + RISE + STAY + SINK) discard();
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
