package luckytail.katanacraft.entity.stingray;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.TryFindWaterGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * エイ。海の底を、ひれを波打たせてゆっくり泳ぐ友好モブ。鮫皮を落とす。
 * 攻撃されると尾を持ち上げて怒り、しばらくの間、体に触れたプレイヤーを尾の毒針で刺す（毒）。
 */
public class StingrayEntity extends WaterAnimal implements GeoEntity {
    private static final EntityDataAccessor<Boolean> DATA_ANGRY = SynchedEntityData.defineId(StingrayEntity.class, EntityDataSerializers.BOOLEAN);

    /** 攻撃されてから怒っている時間 */
    public static final int ANGRY_TICKS = 600;
    /** 同じプレイヤーを刺す間隔 */
    private static final int STING_COOLDOWN = 30;

    private int angry;
    private final Map<UUID, Integer> lastSting = new HashMap<>();

    public StingrayEntity(EntityType<? extends WaterAnimal> type, Level level) {
        super(type, level);
        this.moveControl = new SmoothSwimmingMoveControl(this, 10, 6, 0.02F, 0.1F, false);
        this.lookControl = new SmoothSwimmingLookControl(this, 6);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return WaterAnimal.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 14.0)
                .add(Attributes.MOVEMENT_SPEED, 0.9);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_ANGRY, false);
    }

    public boolean isAngry() {
        return this.entityData.get(DATA_ANGRY);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new TryFindWaterGoal(this));
        this.goalSelector.addGoal(1, new PanicGoal(this, 1.6));
        this.goalSelector.addGoal(3, new SeafloorCruiseGoal(this));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    @Override
    public void travel(Vec3 input) {
        if (this.isEffectiveAi() && this.isInWater()) {
            this.moveRelative(this.getSpeed(), input);
            this.move(net.minecraft.world.entity.MoverType.SELF, this.getDeltaMovement());
            Vec3 v = this.getDeltaMovement().scale(0.88);
            // 何もしていない時は、ゆっくり底へ沈む
            if (this.getNavigation().isDone()) v = v.add(0, -0.004, 0);
            this.setDeltaMovement(v);
        } else {
            super.travel(input);
        }
    }

    @Override
    public void aiStep() {
        if (!this.isInWater() && this.onGround() && this.verticalCollision) {
            // 陸に上がると跳ねる（魚と同じ）
            this.setDeltaMovement(this.getDeltaMovement().add((this.random.nextFloat() * 2F - 1F) * 0.05F, 0.4F,
                    (this.random.nextFloat() * 2F - 1F) * 0.05F));
            this.setOnGround(false);
            this.hasImpulse = true;
            this.playSound(SoundEvents.COD_FLOP, this.getSoundVolume(), this.getVoicePitch() * 0.7F);
        }
        super.aiStep();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) return;
        if (angry > 0 && --angry == 0) this.entityData.set(DATA_ANGRY, false);
        if (angry > 0) stingTouching();
    }

    /** 怒っている間、体に触れたプレイヤーを刺す */
    private void stingTouching() {
        for (Player p : this.level().getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(0.2, 0.3, 0.2))) {
            if (p.isCreative() || p.isSpectator() || !p.isAlive()) continue;
            Integer last = lastSting.get(p.getUUID());
            if (last != null && this.tickCount - last < STING_COOLDOWN) continue;
            lastSting.put(p.getUUID(), this.tickCount);
            p.addEffect(new MobEffectInstance(MobEffects.POISON, 140, 0), this);
            p.hurt(this.damageSources().mobAttack(this), 1.0F);
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.PUFFER_FISH_STING, SoundSource.NEUTRAL, 1.0F, 0.8F);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean r = super.hurt(source, amount);
        if (r && !this.level().isClientSide && source.getEntity() instanceof LivingEntity) {
            angry = ANGRY_TICKS;
            this.entityData.set(DATA_ANGRY, true);
        }
        return r;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Angry", angry);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        angry = tag.getInt("Angry");
        this.entityData.set(DATA_ANGRY, angry > 0);
    }

    // ------------------------------------------------------------------ 音

    @Override
    protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.COD_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.COD_DEATH; }

    @Override
    protected SoundEvent getAmbientSound() { return null; }

    @Override
    protected SoundEvent getSwimSound() { return SoundEvents.FISH_SWIM; }

    // ------------------------------------------------------------------ 湧き

    /**
     * 海の中（海面から4ブロック以上深い水）ならどこでも湧く。湧いた後に海の底まで沈める（finalizeSpawn）。
     * 自然湧きは高さをランダムに選ぶので、「底のすぐ上だけ」にすると、ほとんど湧かなくなる。
     */
    public static boolean checkSpawn(EntityType<StingrayEntity> type, LevelAccessor level, MobSpawnType reason, BlockPos pos, RandomSource random) {
        int sea = level instanceof ServerLevel sl ? sl.getSeaLevel() : 63;
        return pos.getY() <= sea - 4
                && level.getFluidState(pos).is(FluidTags.WATER)
                && level.getFluidState(pos.above()).is(FluidTags.WATER);
    }

    @Override
    public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(net.minecraft.world.level.ServerLevelAccessor level,
            net.minecraft.world.DifficultyInstance difficulty, MobSpawnType reason,
            @javax.annotation.Nullable net.minecraft.world.entity.SpawnGroupData data, @javax.annotation.Nullable CompoundTag tag) {
        if (reason == MobSpawnType.NATURAL || reason == MobSpawnType.CHUNK_GENERATION) {
            // 海の底まで沈める
            BlockPos.MutableBlockPos p = this.blockPosition().mutable();
            int n = 0;
            while (n++ < 64 && p.getY() > level.getMinBuildHeight() && level.getFluidState(p.below()).is(FluidTags.WATER)) p.move(0, -1, 0);
            this.moveTo(this.getX(), p.getY() + 0.1, this.getZ(), this.getYRot(), 0F);
        }
        return super.finalizeSpawn(level, difficulty, reason, data, tag);
    }

    // ------------------------------------------------------------------ 海の底を泳ぐ

    /** 近くの海の底（底から1〜2ブロック上）へゆっくり泳いでいく */
    static final class SeafloorCruiseGoal extends Goal {
        private final StingrayEntity ray;

        SeafloorCruiseGoal(StingrayEntity ray) {
            this.ray = ray;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return ray.isInWater() && ray.getNavigation().isDone() && ray.getRandom().nextInt(ray.isAngry() ? 20 : 50) == 0;
        }

        @Override
        public boolean canContinueToUse() {
            return !ray.getNavigation().isDone();
        }

        @Override
        public void start() {
            Level level = ray.level();
            RandomSource r = ray.getRandom();
            for (int tries = 0; tries < 10; tries++) {
                int x = (int) Math.floor(ray.getX()) + r.nextInt(25) - 12;
                int z = (int) Math.floor(ray.getZ()) + r.nextInt(25) - 12;
                int y = (int) Math.floor(ray.getY()) + r.nextInt(7) - 3;
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y, z);
                if (!level.getFluidState(p).is(FluidTags.WATER)) continue;
                // 底まで下りる
                int n = 0;
                while (n++ < 24 && level.getFluidState(p.below()).is(FluidTags.WATER) && p.getY() > level.getMinBuildHeight()) p.move(0, -1, 0);
                if (level.getFluidState(p.below()).is(FluidTags.WATER)) continue;
                double ty = p.getY() + 0.2 + r.nextDouble() * 1.2;
                if (!level.getFluidState(BlockPos.containing(x + 0.5, ty, z + 0.5)).is(FluidTags.WATER)) continue;
                ray.getNavigation().moveTo(x + 0.5, ty, z + 0.5, ray.isAngry() ? 1.4 : 0.8);
                return;
            }
        }
    }

    // ------------------------------------------------------------------ GeckoLib

    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("animation.stingray.swim");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.stingray.idle");
    private static final RawAnimation SWIM_ANGRY = RawAnimation.begin().thenLoop("animation.stingray.swim_angry");
    private static final RawAnimation IDLE_ANGRY = RawAnimation.begin().thenLoop("animation.stingray.idle_angry");
    private static final RawAnimation FLOP = RawAnimation.begin().thenLoop("animation.stingray.flop");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 6, state -> {
            if (!this.isInWater()) return state.setAndContinue(FLOP);
            boolean moving = state.isMoving() || this.getDeltaMovement().horizontalDistanceSqr() > 0.0004;
            if (isAngry()) return state.setAndContinue(moving ? SWIM_ANGRY : IDLE_ANGRY);
            return state.setAndContinue(moving ? SWIM : IDLE);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
