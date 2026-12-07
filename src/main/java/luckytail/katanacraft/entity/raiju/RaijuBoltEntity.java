package luckytail.katanacraft.entity.raiju;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/**
 * 雷獣の紫の落雷。地面に予兆の輪が出てから（DELAY tick 後に）落ちる。
 * 見た目は RaijuBoltRenderer。バニラの雷と違い火は付かない。
 */
public class RaijuBoltEntity extends Entity {
    private static final EntityDataAccessor<Integer> DATA_DELAY = SynchedEntityData.defineId(RaijuBoltEntity.class, EntityDataSerializers.INT);
    public static final float RADIUS = 2.6F;
    public static final int AFTER = 10;

    private float damage = 10F;
    private UUID owner;

    public RaijuBoltEntity(EntityType<? extends RaijuBoltEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public void setup(RaijuEntity by, double x, double y, double z, int delay, float damage) {
        this.setPos(x, y, z);
        this.owner = by.getUUID();
        this.damage = damage;
        this.entityData.set(DATA_DELAY, delay);
    }

    public int getDelay() {
        return this.entityData.get(DATA_DELAY);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_DELAY, 15);
    }

    @Override
    public void tick() {
        super.tick();
        int delay = getDelay();
        if (this.tickCount == delay) strike();
        if (this.level().isClientSide && this.tickCount < delay && this.tickCount % 2 == 0) {
            double a = this.random.nextDouble() * Math.PI * 2;
            this.level().addParticle(ParticleTypes.ELECTRIC_SPARK, getX() + Math.cos(a) * RADIUS, getY() + 0.1, getZ() + Math.sin(a) * RADIUS, 0, 0.1, 0);
        }
        if (!this.level().isClientSide && this.tickCount > delay + AFTER) this.discard();
    }

    private void strike() {
        if (this.level().isClientSide) {
            for (int i = 0; i < 30; i++) {
                this.level().addParticle(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.3, getZ(),
                        (random.nextDouble() - 0.5) * 1.5, random.nextDouble() * 0.8, (random.nextDouble() - 0.5) * 1.5);
            }
            this.level().playLocalSound(getX(), getY(), getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 3.0F, 1.3F + random.nextFloat() * 0.2F, false);
            this.level().playLocalSound(getX(), getY(), getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 2.0F, 0.9F, false);
            return;
        }
        Entity src = owner != null && level() instanceof ServerLevel sl ? sl.getEntity(owner) : null;
        AABB box = new AABB(getX() - RADIUS, getY() - 1, getZ() - RADIUS, getX() + RADIUS, getY() + 4, getZ() + RADIUS);
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && !(e instanceof RaijuEntity) && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
            if (e.distanceToSqr(getX(), e.getY(), getZ()) > RADIUS * RADIUS) continue;
            e.hurt(src != null ? damageSources().indirectMagic(this, src) : damageSources().lightningBolt(), damage);
            e.setDeltaMovement(e.getDeltaMovement().add(0, 0.35, 0));
            e.hurtMarked = true;
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) { return d < 160 * 160; }
}
