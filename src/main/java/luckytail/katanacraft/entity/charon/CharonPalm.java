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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;

/**
 * カロンの見えざる手。カロンの体（右腕・背中）から霊の腕が伸びて、開いた手のひらで張り手のように打つ。
 * 打つ（か届ききる）と、腕は縮んで体へ戻る。腕は描く側（CharonPartsRenderers.Palm）が、出どころから手まで描く。
 * <ul>
 *   <li>まっすぐ（STRAIGHT）: 右腕を突き出した先から伸びる大きな手。手のひらは相手を向く。当たると大きく吹き飛ぶ。</li>
 *   <li>弧（ARC）: 背中から、横・上へふくらむ弧を描いて伸びる手。手のひらは進む向きを向く。</li>
 * </ul>
 * 手のひらで打つので、正面から弾ける（体幹が少し削られる）。
 */
public class CharonPalm extends Entity implements software.bernie.geckolib.animatable.GeoEntity {
    public static final int STRAIGHT = 0, ARC = 1;
    /** 腕の出どころ: 右腕・背中の左・背中の右 */
    public static final int FROM_HAND = 0, FROM_BACK_L = 1, FROM_BACK_R = 2;
    public static final int RETRACT = 9;
    private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(CharonPalm.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(CharonPalm.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MODE = SynchedEntityData.defineId(CharonPalm.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FROM = SynchedEntityData.defineId(CharonPalm.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ARC_T = SynchedEntityData.defineId(CharonPalm.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BACK_AT = SynchedEntityData.defineId(CharonPalm.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> CTRL = SynchedEntityData.defineId(CharonPalm.class, EntityDataSerializers.VECTOR3);
    @Nullable
    private CharonEntity owner;
    @Nullable
    private LivingEntity target;
    private int life = 40;
    private Vec3 p2 = Vec3.ZERO, vel = Vec3.ZERO, backFrom = Vec3.ZERO;
    private float damage = 8F;
    private final Set<Integer> hit = new HashSet<>();
    private final software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache geoCache =
            software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    public CharonPalm(EntityType<? extends CharonPalm> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** 右腕から、相手へまっすぐ伸ばす（速さ speed, 届く長さ reach） */
    public void straight(CharonEntity owner, @Nullable LivingEntity target, Vec3 aim, double speed, double reach) {
        this.owner = owner;
        this.target = target;
        entityData.set(OWNER, owner.getId());
        entityData.set(MODE, STRAIGHT);
        entityData.set(FROM, FROM_HAND);
        Vec3 from = origin(owner, FROM_HAND, 0);
        this.vel = aim.subtract(from).normalize().scale(speed);
        this.life = (int) Math.ceil(reach / speed);
        this.damage = 9F;
        entityData.set(SIZE, 2.0F);
        moveTo(from.x, from.y, from.z, 0, 0);
        face(aim.subtract(from));
    }

    /** 背中から、ctrl へふくらんで to へ（ticks で着く） */
    public void arc(CharonEntity owner, int from, Vec3 ctrl, Vec3 to, int ticks) {
        this.owner = owner;
        entityData.set(OWNER, owner.getId());
        entityData.set(MODE, ARC);
        entityData.set(FROM, from);
        entityData.set(CTRL, new Vector3f((float) ctrl.x, (float) ctrl.y, (float) ctrl.z));
        entityData.set(ARC_T, Math.max(6, ticks));
        this.p2 = to;
        this.life = Math.max(6, ticks) + 4;
        this.damage = 5F;
        entityData.set(SIZE, 1.25F);
        Vec3 p0 = origin(owner, from, 0);
        moveTo(p0.x, p0.y, p0.z, 0, 0);
        face(ctrl.subtract(p0));
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(SIZE, 1.5F);
        entityData.define(OWNER, -1);
        entityData.define(MODE, STRAIGHT);
        entityData.define(FROM, FROM_HAND);
        entityData.define(ARC_T, 20);
        entityData.define(BACK_AT, -1);
        entityData.define(CTRL, new Vector3f());
    }

    // ================================================================== 見た目のための値

    public float size() {
        return entityData.get(SIZE);
    }

    public int mode() {
        return entityData.get(MODE);
    }

    public int from() {
        return entityData.get(FROM);
    }

    @Nullable
    public CharonEntity ownerEntity() {
        return level().getEntity(entityData.get(OWNER)) instanceof CharonEntity c ? c : null;
    }

    public Vec3 ctrl() {
        Vector3f v = entityData.get(CTRL);
        return new Vec3(v.x, v.y, v.z);
    }

    /** 弧のどこまで進んだか（0..1）。縮む間は戻っていく */
    public float arcProgress(float partial) {
        int at = entityData.get(ARC_T);
        int back = entityData.get(BACK_AT);
        float t = tickCount + partial;
        if (back < 0) return Mth.clamp(t / at, 0, 1);
        float k = Mth.clamp((t - back) / RETRACT, 0, 1);
        return Mth.clamp(back / (float) at, 0, 1) * (1 - k);
    }

    /** 縮んでいる（0 = 伸びている, 1 = 体に戻った） */
    public float retract(float partial) {
        int back = entityData.get(BACK_AT);
        return back < 0 ? 0 : Mth.clamp((tickCount + partial - back) / RETRACT, 0, 1);
    }

    /** 腕の出どころ（カロンの右手・背中） */
    public static Vec3 origin(CharonEntity c, int from, float partial) {
        float yaw = Mth.rotLerp(partial, c.yBodyRotO, c.yBodyRot) * Mth.DEG_TO_RAD;
        Vec3 f = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        Vec3 right = new Vec3(-f.z, 0, f.x);
        Vec3 p = c.getPosition(partial);
        double up = c.onBoat() ? 0.2 : 0;
        return switch (from) {
            case FROM_HAND -> p.add(f.scale(1.0)).add(right.scale(0.42)).add(0, 2.0 + up, 0);
            case FROM_BACK_L -> p.subtract(f.scale(0.35)).subtract(right.scale(0.32)).add(0, 2.55 + up, 0);
            default -> p.subtract(f.scale(0.35)).add(right.scale(0.32)).add(0, 2.55 + up, 0);
        };
    }

    private void face(Vec3 d) {
        if (d.lengthSqr() < 1e-6) return;
        setYRot((float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90F);
        setXRot((float) -(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG));
    }

    // ================================================================== 動き

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (retract(0) < 1 && random.nextInt(3) == 0) level().addParticle(ParticleTypes.SCULK_SOUL, getX(), getY(), getZ(), 0, 0, 0);
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        if (owner == null || !owner.isAlive()) {
            discard();
            return;
        }
        int back = entityData.get(BACK_AT);
        if (back >= 0) {
            // 縮んで体へ戻る
            float k = Mth.clamp((tickCount - back) / (float) RETRACT, 0, 1);
            k = k * k;
            Vec3 o = origin(owner, from(), 0);
            Vec3 p = backFrom.lerp(o, k);
            setPos(p.x, p.y, p.z);
            if (tickCount - back >= RETRACT) discard();
            return;
        }
        if (tickCount > life) {
            startRetract();
            return;
        }
        Vec3 next;
        if (mode() == ARC) {
            float t = Mth.clamp(tickCount / (float) entityData.get(ARC_T), 0, 1);
            Vec3 p0 = origin(owner, from(), 0), p1 = ctrl();
            double u = 1 - t;
            next = p0.scale(u * u).add(p1.scale(2 * u * t)).add(p2.scale(t * t));
            vel = next.subtract(position());
            face(vel);            // 進む向きへ手のひらを向ける
        } else {
            next = position().add(vel);
            if (target != null && target.isAlive()) face(target.position().add(0, target.getBbHeight() * 0.5, 0).subtract(position()));   // 相手へ手のひらを向ける
        }
        // 当たり（手のひらの大きさ）
        double r = 0.55 * size();
        for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().expandTowards(vel).inflate(r - 0.3),
                x -> !(x instanceof CharonEntity) && !(x instanceof CharonTurret))) {
            if (!hit.add(le.getId())) continue;
            boolean hurt = le.hurt(damageSources().mobProjectile(this, owner), damage);
            if (!hurt && le instanceof ServerPlayer sp && CombatManager.get(sp).lastParryTick == sp.tickCount) {
                CombatManager.chipPostureAfterParry(sp, mode() == STRAIGHT ? 0.06F : 0.025F);
                startRetract();
                return;
            }
            if (hurt) {
                // 張り手: 打った向きへ押し飛ばす
                Vec3 push = vel.normalize().scale(mode() == STRAIGHT ? 1.6 : 0.7);
                le.push(push.x, mode() == STRAIGHT ? 0.45 : 0.25, push.z);
                le.hurtMarked = true;
                playSound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.6F, 0.6F);
                sl.sendParticles(ParticleTypes.SONIC_BOOM, le.getX(), le.getY() + le.getBbHeight() * 0.5, le.getZ(), 1, 0, 0, 0, 0);
            }
            startRetract();
            return;
        }
        if (level().clip(new ClipContext(position(), next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS
                && (mode() == STRAIGHT || tickCount > entityData.get(ARC_T) * 0.6)) {
            sl.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY(), getZ(), 10, 0.4, 0.4, 0.4, 0.05);
            startRetract();
            return;
        }
        setDeltaMovement(vel);
        setPos(next.x, next.y, next.z);
    }

    private void startRetract() {
        entityData.set(BACK_AT, tickCount);
        backFrom = position();
        setDeltaMovement(Vec3.ZERO);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 96 * 96;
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
