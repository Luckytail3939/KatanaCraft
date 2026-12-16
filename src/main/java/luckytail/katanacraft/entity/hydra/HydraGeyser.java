package luckytail.katanacraft.entity.hydra;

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
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.Set;

/**
 * ヒュドラが操る間欠泉。
 * <ul>
 *   <li>地面が泡立って（予兆）、毒の水が噴き上がる。触れるとダメージと毒、上へ吹き飛ばされる。</li>
 *   <li>少し噴いたあとは止まり、穴の開いた筒のような岩になって残る（乗ったり隠れたりできる）。</li>
 *   <li>ヒュドラが首を叩きつけた所にこの岩があると、もう一度噴き出して首を弾き返す（HydraEntity）。</li>
 * </ul>
 */
public class HydraGeyser extends Entity {
    public static final int WARN = 0, ERUPT = 1, DORMANT = 2;
    public static final int WARN_TIME = 26, ERUPT_TIME = 40, RE_ERUPT_TIME = 26;
    public static final double HEIGHT = 12, RADIUS = 2.5;
    /** 止まった筒が崩れて消えるまで（tick） */
    public static final int DORMANT_LIFE = 900, CRUMBLE = 24;
    private static final EntityDataAccessor<Byte> DATA_STATE = SynchedEntityData.defineId(HydraGeyser.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_T0 = SynchedEntityData.defineId(HydraGeyser.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_LEN = SynchedEntityData.defineId(HydraGeyser.class, EntityDataSerializers.INT);

    private final Set<Integer> hit = new HashSet<>();
    private float damage = 7F;

    public HydraGeyser(EntityType<? extends HydraGeyser> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DATA_STATE, (byte) WARN);
        entityData.define(DATA_T0, 0);
        entityData.define(DATA_LEN, ERUPT_TIME);
    }

    public int state() {
        return entityData.get(DATA_STATE);
    }

    /** 今の状態になってからの時間（tick） */
    public float age(float partial) {
        return (float) (level().getGameTime() - entityData.get(DATA_T0)) + partial;
    }

    public int eruptLen() {
        return entityData.get(DATA_LEN);
    }

    private void setState(int s, int len) {
        entityData.set(DATA_STATE, (byte) s);
        entityData.set(DATA_T0, (int) level().getGameTime());
        entityData.set(DATA_LEN, len);
        hit.clear();
    }

    public void setDamage(float d) {
        damage = d;
    }

    /** 予兆を始めるまでの間（咆哮に合わせてばらばらに噴き出す） */
    public void setDelay(int ticks) {
        entityData.set(DATA_T0, (int) level().getGameTime() + ticks);
    }

    /** 噴き出す（叩きつけられた時） */
    public void erupt() {
        setState(ERUPT, RE_ERUPT_TIME);
        playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_GEYSER.get(), 2.5F, 1.0F);
    }

    public boolean dormant() {
        return state() == DORMANT;
    }

