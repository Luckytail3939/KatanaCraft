package luckytail.katanacraft.entity.hydra;

import luckytail.katanacraft.meikai.MeikaiWatersFeature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * ヒュドラが尾の薙ぎ払いで起こす大波（ブロックは動かさず、見た目と当たり判定だけ）。
 * 幅の広い水の壁が、渦を巻きながら島を横切る。巻きこまれると大きく押し流され、毒になる。
 * 高く飛んでいれば（フレースヴェルグにつかまって上へ逃げれば）当たらない。
 * 陸を通った跡には、湖の底の大岩（深層岩・凝灰岩）が流されてきて残る。ビームから隠れるのに使える。
 */
public class HydraWave extends Entity {
    public static final double WIDTH = 90, HEIGHT = 9.5, SPEED = 0.85;
    private static final EntityDataAccessor<Integer> DATA_LIFE = SynchedEntityData.defineId(HydraWave.class, EntityDataSerializers.INT);
    private final Set<Integer> hit = new HashSet<>();
    private float damage = 10F;
    private int rocks;
    /** 起こしたヒュドラ（運んだ大岩を覚えさせる。サーバーだけ） */
    @javax.annotation.Nullable
    public HydraEntity owner;

    public HydraWave(EntityType<? extends HydraWave> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    /** @param life 進む時間（tick）。遠くの湖から島の向こうまで届くように */
    public void setup(Vec3 pos, float yawDeg, float damage, int life) {
        moveTo(pos.x, pos.y, pos.z, yawDeg, 0);
        this.damage = damage;
        entityData.set(DATA_LIFE, life);
    }

    public int life() {
        return entityData.get(DATA_LIFE);
    }

    /** 進む向き */
    public Vec3 dir() {
        float y = getYRot() * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(y), 0, Mth.cos(y));
    }

    /** 大きさ（出始めと終わりは小さい） */
    public float grow(float partial) {
        float t = tickCount + partial;
        return Mth.clamp(Math.min(t / 12F, (life() - t) / 18F), 0F, 1F);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DATA_LIFE, 160);
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 d = dir();
        setDeltaMovement(d.scale(SPEED));
        // 地形に沿って進む（水の上は水面、陸に上がれば地面を這い上がる）
        double ny = getY();
        double gy = groundY(getX() + d.x * SPEED * 3, getZ() + d.z * SPEED * 3);
        if (!Double.isNaN(gy)) ny += Mth.clamp(gy - ny, -0.35, 0.7);
        setPos(getX() + d.x * SPEED, ny, getZ() + d.z * SPEED);
        if (level().isClientSide) {
            clientFx(d);
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        float g = grow(0);
        Vec3 side = new Vec3(-d.z, 0, d.x);
        for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(WIDTH / 2 + 2, HEIGHT, WIDTH / 2 + 2))) {
            if (le instanceof HydraEntity || hit.contains(le.getId())) continue;
            Vec3 o = le.position().subtract(position());
            double along = o.dot(d), lat = o.dot(side);
            if (Math.abs(along) > 2.6 || Math.abs(lat) > WIDTH / 2 * g || o.y < -1.5 || o.y > HEIGHT * g) continue;
            hit.add(le.getId());
            le.hurt(damageSources().drown(), damage);
            le.addEffect(new MobEffectInstance(MobEffects.POISON, 120, 1));
            le.setDeltaMovement(le.getDeltaMovement().add(d.x * 2.4, 0.7, d.z * 2.4));
            le.hurtMarked = true;
        }
        if (tickCount % 10 == 0) level().playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 4F, 0.5F);
        if (tickCount > life()) discard();
    }

    /** その下の地面か水面の高さ（見つからなければ NaN） */
    private double groundY(double x, double z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(Mth.floor(x), (int) getY() + 10, Mth.floor(z));
        for (int i = 0; i < 24; i++) {
            BlockState st = level().getBlockState(m);
            if (!st.getFluidState().isEmpty() || (!st.isAir() && !st.canBeReplaced())) return m.getY() + 1.0;
            m.move(0, -1, 0);
        }
        return Double.NaN;
    }

    /** そこが陸なら地面の高さ（水や空なら -1） */
    private int landTop(Vec3 p) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(Mth.floor(p.x), (int) getY() + 8, Mth.floor(p.z));
        for (int i = 0; i < 16; i++) {
            BlockState st = level().getBlockState(m);
            if (!st.getFluidState().isEmpty()) return -1;
            if (!st.isAir() && !st.canBeReplaced()) return m.getY();
            m.move(0, -1, 0);
        }
        return -1;
    }

    private void clientFx(Vec3 d) {
        var r = random;
        float g = grow(0);
        Vec3 side = new Vec3(-d.z, 0, d.x);
        for (int i = 0; i < 6; i++) {
            double lat = (r.nextDouble() - 0.5) * WIDTH * g;
            double h = HEIGHT * g * (0.75 + r.nextDouble() * 0.3);
            Vec3 p = position().add(side.scale(lat)).add(d.scale(0.8));
            level().addParticle(ParticleTypes.SPLASH, p.x, p.y + h, p.z, d.x * 0.4, 0.3, d.z * 0.4);
            if (r.nextInt(2) == 0) level().addParticle(ParticleTypes.CLOUD, p.x, p.y + h, p.z, d.x * 0.3, 0.1, d.z * 0.3);
        }
        // 両端に渦（竜巻のように巻き上がる）
        for (int e = -1; e <= 1; e += 2) {
            Vec3 c = position().add(side.scale(e * WIDTH * 0.5 * g));
            for (int i = 0; i < 3; i++) {
                double a = (tickCount + i * 7) * 0.5 * e, h = r.nextDouble() * HEIGHT * 1.5 * g, rr = 1.2 + h * 0.25;
                level().addParticle(ParticleTypes.CLOUD, c.x + Math.cos(a) * rr, c.y + h, c.z + Math.sin(a) * rr, -Math.sin(a) * 0.3, 0.25, Math.cos(a) * 0.3);
                level().addParticle(ParticleTypes.SPLASH, c.x + Math.cos(a) * rr, c.y + h, c.z + Math.sin(a) * rr, 0, 0.3, 0);
            }
        }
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
        return d < 200 * 200;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(WIDTH / 2 + 2, HEIGHT + 2, WIDTH / 2 + 2);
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
