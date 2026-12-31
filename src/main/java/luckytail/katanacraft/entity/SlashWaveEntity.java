package luckytail.katanacraft.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/**
 * 光波斬撃。まっすぐ飛び、通過した敵すべてに1回ずつダメージを与える（貫通）。
 * ブロックに当たるか寿命で消える。
 */
public class SlashWaveEntity extends Projectile {
    public static final int LIFETIME = 28;
    public static final double SPEED = 1.8;   // 1tickあたり → 射程 約50ブロック
    private static final DustParticleOptions PURPLE = new DustParticleOptions(new Vector3f(0.72F, 0.45F, 1.0F), 1.6F);

    private static final EntityDataAccessor<Float> SCALE =
            SynchedEntityData.defineId(SlashWaveEntity.class, EntityDataSerializers.FLOAT);

    /** 冥糸・黄泉刃（死の刃）の黒い斬撃か */
    private static final EntityDataAccessor<Boolean> DARK =
            SynchedEntityData.defineId(SlashWaveEntity.class, EntityDataSerializers.BOOLEAN);
    private static final DustParticleOptions BLACK = new DustParticleOptions(new Vector3f(0.05F, 0.0F, 0.06F), 1.8F);
    private static final DustParticleOptions CRIMSON = new DustParticleOptions(new Vector3f(0.6F, 0.05F, 0.22F), 1.2F);
    /** 見た目の種類: 0 = ふつう（紫電）/ 1 = 黒（死の刃）/ 2 = 赤黒（黄泉還りの黄泉刃）/ 3 = 月の輪（黄泉還りの月輪八脚） */
    private static final EntityDataAccessor<Byte> STYLE =
            SynchedEntityData.defineId(SlashWaveEntity.class, EntityDataSerializers.BYTE);
    /** 進む向きを軸にした傾き（度。月の輪を斜めに飛ばす） */
    private static final EntityDataAccessor<Float> ROLL =
            SynchedEntityData.defineId(SlashWaveEntity.class, EntityDataSerializers.FLOAT);
    public static final int STYLE_CRIMSON = 2, STYLE_MOON = 3;
    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.55F, 0.22F, 0.95F), 1.5F);
    private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(0.95F, 0.08F, 0.12F), 1.5F);
    /** 寿命の延長（ゆっくり飛ばす間の分。見た目の薄れ方にも使うので同期する） */
    private static final EntityDataAccessor<Integer> BONUS =
            SynchedEntityData.defineId(SlashWaveEntity.class, EntityDataSerializers.INT);
    private int lifeBonus;
    /** 死の刃の冥毒の強さ */
    private int blightAmp = -1;

    private float damage = 8.0F;
    private float cachedScale; // 当たり判定サイズ計算用（0 = 未設定 → 1倍）
    private final Set<Integer> hitEntities = new HashSet<>();

    public SlashWaveEntity(EntityType<? extends SlashWaveEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public void setDamage(float damage) {
        this.damage = damage;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(SCALE, 1.0F);
        this.entityData.define(DARK, false);
        this.entityData.define(STYLE, (byte) 0);
        this.entityData.define(ROLL, 0F);
        this.entityData.define(BONUS, 0);
    }

    /** 寿命（tick） */
    public int lifetime() {
        return LIFETIME + this.entityData.get(BONUS);
    }

    public void setStyle(int style) {
        this.entityData.set(STYLE, (byte) style);
    }

    public int getStyle() {
        return this.entityData.get(STYLE);
    }

    public void setRoll(float deg) {
        this.entityData.set(ROLL, deg);
    }

    public float getRoll() {
        return this.entityData.get(ROLL);
    }

    /** 寿命を延ばす（はじめをゆっくり飛ばす時など） */
    public void addLife(int ticks) {
        this.lifeBonus += ticks;
        this.entityData.set(BONUS, this.lifeBonus);
    }

    /** 光波の大きさ（見た目・当たり判定の両方に効く）。スポーン前に設定する */
    public void setWaveScale(float scale) {
        this.entityData.set(SCALE, scale);
        this.cachedScale = scale;
        refreshDimensions();
    }

    /** 死の刃にする（当たった敵に魂蝕・冥毒） */
    public void setDeathBlade(int poisonAmp) {
        this.entityData.set(DARK, true);
        this.blightAmp = poisonAmp;
    }

    public boolean isDark() {
        return this.entityData.get(DARK);
    }

    public float getWaveScale() {
        return cachedScale <= 0 ? 1.0F : cachedScale;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (SCALE.equals(key)) {
            this.cachedScale = this.entityData.get(SCALE);
            refreshDimensions();
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return super.getDimensions(pose).scale(getWaveScale());
    }

    @Override
    public boolean isNoGravity() {
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 motion = getDeltaMovement();
        // 回転も飛ぶ方向に合わせ続ける
        if (motion.lengthSqr() > 1.0E-6) {
            setYRot((float) (net.minecraft.util.Mth.atan2(-motion.x, motion.z) * (180F / Math.PI)));
            setXRot((float) (-net.minecraft.util.Mth.atan2(motion.y, motion.horizontalDistance()) * (180F / Math.PI)));
            yRotO = getYRot();
            xRotO = getXRot();
        }

        if (!level().isClientSide) {
            if (tickCount > LIFETIME + lifeBonus) {
                discard();
                return;
            }
            hitAlongPath(motion);

            BlockPos next = BlockPos.containing(position().add(motion).add(0, 0.6, 0));
            if (!level().getBlockState(next).getCollisionShape(level(), next).isEmpty()) {
                ServerLevel sl = (ServerLevel) level();
                if (getStyle() >= STYLE_CRIMSON) {
                    sl.sendParticles(getStyle() == STYLE_CRIMSON ? RED : VIOLET, getX(), getY() + 0.6, getZ(), 24, 0.8, 0.3, 0.8, 0.0);
                    sl.sendParticles(BLACK, getX(), getY() + 0.6, getZ(), 20, 0.8, 0.3, 0.8, 0.0);
                    sl.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.6, getZ(), 10, 0.8, 0.3, 0.8, 0.05);
                } else if (isDark()) {
                    sl.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.6, getZ(), 20, 0.8, 0.3, 0.8, 0.05);
                    sl.sendParticles(BLACK, getX(), getY() + 0.6, getZ(), 24, 0.8, 0.3, 0.8, 0.0);
                } else {
                    sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.6, getZ(), 30, 0.8, 0.3, 0.8, 0.3);
                    sl.sendParticles(PURPLE, getX(), getY() + 0.6, getZ(), 20, 0.8, 0.3, 0.8, 0.0);
                }
                level().playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.4F, 1.8F);
                discard();
                return;
            }
        } else {
            spawnTrail(motion);
        }

        setPos(getX() + motion.x, getY() + motion.y, getZ() + motion.z);
    }

    /** 跳ね返された: 当てた相手の記録を消し、撃った相手にも当たるようにする。寿命も少し延ばす */
    public void onDeflected() {
        hitEntities.clear();
        tickCount = Math.max(0, tickCount - 20);
    }

    private void hitAlongPath(Vec3 motion) {
        Entity owner = getOwner();
        AABB sweep = getBoundingBox().expandTowards(motion).inflate(0.3);
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, sweep,
                t -> t != owner && t.isAlive() && !t.isSpectator() && !hitEntities.contains(t.getId())
                        && (owner == null || !owner.isAlliedTo(t))
                        && !(t instanceof TamableAnimal ta && owner instanceof LivingEntity ol && ta.isOwnedBy(ol)))) {
            // 矢返し: 刀を構えたプレイヤーには、当てる前に跳ね返されることがある
            if (e instanceof net.minecraft.server.level.ServerPlayer sp && luckytail.katanacraft.enchant.DeflectionEvents.tryDeflect(sp, this)) return;
            hitEntities.add(e.getId());
            e.invulnerableTime = 0;
            DamageSource src = damageSources().mobProjectile(this, owner instanceof LivingEntity le ? le : null);
            if (e.hurt(src, damage)) {
                // 光波が当たった時も、奥義のゲージがたまる
                if (owner instanceof net.minecraft.server.level.ServerPlayer sp) {
                    luckytail.katanacraft.combat.CombatManager.addUltGauge(sp, luckytail.katanacraft.combat.CombatManager.ULT_PER_HIT);
                }
                Vec3 dir = motion.normalize();
                e.knockback(0.5, -dir.x, -dir.z);
                if (getStyle() >= STYLE_CRIMSON) {
                    ((ServerLevel) level()).sendParticles(getStyle() == STYLE_CRIMSON ? RED : VIOLET, e.getX(), e.getY(0.6), e.getZ(), 14, 0.3, 0.4, 0.3, 0);
                    ((ServerLevel) level()).sendParticles(BLACK, e.getX(), e.getY(0.6), e.getZ(), 10, 0.3, 0.4, 0.3, 0);
                    if (owner instanceof net.minecraft.server.level.ServerPlayer sp) luckytail.katanacraft.soul.SoulBind.strike(sp, e, 0.3F);
                }
                if (blightAmp >= 0) {
                    luckytail.katanacraft.effect.Deathblight.apply(e, blightAmp);
                    ((ServerLevel) level()).sendParticles(ParticleTypes.SOUL, e.getX(), e.getY(0.6), e.getZ(), 10, 0.3, 0.4, 0.3, 0.04);
                    ((ServerLevel) level()).sendParticles(CRIMSON, e.getX(), e.getY(0.6), e.getZ(), 14, 0.3, 0.4, 0.3, 0);
                } else {
                    ((ServerLevel) level()).sendParticles(ParticleTypes.ELECTRIC_SPARK,
                            e.getX(), e.getY(0.6), e.getZ(), 12, 0.2, 0.3, 0.2, 0.3);
                }
            }
        }
    }

    /** 進行方向に垂直な弧状にパーティクルを並べる（クライアント側） */
    private void spawnTrail(Vec3 motion) {
        Vec3 fwd = motion.lengthSqr() > 1.0E-6 ? motion.normalize() : new Vec3(0, 0, 1);
        Vec3 side = new Vec3(-fwd.z, 0, fwd.x);
        if (side.lengthSqr() < 1.0E-6) side = new Vec3(1, 0, 0);
        side = side.normalize();
        float sc = getWaveScale();
        int count = sc > 1.2F ? 8 : 5;
        for (int i = -count; i <= count; i++) {
            double f = (double) i / count;
            double bulge = (1.0 - f * f) * 0.7 * sc;
            double x = getX() + side.x * f * 2.0 * sc + fwd.x * bulge;
            double y = getY() + 0.6 * sc + fwd.y * bulge;
            double z = getZ() + side.z * f * 2.0 * sc + fwd.z * bulge;
            if (getStyle() >= STYLE_CRIMSON) {
                // 月の輪は傾けて飛ぶので、粒も同じ面に並べる
                if (getStyle() == STYLE_MOON && i % 2 != 0) continue;
                level().addParticle(i % 2 == 0 ? BLACK : (getStyle() == STYLE_CRIMSON ? RED : VIOLET), x, y, z, 0, 0, 0);
                if (random.nextInt(5) == 0) level().addParticle(ParticleTypes.SOUL, x, y, z, 0, 0.01, 0);
            } else if (isDark()) {
                level().addParticle(i % 2 == 0 ? BLACK : CRIMSON, x, y, z, 0, 0, 0);
                if (random.nextInt(4) == 0) level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, x, y, z, 0, 0.01, 0);
            } else {
                level().addParticle(PURPLE, x, y, z, 0, 0, 0);
                if (random.nextInt(4) == 0) level().addParticle(ParticleTypes.ELECTRIC_SPARK, x, y, z, 0, 0, 0);
            }
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("Damage", damage);
        tag.putFloat("Scale", getWaveScale());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        damage = tag.getFloat("Damage");
        if (tag.contains("Scale")) setWaveScale(tag.getFloat("Scale"));
    }

    @Override
    public boolean shouldBeSaved() {
        return false; // 一瞬で消えるのでセーブしない
    }
}
