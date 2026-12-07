package luckytail.katanacraft.entity.raiju;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.UUID;

/**
 * はがれ落ちた雷獣の鎧（見た目だけ。拾えない）。
 * 弾け飛んで地面に落ち、雷獣が起き上がると磁力で引き寄せられて戻っていく。
 */
public class RaijuArmorPieceEntity extends Entity implements GeoEntity {
    public static final int TYPES = 6;
    public static final String[] BONES = {"piece_chest", "piece_back", "piece_back2", "piece_shoulder", "piece_helm", "piece_hip"};
    private static final EntityDataAccessor<Integer> DATA_TYPE = SynchedEntityData.defineId(RaijuArmorPieceEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_RECALL = SynchedEntityData.defineId(RaijuArmorPieceEntity.class, EntityDataSerializers.BOOLEAN);

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private UUID owner;
    private int recallTicks;
    /** 見た目の転がり（クライアント） */
    public float roll, rollO, spin;

    public RaijuArmorPieceEntity(EntityType<? extends RaijuArmorPieceEntity> type, Level level) {
        super(type, level);
        this.spin = (this.random.nextFloat() - 0.5F) * 40F;
    }

    public void launchFrom(RaijuEntity r, int type) {
        this.owner = r.getUUID();
        this.entityData.set(DATA_TYPE, type);
        double a = r.getYRot() * Math.PI / 180 + type * (Math.PI * 2 / TYPES) + random.nextDouble() * 0.5;
        this.setPos(r.getX(), r.getY() + 2.0, r.getZ());
        this.setDeltaMovement(-Math.sin(a) * 0.55, 0.55 + random.nextDouble() * 0.25, Math.cos(a) * 0.55);
        this.setYRot(random.nextFloat() * 360F);
    }

    public int type() { return this.entityData.get(DATA_TYPE); }
    public boolean recalled() { return this.entityData.get(DATA_RECALL); }

    public void recall() {
        this.entityData.set(DATA_RECALL, true);
        this.recallTicks = 0;
    }

    public void shatter() {
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.3, getZ(), 15, 0.4, 0.2, 0.4, 0.3);
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.3, getZ(), 6, 0.3, 0.2, 0.3, 0.02);
        }
        playSound(SoundEvents.ANVIL_BREAK, 1.0F, 1.2F);
        discard();
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_TYPE, 0);
        this.entityData.define(DATA_RECALL, false);
    }

    @Override
    public void tick() {
        super.tick();
        rollO = roll;
        if (recalled()) {
            this.noPhysics = true;
            Entity o = owner();
            Vec3 goal = o != null ? o.position().add(0, 2.6, 0) : position();
            recallTicks++;
            Vec3 to = goal.subtract(position());
            double sp = Math.min(to.length(), 0.25 + recallTicks * 0.06);
            this.setDeltaMovement(to.length() > 1.0E-4 ? to.normalize().scale(sp) : Vec3.ZERO);
            this.setPos(position().add(getDeltaMovement()));
            roll += 25F;
            if (level().isClientSide) level().addParticle(ParticleTypes.ELECTRIC_SPARK, getX(), getY(), getZ(), 0, 0, 0);
            if (!level().isClientSide && (to.length() < 1.0 || recallTicks > 60)) discard();
            return;
        }
        this.setDeltaMovement(this.getDeltaMovement().add(0, -0.06, 0));
        this.move(MoverType.SELF, this.getDeltaMovement());
        if (this.onGround()) {
            if (this.getDeltaMovement().y < -0.2) playSound(SoundEvents.ANVIL_LAND, 0.6F, 1.3F);
            this.setDeltaMovement(this.getDeltaMovement().multiply(0.5, -0.25, 0.5));
        } else {
            roll += spin;
        }
        this.setDeltaMovement(this.getDeltaMovement().scale(0.98));
        if (!level().isClientSide && (tickCount > 1200 || (owner() == null && tickCount > 40))) discard();
    }

    public Entity owner() {
        if (owner == null || !(level() instanceof ServerLevel sl)) return null;
        return sl.getEntity(owner);
    }

    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean shouldBeSaved() { return false; }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return geoCache; }
}