    @Override
    public void tick() {
        super.tick();
        float a = age(0);
        int s = state();
        if (s == DORMANT && a > DORMANT_LIFE - CRUMBLE && random.nextInt(2) == 0) {
            // 崩れていく
            level().addParticle(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.TUFF.defaultBlockState()),
                    getX() + (random.nextDouble() - 0.5) * 4, getY() + random.nextDouble() * 2, getZ() + (random.nextDouble() - 0.5) * 4, 0, 0.1, 0);
        }
        if (level().isClientSide) {
            clientFx(s, a);
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        if (s == WARN && a >= WARN_TIME) {
            setState(ERUPT, ERUPT_TIME);
            playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_GEYSER.get(), 3F, 0.9F);
            sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.5, getZ(), 1, 0, 0, 0, 0);
        } else if (s == ERUPT) {
            if (a >= eruptLen()) {
                setState(DORMANT, 0);
            } else {
                AABB col = new AABB(getX() - RADIUS, getY() - 0.5, getZ() - RADIUS, getX() + RADIUS, getY() + HEIGHT, getZ() + RADIUS);
                for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, col)) {
                    if (le instanceof HydraEntity || !hit.add(le.getId())) continue;
                    le.hurt(damageSources().magic(), damage);
                    le.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 1));
                    le.setDeltaMovement(le.getDeltaMovement().multiply(0.3, 0, 0.3).add(0, 1.7, 0));
                    le.hurtMarked = true;
                    le.fallDistance = 0;
                }
                if (tickCount % 6 == 0) playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 2F, 0.6F);
            }
        }
        if (s == DORMANT && a == DORMANT_LIFE - CRUMBLE) playSound(SoundEvents.TUFF_BREAK, 2F, 0.6F);
        if (s == DORMANT && a >= DORMANT_LIFE) {
            sl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.DEEPSLATE.defaultBlockState()),
                    getX(), getY() + 1, getZ(), 60, 1.5, 0.8, 1.5, 0.1);
            playSound(SoundEvents.DEEPSLATE_BREAK, 2F, 0.6F);
            discard();
            return;
        }
        // ヒュドラがいなくなったら消える
        if (tickCount % 100 == 0 && level().getEntitiesOfClass(HydraEntity.class, getBoundingBox().inflate(200)).isEmpty()) discard();
        if (tickCount > 20 * 60 * 8) discard();
    }

    private void clientFx(int s, float a) {
        var r = random;
        if (a < 0) return;
        if (s == WARN) {
            // 予兆: 地面が泡立ち、毒がにじむ
            for (int i = 0; i < 3; i++) {
                double ang = r.nextDouble() * Math.PI * 2, rr = r.nextDouble() * 2.1;
                level().addParticle(ParticleTypes.BUBBLE_POP, getX() + Math.cos(ang) * rr, getY() + 0.2, getZ() + Math.sin(ang) * rr, 0, 0.05, 0);
                level().addParticle(HydraVenomBall.VENOM, getX() + Math.cos(ang) * rr, getY() + 0.3, getZ() + Math.sin(ang) * rr, 0, 0.04, 0);
            }
            if (r.nextInt(3) == 0) level().addParticle(ParticleTypes.SPLASH, getX(), getY() + 0.5, getZ(), 0, 0.3, 0);
        } else if (s == ERUPT) {
            // 噴き上がる水柱
            for (int i = 0; i < 12; i++) {
                double ang = r.nextDouble() * Math.PI * 2, rr = r.nextDouble() * 1.8;
                double h = r.nextDouble() * HEIGHT;
                level().addParticle(ParticleTypes.SPLASH, getX() + Math.cos(ang) * rr, getY() + h, getZ() + Math.sin(ang) * rr,
                        Math.cos(ang) * 0.2, 0.6 + r.nextDouble() * 0.6, Math.sin(ang) * 0.2);
            }
            for (int i = 0; i < 3; i++) {
                level().addParticle(ParticleTypes.CLOUD, getX() + r.nextGaussian() * 0.5, getY() + HEIGHT * r.nextDouble(), getZ() + r.nextGaussian() * 0.5, 0, 0.5, 0);
                level().addParticle(HydraVenomBall.VENOM, getX() + r.nextGaussian() * 0.7, getY() + HEIGHT * r.nextDouble(), getZ() + r.nextGaussian() * 0.7, 0, 0.3, 0);
            }
            level().addParticle(ParticleTypes.FALLING_WATER, getX() + r.nextGaussian() * 2, getY() + HEIGHT, getZ() + r.nextGaussian() * 2, 0, 0, 0);
        } else if (r.nextInt(12) == 0) {
            // 止まった筒: 穴の奥でときどき泡がはじける
            level().addParticle(ParticleTypes.BUBBLE_POP, getX(), getY() + 1.3, getZ(), 0, 0.05, 0);
        }
    }

    @Override
    public boolean hurt(DamageSource src, float amount) {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return state() == DORMANT;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 160 * 160;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().expandTowards(0, HEIGHT, 0).inflate(1);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
