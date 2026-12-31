package luckytail.katanacraft.entity.charon;

import luckytail.katanacraft.registry.ModEntities;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 地面から斜めに突き出る、大きくて長い骨（カロンが乗れるくらい。長さ 12 ブロック）。
 * 見た目は GeckoLib のモデル、当たり判定は骨にそって並べた見えない箱（CharonBoneSeg）。プレイヤーもカロンも上に乗れる。
 * しばらくすると地面へ沈んで消える。第二形態のカロンは、この骨の先に跳び乗ってから、相手へ斜めに突っこんでくる。
 */
public class CharonGiantBone extends Entity implements software.bernie.geckolib.animatable.GeoEntity {
    public static final int WARN = 18, RISE = 8, HOLD = 600, SINK = 20;
    public static final double LENGTH = 12.0;
    /** 当たりの箱の間（骨にそって）。斜め 45 度で段差が 0.6 ほど＝歩いて登れる */
    private static final double SEG_GAP = 0.8, BURY = 1.2;
    private static final EntityDataAccessor<Float> TILT = SynchedEntityData.defineId(CharonGiantBone.class, EntityDataSerializers.FLOAT);
    @Nullable
    private CharonEntity owner;
    private final List<CharonBoneSeg> segs = new ArrayList<>();
    private final software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache geoCache =
            software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    public CharonGiantBone(EntityType<? extends CharonGiantBone> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** base から、yaw の向きへ tilt 度かたむけて突き出す */
    public void setup(CharonEntity owner, Vec3 base, float yaw, float tilt) {
        this.owner = owner;
        moveTo(base.x, base.y, base.z, yaw, 0);
        entityData.set(TILT, tilt);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(TILT, 40F);
    }

    public float tilt() {
        return entityData.get(TILT);
    }

    public Vec3 dir() {
        double y = Math.toRadians(getYRot()), t = Math.toRadians(tilt());
        return new Vec3(-Math.sin(y) * Math.sin(t), Math.cos(t), Math.cos(y) * Math.sin(t));
    }

    /** 地面から出ている割合（0..1） */
    public float out(float partial) {
        float t = tickCount + partial;
        if (t < WARN) return 0;
        if (t < WARN + RISE) {
            float k = (t - WARN) / RISE;
            return 1 - (1 - k) * (1 - k);
        }
        if (t < WARN + RISE + HOLD) return 1;
        return Math.max(0, 1 - (t - WARN - RISE - HOLD) / SINK);
    }

    /** 根もと（少し埋まっている所）と先 */
    private Vec3 root(float out) {
        return position().add(dir().scale(-BURY - LENGTH * (1 - out)));
    }

    public Vec3 tip() {
        return root(out(0)).add(dir().scale(LENGTH));
    }

    /** 乗れる、いちばん上の所（先の当たり箱の上） */
    public Vec3 perch() {
        if (segs.isEmpty()) return tip().add(0, 1, 0);
        CharonBoneSeg top = segs.get(segs.size() - 1);
        return new Vec3(top.getX(), top.getBoundingBox().maxY, top.getZ());
    }

    /** 乗っていられる間（立っていて、まだしばらく沈まない） */
    public boolean usable() {
        return tickCount > WARN + RISE && tickCount < WARN + RISE + HOLD - 50 && !segs.isEmpty();
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (tickCount < WARN && random.nextInt(2) == 0)
                level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, getX() + random.nextGaussian() * 0.8, getY() + 0.05, getZ() + random.nextGaussian() * 0.8, 0, 0.04, 0);
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        int n = tickCount;
        if (n == WARN - 6) playSound(SoundEvents.SKELETON_AMBIENT, 2.5F, 0.4F);
        if (n == WARN) {
            playSound(SoundEvents.BONE_BLOCK_BREAK, 3F, 0.4F);
            playSound(SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, 2F, 0.5F);
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level().getBlockState(blockPosition().below())), getX(), getY() + 0.2, getZ(),
                    40, 1.0, 0.2, 1.0, 0.3);
            // 当たりの箱を並べる
            int count = (int) Math.floor((LENGTH - 0.6) / SEG_GAP);
            for (int i = 0; i < count; i++) {
                CharonBoneSeg s = new CharonBoneSeg(ModEntities.CHARON_BONE_SEG.get(), sl);
                s.setParent(this);
                Vec3 p = segPos(i, out(0));
                s.moveTo(p.x, p.y, p.z, 0, 0);
                sl.addFreshEntity(s);
                segs.add(s);
            }
        }
        float out = out(0);
        for (int i = 0; i < segs.size(); i++) {
            Vec3 p = segPos(i, out);
            segs.get(i).setPos(p.x, p.y, p.z);
        }
        // 突き上げに当たった者は打ち上げられる
        if (n >= WARN && n < WARN + RISE) {
            Vec3 a = root(out), b = a.add(dir().scale(LENGTH));
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new AABB(a, b).inflate(2.0),
                    x -> !(x instanceof CharonEntity) && !(x instanceof CharonTurret))) {
                if (le.getPersistentData().getInt("katanacraft.gbone") == getId()) continue;
                if (distSeg(le.position().add(0, le.getBbHeight() * 0.5, 0), a, b) > 2.0) continue;
                le.getPersistentData().putInt("katanacraft.gbone", getId());
                if (le.hurt(damageSources().indirectMagic(this, owner), 10F)) le.push(dir().x * 0.6, 1.1, dir().z * 0.6);
            }
        }
        if (n == WARN + RISE + HOLD) playSound(SoundEvents.ROOTED_DIRT_BREAK, 2F, 0.5F);
        if (n >= WARN + RISE + HOLD + SINK) discard();
    }

    /** i 番目の当たり箱の位置（箱の足もと） */
    private Vec3 segPos(int i, float out) {
        Vec3 c = root(out).add(dir().scale(0.8 + i * SEG_GAP));
        // 箱の高さは 1.6。中心が骨の軸に来るように
        return c.add(0, -0.8, 0);
    }

    private static double distSeg(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double k = Mth.clamp(p.subtract(a).dot(ab) / ab.lengthSqr(), 0, 1);
        return p.distanceTo(a.add(ab.scale(k)));
    }

    @Override
    public void remove(RemovalReason reason) {
        for (CharonBoneSeg s : segs) s.discard();
        segs.clear();
        super.remove(reason);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 128 * 128;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {
        discard();
    }

    @Override
    public void registerControllers(software.bernie.geckolib.core.animation.AnimatableManager.ControllerRegistrar c) {
    }

    @Override
    public software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }
}
