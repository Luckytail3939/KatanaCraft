package luckytail.katanacraft.entity.hydra;

import luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * ヒュドラが首を振って呼ぶ、水を巻き上げた竜巻。回りながら陸を横切って飛んでくる。
 * 巻き込まれると、しばらく渦の中でぐるぐる持ち上げられ（動けない）、最後に放り出される。
 */
public class HydraTornado extends Entity {
    public static final double SPEED = 0.42, RADIUS = 3.0, HEIGHT = 16;
    public static final int HOLD = 70;
    private static final EntityDataAccessor<Integer> DATA_LIFE = SynchedEntityData.defineId(HydraTornado.class, EntityDataSerializers.INT);

    /** 巻き込んでいる相手 → 巻き込んでからの tick */
    private final Map<Integer, Integer> held = new HashMap<>();
    /** 放り出した相手 → もう一度巻き込めるようになる tick */
    private final Map<Integer, Integer> immune = new HashMap<>();
    private float damage = 3F;
    private double wobble;

    public HydraTornado(EntityType<? extends HydraTornado> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public void setup(Vec3 pos, float yawDeg, int life, float damage) {
        moveTo(pos.x, pos.y, pos.z, yawDeg, 0);
        entityData.set(DATA_LIFE, life);
        this.damage = damage;
        this.wobble = random.nextDouble() * 10;
    }

    public int life() {
        return entityData.get(DATA_LIFE);
    }

    /** 大きさ（出始めと終わりは細い） */
    public float grow(float partial) {
        float t = tickCount + partial;
        return Mth.clamp(Math.min(t / 16F, (life() - t) / 16F), 0F, 1F);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DATA_LIFE, 200);
    }

    private Vec3 dir() {
        float y = getYRot() * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(y), 0, Mth.cos(y));
    }

    @Override
    public void tick() {
        super.tick();
        // 少し蛇行しながら進む
        Vec3 d = dir();
        Vec3 side = new Vec3(-d.z, 0, d.x);
        double sway = Math.sin(tickCount * 0.07 + wobble) * 0.18;
        Vec3 step = d.scale(SPEED).add(side.scale(sway));
        double ny = getY();
        double gy = groundY(getX() + step.x * 3, getZ() + step.z * 3);
        if (!Double.isNaN(gy)) ny += Mth.clamp(gy - ny, -0.35, 0.6);
        setPos(getX() + step.x, ny, getZ() + step.z);
        if (level().isClientSide) {
            clientFx();
            return;
        }
        if (tickCount % 12 == 0) playSound(SoundEvents.ELYTRA_FLYING, 1.6F, 0.5F);
        // 巻き込む
        float g = grow(0);
        if (g > 0.6F) {
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new AABB(getX() - RADIUS, getY() - 1, getZ() - RADIUS, getX() + RADIUS, getY() + HEIGHT * 0.6, getZ() + RADIUS))) {
                if (le instanceof HydraEntity || le instanceof HraesvelgrEntity || le.isSpectator()) continue;
                if (le instanceof Player p && p.isCreative()) continue;
                if (held.containsKey(le.getId()) || immune.getOrDefault(le.getId(), 0) > tickCount) continue;
                double dx = le.getX() - getX(), dz = le.getZ() - getZ();
                if (dx * dx + dz * dz > RADIUS * RADIUS) continue;
                held.put(le.getId(), 0);
                le.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.5F, 0.6F);
            }
        }
        Iterator<Map.Entry<Integer, Integer>> it = held.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Integer> en = it.next();
            Entity e = level().getEntity(en.getKey());
            int t = en.getValue() + 1;
            en.setValue(t);
            if (!(e instanceof LivingEntity le) || !le.isAlive()) {
                it.remove();
                continue;
            }
            double ang = tickCount * 0.45 + le.getId();
            double h = Math.min(t * 0.13, 7.5);
            Vec3 want = position().add(Math.cos(ang) * 1.7, 1 + h, Math.sin(ang) * 1.7);
            le.setDeltaMovement(want.subtract(le.position()).scale(0.5));
            le.hurtMarked = true;
            le.fallDistance = 0;
            if (t % 20 == 10) {
                le.hurt(damageSources().drown(), damage);
                le.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0));
            }
            if (t >= HOLD || tickCount >= life() - 2) {
                // 放り出す
                Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang)).scale(1.3).add(0, 0.7, 0);
                le.setDeltaMovement(out);
                le.hurtMarked = true;
                immune.put(le.getId(), tickCount + 50);
                it.remove();
            }
        }
        if (tickCount > life()) discard();
    }

    private double groundY(double x, double z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(Mth.floor(x), (int) getY() + 10, Mth.floor(z));
        for (int i = 0; i < 24; i++) {
            BlockState st = level().getBlockState(m);
            if (!st.getFluidState().isEmpty() || (!st.isAir() && !st.canBeReplaced())) return m.getY() + 1.0;
            m.move(0, -1, 0);
        }
        return Double.NaN;
    }

    private void clientFx() {
        var r = random;
        float g = grow(0);
        for (int i = 0; i < 4; i++) {
            double h = r.nextDouble() * HEIGHT * g;
            double rr = (0.8 + h * 0.22) * g;
            double a = tickCount * 0.6 + r.nextDouble() * Math.PI * 2;
            double x = getX() + Math.cos(a) * rr, z = getZ() + Math.sin(a) * rr;
            level().addParticle(ParticleTypes.CLOUD, x, getY() + h, z, -Math.sin(a) * 0.35, 0.12, Math.cos(a) * 0.35);
            if (i < 2) level().addParticle(ParticleTypes.SPLASH, x, getY() + h, z, 0, 0.2, 0);
        }
        // 足もとの水しぶき・土ぼこり
        double a = r.nextDouble() * Math.PI * 2;
        level().addParticle(ParticleTypes.SPLASH, getX() + Math.cos(a) * 2.5, getY() + 0.2, getZ() + Math.sin(a) * 2.5, Math.cos(a) * 0.3, 0.3, Math.sin(a) * 0.3);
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
        return getBoundingBox().inflate(6, HEIGHT + 2, 6);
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
