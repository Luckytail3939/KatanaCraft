package luckytail.katanacraft.entity.hraesvelgr;

import luckytail.katanacraft.meikai.MeikaiLayout;
import luckytail.katanacraft.meikai.MeikaiTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.List;

/**
 * フレースヴェルグ。冥界第一層の大穴に棲む、角の生えた大鷲（翼を広げると11ブロックほど）。
 * 大穴に落ちた屍を喰らい、中心の湖（ヒュドラの毒の湖）の水を飲んで、体に毒を溜めている。
 * <ul>
 *   <li>大穴の上を旋回して見張る。疲れたら巣穴か、壁の止まり木（骨で組んだもの）で休む。</li>
 *   <li>中立。攻撃されると反撃する（近くの仲間も加勢する）。巣穴・止まり木や自分のそばに湧いた魔物（Enemy）は追い払う。</li>
 *   <li>攻撃: 空中で羽ばたいて止まり、口から毒のブレス。急降下して爪で引っかく。毒が尽きると爪だけで戦う。</li>
 *   <li>体力が3割を切ると墜落する（大穴の上なら縁の陸まで落ちていく）。しばらく倒れたあと起き上がり、中心の湖へ毒を飲みに行く。
 *       戦っていなくても、湖へ飲みに行く鳥がいる。</li>
 *   <li>湖に着くと、島の岸に降りて顔を湖につけて水を飲む。飲み終えると縁の巣へ帰る。</li>
 *   <li>湖へ向かう鳥に鍵縄（冥蜘蛛の糸）を掛けると、ぶら下がって湖まで運んでもらえる。
 *       湖で水を飲んでいる鳥・墜落して倒れている鳥につかまる（右クリックか鍵縄）こともできる。シフトで手を離す。</li>
 * </ul>
 */
