package luckytail.katanacraft.entity.hydra;

import luckytail.katanacraft.combat.CombatManager;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * ヒュドラが首を掲げて撃ち上げる毒の弾頭（迫撃砲）。弧を描いて落ちてきて、毒をまき散らして弾ける。
 * 直撃をパリィで弾ける。ただし弾くたびに体幹が少し削られる（首が多い時に全部弾くと崩れるくらい）。
 */
public class HydraMortar extends Entity {
    public static final double GRAVITY = 0.06;
    /** 1発弾くごとに削られる体幹（最大値に対する割合）。25発でちょうど崩れる */
    public static final float PARRY_CHIP = 0.04F;
    @Nullable
    private HydraEntity owner;
    private float damage = 8F;

    public HydraMortar(EntityType<? extends HydraMortar> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    /** from から、flight tick 後に to へ落ちるように撃ち出す */
    public void launch(HydraEntity owner, Vec3 from, Vec3 to, int flight, float damage) {
        this.owner = owner;
        this.damage = damage;
        moveTo(from.x, from.y, from.z, 0, 0);
        double t = flight;
        // 1 tick ごとに: 位置 += 速度、そのあと 速度.y -= g
        double vy = (to.y - from.y + GRAVITY * t * (t - 1) / 2) / t;
        setDeltaMovement((to.x - from.x) / t, vy, (to.z - from.z) / t);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 v = getDeltaMovement();
        Vec3 from = position(), to = from.add(v);
        if (level().isClientSide) {
            level().addParticle(HydraVenomBall.VENOM, getX(), getY() + 0.3, getZ(), 0, 0, 0);
            if (random.nextBoolean()) level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.3, getZ(), 0, 0.02, 0);
            setPos(to.x, to.y, to.z);
            setDeltaMovement(v.x, v.y - GRAVITY, v.z);
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        // 直撃（落ちてくる途中で生き物に当たる）
        if (v.y < 0) {
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1.1))) {
                if (le instanceof HydraEntity) continue;
                LivingEntity src = owner != null ? owner : null;
                boolean hurt = le.hurt(damageSources().mobProjectile(this, src), damage);
                if (le instanceof ServerPlayer sp && !hurt && CombatManager.get(sp).lastParryTick == sp.tickCount) {
                    // 弾いた: 弾頭は弾け飛ぶが、体幹が少し削られる
                    CombatManager.chipPostureAfterParry(sp, PARRY_CHIP);
                    sl.sendParticles(HydraVenomBall.VENOM, getX(), getY(), getZ(), 20, 0.6, 0.6, 0.6, 0);
                    sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY(), getZ(), 12, 0.3, 0.3, 0.3, 0.3);
                    playSound(SoundEvents.SLIME_SQUISH, 1.5F, 0.6F);
                    discard();
                    return;
                }
                burst(sl, le);
                return;
            }
        }
        BlockHitResult bh = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
        if (bh.getType() != HitResult.Type.MISS) {
            setPos(bh.getLocation().x, bh.getLocation().y, bh.getLocation().z);
            burst(sl, null);
            return;
        }
        setPos(to.x, to.y, to.z);
        setDeltaMovement(v.x, v.y - GRAVITY, v.z);
        if (tickCount > 200) discard();
    }

    /** 弾けて、まわりに毒をまく（direct は直撃した相手。もうダメージを受けている） */
    private void burst(ServerLevel sl, @Nullable LivingEntity direct) {
        for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(3.0))) {
            if (le instanceof HydraEntity) continue;
            if (le != direct) le.hurt(damageSources().mobProjectile(this, owner), damage * 0.6F);
            le.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 1));
        }
        sl.sendParticles(HydraVenomBall.VENOM, getX(), getY() + 0.5, getZ(), 50, 1.6, 0.6, 1.6, 0);
        sl.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.5, getZ(), 60, 1.5, 0.5, 1.5, 0.4);
        sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.5, getZ(), 1, 0, 0, 0, 0);
        playSound(SoundEvents.GENERIC_EXPLODE, 1.6F, 1.3F);
        playSound(SoundEvents.SLIME_SQUISH, 2F, 0.5F);
        discard();
    }

    @Override
    public boolean hurt(DamageSource src, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 160 * 160;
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
