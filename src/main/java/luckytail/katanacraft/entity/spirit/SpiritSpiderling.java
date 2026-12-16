package luckytail.katanacraft.entity.spirit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.UUID;

/**
 * 黄泉の子蜘蛛（冥糸・黄泉蜘蛛で呼ばれる霊）。半透明の小さな蜘蛛。
 *  - 主の攻撃した相手・主を攻撃した相手・近くの敵に、とびかかって噛みつく
 *  - 少し離れた敵には糸を飛ばす（防御を無視するダメージ。スリップではない）
 *  - 時間がたつか主がいなくなると、黄泉へ帰る（何も落とさない）
 */
public class SpiritSpiderling extends PathfinderMob implements OwnableEntity {
    @Nullable
    private UUID ownerId;
    private int life = 600;
    private int webCooldown = 40;

    public SpiritSpiderling(EntityType<? extends SpiritSpiderling> type, Level level) {
        super(type, level);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 6.0)
                .add(Attributes.MOVEMENT_SPEED, 0.34)
                .add(Attributes.ATTACK_DAMAGE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 24.0);
    }

    /** 呼んだ時に、主と強さを決める */
    public void setup(LivingEntity owner, float hp, float attack, int lifeTicks) {
        this.ownerId = owner.getUUID();
        var mh = getAttribute(Attributes.MAX_HEALTH);
        if (mh != null) mh.setBaseValue(hp);
        var at = getAttribute(Attributes.ATTACK_DAMAGE);
        if (at != null) at.setBaseValue(attack);
        setHealth(hp);
        this.life = lifeTicks;
    }

    @Override
    @Nullable
    public UUID getOwnerUUID() {
        return ownerId;
    }

    public float attack() {
        return (float) getAttributeValue(Attributes.ATTACK_DAMAGE);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new LeapAtTargetGoal(this, 0.42F));
        goalSelector.addGoal(3, new WebShotGoal());
        goalSelector.addGoal(4, new MeleeAttackGoal(this, 1.25, true));
        goalSelector.addGoal(5, new FollowOwnerGoal());
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8F));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new OwnerTargetGoal());
        targetSelector.addGoal(2, new NearbyEnemyGoal());
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (random.nextInt(4) == 0) level().addParticle(ParticleTypes.SOUL, getRandomX(0.5), getRandomY(), getRandomZ(0.5), 0, 0.02, 0);
            return;
        }
        LivingEntity owner = getOwner();
        if (--life <= 0 || owner == null || !owner.isAlive() || owner.level() != level()) {
            vanish();
            return;
        }
        if (webCooldown > 0) webCooldown--;
        if (getTarget() == null && distanceToSqr(owner) > 900) hopToOwner(owner);
        if (getTarget() != null && (!getTarget().isAlive() || isAlliedTo(getTarget()))) setTarget(null);
    }

    /** 黄泉へ帰る */
    public void vanish() {
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.SOUL, getX(), getY(0.5), getZ(), 8, 0.25, 0.2, 0.25, 0.03);
            sl.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY(0.5), getZ(), 2, 0.1, 0.1, 0.1, 0.02);
        }
        discard();
    }

    @Override
    public boolean isAlliedTo(Entity e) {
        if (e == null) return false;
        if (ownerId != null && ownerId.equals(e.getUUID())) return true;
        if (e instanceof SpiritSpiderling s && ownerId != null && ownerId.equals(s.ownerId)) return true;
        if (e instanceof Player) return true; // プレイヤーは襲わない
        LivingEntity o = getOwner();
        if (o != null && o != e && o.isAlliedTo(e)) return true;
        if (e instanceof OwnableEntity oe && ownerId != null && ownerId.equals(oe.getOwnerUUID())) return true;
        return super.isAlliedTo(e);
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        return !isAlliedTo(target) && super.canAttack(target);
    }

    @Override
    public MobType getMobType() {
        return MobType.ARTHROPOD;
    }

    @Override
    protected boolean shouldDropLoot() {
        return false;
    }

    @Override
    public boolean shouldDropExperience() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double d) {
        return false;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource src) {
        // 主（と主の攻撃・ほかの子蜘蛛）の攻撃は当たらない
        Entity by = src.getEntity();
        if (by != null && ownerId != null && (ownerId.equals(by.getUUID())
                || (by instanceof SpiritSpiderling s2 && ownerId.equals(s2.ownerId)))) return true;
        // 霊体なので壁の中・落下・溺れでは傷つかない
        return src.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL) || src.is(net.minecraft.world.damagesource.DamageTypes.DROWN)
                || src.is(net.minecraft.world.damagesource.DamageTypes.FALL) || super.isInvulnerableTo(src);
    }

    @Override
    public boolean causeFallDamage(float dist, float mult, DamageSource src) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean onClimbable() {
        return horizontalCollision;
    }

    @Override
    protected float getStandingEyeHeight(net.minecraft.world.entity.Pose pose, net.minecraft.world.entity.EntityDimensions dim) {
        return 0.2F;
    }

    @Override
    public void die(DamageSource src) {
        super.die(src);
        if (level() instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.SOUL, getX(), getY(0.5), getZ(), 8, 0.25, 0.2, 0.25, 0.03);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.SPIDER_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource src) {
        return SoundEvents.SPIDER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SOUL_ESCAPE;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.SPIDER_STEP, 0.08F, 1.8F);
    }

    @Override
    public float getVoicePitch() {
        return 1.9F + random.nextFloat() * 0.2F;
    }

    @Override
    protected float getSoundVolume() {
        return 0.35F;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (ownerId != null) tag.putUUID("Owner", ownerId);
        tag.putInt("Life", life);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Owner")) ownerId = tag.getUUID("Owner");
        life = tag.getInt("Life");
    }

    // ------------------------------------------------------------------ AI

    /** 少し離れた敵へ糸を飛ばす */
    private class WebShotGoal extends Goal {
        WebShotGoal() {
            setFlags(EnumSet.of(Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = getTarget();
            if (t == null || webCooldown > 0 || !hasLineOfSight(t)) return false;
            double d = distanceToSqr(t);
            return d > 9 && d < 196;
        }

        @Override
        public void start() {
            LivingEntity t = getTarget();
            if (t == null) return;
            getLookControl().setLookAt(t, 30F, 30F);
            SpiritWebShot shot = new SpiritWebShot(level(), SpiritSpiderling.this);
            Vec3 to = t.getEyePosition().subtract(0, t.getBbHeight() * 0.3, 0).subtract(shot.position());
            double hd = Math.sqrt(to.x * to.x + to.z * to.z);
            shot.shoot(to.x, to.y + hd * 0.12, to.z, 1.3F, 2F);
            level().addFreshEntity(shot);
            playSound(SoundEvents.WOOL_PLACE, 0.6F, 1.8F);
            webCooldown = 50 + random.nextInt(30);
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }
    }

    /**
     * 主についていく（離れすぎたら主のそばへ跳ぶ）。
     * 始めた瞬間に道を探し、着いた・道が切れたら探し直す（前は道を探す前に終わってしまい、ついてこない子がいた）
     */
    private class FollowOwnerGoal extends Goal {
        private int repath;

        FollowOwnerGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            LivingEntity o = getOwner();
            if (o == null || getTarget() != null || distanceToSqr(o) <= 12) return false;
            // 近くに敵がいれば、ついていくより先に攻撃する（主から離れすぎていなければ）
            return distanceToSqr(o) > 400 || findEnemy() == null;
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity o = getOwner();
            return o != null && getTarget() == null && distanceToSqr(o) > 5 && (tickCount % 5 != 0 || distanceToSqr(o) > 400 || findEnemy() == null);
        }

        @Override
        public void start() {
            repath = 0;
        }

        @Override
        public void tick() {
            LivingEntity o = getOwner();
            if (o == null) return;
            getLookControl().setLookAt(o, 10F, 30F);
            if (distanceToSqr(o) > 400) {
                hopToOwner(o);
                return;
            }
            if (--repath <= 0 || getNavigation().isDone()) {
                repath = 8;
                if (!getNavigation().moveTo(o, 1.35) && distanceToSqr(o) > 100) hopToOwner(o);
            }
        }

        @Override
        public void stop() {
            getNavigation().stop();
        }
    }

    /** 主の足もとの、空いている所へ跳ぶ */
    private void hopToOwner(LivingEntity o) {
        for (int i = 0; i < 10; i++) {
            double x = o.getX() + (random.nextDouble() - 0.5) * 3, z = o.getZ() + (random.nextDouble() - 0.5) * 3;
            double y = o.getY();
            if (level().noCollision(this, getBoundingBox().move(x - getX(), y - getY(), z - getZ()))) {
                teleportTo(x, y, z);
                getNavigation().stop();
                return;
            }
        }
        teleportTo(o.getX(), o.getY(), o.getZ());
        getNavigation().stop();
    }

    /** 主が攻撃した相手・主を攻撃した相手を狙う */
    private class OwnerTargetGoal extends TargetGoal {
        @Nullable
        private LivingEntity pick;

        OwnerTargetGoal() {
            super(SpiritSpiderling.this, false);
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            LivingEntity o = getOwner();
            if (o == null) return false;
            LivingEntity a = o.getLastHurtByMob();
            LivingEntity b = o.getLastHurtMob();
            pick = valid(b) ? b : valid(a) ? a : null;
            return pick != null && pick != getTarget();
        }

        private boolean valid(@Nullable LivingEntity e) {
            return e != null && e.isAlive() && !isAlliedTo(e) && distanceToSqr(e) < 400
                    && canAttack(e, TargetingConditions.forCombat().ignoreLineOfSight());
        }

        @Override
        public void start() {
            mob.setTarget(pick);
            super.start();
        }
    }

    /**
     * 近くの敵を探す: 子蜘蛛の周り 16 ブロック・主の周り 12 ブロックの、敵（モンスター）と主を狙っているもの。
     * 子蜘蛛から近い順。
     */
    @Nullable
    LivingEntity findEnemy() {
        LivingEntity o = getOwner();
        java.util.List<LivingEntity> list = new java.util.ArrayList<>(level().getEntitiesOfClass(LivingEntity.class,
                getBoundingBox().inflate(16, 6, 16), this::isEnemy));
        if (o != null) {
            for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, o.getBoundingBox().inflate(12, 5, 12), this::isEnemy)) {
                if (!list.contains(e)) list.add(e);
            }
        }
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (LivingEntity e : list) {
            double d = distanceToSqr(e);
            if (d < bd && (d < 36 || hasLineOfSight(e))) {
                bd = d;
                best = e;
            }
        }
        return best;
    }

    private boolean isEnemy(LivingEntity e) {
        if (!e.isAlive() || e.isSpectator() || isAlliedTo(e) || e instanceof SpiritSpiderling) return false;
        LivingEntity o = getOwner();
        return e instanceof Enemy || (e instanceof Mob m && (m.getTarget() == o || m.getTarget() == this));
    }

    /** 近くの敵を狙う（追従より先） */
    private class NearbyEnemyGoal extends TargetGoal {
        @Nullable
        private LivingEntity pick;

        NearbyEnemyGoal() {
            super(SpiritSpiderling.this, false);
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (getTarget() != null || tickCount % 4 != 0) return false;
            pick = findEnemy();
            return pick != null;
        }

        @Override
        protected double getFollowDistance() {
            return 20.0;
        }

        @Override
        public void start() {
            mob.setTarget(pick);
            getNavigation().stop();
            super.start();
        }
    }
}