public class HraesvelgrEntity extends PathfinderMob implements GeoEntity {
    public static final int PERCH = 0, FLY = 1, ATTACK = 2, TO_LAKE = 3, DRINK = 4, DOWNED = 5, FLEE = 6;
    public static final int ACT_NONE = 0, ACT_BREATH = 1, ACT_DIVE = 2, ACT_DRINK = 3;
    private static final EntityDataAccessor<Byte> DATA_STATE = SynchedEntityData.defineId(HraesvelgrEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_ACTION = SynchedEntityData.defineId(HraesvelgrEntity.class, EntityDataSerializers.BYTE);
    /** ぶら下がった人の位置（鳥の足からの差）と、縄の長さ */
    private static final EntityDataAccessor<Vector3f> DATA_ROPE = SynchedEntityData.defineId(HraesvelgrEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> DATA_ROPE_LEN = SynchedEntityData.defineId(HraesvelgrEntity.class, EntityDataSerializers.FLOAT);
    /** 縄でつながっている（まだぶら下がっていない）人のエンティティ番号。いなければ -1 */
    private static final EntityDataAccessor<Integer> DATA_TETHER = SynchedEntityData.defineId(HraesvelgrEntity.class, EntityDataSerializers.INT);
    private static final DustParticleOptions TOXIN = new DustParticleOptions(new Vector3f(0.55F, 0.85F, 0.25F), 1.6F);

    /** 縄にぶら下がった人の足が、鳥の足からどれだけ下か（落ち着いた長さ） */
    public static final float ROPE = 5.0F;
    public static final float MIN_HANG = 2.3F;
    /** 飛んでいる時の当たり判定（翼を広げているので大きい）と、止まっている時 */
    private static final net.minecraft.world.entity.EntityDimensions AIR_SIZE = net.minecraft.world.entity.EntityDimensions.scalable(3.8F, 2.8F);
    public static final int TOXIN_MAX = 100, BREATH_COST = 25;
    private static final double CRUISE = 1.05, CRUISE_CARRY = 1.5;
    private static final String TAG_FROM = "katanacraft.hraesvelgrFrom";

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    // 巣
    private BlockPos home;
    private int nestI = -1, nestJ = -1;
    private double homeAng = Double.NaN;
    // 状態
    private int stateTicks, stateLen = 400, actionTicks;
    private boolean returning, leaving;
    private Vec3 orbitCenter;
    private double orbitR = 30, orbitPhase;
    private int orbitDir = 1;
    private int toxin = TOXIN_MAX;
    // 戦い
    @Nullable
    private java.util.UUID targetId;
    private int calm, attackCd = 40;
    // 湖・運ぶ
    @Nullable
    private Vec3 shore, ferryDest;
    private float shoreYaw;
    private boolean ferry;       // 縁へ人を送り返している
    private int flapSound;
    // 休む・見張る
    private int stamina = 1200;
    @Nullable
    private Vec3 restPos;
    @Nullable
    private MeikaiLayout.Nest restNest;
    // 墜落
    private int downLanded, downLen = 300;
    private boolean overHole;

    public HraesvelgrEntity(EntityType<? extends HraesvelgrEntity> type, Level level) {
        super(type, level);
        this.xpReward = 20;
        setNoGravity(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 90.0)
                .add(Attributes.ATTACK_DAMAGE, 8.0)
                .add(Attributes.FOLLOW_RANGE, 64.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FLYING_SPEED, 0.6)
                .add(Attributes.ARMOR, 4.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.7);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DATA_STATE, (byte) PERCH);
        entityData.define(DATA_ACTION, (byte) ACT_NONE);
        entityData.define(DATA_ROPE, new Vector3f(0, -ROPE, 0));
        entityData.define(DATA_ROPE_LEN, ROPE);
        entityData.define(DATA_TETHER, -1);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // 動きは HraesvelgrModel が手続きで作る
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    public int state() {
        return entityData.get(DATA_STATE);
    }

    public int action() {
        return entityData.get(DATA_ACTION);
    }

    /** ぶら下がった人の足が、鳥の足からどれだけ下か */
    public float hang() {
        return -entityData.get(DATA_ROPE).y;
    }

    /** ぶら下がった人の位置（鳥の足からの差） */
    public Vector3f ropeOffset() {
        return entityData.get(DATA_ROPE);
    }

    public float ropeLength() {
        return entityData.get(DATA_ROPE_LEN);
    }

    // ------------------------------------------------------------------ 当たり判定の大きさ

    private boolean airSized;

    private boolean wantsAirSize() {
        int s = state();
        if (s == PERCH || s == DRINK) return false;
        return !onGround();
    }

    @Override
    public net.minecraft.world.entity.EntityDimensions getDimensions(net.minecraft.world.entity.Pose pose) {
        return airSized ? AIR_SIZE : super.getDimensions(pose);
    }

    /** 飛んでいる時は、狙いの判定（クロスヘア）も少し広げる */
    @Override
    public float getPickRadius() {
        return airSized ? 0.8F : 0.3F;
    }

    private void setState(int s) {
        entityData.set(DATA_STATE, (byte) s);
        stateTicks = 0;
        setAction(ACT_NONE);
    }

    private void setAction(int a) {
        entityData.set(DATA_ACTION, (byte) a);
        actionTicks = 0;
    }

    @Override
    protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                HraesvelgrEntity.this.yBodyRot = HraesvelgrEntity.this.getYRot();
                HraesvelgrEntity.this.yHeadRot = HraesvelgrEntity.this.getYRot();
            }
        };
    }

    // ------------------------------------------------------------------ 湧き方

    /** 巣穴に止まった姿で湧かせる */
    public void setHome(@Nullable MeikaiLayout.Nest n, BlockPos floor) {
        home = floor.immutable();
        if (n != null) {
            nestI = n.i();
            nestJ = n.j();
            homeAng = n.ang();
        }
    }

    /** 空を飛んでいる姿で湧かせる（thirsty: 毒が尽きていて、湖へ向かう） */
    public void spawnFlying(boolean thirsty) {
        homeAng = Math.atan2(getZ(), getX());
        adoptNest();
        if (thirsty) {
            toxin = 5 + random.nextInt(15);
            setState(TO_LAKE);
        } else {
            setState(FLY);
            stamina = 400 + random.nextInt(1600);
            orbitCenter = position().add(random.nextGaussian() * 10, 0, random.nextGaussian() * 10);
            orbitR = 16 + random.nextInt(30);
            orbitDir = random.nextBoolean() ? 1 : -1;
            orbitPhase = random.nextDouble() * Math.PI * 2;
        }
        setDeltaMovement(new Vec3(random.nextGaussian(), 0, random.nextGaussian()).normalize().scale(0.6));
    }

    /** 止まり木で休んでいる姿で湧かせる */
    public void spawnPerched(Vec3 spot) {
        homeAng = Math.atan2(spot.z, spot.x);
        adoptNest();
        restPos = spot;
        home = home == null ? null : home;
        setState(PERCH);
        stateLen = 300 + random.nextInt(1200);
        setNoGravity(false);
    }

    /** 湖の岸で水を飲んでいる姿で湧かせる */
    public void spawnDrinking(Vec3 shorePos, float yaw) {
        homeAng = random.nextDouble() * Math.PI * 2 - Math.PI;
        toxin = 30 + random.nextInt(40);
        shore = shorePos;
        shoreYaw = yaw;
        setYRot(yaw);
        setState(DRINK);
        stateLen = 160 + random.nextInt(200);
        setNoGravity(false);
    }

    /** 帰る角度の近くの巣を自分の巣にする */
    private void adoptNest() {
        if (nestI >= 0 || Double.isNaN(homeAng)) return;
        double rr = MeikaiLayout.holeRadius(homeAng) + 4;
        List<MeikaiLayout.Nest> ns = MeikaiLayout.nestsNear(Math.cos(homeAng) * rr, Math.sin(homeAng) * rr, 140);
        if (ns.isEmpty()) return;
        MeikaiLayout.Nest n = ns.get(random.nextInt(ns.size()));
        nestI = n.i();
        nestJ = n.j();
        home = null;
    }

    @Nullable
    private MeikaiLayout.Nest nest() {
        return nestI < 0 ? null : MeikaiLayout.nest(nestI, nestJ);
    }

    @Nullable
    private Vec3 homeVec() {
        if (home == null) {
            MeikaiLayout.Nest n = nest();
            if (n != null && level() instanceof ServerLevel sl && sl.isLoaded(BlockPos.containing(n.cx(), n.cy(), n.cz()))) {
                home = HraesvelgrSpawner.nestFloor(sl, n);
                if (home == null) {
                    nestI = -1;
                }
            }
            if (home == null) return null;
        }
        return Vec3.atBottomCenterOf(home).add(0, 0.2, 0);
    }

    // ------------------------------------------------------------------ 動き

    private void steer(Vec3 to, double speed, double accel) {
        Vec3 d = to.subtract(position());
        double len = d.length();
        Vec3 want = len < 1e-3 ? Vec3.ZERO : d.scale(Math.min(speed, len * 0.25) / len);
        Vec3 v = getDeltaMovement();
        v = v.add(want.subtract(v).scale(accel));
        if (horizontalCollision) v = v.add(0, 0.3, 0);
        setDeltaMovement(v);
    }

    /** 飛んでいる間は空気の抵抗をかけない（steer で決めた速さそのままで進む） */
    @Override
    public void travel(Vec3 input) {
        if (isNoGravity() && isEffectiveAi()) {
            move(MoverType.SELF, getDeltaMovement());
            calculateEntityAnimation(false);
        } else {
            super.travel(input);
        }
    }

    private void faceMotion() {
        Vec3 v = getDeltaMovement();
        double h = v.horizontalDistance();
        if (h > 0.04) {
            float yaw = (float) (Mth.atan2(v.z, v.x) * Mth.RAD_TO_DEG) - 90F;
            setYRot(Mth.approachDegrees(getYRot(), yaw, 9F));
        }
        float pitch = onGround() ? 0F : (float) (-Mth.atan2(v.y, Math.max(h, 0.1)) * Mth.RAD_TO_DEG);
        setXRot(Mth.approach(getXRot(), Mth.clamp(pitch, -35F, 50F), 3F));
    }

    private void faceTo(Vec3 p, float maxTurn) {
        double dx = p.x - getX(), dz = p.z - getZ();
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90F;
        setYRot(Mth.approachDegrees(getYRot(), yaw, maxTurn));
    }

    private void pickOrbit() {
        MeikaiLayout.Nest n = nest();
        Vec3 base = n != null ? MeikaiLayout.nestMouth(n, 30 + random.nextInt(130)) : position().add(random.nextGaussian() * 30, 0, random.nextGaussian() * 30);
        orbitCenter = base.add(0, 15 + random.nextInt(70), 0);
        orbitR = 18 + random.nextInt(30);
        orbitDir = random.nextBoolean() ? 1 : -1;
        orbitPhase = Math.atan2(getZ() - orbitCenter.z, getX() - orbitCenter.x);
    }

    private void takeOff() {
        setState(FLY);
        stamina = 900 + random.nextInt(1500);
        returning = false;
        restPos = null;
        restNest = null;
        // 時々、休んだあと湖へ飲みに行く
        if (random.nextFloat() < 0.12F || toxin < TOXIN_MAX / 2) {
            setState(TO_LAKE);
            return;
        }
        Vec3 h = homeVec();
        leaving = nest() != null && h != null && distanceToSqr(h) < 20 * 20;
        pickOrbit();
    }

    private void flap(float vol) {
        if (--flapSound <= 0) {
            flapSound = 20 + random.nextInt(8);
            playSound(SoundEvents.ENDER_DRAGON_FLAP, vol, 1.05F + random.nextFloat() * 0.15F);
        }
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        stateTicks++;
        actionTicks++;
        tickHang();
        tickTether();
        if (!hasCargo()) toCenter = false;
        int s = state();
        // 湖の行き来をしている鳥は、誰も見ていない所では消える（湖の向こうへ去った）
        if ((s == TO_LAKE || s == DRINK) && !hasCargo() && tickCount % 40 == 0 && level().getNearestPlayer(this, 200) == null) {
            discard();
            return;
        }
        if (kickT > 0) {
            tickKick();
            dodgeBeams();
            return;
        }
        switch (s) {
            case PERCH -> tickPerch();
            case FLY -> tickFly();
            case ATTACK -> tickAttack();
            case TO_LAKE -> tickToLake();
            case DRINK -> tickDrink();
            case DOWNED -> tickDowned();
            case FLEE -> tickFlee();
            default -> setState(FLY);
        }
        dodgeBeams();
        if (state() != DRINK && state() != DOWNED && action() != ACT_BREATH) faceMotion();
    }

    // ------------------------------------------------------------------ 大波から逃げる
    private double fleeY;
    private int fleeBack = FLY;

    /** ヒュドラの大波が来る: 急いで上空へ逃げる（つかまっている人もいっしょに） */
    public void flee() {
        int s = state();
        if (s == DOWNED || s == PERCH || s == FLEE) return;
        fleeBack = (s == TO_LAKE || s == DRINK) ? TO_LAKE : FLY;
        if (hasCargo()) fleeBack = FLY;
        fleeY = getY() + 26 + random.nextInt(8);
        fleeCx = getX();
        fleeCz = getZ();
        setState(FLEE);
        setNoGravity(true);
        playSound(SoundEvents.PHANTOM_SWOOP, 3F, 0.5F);
    }

    private double fleeCx, fleeCz;

    private void tickFlee() {
        setNoGravity(true);
        Vec3 v = getDeltaMovement();
        if (hasCargo() && getY() >= fleeY - 4) {
            // 人をぶら下げている: 上空で大きく旋回し続ける（手を離すまで。ビームはよける）
            double a = stateTicks * 0.045;
            Vec3 want = new Vec3(fleeCx + Math.cos(a) * 16, fleeY, fleeCz + Math.sin(a) * 16);
            steer(want, 0.55, 0.08);
            if (stateTicks % 10 == 0) flap(0.8F);
            return;
        }
        if (getY() < fleeY) {
            // 真上へ羽ばたいて昇る
            setDeltaMovement(v.x * 0.9, Math.min(0.75, v.y + 0.09), v.z * 0.9);
            flap(1.3F);
        } else {
            // 上空で待つ（ゆっくり旋回）
            double a = stateTicks * 0.06;
            setDeltaMovement(v.x * 0.85 + Math.cos(a) * 0.04, v.y * 0.6 + (fleeY - getY()) * 0.02, v.z * 0.85 + Math.sin(a) * 0.04);
            if (stateTicks % 14 == 0) flap(0.6F);
        }
        if (stateTicks > 230) setState(fleeBack);
    }

    // ------------------------------------------------------------------ ビームが終わったら振り落とす
    private int kickT;

    /**
     * ヒュドラのビームが終わった: ぶら下がっている人を、島の上で振り落とす。
     * 低く降りてから蹴り落とす（高い所なら少しの間ゆっくり落ちるようにする）
     */
    public void kickOff() {
        if (!hasCargo() || state() == DOWNED || kickT > 0) return;
        kickT = 100;
        playSound(SoundEvents.PHANTOM_AMBIENT, 3F, 0.6F);
    }

    private void tickKick() {
        setNoGravity(true);
        kickT--;
        Entity rider = getFirstPassenger();
        if (rider == null) {
            // 縄でつながっているだけ（地上）なら、縄を外すだけ
            untether();
            kickT = 0;
            setState(FLY);
            return;
        }
        int gx = Mth.floor(getX()), gz = Mth.floor(getZ());
        int top = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, gx, gz);
        boolean water = !level().getFluidState(new BlockPos(gx, top - 1, gz)).isEmpty();
        double feet = getY() - hang();
        if (water) {
            // 水の上なら、島の方へ寄りながら下がる
            Vec3 to = new Vec3(0, getY(), 0).subtract(position()).multiply(1, 0, 1);
            to = to.lengthSqr() < 1 ? Vec3.ZERO : to.normalize().scale(12);
            steer(position().add(to).add(0, Math.max(-4, top + 10 - feet), 0), 0.8, 0.1);
        } else {
            steer(new Vec3(getX(), top + hang() + 4, getZ()), 0.6, 0.1);
        }
        flap(1F);
        if ((!water && feet - top < 5.5) || kickT <= 0) {
            // 蹴り落とす
            ejectPassengers();
            Vec3 out = new Vec3(rider.getX() - getX(), 0, rider.getZ() - getZ());
            out = out.lengthSqr() < 1e-3 ? getLookAngle().multiply(1, 0, 1) : out.normalize();
            rider.setDeltaMovement(out.scale(0.5).add(0, 0.2, 0));
            rider.hurtMarked = true;
            rider.fallDistance = 0;
            if (rider instanceof Player p) {
                if (feet - top > 6) p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 50, 0, false, false));
                p.displayClientMessage(Component.translatable("message.katanacraft.hraesvelgr_kick"), true);
                p.getPersistentData().remove(TAG_FROM);
            }
            playSound(SoundEvents.PHANTOM_BITE, 2F, 0.6F);
            playSound(SoundEvents.PHANTOM_FLAP, 2F, 0.6F);
            setDeltaMovement(getDeltaMovement().add(0, 0.6, 0));
            kickT = 0;
            toCenter = false;
            setState(FLY);
        }
    }

    /** 人をぶら下げている時は、ヒュドラのビームの線から横へよける */
    private void dodgeBeams() {
        if (!hasCargo() || state() == DOWNED || state() == PERCH) return;
        Vec3 me = position().add(0, -2.5, 0);       // ぶら下がっている人のあたり
        Vec3 push = Vec3.ZERO;
        for (luckytail.katanacraft.entity.hydra.HydraEntity hy : level().getEntitiesOfClass(
                luckytail.katanacraft.entity.hydra.HydraEntity.class, getBoundingBox().inflate(160, 100, 160))) {
            for (Vec3[] seg : hy.dangerBeams()) {
                Vec3 ab = seg[1].subtract(seg[0]);
                double t = Mth.clamp(me.subtract(seg[0]).dot(ab) / ab.lengthSqr(), 0, 1);
                Vec3 off = me.subtract(seg[0].add(ab.scale(t)));
                double d = off.length();
                double R = 9;
                if (d > R) continue;
                // 線から離れる向き（線の真上なら、線と直角に横へ）
                Vec3 away = d > 0.3 ? off.scale(1 / d) : ab.cross(new Vec3(0, 1, 0)).normalize();
                if (away.lengthSqr() < 1e-4) away = new Vec3(1, 0, 0);
                push = push.add(away.scale(0.18 + 0.45 * (1 - d / R)));
            }
        }
        if (push.lengthSqr() < 1e-6) return;
        Vec3 v = getDeltaMovement().add(push);
        double sp = v.length();
        if (sp > 1.3) v = v.scale(1.3 / sp);
        setDeltaMovement(v);
        if (tickCount % 6 == 0) flap(1.2F);
    }

    private void tickPerch() {
        setNoGravity(false);
        Vec3 v = getDeltaMovement();
        setDeltaMovement(v.x * 0.5, v.y, v.z * 0.5);
        if (tickCount % 40 == 0) heal(1F);
        scanThreats(14);
        if (state() == PERCH && stateTicks > stateLen) takeOff();
    }

    private void tickFly() {
        setNoGravity(true);
        if (ferry) {
            tickFerry();
            return;
        }
        MeikaiLayout.Nest n = nest();
        if (returning) {
            tickGoRest();
            return;
        }
        if (leaving && n != null) {
            Vec3 mouth = MeikaiLayout.nestMouth(n, 10);
            steer(mouth, 0.55, 0.12);
            if (distanceToSqr(mouth) < 25 || stateTicks > 160) leaving = false;
            flap(0.9F);
        } else {
            // 大穴の上を旋回して見張る
            if (orbitCenter == null) pickOrbit();
            orbitPhase += orbitDir * 0.85 / orbitR;
            Vec3 t = orbitCenter.add(Math.cos(orbitPhase) * orbitR, Math.sin(tickCount * 0.025) * 5, Math.sin(orbitPhase) * orbitR);
            steer(t, 0.75, 0.05);
            if (getDeltaMovement().y > -0.02) flap(0.6F);
            // 見張る場所を時々変える
            if (stateTicks % 600 == 599) pickOrbit();
        }
        scanThreats(22);
        if (--stamina <= 0) {
            // 疲れた: 巣か止まり木で休む（時々、そのまま湖へ）
            if (random.nextFloat() < 0.2F || toxin < TOXIN_MAX / 2) setState(TO_LAKE);
            else returning = true;
        }
    }

    /** 休む場所（巣穴の床か止まり木の台）へ行って止まる */
    private void tickGoRest() {
        if (restPos == null && (stateTicks % 20 == 0 || stateTicks < 2)) chooseRest();
        if (restPos == null) {
            // 休む場所が見つからない（読み込まれていない）: 縁の方へ飛んでいく
            if (!Double.isNaN(homeAng)) {
                double rr = MeikaiLayout.holeRadius(homeAng) - 30;
                steer(new Vec3(Math.cos(homeAng) * rr, Math.max(getY(), 150), Math.sin(homeAng) * rr), CRUISE, 0.04);
            } else {
                orbitPhase += 0.02;
                steer(position().add(Math.cos(orbitPhase) * 10, 0, Math.sin(orbitPhase) * 10), 0.6, 0.05);
            }
            flap(0.8F);
            if (stateTicks > 2400) {
                returning = false;
                stamina = 600;
            }
            return;
        }
        Vec3 h = restPos;
        if (restNest != null) {
            // 巣穴: 入口の外から入る
            Vec3 mouth = MeikaiLayout.nestMouth(restNest, 8).add(0, h.y - restNest.cy() + 2.5, 0);
            if (distanceToSqr(h) > 16 * 16) steer(mouth, 0.9, 0.07);
            else steer(h, 0.35, 0.15);
        } else {
            // 止まり木: 台の真上から降りる
            double hd = Math.sqrt((getX() - h.x) * (getX() - h.x) + (getZ() - h.z) * (getZ() - h.z));
            if (hd > 2.0) steer(h.add(0, Math.min(6, hd * 0.3) + 1.5, 0), Math.min(0.9, hd * 0.08 + 0.2), 0.08);
            else steer(h, 0.25, 0.15);
        }
        flap(0.8F);
        if (distanceToSqr(h) < 1.8 * 1.8) {
            setState(PERCH);
            stateLen = 500 + random.nextInt(1400);
            setDeltaMovement(Vec3.ZERO);
            setPos(h.x, h.y, h.z);
        } else if (stateTicks > 1800) {
            // たどり着けない: 選び直す
            restPos = null;
            restNest = null;
            stateTicks = 0;
        }
    }

    /** 近くの休む場所を選ぶ: 自分の巣・空いている巣穴・止まり木の台（近いものから） */
    private void chooseRest() {
        if (!(level() instanceof ServerLevel sl)) return;
        java.util.List<Vec3> spots = new java.util.ArrayList<>();
        java.util.List<MeikaiLayout.Nest> owners = new java.util.ArrayList<>();
        Vec3 h = homeVec();
        if (h != null) {
            spots.add(h);
            owners.add(nest());
        }
        for (MeikaiLayout.Perch pc : MeikaiLayout.perchesNear(getX(), getZ(), 170)) {
            Vec3 sp = perchSpot(sl, pc);
            if (sp != null && free(sp)) {
                spots.add(sp);
                owners.add(null);
            }
        }
        java.util.List<MeikaiLayout.Nest> ns = MeikaiLayout.nestsNear(getX(), getZ(), 120);
        java.util.Collections.shuffle(ns, new java.util.Random(random.nextLong()));
        for (int i = 0; i < Math.min(5, ns.size()); i++) {
            MeikaiLayout.Nest nn = ns.get(i);
            if (!sl.isLoaded(BlockPos.containing(nn.cx(), nn.cy(), nn.cz()))) continue;
            BlockPos f = HraesvelgrSpawner.nestFloor(sl, nn);
            if (f == null) continue;
            Vec3 sp = Vec3.atBottomCenterOf(f).add(0, 0.2, 0);
            if (free(sp)) {
                spots.add(sp);
                owners.add(nn);
            }
        }
        if (spots.isEmpty()) return;
        Integer[] idx = new Integer[spots.size()];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        java.util.Arrays.sort(idx, java.util.Comparator.comparingDouble(i -> spots.get(i).distanceToSqr(position())));
        int pick = idx[random.nextInt(Math.min(3, idx.length))];
        restPos = spots.get(pick);
        restNest = owners.get(pick);
        if (restNest != null && nestI < 0) {
            nestI = restNest.i();
            nestJ = restNest.j();
            home = BlockPos.containing(restPos);
        }
    }

    /** そこに他の鳥が止まっていないか */
    private boolean free(Vec3 sp) {
        for (HraesvelgrEntity o : level().getEntitiesOfClass(HraesvelgrEntity.class, new AABB(sp, sp).inflate(2.5))) {
            if (o != this) return false;
        }
        return true;
    }

    /** 止まり木の台の上（鳥が立つ所）。読み込まれていない・作られていなければ null */
    @Nullable
    public static Vec3 perchSpot(ServerLevel sl, MeikaiLayout.Perch pc) {
        int x = Mth.floor(pc.tipX()), z = Mth.floor(pc.tipZ());
        if (!sl.isLoaded(new BlockPos(x, 64, z))) return null;
        for (int y = sl.getMaxBuildHeight() - 4; y > MeikaiLayout.PERCH_MIN_Y - 4; y--) {
            BlockPos p = new BlockPos(x, y, z);
            if (sl.getBlockState(p).is(net.minecraft.world.level.block.Blocks.BONE_BLOCK)
                    && sl.isEmptyBlock(p.above()) && sl.isEmptyBlock(p.above(2))) {
                return new Vec3(x + 0.5, y + 1, z + 0.5);
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ 見張り（縄張りの魔物を追い払う）

    /** 自分のそば・巣穴・止まり木に湧いた魔物を見つけたら襲う */
    private void scanThreats(double radius) {
        if (tickCount % 10 != 3 || level().getDifficulty() == Difficulty.PEACEFUL) return;
        for (net.minecraft.world.entity.Mob m : level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, getBoundingBox().inflate(radius))) {
            if (!(m instanceof net.minecraft.world.entity.monster.Enemy) || m instanceof HraesvelgrEntity || !m.isAlive() || m.getMaxHealth() > 150) continue;
            if ((distanceTo(m) < 9 || inTerritory(m.position())) && hasLineOfSight(m)) {
                aggro(m, true);
                return;
            }
        }
    }

    /** 巣穴の中・止まり木の上か */
    public static boolean inTerritory(Vec3 p) {
        for (MeikaiLayout.Nest n : MeikaiLayout.nestsNear(p.x, p.z, 30)) {
            double dx = p.x - n.cx(), dy = p.y - n.cy(), dz = p.z - n.cz();
            if (dx * dx + dy * dy + dz * dz < (n.w() + 3) * (n.w() + 3)) return true;
        }
        if (p.y > MeikaiLayout.PERCH_MIN_Y - 6) {
            for (MeikaiLayout.Perch pc : MeikaiLayout.perchesNear(p.x, p.z, 12)) {
                double dx = p.x - pc.tipX(), dz = p.z - pc.tipZ();
                if (dx * dx + dz * dz < 4.5 * 4.5) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ 戦い（反撃のみ）

    @Nullable
    private LivingEntity target() {
        if (targetId == null || !(level() instanceof ServerLevel sl)) return null;
        Entity e = sl.getEntity(targetId);
        return e instanceof LivingEntity le ? le : null;
    }

    private void aggro(LivingEntity p, boolean alert) {
        int s = state();
        if (hasCargo() || s == DOWNED || level().getDifficulty() == Difficulty.PEACEFUL) return;
        if (s == DRINK || s == PERCH) setNoGravity(true);
        boolean was = s == ATTACK;
        targetId = p.getUUID();
        calm = 0;
        if (!was) {
            ferry = false;
            returning = false;
            restPos = null;
            restNest = null;
            setState(ATTACK);
            attackCd = 20 + random.nextInt(20);
            orbitPhase = Math.atan2(getZ() - p.getZ(), getX() - p.getX());
            playSound(SoundEvents.PHANTOM_AMBIENT, 3F, 0.4F);
        }
        if (alert) {
            for (HraesvelgrEntity o : level().getEntitiesOfClass(HraesvelgrEntity.class, getBoundingBox().inflate(28))) {
                if (o != this && o.state() != ATTACK && o.state() != DOWNED && random.nextFloat() < 0.5F) o.aggro(p, false);
            }
        }
    }

    private void tickAttack() {
        setNoGravity(true);
        LivingEntity t = target();
        calm++;
        if (t == null || !t.isAlive() || t.level() != level() || distanceTo(t) > 64 || calm > 900
                || (t instanceof Player p && (p.isCreative() || p.isSpectator())) || level().getDifficulty() == Difficulty.PEACEFUL) {
            targetId = null;
            if (toxin < BREATH_COST) {
                setState(TO_LAKE);
            } else {
                setState(FLY);
                returning = stamina < 400;
                pickOrbit();
            }
            return;
        }
        int a = action();
        if (a == ACT_BREATH) {
            tickBreath(t);
        } else if (a == ACT_DIVE) {
            steer(t.position().add(0, t.getBbHeight() * 0.5 + 0.5, 0), 1.25, 0.22);
            if (getBoundingBox().inflate(0.6).intersects(t.getBoundingBox())) {
                doHurtTarget(t);
                setAction(ACT_NONE);
                attackCd = 50 + random.nextInt(40);
                setDeltaMovement(getDeltaMovement().add(0, 0.8, 0));
                playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.5F, 0.6F);
            } else if (actionTicks > 60) {
                setAction(ACT_NONE);
                attackCd = 30;
            }
        } else {
            orbitPhase += 0.055;
            Vec3 c = t.position().add(Math.cos(orbitPhase) * 12, 7 + Math.sin(tickCount * 0.08) * 2, Math.sin(orbitPhase) * 12);
            steer(c, 0.8, 0.1);
            flap(1.0F);
            if (--attackCd <= 0 && hasLineOfSight(t)) {
                // 毒が尽きたら爪だけで戦う
                if (toxin >= BREATH_COST && random.nextFloat() < 0.55F) {
                    setAction(ACT_BREATH);
                    playSound(SoundEvents.ENDER_DRAGON_GROWL, 2.5F, 1.5F);
                } else {
                    setAction(ACT_DIVE);
                    playSound(SoundEvents.PHANTOM_SWOOP, 2.5F, 0.5F);
                }
            }
        }
    }

    /** 口のあたり（ブレスの出る所） */
    public Vec3 mouthPos() {
        float yaw = getYRot() * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        return position().add(fwd.scale(2.1)).add(0, 1.7, 0);
    }

    private static final int BREATH_WIND = 14, BREATH_LEN = 54;

    private void tickBreath(LivingEntity t) {
        // 相手の斜め上で羽ばたいて止まる
        Vec3 away = position().subtract(t.position()).multiply(1, 0, 1);
        if (away.lengthSqr() < 1e-3) away = new Vec3(1, 0, 0);
        Vec3 hover = t.position().add(away.normalize().scale(6.5)).add(0, 4.5, 0);
        steer(hover, 0.45, 0.15);
        Vec3 aim = t.position().add(0, t.getBbHeight() * 0.5, 0);
        faceTo(aim, 10F);
        setXRot(Mth.approach(getXRot(), 0F, 4F));
        flap(1.2F);
        int k = actionTicks;
        if (k == BREATH_WIND) {
            toxin = Math.max(0, toxin - BREATH_COST);
            playSound(SoundEvents.EVOKER_CAST_SPELL, 2F, 0.5F);
        }
        if (k >= BREATH_WIND && level() instanceof ServerLevel sl) {
            Vec3 m = mouthPos();
            Vec3 dir = aim.subtract(m).normalize();
            for (int i = 0; i < 5; i++) {
                Vec3 sp = dir.add(random.nextGaussian() * 0.12, random.nextGaussian() * 0.12, random.nextGaussian() * 0.12).normalize().scale(0.7 + random.nextDouble() * 0.5);
                sl.sendParticles(ParticleTypes.SNEEZE, m.x, m.y, m.z, 0, sp.x, sp.y, sp.z, 1.0);
            }
            for (int i = 0; i < 4; i++) {
                double d = random.nextDouble() * 11;
                Vec3 p = m.add(dir.scale(d));
                double sp = 0.3 + d * 0.18;
                sl.sendParticles(ParticleTypes.ENTITY_EFFECT, p.x + random.nextGaussian() * sp, p.y + random.nextGaussian() * sp, p.z + random.nextGaussian() * sp, 0, 0.45, 0.8, 0.2, 1.0);
            }
            sl.sendParticles(TOXIN, m.x, m.y, m.z, 2, 0.2, 0.2, 0.2, 0);
            if (k % 6 == 0) playSound(SoundEvents.LLAMA_SPIT, 1.6F, 0.4F + random.nextFloat() * 0.1F);
            if (k % 4 == 0) {
                AABB box = new AABB(m, m).inflate(12);
                for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, box)) {
                    if (le == this || le instanceof HraesvelgrEntity || hasPassenger(le)) continue;
                    Vec3 c = le.position().add(0, le.getBbHeight() * 0.5, 0).subtract(m);
                    double along = c.dot(dir);
                    if (along < 0 || along > 12) continue;
                    double perp = c.subtract(dir.scale(along)).length();
                    if (perp > 0.8 + along * 0.32) continue;
                    le.hurt(damageSources().indirectMagic(this, this), 2.5F);
                    le.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 1), this);
                }
            }
            if (k == BREATH_LEN) {
                // 地面に毒だまりが残る
                AreaEffectCloud cloud = new AreaEffectCloud(sl, t.getX(), t.getY(), t.getZ());
                cloud.setRadius(3.0F);
                cloud.setRadiusPerTick(-0.01F);
                cloud.setDuration(140);
                cloud.setWaitTime(4);
                cloud.setFixedColor(0x8CC63F);
                cloud.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 0));
                cloud.setOwner(this);
                sl.addFreshEntity(cloud);
            }
        }
        if (k > BREATH_LEN) {
            setAction(ACT_NONE);
            attackCd = 50 + random.nextInt(50);
            if (toxin < BREATH_COST) playSound(SoundEvents.PHANTOM_AMBIENT, 2.5F, 0.7F);   // 毒が尽きた
        }
    }

    @Override
    public boolean doHurtTarget(Entity e) {
        boolean hit = super.doHurtTarget(e);
        if (hit && e instanceof LivingEntity le) {
            calm = 0;
            le.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0), this);
            if (level() instanceof ServerLevel sl) sl.sendParticles(TOXIN, le.getX(), le.getY() + 1, le.getZ(), 14, 0.4, 0.5, 0.4, 0);
        }
        return hit;
    }

    @Override
    public boolean hurt(DamageSource src, float amount) {
        if (isInvulnerableTo(src)) return false;
        Entity a = src.getEntity();
        if (a != null && hasPassenger(a)) return false;
        boolean r = super.hurt(src, amount);
        if (r && !level().isClientSide && isAlive()) {
            if (getHealth() <= getMaxHealth() * 0.3F && state() != DOWNED) {
                down();
            } else if (a instanceof LivingEntity le && !(a instanceof HraesvelgrEntity)
                    && !(a instanceof Player p && (p.isCreative() || p.isSpectator()))) {
                aggro(le, true);
            }
        }
        return r;
    }

    // ------------------------------------------------------------------ 墜落

    private void down() {
        Entity rider = getFirstPassenger();
        if (rider != null) ejectPassengers();
        untether();
        setState(DOWNED);
        targetId = null;
        ferry = false;
        downLanded = 0;
        downLen = 260 + random.nextInt(160);
        overHole = !groundBelow(70);
        setNoGravity(false);
        playSound(SoundEvents.PHANTOM_HURT, 3F, 0.35F);
    }

    private boolean groundBelow(int depth) {
        BlockPos.MutableBlockPos m = blockPosition().mutable();
        for (int i = 0; i < depth && m.getY() > level().getMinBuildHeight(); i++) {
            m.move(0, -1, 0);
            if (!level().getBlockState(m).isAir()) return true;
        }
        return false;
    }

    private void tickDowned() {
        if (!onGround()) {
            downLanded = 0;
            if (tickCount % 10 == 0) overHole = !groundBelow(70);
            if (overHole) {
                // 大穴の上: 力なく羽ばたきながら、縁の陸へ落ちていく
                setNoGravity(true);
                double ang = Math.atan2(getZ(), getX());
                double rr = MeikaiLayout.holeRadius(ang) + 12;
                steer(new Vec3(Math.cos(ang) * rr, getY() - 4, Math.sin(ang) * rr), 0.55, 0.06);
                Vec3 v = getDeltaMovement();
                setDeltaMovement(v.x, Math.min(v.y, -0.12), v.z);
                flap(0.6F);
                if (getY() < MeikaiLayout.CLOUD_Y + 10) rise();
            } else {
                setNoGravity(false);
                Vec3 v = getDeltaMovement();
                setDeltaMovement(v.x * 0.92, Math.max(v.y, -0.8), v.z * 0.92);
            }
        } else {
            setNoGravity(false);
            Vec3 v = getDeltaMovement();
            setDeltaMovement(v.x * 0.3, v.y, v.z * 0.3);
            if (++downLanded == 1) {
                playSound(SoundEvents.GENERIC_BIG_FALL, 2F, 0.5F);
                if (level() instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.5, getZ(), 30, 1.4, 0.3, 1.4, 0.05);
            }
            if (tickCount % 15 == 0 && level() instanceof ServerLevel sl) sl.sendParticles(TOXIN, getX(), getY() + 1.2, getZ(), 3, 0.8, 0.3, 0.8, 0);
            if (downLanded > downLen) rise();
        }
        if (stateTicks > 1400) rise();
    }

    /** 起き上がって、湖へ毒を飲みに行く */
    private void rise() {
        setHealth(Math.max(getHealth(), getMaxHealth() * 0.5F));
        toxin = Math.min(toxin, 10);
        setState(TO_LAKE);
        setNoGravity(true);
        setDeltaMovement(new Vec3(0, 0.55, 0));
        playSound(SoundEvents.ENDER_DRAGON_FLAP, 2F, 0.8F);
    }

    // ------------------------------------------------------------------ 湖へ

    private void tickToLake() {
        setNoGravity(true);
        if (hasCargo() && !toCenter) {
            // 倒れていた鳥でなければ、人をぶら下げたまま中央へは行かない
            setState(FLY);
            return;
        }
        MeikaiLayout.Nest n = nest();
        if (stateTicks < 140 && n != null) {
            Vec3 h = homeVec();
            if (h != null && distanceToSqr(h) < 14 * 14) {
                steer(MeikaiLayout.nestMouth(n, 12).add(0, 3, 0), 0.6, 0.12);
                flap(1F);
                return;
            }
        }
        double r = Math.sqrt(getX() * getX() + getZ() * getZ());
        boolean carrying = hasCargo();
        double speed = carrying ? CRUISE_CARRY : CRUISE;
        // 毒の湖がなくなった後: 多くは湖跡の穴から下の層へ、毒を求めて降りていく（人を運んでいる鳥は島へ）
        if (luckytail.katanacraft.meikai.MeikaiLake.drainedForWorldgen && !carrying && r < 300 && level() instanceof ServerLevel sl) {
            if (diveChoice == 0) diveChoice = random.nextFloat() < 0.6F ? 1 : 2;
            if (diveChoice == 1) {
                tickDiveDown(sl, r);
                return;
            }
        }
        if (shore == null && r < 260) findShore();
        if (shore == null || r > 80) {
            // 中心へ。湖の近くでは浮き岩より上を飛ぶ
            double cruiseY = r < 420 ? 170 : Mth.clamp(getY(), 110, 230);
            Vec3 goal = shore != null ? new Vec3(shore.x, cruiseY, shore.z) : new Vec3(0, cruiseY, 0);
            if (shore == null && r < 40) {
                // 岸がまだ見つからない（読み込まれていない）: 島の上を回って待つ
                orbitPhase += 0.03;
                goal = new Vec3(Math.cos(orbitPhase) * 30, cruiseY, Math.sin(orbitPhase) * 30);
            }
            steer(goal, speed, 0.04);
            flap(carrying ? 1.2F : 0.8F);
            return;
        }
        // 岸の上から降りる
        approachAndDrop(shore, speed);
        if (!hasCargo() && distanceToSqr(shore) < 1.5 * 1.5) {
            setState(DRINK);
            stateLen = 180 + random.nextInt(120);
            setNoGravity(false);
            setDeltaMovement(Vec3.ZERO);
        }
    }

    /** 0: まだ決めていない、1: 湖跡の穴から下の層へ降りる、2: 島で休む */
    private int diveChoice;
    @Nullable
    private luckytail.katanacraft.meikai.MeikaiLake.Hole diveHole;

    /** 湖跡の穴の真上へ行き、まっすぐ降りて、雲海の下（次の層）へ消える */
    private void tickDiveDown(ServerLevel sl, double r) {
        if (diveHole == null) {
            java.util.List<luckytail.katanacraft.meikai.MeikaiLake.Hole> hs = luckytail.katanacraft.meikai.MeikaiLake.holes(sl);
            if (hs.isEmpty()) {
                diveChoice = 2;
                return;
            }
            diveHole = hs.get(random.nextInt(hs.size()));
        }
        double hd = Math.sqrt((getX() - diveHole.x()) * (getX() - diveHole.x()) + (getZ() - diveHole.z()) * (getZ() - diveHole.z()));
        if (hd > 3.0 && getY() > MeikaiLayout.RES_WATER) {
            steer(new Vec3(diveHole.x(), Math.max(MeikaiLayout.RES_WATER + 14, Math.min(getY(), 150)), diveHole.z()), CRUISE, 0.06);
            flap(0.8F);
        } else {
            // 翼をすぼめて急降下
            steer(new Vec3(diveHole.x(), MeikaiLayout.CLOUD_Y - 30, diveHole.z()), 1.2, 0.15);
            if (getY() < MeikaiLayout.CLOUD_Y) discard();
        }
    }

    /** 目的の地面の上まで行って降りる。ぶら下がっている人の足が地面に着いたら放す */
    private void approachAndDrop(Vec3 ground, double speed) {
        double h = Math.sqrt((getX() - ground.x) * (getX() - ground.x) + (getZ() - ground.z) * (getZ() - ground.z));
        Entity rider = getFirstPassenger();
        double above = rider != null ? hang() + 0.6 : 0.0;
        double alt = Math.max(ground.y + above + 0.2, Math.min(getY(), ground.y + above + h * 0.9 + 2));
        steer(new Vec3(ground.x, alt, ground.z), Math.max(0.3, Math.min(speed, h * 0.08 + 0.3)), 0.09);
        flap(1F);
        if (rider != null && h < 3.0 && getY() - hang() <= ground.y + 0.9) {
            release(rider);
        }
    }

    private void release(Entity rider) {
        boolean toLake = state() == TO_LAKE;
        ejectPassengers();
        rider.fallDistance = 0;
        setDeltaMovement(getDeltaMovement().add(0, 0.3, 0));
        playSound(SoundEvents.PHANTOM_FLAP, 1.5F, 0.6F);
        if (rider instanceof Player p) {
            if (toLake) {
                p.displayClientMessage(Component.translatable("message.katanacraft.hraesvelgr_lake"), true);
            } else {
                p.getPersistentData().remove(TAG_FROM);
            }
        }
    }

    /** 島の岸（水ぎわの地面）を探す。自分の来た向きの側から */
    private void findShore() {
        if (!(level() instanceof ServerLevel sl)) return;
        double base = Math.atan2(getZ(), getX());
        for (int tr = 0; tr < 4; tr++) {
            double ang = base + (tr == 0 ? 0 : (random.nextDouble() - 0.5) * 1.6);
            Vec3 s = shoreAt(sl, ang);
            if (s == null) s = islandSpot(sl, ang);
            if (s != null) {
                shore = s;
                shoreYaw = (float) (ang * Mth.RAD_TO_DEG) - 90F;
                return;
            }
        }
    }

    /** 角度 ang の向きで、島の水ぎわの地面（その上）。読み込まれていなければ null */
    @Nullable
    public static Vec3 shoreAt(ServerLevel sl, double ang) {
        double c = Math.cos(ang), s = Math.sin(ang);
        Vec3 last = null;
        for (int r = 8; r < MeikaiLayout.RES_BASIN; r++) {
            int x = Mth.floor(c * r), z = Mth.floor(s * r);
            if (!sl.isLoaded(new BlockPos(x, 64, z))) return null;
            int y = topY(sl, x, z);
            if (y < 0) continue;
            BlockState st = sl.getBlockState(new BlockPos(x, y, z));
            if (!st.getFluidState().isEmpty()) return last;
            last = new Vec3(x + 0.5, y + 1, z + 0.5);
        }
        return null;
    }

    /** 湖の水がなくなった後の、島の外れの地面（その上）。読み込まれていなければ null */
    @Nullable
    public static Vec3 islandSpot(ServerLevel sl, double ang) {
        double c = Math.cos(ang), s = Math.sin(ang);
        for (int r = (int) MeikaiLayout.RES_ISLAND - 6; r > 10; r--) {
            int x = Mth.floor(c * r), z = Mth.floor(s * r);
            if (!sl.isLoaded(new BlockPos(x, 64, z))) return null;
            int y = topY(sl, x, z);
            if (y < 0) continue;
            BlockPos p = new BlockPos(x, y, z);
            if (!sl.getBlockState(p).getFluidState().isEmpty()) continue;
            if (sl.isEmptyBlock(p.above()) && sl.isEmptyBlock(p.above(2)) && sl.isEmptyBlock(p.above(3))) return new Vec3(x + 0.5, y + 1, z + 0.5);
        }
        return null;
    }

    private static int topY(ServerLevel sl, int x, int z) {
        for (int y = MeikaiLayout.RES_WATER + 14; y > MeikaiLayout.RES_WATER - 20; y--) {
            if (!sl.getBlockState(new BlockPos(x, y, z)).isAir()) return y;
        }
        return -1;
    }

    private void tickDrink() {
        if (shore == null) shore = position();
        // 岸に立って、湖の方を向き、顔を水につける
        setYRot(Mth.approachDegrees(getYRot(), shoreYaw, 6F));
        setXRot(0F);
        if (!onGround()) {
            setNoGravity(false);
            Vec3 v = getDeltaMovement();
            setDeltaMovement(v.x * 0.6, Math.max(v.y, -0.3), v.z * 0.6);
            if (stateTicks > 200) stateLen = 0;
        } else {
            setNoGravity(false);
            Vec3 v = getDeltaMovement();
            setDeltaMovement(v.x * 0.3, v.y, v.z * 0.3);
            // 水がなければ（湖がなくなった後）、ただ休む
            if (action() != ACT_DRINK && stateTicks > 10 && !luckytail.katanacraft.meikai.MeikaiLake.drainedForWorldgen) setAction(ACT_DRINK);
        }
        if (action() == ACT_DRINK) {
            toxin = Math.min(TOXIN_MAX, toxin + 1);
            if (actionTicks % 22 == 8) {
                playSound(SoundEvents.GENERIC_DRINK, 0.35F, 0.45F);
                if (level() instanceof ServerLevel sl) {
                    Vec3 m = mouthPos();
                    sl.sendParticles(ParticleTypes.SPLASH, m.x, m.y - 1.6, m.z, 10, 0.4, 0.1, 0.4, 0.05);
                    sl.sendParticles(TOXIN, m.x, m.y - 1.4, m.z, 4, 0.4, 0.2, 0.4, 0);
                }
            }
        }
        if (tickCount % 40 == 0) heal(2F);
        if (stateTicks > stateLen) {
            toxin = TOXIN_MAX;
            boolean carrying = hasCargo();
            setState(FLY);
            setNoGravity(true);
            setDeltaMovement(new Vec3(0, 0.6, 0));
            if (carrying) {
                ferry = true;
                ferryDest = null;
            } else {
                returning = true;
                adoptNest();
            }
        }
    }

    // ------------------------------------------------------------------ 縁へ送り返す

    private void tickFerry() {
        Entity rider = getFirstPassenger();
        if (rider == null && tether() == null) {
            ferry = false;
            returning = true;
            adoptNest();
            return;
        }
        double ang = Double.isNaN(homeAng) ? Math.atan2(getZ(), getX()) : homeAng;
        double rr = MeikaiLayout.holeRadius(ang) + 14;
        double tx = Math.cos(ang) * rr, tz = Math.sin(ang) * rr;
        double h = Math.sqrt((getX() - tx) * (getX() - tx) + (getZ() - tz) * (getZ() - tz));
        if (ferryDest == null && h < 220 && level() instanceof ServerLevel sl && sl.isLoaded(BlockPos.containing(tx, 0, tz))) {
            ferryDest = floorAt(tx, tz);
            if (ferryDest == null) ferryDest = new Vec3(tx, 200, tz);
        }
        if (ferryDest == null || h > 40) {
            double r = Math.sqrt(getX() * getX() + getZ() * getZ());
            double cruiseY = Math.max(ferryDest != null ? ferryDest.y + 25 : 130, r < 420 ? 170 : 130);
            steer(new Vec3(tx, cruiseY, tz), CRUISE_CARRY, 0.04);
            flap(1.2F);
            return;
        }
        approachAndDrop(ferryDest, CRUISE_CARRY);
        if (!isVehicle()) {
            ferry = false;
            returning = true;
            adoptNest();
        }
    }

    @Nullable
    private Vec3 floorAt(double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        int air = 0;
        for (int y = level().getMaxBuildHeight() - 2; y > level().getMinBuildHeight() + 2; y--) {
            BlockState s = level().getBlockState(new BlockPos(bx, y, bz));
            if (s.isAir()) {
                air++;
            } else {
                if (air >= 4 && s.getFluidState().isEmpty()) return new Vec3(bx + 0.5, y + 1, bz + 0.5);
                air = 0;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ つかまる

    /**
     * 鍵縄はいつでも掛けられる（ほかの人がつかまっていなければ）。
     * ただし中央の湖まで運んでくれるのは、墜落して倒れていた鳥だけ（toCenter）。
     */
    public boolean canCarry() {
        return !hasCargo();
    }

    /** つかまった人を中央の湖（島）まで運ぶか。倒れていた鳥に掛けた時だけ */
    private boolean toCenter;

    /** 鍵縄が掛かった・右クリックでつかまった。運べない鳥は縄を振りほどいて怒る */
    public boolean grab(Player p) {
        if (level().isClientSide || p.isPassenger()) return false;
        if (level().dimension() != MeikaiTravel.MEIKAI) {
            p.displayClientMessage(Component.translatable("message.katanacraft.hraesvelgr_nowhere"), true);
            return false;
        }
        if (!canCarry()) {
            p.displayClientMessage(Component.translatable("message.katanacraft.hraesvelgr_shake"), true);
            return false;
        }
        int st0 = state();
        toCenter = st0 == DOWNED;
        if (st0 == ATTACK) {
            // 襲っていた鳥も、つかまれたら落ち着いて飛ぶ
            targetId = null;
            setState(FLY);
        } else if (st0 == TO_LAKE) {
            // 倒れていない鳥は、人をぶら下げて中央へは行かない
            setState(FLY);
        }
        Vec3 off = p.position().subtract(position());
        double len = off.length();
        if (onGround()) {
            // 地面にいる鳥: 縄でつながるだけ。縄の長さ（少したるませる）の中なら自由に動ける。鳥が飛び立って縄が張るとぶら下がる
            entityData.set(DATA_ROPE_LEN, (float) Mth.clamp(len + 1.5, 4.0, 12.0));
            entityData.set(DATA_TETHER, p.getId());
        } else {
            entityData.set(DATA_ROPE, new Vector3f((float) off.x, (float) off.y, (float) off.z));
            entityData.set(DATA_ROPE_LEN, (float) Mth.clamp(len, 2.5, 48.0));
            p.startRiding(this, true);
        }
        if (!toCenter && state() != DRINK) {
            p.displayClientMessage(Component.translatable("message.katanacraft.hraesvelgr_grab_free"), true);
        } else if (state() == DRINK) {
            // 帰り道: 来た方の縁へ
            if (p.getPersistentData().contains(TAG_FROM)) homeAng = p.getPersistentData().getDouble(TAG_FROM);
            nestI = -1;
            stateLen = Math.min(stateLen, stateTicks + 200);   // 長くても10秒ほどで飛び立つ
            p.displayClientMessage(Component.translatable("message.katanacraft.hraesvelgr_home"), true);
        } else {
            p.getPersistentData().putDouble(TAG_FROM, Math.atan2(p.getZ(), p.getX()));
            p.displayClientMessage(Component.translatable("message.katanacraft.hraesvelgr_grab"), true);
        }
        playSound(SoundEvents.PHANTOM_AMBIENT, 2F, 0.6F);
        return true;
    }

    @Override
    protected InteractionResult mobInteract(Player p, InteractionHand hand) {
        if ((state() != DRINK && state() != DOWNED) || hasCargo() || p.isPassenger() || p.isShiftKeyDown() || tetheredTo(p)) return super.mobInteract(p, hand);
        if (level().isClientSide) return InteractionResult.SUCCESS;
        grab(p);
        return InteractionResult.CONSUME;
    }

    // ------------------------------------------------------------------ 縄

    /** 人を運んでいる（ぶら下げている・縄でつながっている） */
    public boolean hasCargo() {
        return isVehicle() || entityData.get(DATA_TETHER) >= 0;
    }

    /** 縄でつながっている（まだぶら下がっていない）人 */
    @Nullable
    public Player tether() {
        int id = entityData.get(DATA_TETHER);
        if (id < 0) return null;
        return level().getEntity(id) instanceof Player p ? p : null;
    }

    public boolean tetheredTo(Entity e) {
        return entityData.get(DATA_TETHER) == e.getId();
    }

    /** 縄の根もと（鳥の足） */
    public Vec3 talon(float partial) {
        return getPosition(partial).add(0, 0.2, 0);
    }

    private void untether() {
        entityData.set(DATA_TETHER, -1);
    }

    /**
     * 縄でつながっている人。縄の長さより離れられない（動きはクライアントでも止める: HraesvelgrClient）。
     * シフトで縄を放す。鳥が飛び立って縄が張り、人より上にいれば、ぶら下がる。
     */
    private void tickTether() {
        if (entityData.get(DATA_TETHER) < 0) return;
        Player p = tether();
        if (p == null || !p.isAlive() || p.level() != level() || p.isPassenger() || p.isSpectator()) {
            untether();
            return;
        }
        if (p.isShiftKeyDown()) {
            untether();
            playSound(SoundEvents.LEASH_KNOT_BREAK, 1F, 0.8F);
            return;
        }
        p.fallDistance = 0;
        Vec3 off = p.position().subtract(talon(1F));
        double len = ropeLength();
        double d = off.length();
        if (d > len) {
            if (!onGround() && getY() > p.getY() + 1.0) {
                // 縄が張った: ぶら下がる
                untether();
                Vec3 o = p.position().subtract(position());
                entityData.set(DATA_ROPE, new Vector3f((float) o.x, (float) o.y, (float) o.z));
                entityData.set(DATA_ROPE_LEN, (float) Math.max(2.5, o.length()));
                p.startRiding(this, true);
                playSound(SoundEvents.LEASH_KNOT_PLACE, 1.2F, 0.6F);
            } else if (d > len + 4) {
                // 離れすぎ（ラグ等）: 縄の届く所へ引き戻す
                Vec3 np = talon(1F).add(off.scale(len / d));
                p.teleportTo(np.x, np.y, np.z);
            }
        }
    }

    /**
     * 縄にぶら下がった人を動かす。振り子のように鳥の真下へ寄り、縄は落ち着いた長さ（ROPE）まで巻き取られる。
     * 前後左右のキーで振れる。人が地面や壁にめりこむ所では縄を縮める。
     */
    private void tickHang() {
        Entity rider = getFirstPassenger();
        if (rider == null) return;
        rider.fallDistance = 0;
        Vector3f cur = ropeOffset();
        float len = ropeLength();
        // 張った縄: 横のずれは振れながら小さくなり、長さは ROPE へ
        float nl = len > ROPE ? Math.max(ROPE, len - 0.3F) : Math.min(ROPE, len + 0.12F);
        // 前後左右のキーで、縄の届く範囲を振り子のように動ける
        double hx = cur.x, hz = cur.z;
        double damp = 0.93;
        if (rider instanceof Player pl && (Math.abs(pl.zza) > 0.01F || Math.abs(pl.xxa) > 0.01F)) {
            float yr = pl.getYRot() * Mth.DEG_TO_RAD;
            hx += (-Mth.sin(yr) * pl.zza + Mth.cos(yr) * pl.xxa) * 0.14;
            hz += (Mth.cos(yr) * pl.zza + Mth.sin(yr) * pl.xxa) * 0.14;
            damp = 0.975;
        }
        hx *= damp;
        hz *= damp;
        double h2 = hx * hx + hz * hz;
        if (h2 > nl * nl * 0.9) {
            double k = Math.sqrt(nl * nl * 0.9 / h2);
            hx *= k;
            hz *= k;
            h2 = hx * hx + hz * hz;
        }
        double vy = -Math.sqrt(Math.max(0, nl * nl - h2));
        // 足の所がふさがっていたら、人を持ち上げる
        BlockPos feet = BlockPos.containing(getX() + hx, getY() + vy, getZ() + hz);
        if (!level().getBlockState(feet).getCollisionShape(level(), feet).isEmpty()) {
            vy = Math.min(0, Math.max(cur.y, vy) + 0.5);
            nl = (float) Math.max(1.0, Math.sqrt(h2 + vy * vy));
        }
        entityData.set(DATA_ROPE, new Vector3f((float) hx, (float) vy, (float) hz));
        entityData.set(DATA_ROPE_LEN, nl);
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction f) {
        if (!hasPassenger(passenger)) return;
        Vector3f o = ropeOffset();
        f.accept(passenger, getX() + o.x, getY() + o.y, getZ() + o.z);
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return passenger.position();
    }

    // ------------------------------------------------------------------ いろいろ

    @Override
    public boolean canBeAffected(MobEffectInstance e) {
        return e.getEffect() != MobEffects.POISON && super.canBeAffected(e);
    }

    @Override
    public boolean causeFallDamage(float dist, float mul, DamageSource src) {
        return false;
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {
    }

    @Override
    public boolean removeWhenFarAway(double dist) {
        return !hasCargo();
    }

    @Override
    public boolean requiresCustomPersistence() {
        return hasCargo() || super.requiresCustomPersistence();
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(6, 3, 6);
    }

    @Override
    public boolean isPushable() {
        return !hasCargo() && super.isPushable();
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 256 * 256;
    }

    @Override
    @Nullable
    protected SoundEvent getAmbientSound() {
        return state() == DRINK ? null : SoundEvents.PHANTOM_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource src) {
        return SoundEvents.PHANTOM_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.PHANTOM_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return 0.45F + (random.nextFloat() - 0.5F) * 0.1F;
    }

    @Override
    protected float getSoundVolume() {
        return 2.2F;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 240;
    }

    @Override
    public SoundSource getSoundSource() {
        return SoundSource.HOSTILE;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putByte("HState", (byte) state());
        if (home != null) t.put("Home", NbtUtils.writeBlockPos(home));
        t.putInt("NestI", nestI);
        t.putInt("NestJ", nestJ);
        t.putDouble("HomeAng", homeAng);
        t.putBoolean("ToCenter", toCenter);
        t.putInt("Toxin", toxin);
        t.putInt("StateLen", stateLen);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        toCenter = t.getBoolean("ToCenter");
        if (t.contains("Home")) home = NbtUtils.readBlockPos(t.getCompound("Home"));
        nestI = t.contains("NestI") ? t.getInt("NestI") : -1;
        nestJ = t.getInt("NestJ");
        homeAng = t.contains("HomeAng") ? t.getDouble("HomeAng") : Double.NaN;
        toxin = t.contains("Toxin") ? t.getInt("Toxin") : TOXIN_MAX;
        stateLen = t.contains("StateLen") ? t.getInt("StateLen") : 400;
        int s = t.getByte("HState");
        if (s == PERCH) {
            setState(PERCH);
        } else if (s == TO_LAKE || s == DOWNED) {
            setState(s);
            if (s == DOWNED) setNoGravity(false);
        } else {
            setState(FLY);
            returning = true;
        }
    }

    @Override
    public void tick() {
        super.tick();
        boolean air = wantsAirSize();
        if (air != airSized) {
            airSized = air;
            refreshDimensions();
        }
        // 毒を溜めた鳥は、くちばしから毒がしたたる（湖へ向かう鳥は毒が尽きているので、したたらない）
        if (level().isClientSide && state() != DRINK && state() != TO_LAKE && state() != DOWNED && action() != ACT_BREATH && random.nextInt(14) == 0) {
            Vec3 m = mouthPos();
            level().addParticle(TOXIN, m.x, m.y - 0.2, m.z, 0, -0.02, 0);
        }
    }
}
