package luckytail.katanacraft.entity.charon;

import luckytail.katanacraft.combat.CombatManager;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * カロンが呼ぶ、浮かぶ髑髏。少しの間ただよってから、相手を追いかけて突っこむ（追尾弾）。
 * 斬れば消える。弾くこともできる（体幹が少し削られる）。
 */
public class CharonSkull extends Entity implements software.bernie.geckolib.animatable.GeoEntity {
    private static final float DAMAGE = 6F, SPEED = 0.5F, TURN = 0.13F;
    private static final int LIFE = 160;
    @Nullable
    private CharonEntity owner;
    @Nullable
    private LivingEntity target;
    private int hover = 20;
    private Vec3 anchor = Vec3.ZERO;
    private int bumps;
    private final software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache geoCache =
            software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    public CharonSkull(EntityType<? extends CharonSkull> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void setup(CharonEntity owner, @Nullable LivingEntity target, Vec3 at, int hover) {
        this.owner = owner;
        this.target = target;
        this.hover = hover;
        this.anchor = at;
        moveTo(at.x, at.y, at.z, owner.getYRot(), 0);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (random.nextInt(2) == 0) level().addParticle(ParticleTypes.SOUL, getX(), getY() + 0.25, getZ(), 0, 0.01, 0);
            return;
        }
        ServerLevel sl = (ServerLevel) level();
        if (tickCount > LIFE || owner == null || !owner.isAlive()) {
            burst(sl);
            return;
        }
        Vec3 v;
        if (tickCount < hover) {
            // ただよう（上下にゆれながら、相手のほうを向く）
            Vec3 p = anchor.add(0, Math.sin((tickCount + getId()) * 0.25) * 0.25, 0);
            v = p.subtract(position());
            if (target != null) face(target.position().add(0, 1, 0).subtract(position()));
            if (tickCount == hover - 1) playSound(SoundEvents.SKELETON_HURT, 1.2F, 0.5F);
        } else {
            Vec3 cur = getDeltaMovement();
            Vec3 want = cur;
            double dist = 99;
            if (target != null && target.isAlive()) {
                Vec3 aim = target.position().add(0, target.getBbHeight() * 0.6, 0);
                dist = aim.distanceTo(position());
                want = aim.subtract(position()).normalize().scale(SPEED);
            }
            // 飛び出しは、相手へまっすぐ
            if (cur.lengthSqr() < 1e-4) cur = want;
            // 曲がる速さに限りがある（横へよければ、かわせる）。近いほど、よく曲がる
            Vec3 c = cur.normalize(), w = want.normalize();
            double ang = Math.acos(Mth.clamp(c.dot(w), -1, 1));
            double turn = TURN + 0.25 * Mth.clamp(1 - dist / 8, 0, 1);
            Vec3 dir = ang < 1e-3 ? w : slerp(c, w, Math.min(1, turn / ang));
            // 地面すれすれでは上へ逃げる（相手が下にいる時以外）
            Vec3 ahead = position().add(dir.scale(1.5));
            if (target != null && !level().noCollision(new net.minecraft.world.phys.AABB(ahead, ahead).inflate(0.3)) && target.getY() > getY() - 1.0)
                dir = dir.add(0, 0.6, 0).normalize();
            v = dir.scale(SPEED);
            // 顔（正面）は、いつも相手へ向ける
            if (target != null && target.isAlive()) face(target.position().add(0, target.getBbHeight() * 0.6, 0).subtract(position()));
            else face(v);
        }
        Vec3 from = position(), to = from.add(v);
        // 当たり
        for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().expandTowards(v).inflate(0.3), x -> !(x instanceof CharonEntity))) {
            DamageSource src = damageSources().mobProjectile(this, owner);
            boolean hurt = le.hurt(src, DAMAGE);
            if (!hurt && le instanceof ServerPlayer sp && CombatManager.get(sp).lastParryTick == sp.tickCount) CombatManager.chipPostureAfterParry(sp, 0.03F);
            burst(sl);
            return;
        }
        if (tickCount >= hover && level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) {
            // ぶつかりそうでも、すぐには砕けない（上へよけて続ける）。何度もぶつかったら砕ける
            if (++bumps > 6) {
                burst(sl);
                return;
            }
            v = new Vec3(v.x * 0.3, Math.abs(v.y) + 0.25, v.z * 0.3);
            to = from.add(v);
            if (level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) {
                burst(sl);
                return;
            }
        }
        setDeltaMovement(v);
        setPos(to.x, to.y, to.z);
    }

    private static Vec3 slerp(Vec3 a, Vec3 b, double k) {
        return a.scale(1 - k).add(b.scale(k)).normalize();
    }

    private void face(Vec3 d) {
        if (d.lengthSqr() < 1e-6) return;
        setYRot((float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90F);
        setXRot((float) -(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG));
    }

    private void burst(ServerLevel sl) {
        sl.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY() + 0.25, getZ(), 12, 0.3, 0.3, 0.3, 0.05);
        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 0.25, getZ(), 8, 0.2, 0.2, 0.2, 0.05);
        playSound(SoundEvents.SKELETON_DEATH, 1F, 1.4F);
        discard();
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean hurt(DamageSource src, float amount) {
        if (isInvulnerableTo(src)) return false;
        if (!level().isClientSide) burst((ServerLevel) level());
        return true;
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
