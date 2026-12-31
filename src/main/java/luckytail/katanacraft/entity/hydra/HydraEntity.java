package luckytail.katanacraft.entity.hydra;

import luckytail.katanacraft.meikai.MeikaiLake;
import luckytail.katanacraft.meikai.MeikaiLayout;
import luckytail.katanacraft.meikai.MeikaiTravel;
import luckytail.katanacraft.soul.KatanaTrait;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ヒュドラ。冥界第一層、中心の浮かぶ貯水池（毒の湖）の門番。
 * <ul>
 *   <li>海竜の体（足はなく、巨大な櫂のようなひれ・とても長い尾と背びれ）に、9本の首。</li>
 *   <li>首ごとに体力がある（頭に当てると、その首が削れる）。首を落とすと本体の体力が大きく減る。</li>
 *   <li>落とした首はしばらくすると2本になって生え変わる（最大18本）。生えると本体の体力が少し戻る。
 *       火（火属性・燃える攻撃）や魂（魂縛りの刀・冥糸）で落とすと、傷口が焼けて再生が遅れる。</li>
 *   <li>首が多いほど攻撃が強く、速くなる。本体を斬っても、少しずつ回復する。</li>
 *   <li>攻撃: 首の叩きつけ（叩きつけた首は少しの間、地面に伏せる＝斬る好機）・噛みつき・毒の塊を吐く・
 *       高圧の毒液ビーム（何本かの首で湖の水を汲み、別の首から放つ）・イルカのように跳ねて島を飛び越える。</li>
 * </ul>
 * 首の形は HydraRig が計算する（当たり判定と見た目で同じ）。
 */
public class HydraEntity extends Monster implements GeoEntity {
    public static final int ACT_SWIM = 0, ACT_DIVE = 1, ACT_LEAP = 2, ACT_CLOSE = 3, ACT_DOWN = 4, ACT_TAIL = 5, ACT_ORB = 6;
    /** 頭上の水球: 溜め → 極太の水流で薙ぎ払う → 戻る */
    public static final int ORB_CHARGE = 70, ORB_FIRE = 90, ORB_END = ORB_CHARGE + ORB_FIRE + 20;
    /** 近接の間: 叩きつけの最短間隔・必ず叩きつける回数、竜巻・迫撃砲の間隔 */
    public static final int SLAM_GAP = 170, SLAMS_PER_CLOSE = 3, TORNADO_GAP = 520, MORTAR_GAP = 560;
    /** 着地の衝撃波: 広がる速さ・最大半径 */
    public static final double SHOCK_SPEED = 1.3, SHOCK_MAX = 24;
    /** 尾の薙ぎ払い: 溜め → 振る → 戻る */
    public static final int TAIL_CHARGE = 100, TAIL_SWEEP = 14, TAIL_END = TAIL_CHARGE + TAIL_SWEEP + 18;
    /** 振る何 tick 前に鳥が逃げ出すか */
    public static final int BIRD_FLEE_BEFORE = 20;   // 溜め開始から4秒
    public static final int DOWN_TIME = 220, BOUNCES_TO_DOWN = 3;
    public static final int START_HEADS = 9, MAX_HEADS = HydraRig.SLOTS;
    public static final float MAX_HP = 1000F, HEAD_HP = 60F, CUT_DAMAGE = 80F, REGROW_HEAL = CUT_DAMAGE / 2;   // 2本生えれば、落とされた分だけ戻る
    /** 生え直すまで: 普通に切られた時 30秒 / 焼かれた時 45秒 */
    private static final int REGROW_DELAY = 600, BURNT_DELAY = 900;
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.6F, 0.15F, 0.85F), 2.2F);

    /** 首・体の動き（クライアントへ） */
    private static final EntityDataAccessor<CompoundTag> DATA_STATE = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.COMPOUND_TAG);
    /** 見ている相手（エンティティ番号） */
    private static final EntityDataAccessor<Integer> DATA_LOOK = SynchedEntityData.defineId(HydraEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    public final HydraHead[] heads = new HydraHead[HydraRig.SLOTS];
    private final HydraHeadPart[] parts = new HydraHeadPart[HydraRig.SLOTS];
    private final ServerBossEvent bossEvent = new ServerBossEvent(Component.translatable("entity.katanacraft.hydra"), BossEvent.BossBarColor.PURPLE,
            BossEvent.BossBarOverlay.NOTCHED_10);

    // 体の動き
    public int action = ACT_SWIM;
    public long actionT0;
    private Vec3 leapFrom = Vec3.ZERO, leapTo = Vec3.ZERO;
    private double leapHeight = 30, prepY;
    private int leapTime = 64, prepTime = 24;
    private boolean leapClose, inWaterNow = true;
    // 戦いの段階（遠くから撃つ・目の前で叩く）の始まりと長さ
    private long phaseT0;
    private int farLen = 160, closeLen = 360;
    private final Set<Integer> leapHit = new HashSet<>();
    // 戦いの場（冥界では湖の真ん中・水面）
    private double centerX, centerZ;
    /** 水面の高さ（宝箱を置く所を探すのにも使う: HydraChest） */
    double surfaceY = MeikaiLayout.RES_WATER + 0.9;
    private double rMin = 70, rMax = 150;
    private double orbitAng = Double.NaN;
    // 攻撃
    private int attackCd = 80, beamCd = 60, idleTicks;
    private long lastBodyHurt;
    // 間欠泉に首を弾き返された回数（3回でダウン）
    private int bounces;
    private float tailYaw0;
    /** 遠くの湖へ着水したら、この時刻に尾を振って大波を起こす（0 = なし） */
    private long pendingTail;
    // 近接の間の攻撃の管理
    private int closeSlams, slamCd, tornadoCd, mortarCd;
    private long tornadoAt;
    /** ダウンから起き上がっている途中 */
    private boolean rising;
    // 着地の衝撃波
    private long shockT0 = -1;
    private Vec3 shockC = Vec3.ZERO;
    private final Set<Integer> shockHit = new HashSet<>();
    /** 頭上の水球の薙ぎ払い: 始まりと終わりに狙う所（クライアントにも送る） */
    public Vec3 orbA = Vec3.ZERO, orbB = Vec3.ZERO;
    /** 大波が陸に運んできた大岩（着地の衝撃で吹き飛ぶ） */
    private final List<double[]> boulders = new ArrayList<>();
    private final List<HydraGeyser> geysers = new ArrayList<>();
    private boolean dirty = true;

    public HydraEntity(EntityType<? extends HydraEntity> type, Level level) {
        super(type, level);
        for (int k = 0; k < HydraRig.SLOTS; k++) {
            heads[k] = new HydraHead();
            parts[k] = new HydraHeadPart(this, k);
        }
        for (int k = 0; k < START_HEADS; k++) {
            heads[k].mode = HydraHead.IDLE;
            heads[k].hp = HEAD_HP;
        }
        this.noPhysics = true;
        this.farLen = 120;
        setNoGravity(true);
        this.xpReward = 600;
        setPersistenceRequired();
        // 部位の番号は本体の次から（エンダードラゴンと同じ）
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, MAX_HP)
                .add(Attributes.ARMOR, 10.0)
                .add(Attributes.ARMOR_TOUGHNESS, 4.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 96.0)
                .add(Attributes.ATTACK_DAMAGE, 14.0);
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public PartEntity<?>[] getParts() {
        return parts;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DATA_STATE, new CompoundTag());
        entityData.define(DATA_LOOK, -1);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // 動きは HydraModel が HydraRig から手続きで作る
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    @Override
    public MobType getMobType() {
        return MobType.WATER;
    }

    // ---------------------------------------------------------------- 状態の同期

    private CompoundTag stateTag() {
        CompoundTag t = new CompoundTag();
        ListTag l = new ListTag();
        for (HydraHead h : heads) l.add(h.save());
        t.put("h", l);
        t.putByte("a", (byte) action);
        t.putLong("at", actionT0);
        if (action == ACT_LEAP) {
            t.putDouble("fx", leapFrom.x);
            t.putDouble("fy", leapFrom.y);
            t.putDouble("fz", leapFrom.z);
            t.putDouble("tx", leapTo.x);
            t.putDouble("ty", leapTo.y);
            t.putDouble("tz", leapTo.z);
            t.putDouble("lh", leapHeight);
            t.putInt("lt", leapTime);
        }
        if (action == ACT_ORB) {
            t.putDouble("ax", orbA.x);
            t.putDouble("ay", orbA.y);
            t.putDouble("az", orbA.z);
            t.putDouble("bx", orbB.x);
            t.putDouble("by", orbB.y);
            t.putDouble("bz", orbB.z);
        }
        return t;
    }

    private void readState(CompoundTag t) {
        ListTag l = t.getList("h", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(l.size(), heads.length); i++) heads[i].load(l.getCompound(i));
        action = t.getByte("a");
        actionT0 = t.getLong("at");
        if (t.contains("fx")) {
            leapFrom = new Vec3(t.getDouble("fx"), t.getDouble("fy"), t.getDouble("fz"));
            leapTo = new Vec3(t.getDouble("tx"), t.getDouble("ty"), t.getDouble("tz"));
            leapHeight = t.getDouble("lh");
            leapTime = t.getInt("lt");
        }
        if (t.contains("ax")) {
            orbA = new Vec3(t.getDouble("ax"), t.getDouble("ay"), t.getDouble("az"));
            orbB = new Vec3(t.getDouble("bx"), t.getDouble("by"), t.getDouble("bz"));
        }
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == DATA_STATE && level().isClientSide) readState(entityData.get(DATA_STATE));
    }

    private void sync() {
        dirty = true;
    }

    /** 見ている相手（クライアントでも使える） */
    @Nullable
    public Entity lookTarget() {
        int id = entityData.get(DATA_LOOK);
        return id < 0 ? null : level().getEntity(id);
    }

    // ---------------------------------------------------------------- 首の数・強さ

    /** 生きている首（生えかけを含む）の数 */
    public int headCount() {
        int n = 0;
        for (HydraHead h : heads) if (h.counts()) n++;
        return n;
    }

    /** 首が多いほど強い（攻撃力の倍率） */
    private float power() {
        return 1F + 0.05F * (headCount() - START_HEADS);
    }

    public boolean headTargetable(int slot) {
        return isAlive() && heads[slot].targetable(level().getGameTime());
    }

    /** 体の前上がりの角度（ラジアン）。跳ねている時だけ傾く */
    public float bodyPitch(float partial) {
        return -Mth.lerp(partial, xRotO, getXRot()) * Mth.DEG_TO_RAD;
    }

    /** 首 k の今の姿（ワールド座標で使う時は HydraRig.toWorld） */
    public HydraRig.Pose headPose(int k, double time, Vec3 pos, float yaw, float pitch) {
        Entity look = lookTarget();
        return HydraRig.head(k, heads[k], time, pos, yaw, pitch, look != null ? look.getEyePosition() : null, tuck(time));
    }

    /** 跳ねる前・跳ねている間は首をすくめる */
    public float tuck(double time) {
        if (action == ACT_LEAP) return 1F;
        if (action == ACT_DIVE) return (float) Mth.clamp((time - actionT0) / 10.0, 0, 1);
        if (action == ACT_SWIM || action == ACT_CLOSE) return (float) Mth.clamp(1 - (time - actionT0) / 16.0, 0, 1) * (actionT0 > 0 ? 1 : 0);
        return 0F;
    }

    private Vec3 worldOf(Vec3 local) {
        return HydraRig.toWorld(local, position(), yBodyRot);
    }

    // ---------------------------------------------------------------- 毎 tick

    @Override
    public void tick() {
        super.tick();
        // 跳んでいる間は、クライアントでも同じ放物線をたどる（サーバーからの位置を待つとカクつく）
        if (level().isClientSide && action == ACT_LEAP && leapTime > 0) {
            Vec3 p = leapPos(level().getGameTime() - actionT0);
            setPos(p.x, p.y, p.z);
        }
        // 頭の当たり判定を首の先へ
        double now = level().getGameTime();
        float pitch = bodyPitch(1F);
        for (int k = 0; k < parts.length; k++) {
            HydraHeadPart part = parts[k];
            // 前の位置（xo と xOld の両方）を今の位置にそろえてから動かす。
            // 部位はゲームが自動では動かさないので、ここで揃えないと F3+B の枠などが古い位置との間を行き来して見える
            part.setOldPosAndRot();
            Vec3 to;
            if (!heads[k].targetable(level().getGameTime())) {
                to = new Vec3(getX(), getY() - 30, getZ());
            } else {
                HydraRig.Pose p = headPose(k, now, position(), yBodyRot, pitch);
                Vec3 c = worldOf(p.center());
                to = new Vec3(c.x, c.y - 1.1, c.z);
            }
            // 隠れていた所から急に現れる・大きく跳ぶ時は、前の位置も合わせる（遠くから飛んでくるように見えない）
            if (part.position().distanceToSqr(to) > 16 * 16) {
                part.setPos(to.x, to.y, to.z);
                part.setOldPosAndRot();
            } else {
                part.setPos(to.x, to.y, to.z);
            }
        }
        if (level().isClientSide) clientFx();
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide || isDeadOrDying()) return;
        ServerLevel sl = (ServerLevel) level();
        long now = sl.getGameTime();
        Player target = pickTarget();
        entityData.set(DATA_LOOK, target != null ? target.getId() : -1);
        updateBossBar();
        tickHeads(sl, now, target);
        tickBody(sl, now, target);
        tickShock(sl, now);
        if (tornadoAt > 0 && now >= tornadoAt) {
            tornadoAt = 0;
            if (target != null) spawnTornadoes(sl, target);
        }
        if (target != null) {
            idleTicks = 0;
            if ((action == ACT_SWIM || action == ACT_CLOSE) && pendingTail == 0 && sl.getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL) director(sl, now, target);
        } else if (++idleTicks > 600) {
            resetFight();
        }
        // 本体は少しずつ再生する
        // 持続回復はごくわずか（しばらく攻撃されていない時、2秒に1）
        if (now - lastBodyHurt > 100 && tickCount % 40 == 0 && getHealth() < getMaxHealth()) heal(1F);
        if (dirty) {
            entityData.set(DATA_STATE, stateTag());
            dirty = false;
        }
    }

    @Nullable
    private Player pickTarget() {
        // 湖（島を含む）の中にいる者は、どれだけ離れても見失わない。今の相手を優先する
        int cur = entityData.get(DATA_LOOK);
        Player best = null;
        double bd = Double.MAX_VALUE;
        for (Player p : level().players()) {
            if (p.isCreative() || p.isSpectator() || !p.isAlive()) continue;
            double d = p.distanceToSqr(this);
            double cr = Math.sqrt((p.getX() - centerX) * (p.getX() - centerX) + (p.getZ() - centerZ) * (p.getZ() - centerZ));
            boolean inArena = cr < rMax + 30 && Math.abs(p.getY() - surfaceY) < 90;
            if (!inArena && d > 96 * 96) continue;
            if (p.getId() == cur) d *= 0.25;
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    private void updateBossBar() {
        bossEvent.setProgress(getHealth() / getMaxHealth());
        bossEvent.setName(Component.translatable("entity.katanacraft.hydra.bar", headCount()));
        if (tickCount % 20 != 0) return;
        Set<ServerPlayer> want = new HashSet<>();
        for (Player p : level().players()) if (p instanceof ServerPlayer sp && p.distanceToSqr(this) < 128 * 128) want.add(sp);
        for (ServerPlayer sp : new ArrayList<>(bossEvent.getPlayers())) if (!want.contains(sp)) bossEvent.removePlayer(sp);
        for (ServerPlayer sp : want) bossEvent.addPlayer(sp);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer p) {
        super.stopSeenByPlayer(p);
        bossEvent.removePlayer(p);
    }

    /** 誰もいなくなったら、首も体力も元に戻る */
    private void resetFight() {
        if (getHealth() >= getMaxHealth() && headCount() == START_HEADS) return;
        setHealth(getMaxHealth());
        bounces = 0;
        pendingTail = 0;
        tornadoAt = 0;
        shockT0 = -1;
        for (int k = 0; k < heads.length; k++) {
            heads[k].mode = k < START_HEADS ? HydraHead.IDLE : HydraHead.NONE;
            heads[k].hp = HEAD_HP;
            heads[k].burnt = false;
        }
        sync();
    }

    // ---------------------------------------------------------------- 体（泳ぐ・寄せる・跳ねる）

    /**
     * 戦いの流れ:
     * 遠く（湖の中）から毒液ビーム・毒の塊 → しばらくすると、イルカのように跳ねて相手の目の前へ降りる
     * → 目の前で首の叩きつけ・噛みつき → 長引くと、島を飛び越えて遠くの湖へ戻り、またビーム。
     */
    private void tickBody(ServerLevel sl, long now, @Nullable Player target) {
        double e = now - actionT0;
        double pe = now - phaseT0;
        if (action == ACT_SWIM) {
            double rx = getX() - centerX, rz = getZ() - centerZ;
            double r = Math.sqrt(rx * rx + rz * rz);
            double ang = Math.atan2(rz, rx);
            if (Double.isNaN(orbitAng)) orbitAng = ang;
            double wantR, wantAng;
            if (target != null) {
                double px = target.getX() - centerX, pz = target.getZ() - centerZ;
                double pr = Math.sqrt(px * px + pz * pz);
                wantAng = Math.atan2(pz, px);
                // 遠くから撃つ間合い
                wantR = Mth.clamp(pr + 45, rMin, rMax);
            } else {
                orbitAng += 0.0015;
                wantAng = orbitAng;
                wantR = (rMin + rMax) / 2;
            }
            double da = Mth.wrapDegrees((wantAng - ang) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
            double step = Mth.clamp(da, -0.32 / Math.max(r, 1), 0.32 / Math.max(r, 1));
            double nr = r + Mth.clamp(wantR - r, -0.18, 0.18);
            double na = ang + step;
            double ny = surfaceY - HydraRig.WATER_REL + Math.sin(now * 0.05) * 0.15;
            setPos(centerX + Math.cos(na) * nr, ny, centerZ + Math.sin(na) * nr);
            face(target != null ? target.position() : new Vec3(centerX, ny, centerZ), 2.2F);
            setXRot(Mth.approach(getXRot(), 0F, 2F));
            // 離れて着水した: 尾を振って大波を起こす
            if (pendingTail > 0 && now >= pendingTail && noHeadBusy()) {
                pendingTail = 0;
                if (target != null) startTail(sl, now, target);
            }
            // しばらく撃ったら、目の前へ跳んでくる
            else if (target != null && pendingTail == 0 && pe > farLen && noHeadBusy()) startLeap(now, target, true);
        } else if (action == ACT_CLOSE) {
            // 目の前: その場で首を振るう。離れたら這って寄る
            if (target != null) {
                Vec3 to = target.position().subtract(position());
                double d = to.horizontalDistance();
                if (d > 16 && d < 40) {
                    Vec3 step = new Vec3(to.x, 0, to.z).normalize().scale(0.09);
                    double nx = getX() + step.x, nz = getZ() + step.z;
                    setPos(nx, restYAt(nx, nz), nz);
                }
                face(target.position(), 2.5F);
                if (noHeadBusy() && (pe > closeLen || d > 46)) {
                    // 長引いた: 島を飛び越えて遠くへ（離れすぎたら、また目の前へ）
                    startLeap(now, target, d > 46);
                }
            } else if (pe > 200) {
                startLeapHome(now);
            }
            setXRot(Mth.approach(getXRot(), 0F, 2F));
        } else if (action == ACT_DOWN) {
            // ダウン: 首がすべて地面にだらりと伸びる。起き上がると吼えて戦いに戻る
            setXRot(Mth.approach(getXRot(), rising ? -6F : 4F, rising ? 0.6F : 1F));
            if (!rising && tickCount % 30 == 0) playSound(SoundEvents.RAVAGER_STUNNED, 3F, 0.5F);
            if (e >= DOWN_TIME && !rising) {
                // 起き上がる: 首をもがかせて持ち上げ、吼える
                rising = true;
                int n = 0;
                for (HydraHead h : heads) if (h.mode == HydraHead.DOWN) h.set(HydraHead.RISE, now + (n++ % 5) * 3, null);
                playSound(SoundEvents.RAVAGER_STUNNED, 4F, 0.4F);
                sync();
            }
            if (rising && e == DOWN_TIME + 26) playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_ROAR.get(), 5F, 0.5F);
            if (rising && e >= DOWN_TIME + HydraHead.RISE_TIME + 16) {
                // 起き上がったら、すぐにイルカジャンプで島を飛び越えて距離をとる
                rising = false;
                for (HydraHead h : heads) if (h.mode == HydraHead.DOWN || h.mode == HydraHead.RISE) h.set(HydraHead.IDLE, now, null);
                if (target != null) startLeap(now, target, false);
                else startLeapHome(now);
            }
        } else if (action == ACT_TAIL) {
            tickTail(sl, now, e, target);
        } else if (action == ACT_ORB) {
            tickOrb(sl, now, e, target);
        } else if (action == ACT_DIVE) {
            // 跳ぶ前: 水の中なら潜り、陸ならかがむ
            double depth = inWaterNow ? 5.0 : 1.0;
            double y = prepY - depth * Math.min(1, e / prepTime);
            setPos(getX(), y, getZ());
            setXRot(Mth.approach(getXRot(), inWaterNow ? 12F : -8F, 1.5F));
            if (e == 2) playSound(inWaterNow ? SoundEvents.GENERIC_SPLASH : SoundEvents.RAVAGER_STEP, 4F, 0.5F);
            if (e >= prepTime) {
                action = ACT_LEAP;
                actionT0 = now;
                leapFrom = position();
                leapHit.clear();
                sync();
                playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_LEAP.get(), 5F, 0.4F);
                if (inWaterNow) sl.sendParticles(ParticleTypes.SPLASH, getX(), surfaceY, getZ(), 200, 4, 0.5, 4, 0.5);
                else sl.sendParticles(ParticleTypes.CLOUD, getX(), getY(), getZ(), 40, 3, 0.3, 3, 0.1);
            }
        } else if (action == ACT_LEAP) {
            double s = Math.min(1, e / leapTime);
            Vec3 p = leapPos(e);
            Vec3 prev = position();
            setPos(p.x, p.y, p.z);
            Vec3 v = p.subtract(prev);
            float yaw = (float) (Mth.atan2(leapTo.z - leapFrom.z, leapTo.x - leapFrom.x) * Mth.RAD_TO_DEG) - 90F;
            setYRot(Mth.approachDegrees(getYRot(), yaw, 8F));
            float pitchDeg = (float) (-Mth.atan2(v.y, Math.max(0.05, v.horizontalDistance())) * Mth.RAD_TO_DEG);
            setXRot(Mth.clamp(pitchDeg, -60F, 60F));
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(2.5))) {
                if (le == this || !leapHit.add(le.getId())) continue;
                le.hurt(damageSources().mobAttack(this), 12F * power());
                le.knockback(2.0, getX() - le.getX(), getZ() - le.getZ());
            }
            if (s >= 1) land(sl, now, target);
        }
        // 泳いでいる時は、尾のあたりに航跡
        if (action == ACT_SWIM && tickCount % 4 == 0) {
            Vec3 tail = worldOf(new Vec3(0, HydraRig.WATER_REL, 8));
            sl.sendParticles(ParticleTypes.SPLASH, tail.x, surfaceY, tail.z, 6, 2, 0.1, 2, 0.1);
        }
    }

    /** 跳んでいる途中の位置（サーバーとクライアントで同じ式） */
    private Vec3 leapPos(double e) {
        double s = Mth.clamp(e / leapTime, 0, 1);
        return leapFrom.add(leapTo.subtract(leapFrom).scale(s)).add(0, 4 * leapHeight * s * (1 - s), 0);
    }

    /** 跳んでいる間は、サーバーからの位置で引き戻さない（向きだけ受け取る） */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
        if (level().isClientSide && action == ACT_LEAP) {
            setYRot(yRot);
            setXRot(xRot);
            return;
        }
        super.lerpTo(x, y, z, yRot, xRot, steps, teleport);
    }

    private void face(Vec3 p, float speed) {
        float yaw = (float) (Mth.atan2(p.z - getZ(), p.x - getX()) * Mth.RAD_TO_DEG) - 90F;
        setYRot(Mth.approachDegrees(getYRot(), yaw, speed));
    }

    /** 叩きつけ・ビームの途中の首がないか（跳ぶのは首が落ち着いてから） */
    private boolean noHeadBusy() {
        for (HydraHead h : heads) {
            if (h.mode == HydraHead.SLAM || h.mode == HydraHead.BEAM || h.mode == HydraHead.BITE || h.mode == HydraHead.ROAR
                    || h.mode == HydraHead.BELLOW || h.mode == HydraHead.SHAKE || h.mode == HydraHead.MORTAR) return false;
        }
        return true;
    }

    /** その場所でヒュドラの体を置く高さ: 陸なら地面に腹ばい、水なら半ば沈める */
    private double restYAt(double x, double z) {
        net.minecraft.core.BlockPos.MutableBlockPos m = new net.minecraft.core.BlockPos.MutableBlockPos(Mth.floor(x), (int) surfaceY + 14, Mth.floor(z));
        for (int i = 0; i < 40; i++) {
            net.minecraft.world.level.block.state.BlockState st = level().getBlockState(m);
            if (!st.getFluidState().isEmpty()) return surfaceY - HydraRig.WATER_REL;
            if (!st.isAir() && !st.canBeReplaced()) return m.getY() + 1.0 - 0.4;
            m.move(0, -1, 0);
        }
        return surfaceY - HydraRig.WATER_REL;
    }

    private boolean waterAt(double x, double z) {
        return restYAt(x, z) <= surfaceY - HydraRig.WATER_REL + 0.01;
    }

    /**
     * 跳ねる。toPlayer なら相手の目の前（相手の手前 9 ブロック）へ、そうでなければ島を越えて向こうの湖へ。
     */
    private void startLeap(long now, Player target, boolean toPlayer) {
        if (toPlayer) {
            // 遠くからの攻撃は終わり: ぶら下がっている人は、フレースヴェルグに振り落とされる
            for (luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity b : level().getEntitiesOfClass(
                    luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity.class, getBoundingBox().inflate(200, 120, 200))) {
                b.kickOff();
            }
        }
        Vec3 dest;
        if (toPlayer) {
            Vec3 from = new Vec3(getX(), 0, getZ());
            Vec3 tp = new Vec3(target.getX(), 0, target.getZ());
            Vec3 dir = tp.subtract(from);
            dir = dir.lengthSqr() < 1e-3 ? new Vec3(1, 0, 0) : dir.normalize();
            Vec3 b = tp.subtract(dir.scale(9));
            // 岸の水に落ちそうなら、陸に乗るまで少し相手の方へ寄せる
            for (int i = 0; i < 4 && waterAt(b.x, b.z); i++) b = b.add(dir.scale(1.5));
            dest = new Vec3(b.x, restYAt(b.x, b.z), b.z);
            leapHeight = 16;
            leapTime = 42;
        } else if ((dest = overPlayer(target)) != null) {
            // 相手の頭上を飛び越えて、向こう側の湖へ
            double dist = Math.sqrt((dest.x - getX()) * (dest.x - getX()) + (dest.z - getZ()) * (dest.z - getZ()));
            leapHeight = Math.max(30, target.getY() - getY() + 22);
            leapTime = (int) Mth.clamp(dist * 0.75, 60, 110);
        } else {
            double pa = Math.atan2(target.getZ() - centerZ, target.getX() - centerX);
            double to = pa + Math.PI + (random.nextDouble() - 0.5) * 0.7;
            double r = Mth.clamp(rMax * 0.75, rMin, rMax);
            double x = centerX + Math.cos(to) * r, z = centerZ + Math.sin(to) * r;
            dest = new Vec3(x, restYAt(x, z), z);
            leapHeight = 30;
            leapTime = 66;
        }
        beginLeap(now, dest, toPlayer);
    }

    /**
     * 自分から相手への向きのまま、相手を越えた先の湖（着水できる所）。見つからなければ null。
     */
    @Nullable
    private Vec3 overPlayer(Player target) {
        Vec3 d = new Vec3(target.getX() - getX(), 0, target.getZ() - getZ());
        if (d.lengthSqr() < 1) d = new Vec3(target.getX() - centerX, 0, target.getZ() - centerZ);
        if (d.lengthSqr() < 1e-3) return null;
        d = d.normalize();
        for (int i = 8; i < 260; i += 4) {
            double x = target.getX() + d.x * i, z = target.getZ() + d.z * i;
            double r = Math.sqrt((x - centerX) * (x - centerX) + (z - centerZ) * (z - centerZ));
            if (r > rMax) return null;
            if (waterAt(x, z)) {
                // 岸から少し沖へ
                x += d.x * 18;
                z += d.z * 18;
                double r2 = Math.sqrt((x - centerX) * (x - centerX) + (z - centerZ) * (z - centerZ));
                if (r2 > rMax || !waterAt(x, z)) {
                    x -= d.x * 12;
                    z -= d.z * 12;
                }
                return new Vec3(x, restYAt(x, z), z);
            }
        }
        return null;
    }

    /** 誰もいない: 湖へ戻る */
    private void startLeapHome(long now) {
        double a = random.nextDouble() * Math.PI * 2;
        double r = (rMin + rMax) / 2;
        double x = centerX + Math.cos(a) * r, z = centerZ + Math.sin(a) * r;
        beginLeap(now, new Vec3(x, restYAt(x, z), z), false);
        leapHeight = 20;
        leapTime = 54;
    }

    private void beginLeap(long now, Vec3 dest, boolean close) {
        leapTo = dest;
        leapClose = close;
        inWaterNow = waterAt(getX(), getZ());
        prepY = getY();
        prepTime = inWaterNow ? 24 : 14;
        action = ACT_DIVE;
        actionT0 = now;
        for (HydraHead h : heads) if (h.alive() && h.mode != HydraHead.IDLE) h.set(HydraHead.IDLE, now, null);
        sync();
        playSound(SoundEvents.ENDER_DRAGON_GROWL, 5F, 0.5F);
    }

    /** 着地・着水: 大波と衝撃。目の前へ降りたら、吼えて叩きつけの間合いに */
    private void land(ServerLevel sl, long now, @Nullable Player target) {
        boolean water = waterAt(getX(), getZ());
        setPos(getX(), restYAt(getX(), getZ()), getZ());
        action = leapClose ? ACT_CLOSE : ACT_SWIM;
        actionT0 = now;
        phaseT0 = now;
        orbitAng = Double.NaN;
        if (leapClose) {
            closeLen = 680 + random.nextInt(160);
            closeSlams = 0;
            slamCd = 60;
            tornadoCd = 160 + random.nextInt(120);
            mortarCd = 220 + random.nextInt(160);
            attackCd = HydraHead.BELLOW_TIME + 12;
        } else {
            farLen = 200 + random.nextInt(120);
            attackCd = 30;
        }
        playSound(SoundEvents.GENERIC_EXPLODE, 4F, 0.5F);
        if (water) {
            playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 5F, 0.5F);
            sl.sendParticles(ParticleTypes.SPLASH, getX(), surfaceY + 0.5, getZ(), 400, 7, 1, 7, 0.8);
            sl.sendParticles(HydraVenomBall.VENOM, getX(), surfaceY + 1, getZ(), 80, 7, 1, 7, 0);
        } else {
            net.minecraft.world.level.block.state.BlockState bs = level().getBlockState(net.minecraft.core.BlockPos.containing(getX(), getY() - 0.5, getZ()));
            if (!bs.isAir()) sl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, bs), getX(), getY() + 0.5, getZ(), 300, 6, 0.5, 6, 0.4);
            sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 1, getZ(), 6, 4, 0.5, 4, 0);
        }
        sl.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 1.5, getZ(), 60, 6, 1, 6, 0.15);
        if (leapClose) {
            // 体当たり: 着地点に直接いた者は弾け飛ぶ
            shockHit.clear();
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(2, 4, 2))) {
                if (le == this || le instanceof HydraEntity) continue;
                if (le.position().subtract(position()).horizontalDistance() > 7) continue;
                le.hurt(damageSources().mobAttack(this), 18F * power());
                Vec3 out = new Vec3(le.getX() - getX(), 0, le.getZ() - getZ());
                out = out.lengthSqr() < 1e-3 ? new Vec3(1, 0, 0) : out.normalize();
                le.setDeltaMovement(out.scale(2.6).add(0, 1.0, 0));
                le.hurtMarked = true;
                shockHit.add(le.getId());
            }
            // 地を走る衝撃波（跳べばかわせる）
            shockT0 = now;
            shockC = position();
            playSound(SoundEvents.WARDEN_SONIC_BOOM, 3F, 0.5F);
            // 長く吼えて、陸の広い範囲に間欠泉を噴き上げる
            int n = 0;
            for (int k = 0; k < heads.length; k++) {
                if (heads[k].alive()) heads[k].set(HydraHead.BELLOW, now + 4 + (n++ % 4), null);
            }
            playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_ROAR.get(), 6F, 0.45F);
            if (target != null) spawnGeysersWide(sl, target);
        } else {
            for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(8, 5, 8))) {
                if (le == this) continue;
                double d = le.distanceTo(this);
                le.hurt(damageSources().mobAttack(this), (float) (14F * power() * Mth.clamp(1.3 - d / 10, 0.3, 1)));
                le.knockback(1.8, getX() - le.getX(), getZ() - le.getZ());
                if (water) le.addEffect(new MobEffectInstance(MobEffects.POISON, 120, 1), this);
            }
            int n = 0;
            for (int k = 0; k < heads.length; k++) {
                if (heads[k].mode == HydraHead.IDLE && random.nextFloat() < 0.6F) heads[k].set(HydraHead.ROAR, now + (n++) * 2, null);
            }
            playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_ROAR.get(), 5F, 0.45F);
        }
        // 島を飛び越えて離れたら、着水してすぐ尾を振って大波
        pendingTail = !leapClose && target != null ? now + 30 : 0;
        sync();
    }

    // ---------------------------------------------------------------- 間欠泉

    private void spawnGeysers(ServerLevel sl, Player target) {
        geysers.removeIf(g -> !g.isAlive());
        int count = 4 + (headCount() >= 13 ? 1 : 0);
        double a0 = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < count; i++) {
            // 古いものから消す（多くて8本）
            if (geysers.size() >= 8) geysers.remove(0).discard();
            double a = a0 + i * Math.PI * 2 / count + (random.nextDouble() - 0.5) * 0.6;
            double r = i == 0 ? 0 : 5 + random.nextDouble() * 5;   // 1本は足もとに
            Vec3 g = groundAt(target.position().add(Math.cos(a) * r, 2, Math.sin(a) * r));
            if (waterAt(g.x, g.z)) continue;
            HydraGeyser gy = new HydraGeyser(luckytail.katanacraft.registry.ModEntities.HYDRA_GEYSER.get(), sl);
            gy.moveTo(g.x, g.y - 1.0, g.z, 0, 0);
            gy.setDamage(7F * power());
            sl.addFreshEntity(gy);
            geysers.add(gy);
        }
        playSound(SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, 4F, 0.4F);
    }

    /** 咆哮の3秒の間に、陸の広い範囲でばらばらに間欠泉が噴き出す */
    private void spawnGeysersWide(ServerLevel sl, Player target) {
        geysers.removeIf(g -> !g.isAlive());
        int want = 11 + Math.min(5, headCount() / 3);
        List<Vec3> placed = new ArrayList<>();
        for (int tries = 0; tries < want * 10 && placed.size() < want; tries++) {
            // 最初の1回だけ足もとを試す（置けなければ、ほかの所から探す）
            double r = tries == 0 ? 0 : 4 + Math.sqrt(random.nextDouble()) * 26;
            double a = random.nextDouble() * Math.PI * 2;
            // 地面の高さは真上から調べる（相手が空中にいても、地面に出る）
            Vec3 g = landAt(target.getX() + Math.cos(a) * r, target.getZ() + Math.sin(a) * r);
            if (g == null) continue;
            if (g.subtract(position()).horizontalDistance() < 6.5) continue;   // 自分の体の下には出さない
            boolean near = false;
            for (Vec3 q : placed) if (q.distanceToSqr(g) < 5.5 * 5.5) near = true;
            if (near) continue;
            placed.add(g);
        }
        for (int i = 0; i < placed.size(); i++) {
            // 古いものから消す
            if (geysers.size() >= 20) geysers.remove(0).discard();
            Vec3 g = placed.get(i);
            HydraGeyser gy = new HydraGeyser(luckytail.katanacraft.registry.ModEntities.HYDRA_GEYSER.get(), sl);
            gy.moveTo(g.x, g.y - 1.0, g.z, 0, 0);
            gy.setDamage(7F * power());
            sl.addFreshEntity(gy);
            // 咆哮（約3秒）の間にばらばらに噴き出す。足もとのは少し遅らせる
            gy.setDelay(i == 0 ? 10 : random.nextInt(HydraHead.BELLOW_TIME - HydraGeyser.WARN_TIME + 4));
            geysers.add(gy);
        }
        playSound(SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, 5F, 0.4F);
    }

    /** 着地の衝撃波: 地を這って広がる。地面に立っている者に当たる（跳べばかわせる） */
    private void tickShock(ServerLevel sl, long now) {
        if (shockT0 < 0) return;
        double e = now - shockT0;
        double R = 4 + e * SHOCK_SPEED;
        if (R > SHOCK_MAX) {
            shockT0 = -1;
            return;
        }
        int pts = (int) (R * 2.2);
        for (int i = 0; i < pts; i++) {
            double a = i * Math.PI * 2 / pts + e * 0.1;
            double x = shockC.x + Math.cos(a) * R, z = shockC.z + Math.sin(a) * R;
            int y = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
            net.minecraft.world.level.block.state.BlockState bs = level().getBlockState(new net.minecraft.core.BlockPos(Mth.floor(x), y - 1, Mth.floor(z)));
            if (!bs.isAir() && bs.getFluidState().isEmpty()) {
                sl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, bs), x, y + 0.2, z, 3, 0.3, 0.1, 0.3, 0.15);
            }
            if (i % 3 == 0) sl.sendParticles(ParticleTypes.CLOUD, x, y + 0.3, z, 1, 0.2, 0.05, 0.2, 0.02);
        }
        for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new AABB(shockC, shockC).inflate(R + 2, 6, R + 2))) {
            if (le == this || le instanceof HydraEntity || shockHit.contains(le.getId())) continue;
            double d = le.position().subtract(shockC).horizontalDistance();
            if (Math.abs(d - R) > 1.6) continue;
            if (!le.onGround()) continue;        // 跳んでいればかわせる
            shockHit.add(le.getId());
            le.hurt(damageSources().mobAttack(this), 9F * power());
            Vec3 out = new Vec3(le.getX() - shockC.x, 0, le.getZ() - shockC.z);
            out = out.lengthSqr() < 1e-3 ? new Vec3(1, 0, 0) : out.normalize();
            le.setDeltaMovement(out.scale(1.3).add(0, 0.55, 0));
            le.hurtMarked = true;
        }
    }

    /**
     * いま撃っている（撃とうとしている）ビームの線 {始まり, 終わり}。
     * 人をぶら下げたフレースヴェルグが、これを見てよける。
     */
    public List<Vec3[]> dangerBeams() {
        long now = level().getGameTime();
        if (dangerAt == now) return danger;
        dangerAt = now;
        danger.clear();
        float pitch = getXRot();
        for (int k = 0; k < heads.length; k++) {
            HydraHead h = heads[k];
            if (h.mode != HydraHead.BEAM) continue;
            long e = now - h.t0;
            if (e < HydraHead.BEAM_CHARGE - 14 || e > HydraHead.BEAM_END) continue;
            Vec3 m = worldOf(headPose(k, now, position(), yBodyRot, pitch).mouth());
            Vec3 dir = h.target().subtract(m);
            if (dir.lengthSqr() < 1e-4) continue;
            danger.add(new Vec3[]{m, m.add(dir.normalize().scale(80))});
        }
        if (action == ACT_ORB) {
            double e = now - actionT0;
            if (e >= ORB_CHARGE - 16 && e < ORB_CHARGE + ORB_FIRE) {
                Vec3 o = worldOf(HydraRig.ORB_LOCAL);
                // 今の狙いと、少し先の狙い（薙ぎ払う先へ逃げないように）
                for (double ahead : new double[]{0, 10, 20}) {
                    Vec3 d = orbAim(Math.max(e, ORB_CHARGE) + ahead).subtract(o);
                    danger.add(new Vec3[]{o, o.add(d.normalize().scale(150))});
                }
            }
        }
        return danger;
    }

    private long dangerAt = -1;
    private final List<Vec3[]> danger = new ArrayList<>();

    /** 大波が運んできた大岩を覚える */
    public void addBoulder(Vec3 base, double rad, double height) {
        boulders.add(new double[]{base.x, base.y, base.z, rad, height});
        while (boulders.size() > 40) boulders.remove(0);
    }

    /** 着地の衝撃で、近くの大岩を吹き飛ばす（いくつかの岩塊が飛んでいき、残りは砕ける） */
    private void blowBoulders(ServerLevel sl, Vec3 c, double range) {
        java.util.Iterator<double[]> it = boulders.iterator();
        net.minecraft.core.BlockPos.MutableBlockPos m = new net.minecraft.core.BlockPos.MutableBlockPos();
        while (it.hasNext()) {
            double[] b = it.next();
            double dx = b[0] - c.x, dz = b[2] - c.z;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > range + b[3]) continue;
            it.remove();
            Vec3 out = d < 1e-3 ? new Vec3(1, 0, 0) : new Vec3(dx / d, 0, dz / d);
            int R = (int) Math.ceil(b[3] * 1.5) + 1, thrown = 0;
            for (int y = (int) b[1] - 1; y <= (int) (b[1] + b[4]) + 1; y++) {
                for (int x = -R; x <= R; x++) {
                    for (int z = -R; z <= R; z++) {
                        m.set(Mth.floor(b[0]) + x, y, Mth.floor(b[2]) + z);
                        net.minecraft.world.level.block.state.BlockState st = level().getBlockState(m);
                        if (!luckytail.katanacraft.meikai.MeikaiWatersFeature.boulderBlock(st)) continue;
                        if (thrown < 10 && random.nextInt(5) == 0) {
                            net.minecraft.world.entity.item.FallingBlockEntity fb = net.minecraft.world.entity.item.FallingBlockEntity.fall(level(), m.immutable(), st);
                            fb.dropItem = false;
                            fb.setDeltaMovement(out.scale(0.8 + random.nextDouble() * 0.7).add((random.nextDouble() - 0.5) * 0.4, 0.6 + random.nextDouble() * 0.5, (random.nextDouble() - 0.5) * 0.4));
                            fb.hurtMarked = true;
                            thrown++;
                        } else {
                            level().setBlock(m, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                        }
                    }
                }
            }
            sl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.DEEPSLATE.defaultBlockState()),
                    b[0], b[1] + b[4] * 0.5, b[2], 200, b[3], b[4] * 0.4, b[3], 0.3);
            sl.sendParticles(ParticleTypes.EXPLOSION, b[0], b[1] + b[4] * 0.4, b[2], 3, b[3] * 0.5, b[4] * 0.3, b[3] * 0.5, 0);
            level().playSound(null, b[0], b[1], b[2], SoundEvents.DEEPSLATE_BREAK, net.minecraft.sounds.SoundSource.BLOCKS, 3F, 0.5F);
            level().playSound(null, b[0], b[1], b[2], SoundEvents.GENERIC_EXPLODE, net.minecraft.sounds.SoundSource.BLOCKS, 2F, 0.7F);
        }
    }

    /** 首を振って吼え、3本の竜巻をばらばらの向きから呼ぶ（陸を横切って飛んでくる） */
    private void spawnTornadoes(ServerLevel sl, Player target) {
        double a0 = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < 3; i++) {
            double a = a0 + i * Math.PI * 2 / 3 + (random.nextDouble() - 0.5) * 1.0;
            double r = 36 + random.nextDouble() * 14;
            double x = target.getX() + Math.cos(a) * r, z = target.getZ() + Math.sin(a) * r;
            Vec3 start = groundAt(new Vec3(x, target.getY() + 8, z));
            // 相手の方へ（少しずらして）
            double ang = Math.atan2(target.getZ() - z, target.getX() - x) + (random.nextDouble() - 0.5) * 0.35;
            float yaw = (float) (ang * Mth.RAD_TO_DEG) - 90F;
            int life = (int) ((r + 30) / HydraTornado.SPEED);
            HydraTornado t = new HydraTornado(luckytail.katanacraft.registry.ModEntities.HYDRA_TORNADO.get(), sl);
            t.setup(new Vec3(start.x, start.y - 1, start.z), yaw, life, 3F * power());
            sl.addFreshEntity(t);
            sl.sendParticles(ParticleTypes.CLOUD, start.x, start.y + 2, start.z, 40, 1.5, 3, 1.5, 0.1);
        }
        playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_TORNADO.get(), 4F, 0.6F);
    }

    /** 迫撃砲: 首の口から毒の弾頭を撃ち上げる（1本の首から3発） */
    private void fireMortar(ServerLevel sl, int k, int shot, float pitch, Player target) {
        Vec3 m = worldOf(headPose(k, level().getGameTime(), position(), yBodyRot, pitch).mouth());
        int flight = 42 + random.nextInt(16);
        // 1発目と3発目は相手めがけて（弾ける）、2発目はまわりにばらける
        double spread = shot == 1 ? 4.5 : 0.8;
        Vec3 lead = target.getDeltaMovement().multiply(1, 0, 1).scale(flight * 0.5);
        Vec3 aim = target.position().add(lead).add(random.nextGaussian() * spread, 0, random.nextGaussian() * spread);
        aim = groundAt(aim.add(0, 3, 0)).subtract(0, 1, 0);
        if (shot != 1) aim = aim.add(0, target.getBbHeight() * 0.5, 0);
        HydraMortar b = new HydraMortar(luckytail.katanacraft.registry.ModEntities.HYDRA_MORTAR.get(), sl);
        b.launch(this, m, aim, flight, 8F * power());
        sl.addFreshEntity(b);
        sl.sendParticles(HydraVenomBall.VENOM, m.x, m.y, m.z, 8, 0.3, 0.3, 0.3, 0);
        playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_MORTAR.get(), 2F, 0.5F + random.nextFloat() * 0.2F);
    }

    // ---------------------------------------------------------------- 頭上の水球

    private void startOrb(ServerLevel sl, long now, Player target) {
        action = ACT_ORB;
        actionT0 = now;
        Vec3 o = worldOf(HydraRig.ORB_LOCAL);
        Vec3 to = target.position().subtract(o);
        Vec3 side = new Vec3(-to.z, 0, to.x).normalize();
        double w = Math.max(18, to.horizontalDistance() * 0.55);
        Vec3 tp = groundAt(target.position().add(0, 2, 0)).subtract(0, 1, 0);
        // 右から左へ薙ぎ払う
        orbA = tp.add(side.scale(w));
        orbB = tp.subtract(side.scale(w));
        int n = 0;
        for (HydraHead h : heads) {
            if (!h.alive()) continue;
            if (n++ < Math.max(4, headCount() * 2 / 3)) h.set(HydraHead.ORB, now + n, null);
            else if (h.mode != HydraHead.IDLE) h.set(HydraHead.IDLE, now, null);
        }
        playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_ORB_CHARGE.get(), 5F, 0.35F);
        sync();
    }

    /** 水流の狙い（クライアントも同じ式） */
    public Vec3 orbAim(double e) {
        double s = Mth.clamp((e - ORB_CHARGE) / ORB_FIRE, 0, 1);
        s = s * s * (3 - 2 * s);
        return orbA.add(orbB.subtract(orbA).scale(s));
    }

    private void tickOrb(ServerLevel sl, long now, double e, @Nullable Player target) {
        setPos(getX(), surfaceY - HydraRig.WATER_REL + Math.sin(now * 0.05) * 0.15, getZ());
        Vec3 o = worldOf(HydraRig.ORB_LOCAL);
        if (e < ORB_CHARGE && e % 3 == 0) {
            // 湖から水を吸い上げる
            sl.sendParticles(ParticleTypes.SPLASH, o.x, o.y, o.z, 20, 3, 3, 3, 0.2);
            sl.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, getX(), surfaceY, getZ(), 20, 6, 0.2, 6, 0.3);
            if (e % 12 == 0) playSound(SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 4F, 0.4F);
        }
        if (e == ORB_CHARGE) {
            playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_ORB_FIRE.get(), 5F, 0.4F);
        }
        if (e >= ORB_CHARGE && e < ORB_CHARGE + ORB_FIRE) {
            Vec3 aim = orbAim(e);
            Vec3 dir = aim.subtract(o).normalize();
            Vec3 far = o.add(dir.scale(140));
            BlockHitResult bh = level().clip(new ClipContext(o, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            Vec3 end = bh.getType() == HitResult.Type.MISS ? far : bh.getLocation();
            if (e % 4 == 0) {
                for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new AABB(o, end).inflate(3.5))) {
                    if (le instanceof HydraEntity) continue;
                    Vec3 c = le.position().add(0, le.getBbHeight() * 0.5, 0);
                    Vec3 ab = end.subtract(o);
                    double t = Mth.clamp(c.subtract(o).dot(ab) / ab.lengthSqr(), 0, 1);
                    if (o.add(ab.scale(t)).distanceTo(c) > 3.2) continue;
                    le.hurt(damageSources().mobAttack(this), 10F * power());
                    le.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 1), this);
                    le.setDeltaMovement(le.getDeltaMovement().add(dir.x * 0.6, 0.3, dir.z * 0.6));
                    le.hurtMarked = true;
                }
            }
            sl.sendParticles(ParticleTypes.SPLASH, end.x, end.y + 0.5, end.z, 30, 2, 0.6, 2, 0.6);
            sl.sendParticles(HydraVenomBall.VENOM, end.x, end.y + 0.5, end.z, 6, 1.5, 0.5, 1.5, 0);
            if (e % 5 == 0) level().playSound(null, end.x, end.y, end.z, SoundEvents.GENERIC_SPLASH, net.minecraft.sounds.SoundSource.HOSTILE, 4F, 0.5F);
        }
        if (e >= ORB_END) {
            for (HydraHead h : heads) if (h.mode == HydraHead.ORB) h.set(HydraHead.IDLE, now, null);
            // 撃ち終わったら、すぐに目の前へ跳んでくる
            action = ACT_SWIM;
            actionT0 = now - 20;
            phaseT0 = now - farLen + 50;
            orbitAng = Double.NaN;
            attackCd = 60;
            sync();
        }
    }

    /** 叩きつけた所に止まった間欠泉があれば、噴き上がって首を弾き返す */
    private boolean geyserBounce(ServerLevel sl, int k, Vec3 c, long now) {
        HydraGeyser hit = null;
        for (HydraGeyser g : level().getEntitiesOfClass(HydraGeyser.class, new AABB(c, c).inflate(HydraHead.SLAM_RADIUS + HydraGeyser.RADIUS, 7, HydraHead.SLAM_RADIUS + HydraGeyser.RADIUS))) {
            if (g.dormant()) {
                hit = g;
                break;
            }
        }
        if (hit == null) return false;
        hit.erupt();
        HydraHead h = heads[k];
        h.hp = Math.max(1F, h.hp - 15F);
        h.hit = now;
        h.set(HydraHead.ROAR, now, null);
        playSound(SoundEvents.ENDER_DRAGON_HURT, 4F, 0.5F);
        sl.sendParticles(ParticleTypes.SPLASH, c.x, c.y + 2, c.z, 160, 1.5, 3, 1.5, 0.8);
        sl.sendParticles(HydraVenomBall.VENOM, c.x, c.y + 2, c.z, 40, 1, 3, 1, 0);
        bounces++;
        if (bounces >= BOUNCES_TO_DOWN) goDown(sl, now);
        sync();
        return true;
    }

    /** ダウン: 首がすべて地面に伸び、近づけば斬れる */
    private void goDown(ServerLevel sl, long now) {
        bounces = 0;
        rising = false;
        action = ACT_DOWN;
        actionT0 = now;
        for (int k = 0; k < heads.length; k++) {
            HydraHead h = heads[k];
            if (h.alive()) h.set(HydraHead.DOWN, now + k % 4, null);
        }
        playSound(SoundEvents.ENDER_DRAGON_HURT, 3F, 0.5F);
        for (Player p : level().players()) {
            if (p.distanceToSqr(this) < 96 * 96) p.displayClientMessage(Component.translatable("message.katanacraft.hydra_down"), true);
        }
        sync();
    }

    // ---------------------------------------------------------------- 尾の薙ぎ払い（大波）

    private void startTail(ServerLevel sl, long now, Player target) {
        action = ACT_TAIL;
        actionT0 = now;
        tailYaw0 = (float) (Mth.atan2(target.getZ() - getZ(), target.getX() - getX()) * Mth.RAD_TO_DEG) - 90F;
        for (HydraHead h : heads) if (h.alive() && h.mode != HydraHead.IDLE && h.mode != HydraHead.DOWN) h.set(HydraHead.IDLE, now, null);
        playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_TAIL_CHARGE.get(), 4F, 0.4F);
        playSound(SoundEvents.RAVAGER_ROAR, 5F, 0.4F);
        // 近くのフレースヴェルグは上空へ逃げる
        for (Player p : level().players()) {
            if (p.distanceToSqr(this) < 200 * 200) p.displayClientMessage(Component.translatable("message.katanacraft.hydra_tail"), true);
        }
        sync();
    }

    /**
     * 尾の先の向き（体の正面からの角度・度。正 = 右）。180 = 真後ろ。
     * 溜めで右後ろへ巻き込み（180→110）、振る時に右から体の前を通って左へ大きく薙ぐ（110→−100）、
     * そのあと同じ道を戻る（−100→180）。
     */
    public static float tailSwing(double e) {
        if (e < TAIL_CHARGE) {
            double s = e / TAIL_CHARGE;
            return (float) (180 - 70 * (1 - (1 - s) * (1 - s)));
        }
        if (e < TAIL_CHARGE + TAIL_SWEEP) {
            double s = (e - TAIL_CHARGE) / TAIL_SWEEP;
            s = s * s * (3 - 2 * s);
            return (float) (110 - 210 * s);
        }
        double s = Math.min(1, (e - TAIL_CHARGE - TAIL_SWEEP) / (double) (TAIL_END - TAIL_CHARGE - TAIL_SWEEP));
        s = s * s * (3 - 2 * s);
        return (float) (-100 + 280 * s);
    }

    private void tickTail(ServerLevel sl, long now, double e, @Nullable Player target) {
        // 体は尾と逆に少しひねる（溜めで右を向き、振り抜くと左へ）
        float twist = e < TAIL_CHARGE ? (float) (-22 * e / TAIL_CHARGE)
                : e < TAIL_CHARGE + TAIL_SWEEP ? (float) (-22 + 40 * (e - TAIL_CHARGE) / TAIL_SWEEP) : (float) (18 * (1 - Math.min(1, (e - TAIL_CHARGE - TAIL_SWEEP) / 18.0)));
        setYRot(tailYaw0 + twist);
        yBodyRot = getYRot();
        setXRot(Mth.approach(getXRot(), e < TAIL_CHARGE ? -6F : 0F, 1F));
        if (e < TAIL_CHARGE && e % 2 == 0) {
            // 体の周りで水が渦を巻く（溜めるほど大きく速く）
            double k = e / (double) TAIL_CHARGE;
            for (int i = 0; i < 3; i++) {
                double a = e * (0.12 + 0.25 * k) + i * Math.PI * 2 / 3;
                double r = 7 + 5 * k;
                Vec3 q = position().add(Math.cos(a) * r, 0.6 + i * 0.8 + k * 2, Math.sin(a) * r);
                sl.sendParticles(ParticleTypes.SPLASH, q.x, q.y, q.z, 8, 0.6, 0.4, 0.6, 0.2);
                sl.sendParticles(ParticleTypes.CLOUD, q.x, q.y + 0.5, q.z, 1, 0.3, 0.2, 0.3, 0.02);
            }
        }
        if (e < TAIL_CHARGE && e % 6 == 0) {
            // 溜め: 尾の周りに水が巻き上がる
            Vec3 tp = worldOf(new Vec3(0, 1.5, 10));
            sl.sendParticles(ParticleTypes.SPLASH, tp.x, tp.y, tp.z, 30, 3, 1, 3, 0.3);
            sl.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, tp.x, tp.y, tp.z, 10, 2, 0.5, 2, 0.1);
            playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 3F, 0.5F);
        }
        if (e == TAIL_CHARGE - BIRD_FLEE_BEFORE) {
            // 溜めの終わりごろ、フレースヴェルグが上空へ飛び出す（それまでにつかまれば一緒に逃げられる）
            Set<luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity> birds = new HashSet<>();
            birds.addAll(level().getEntitiesOfClass(luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity.class, getBoundingBox().inflate(120, 80, 120)));
            if (target != null) birds.addAll(level().getEntitiesOfClass(luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity.class, target.getBoundingBox().inflate(120, 80, 120)));
            for (luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity b : birds) b.flee();
        }
        if (e == TAIL_CHARGE) playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 5F, 0.3F);
        if (e > TAIL_CHARGE && e < TAIL_CHARGE + TAIL_SWEEP) {
            // 尾が通る所: 近くにいると打たれる
            float a = (getYRot() + tailSwing(e)) * Mth.DEG_TO_RAD;
            Vec3 dir = new Vec3(-Mth.sin(a), 0, Mth.cos(a));
            for (int i = 6; i <= 18; i += 4) {
                Vec3 p = position().add(dir.scale(i));
                sl.sendParticles(ParticleTypes.SPLASH, p.x, p.y + 1, p.z, 15, 1.5, 0.8, 1.5, 0.5);
                for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new AABB(p, p).inflate(2.5, 2.5, 2.5))) {
                    if (le == this || !leapHit.add(le.getId())) continue;
                    le.hurt(damageSources().mobAttack(this), 12F * power());
                    le.knockback(2.2, getX() - le.getX(), getZ() - le.getZ());
                }
            }
        }
        if (e == TAIL_CHARGE + TAIL_SWEEP / 2) {
            leapHit.clear();
            // 大波（竜巻）: 相手の方へ島を横切る
            float yaw = tailYaw0;
            float yr = yaw * Mth.DEG_TO_RAD;
            Vec3 fwd = new Vec3(-Mth.sin(yr), 0, Mth.cos(yr));
            Vec3 start = position().add(fwd.scale(8));
            double y = restYAt(start.x, start.z) + 0.4;
            // 相手を越えて、島の向こう側まで届く長さ
            double dist = target != null ? Math.sqrt(target.distanceToSqr(start.x, target.getY(), start.z)) : 80;
            int life = (int) Mth.clamp((dist + 50) / HydraWave.SPEED, 120, 420);
            HydraWave w = new HydraWave(luckytail.katanacraft.registry.ModEntities.HYDRA_WAVE.get(), sl);
            w.setup(new Vec3(start.x, y, start.z), yaw, 10F * power(), life);
            w.owner = this;
            sl.addFreshEntity(w);
            playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_WAVE.get(), 5F, 0.4F);
            playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 5F, 0.4F);
        }
        if (e >= TAIL_END) {
            // 波を送ったら、遠くからビーム（流れ着いた岩の陰に隠れられる）
            leapHit.clear();
            if (target != null && headCount() >= 3 && random.nextBoolean()) {
                startOrb(sl, now, target);
                return;
            }
            action = ACT_SWIM;
            actionT0 = now - 20;
            phaseT0 = now;
            orbitAng = Double.NaN;
            farLen = 220 + random.nextInt(120);
            attackCd = 40;
            beamCd = 0;
            sync();
        }
    }

    // ---------------------------------------------------------------- 攻撃の割り振り

    private void director(ServerLevel sl, long now, Player target) {
        beamCd--;
        slamCd--;
        tornadoCd--;
        mortarCd--;
        if (--attackCd > 0) return;
        int n = headCount();
        List<Integer> idle = new ArrayList<>();
        for (int k = 0; k < heads.length; k++) if (heads[k].mode == HydraHead.IDLE) idle.add(k);
        if (idle.isEmpty()) return;
        Vec3 front = worldOf(new Vec3(0, 2, -6));
        double reach = front.distanceTo(target.position());
        boolean los = hasLineOfSight(target);
        boolean close = action == ACT_CLOSE;
        List<Integer> pool = new ArrayList<>();
        boolean forceSlam = false;
        if (close) {
            // 噛みつき（多い）・叩きつけ（少ない。ただし近接の間に必ず3回）・竜巻・迫撃砲（少ない）
            long left = closeLen - (now - phaseT0);
            boolean slamOk = slamCd <= 0 && reach < 30;
            forceSlam = slamOk && closeSlams < SLAMS_PER_CLOSE && left < (SLAMS_PER_CLOSE - closeSlams) * (SLAM_GAP + 20L) + 40;
            if (reach < 18) for (int i = 0; i < 7; i++) pool.add(1);      // 噛みつき
            if (slamOk) for (int i = 0; i < 2; i++) pool.add(0);          // 叩きつけ
            if (tornadoCd <= 0 && idle.size() >= 3) pool.add(4);           // 竜巻
            if (mortarCd <= 0 && idle.size() >= 3) pool.add(5);            // 迫撃砲
            pool.add(3);                                                  // 毒の塊
        } else {
            if (los && beamCd <= 0 && waterAt(getX(), getZ())) for (int i = 0; i < 4; i++) pool.add(2);   // ビーム
            for (int i = 0; i < 2; i++) pool.add(3);
        }
        if (pool.isEmpty()) return;
        int pick = forceSlam ? 0 : pool.get(random.nextInt(pool.size()));
        Vec3 tp = target.position();
        switch (pick) {
            case 0 -> {
                // 叩きつけは1本ずつ、間をあけて
                for (int k : nearest(idle, tp, 1)) {
                    Vec3 aim = tp.add(target.getDeltaMovement().scale(8)).add(0, 1.0, 0);
                    heads[k].set(HydraHead.SLAM, now, groundAt(aim));
                }
                closeSlams++;
                slamCd = SLAM_GAP;
                playSound(SoundEvents.RAVAGER_ROAR, 4F, 0.6F);
            }
            case 4 -> {
                // 何本かの首を横に振りながら吼えて、竜巻を呼ぶ
                java.util.Collections.shuffle(idle, new java.util.Random(random.nextLong()));
                int c = Math.min(idle.size(), 3 + n / 5);
                for (int i = 0; i < c; i++) heads[idle.get(i)].set(HydraHead.SHAKE, now + i * 3, null);
                tornadoAt = now + HydraHead.SHAKE_SUMMON;
                tornadoCd = TORNADO_GAP;
                playSound(SoundEvents.ENDER_DRAGON_GROWL, 5F, 0.6F);
            }
            case 5 -> {
                // すべての首を空へ掲げ、毒の弾頭を撃ち上げる
                int i = 0;
                for (int k : idle) heads[k].set(HydraHead.MORTAR, now + (i++ % 5) * 2, null);
                mortarCd = MORTAR_GAP;
                playSound(SoundEvents.ENDER_DRAGON_GROWL, 5F, 0.8F);
            }
            case 1 -> {
                for (int k : nearest(idle, tp, 1 + n / 12)) heads[k].set(HydraHead.BITE, now + random.nextInt(8), target.getEyePosition().subtract(0, 0.5, 0));
            }
            case 2 -> {
                int shooters = 1 + n / 7, drinkers = 2 + n / 8;
                java.util.Collections.shuffle(idle, new java.util.Random(random.nextLong()));
                int used = 0;
                for (int k : idle) {
                    if (used < shooters) heads[k].set(HydraHead.BEAM, now + used * 10, target.position().add(0, target.getBbHeight() * 0.5, 0));
                    else if (used < shooters + drinkers) heads[k].set(HydraHead.DRINK, now, null);
                    else break;
                    used++;
                }
                beamCd = 160;
                playSound(SoundEvents.ELDER_GUARDIAN_CURSE, 3F, 0.5F);
            }
            case 3 -> {
                int c = 2 + n / 5;
                java.util.Collections.shuffle(idle, new java.util.Random(random.nextLong()));
                for (int i = 0; i < Math.min(c, idle.size()); i++) heads[idle.get(i)].set(HydraHead.SPIT, now + i * 6, target.position());
            }
            default -> {
            }
        }
        sync();
        double base = close ? 82 : 95;
        attackCd = (int) Math.max(20, base * Math.pow((double) START_HEADS / Math.max(1, n), 0.7));
    }

    private List<Integer> nearest(List<Integer> idle, Vec3 tp, int count) {
        List<Integer> out = new ArrayList<>(idle);
        double now = level().getGameTime();
        out.sort(java.util.Comparator.comparingDouble(k -> worldOf(HydraRig.restHead(k, now, 0)).distanceToSqr(tp)));
        return out.subList(0, Math.min(count, out.size()));
    }

    /** その下の地面（頭を叩きつける所） */
    /** (x,z) の陸の地面のすぐ上（groundAt と同じく +1）。水・何もない所なら null */
    @Nullable
    private Vec3 landAt(double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        int top = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        if (top <= level().getMinBuildHeight() + 1) return null;
        net.minecraft.core.BlockPos below = new net.minecraft.core.BlockPos(bx, top - 1, bz);
        if (!level().getFluidState(below).isEmpty()) return null;
        return new Vec3(x, top + 1.0, z);
    }

    private Vec3 groundAt(Vec3 p) {
        BlockHitResult h = level().clip(new ClipContext(p.add(0, 3, 0), p.add(0, -12, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
        Vec3 g = h.getType() == HitResult.Type.MISS ? p : h.getLocation();
        return g.add(0, 1.0, 0);
    }

    // ---------------------------------------------------------------- 首ごとの動き

    private void tickHeads(ServerLevel sl, long now, @Nullable Player target) {
        float pitch = bodyPitch(1F);
        float pw = power();
        boolean anyBeam = false;
        for (int k = 0; k < heads.length; k++) {
            HydraHead h = heads[k];
            // 首の再生はいつでも（ダウン中・跳ねている間・尾を振っている間も）進む
            if (h.mode == HydraHead.DEAD && now >= h.regrowAt) {
                regrow(k, now);
                continue;
            }
            long e = now - h.t0;
            if (e < 0) continue;
            switch (h.mode) {
                case HydraHead.SLAM -> {
                    // 狙っている間は、地面の予告がプレイヤーを追う。ぴたりと止まったら溜めて振り下ろす
                    if (e < HydraHead.SLAM_LOCK && target != null) {
                        Vec3 t = slamSpot(target);
                        h.tx = t.x;
                        h.ty = t.y;
                        h.tz = t.z;
                        if (e % 2 == 0) sync();
                    }
                    if (e == HydraHead.SLAM_LOCK) {
                        playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_SLAM_LOCK.get(), 2.5F, 1.4F);
                        sync();
                    }
                    if (e == HydraHead.SLAM_SWING) playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 4F, 0.4F);
                    if (e == HydraHead.SLAM_STRIKE) slamHit(sl, k, pw, pitch);
                    if (e >= HydraHead.SLAM_END) h.set(HydraHead.IDLE, now, null);
                }
                case HydraHead.BITE -> {
                    if (e == HydraHead.BITE_AT) {
                        Vec3 m = worldOf(headPose(k, now, position(), yBodyRot, pitch).mouth());
                        for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new AABB(m, m).inflate(2.4))) {
                            if (le == this) continue;
                            le.hurt(damageSources().mobAttack(this), 12F * pw);
                            le.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 1), this);
                        }
                        playSound(SoundEvents.EVOKER_FANGS_ATTACK, 2F, 0.5F);
                    }
                    if (e >= HydraHead.BITE_END) h.set(HydraHead.IDLE, now, null);
                }
                case HydraHead.SPIT -> {
                    if (e == HydraHead.SPIT_AT) spit(sl, k, pw, pitch, target);
                    if (e >= HydraHead.SPIT_END) h.set(HydraHead.IDLE, now, null);
                }
                case HydraHead.BEAM -> {
                    anyBeam = true;
                    if (e >= HydraHead.BEAM_CHARGE && e < HydraHead.BEAM_END) beamTick(sl, k, e, pw, pitch, target);
                    if (e == 2) playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_BEAM_CHARGE.get(), 3F, 0.9F + random.nextFloat() * 0.2F);
                    if (e == HydraHead.BEAM_CHARGE) playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_BEAM_FIRE.get(), 4F, 0.4F);
                    if (e >= HydraHead.BEAM_END + 16) h.set(HydraHead.IDLE, now, null);
                }
                case HydraHead.DRINK -> {
                    if (e % 18 == 4) playSound(SoundEvents.GENERIC_DRINK, 1.2F, 0.35F);
                }
                case HydraHead.DYING -> {
                    if (e >= HydraHead.DYING_HEAD && (e - HydraHead.DYING_HEAD) % HydraHead.DYING_STEP == 0) {
                        // 首の節が1つ爆ぜる
                        HydraRig.Pose p = headPose(k, now, position(), yBodyRot, pitch);
                        Vec3[] pts = HydraRig.neckPoints(p.base, p.pos, p.dir);
                        int idx = Mth.clamp(p.segVisible, 1, HydraRig.SEGS - 1);
                        Vec3 c = worldOf(e == HydraHead.DYING_HEAD ? p.center() : pts[idx].add(pts[Math.min(idx + 1, HydraRig.SEGS)]).scale(0.5));
                        level().playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.4F, 1.1F + random.nextFloat() * 0.3F);
                    }
                    if (e >= HydraHead.DYING_TIME) {
                        h.mode = HydraHead.DEAD;
                        if (h.regrowAt < now) h.regrowAt = now + REGROW_DELAY;
                        sync();
                    }
                }
                case HydraHead.DOWN -> {
                    // 首が地面に落ちる
                    if (e == 17) playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_HEAD_FALL.get(), 3.5F, 0.85F + random.nextFloat() * 0.3F);
                }
                case HydraHead.BELLOW -> {
                    if (e % 20 == 4 && k % 3 == 0) playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_GROWL.get(), 3F, 0.5F + random.nextFloat() * 0.2F);
                    if (e >= HydraHead.BELLOW_TIME) h.set(HydraHead.IDLE, now, null);
                }
                case HydraHead.SHAKE -> {
                    if (e % 14 == 2) playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_GROWL.get(), 2.5F, 0.6F + random.nextFloat() * 0.3F);
                    if (e >= HydraHead.SHAKE_TIME) h.set(HydraHead.IDLE, now, null);
                }
                case HydraHead.MORTAR -> {
                    long f = e - HydraHead.MORTAR_FIRE0;
                    if (target != null && f >= 0 && f % HydraHead.MORTAR_GAP == 0 && f / HydraHead.MORTAR_GAP < HydraHead.MORTAR_SHOTS) {
                        fireMortar(sl, k, (int) (f / HydraHead.MORTAR_GAP), pitch, target);
                    }
                    if (e >= HydraHead.MORTAR_END) h.set(HydraHead.IDLE, now, null);
                }
                case HydraHead.ROAR -> {
                    if (e == 2) playSound(SoundEvents.ENDER_DRAGON_GROWL, 2.5F, 0.8F + random.nextFloat() * 0.3F);
                    if (e >= HydraHead.ROAR_TIME) h.set(HydraHead.IDLE, now, null);
                }
                case HydraHead.REGROW -> {
                    if (e >= HydraHead.REGROW_TIME) {
                        // ダウン中に生えた首は、そのまま地に伏す
                        h.set(action == ACT_DOWN ? (rising ? HydraHead.RISE : HydraHead.DOWN) : HydraHead.ROAR, now, null);
                        h.hp = HEAD_HP;
                        heal(REGROW_HEAL);
                    }
                }
                default -> {
                }
            }
            if (h.mode != HydraHead.IDLE && e == 0) sync();
        }
        // ビームが終わったら、水を汲んでいた首も戻る
        if (!anyBeam) {
            for (HydraHead h : heads) {
                if (h.mode == HydraHead.DRINK) {
                    h.set(HydraHead.IDLE, now, null);
                    sync();
                }
            }
        }
    }

    /** 叩きつける所（相手の足もとの地面。首が届く所まで） */
    private Vec3 slamSpot(Player target) {
        Vec3 tp = target.position();
        Vec3 d = new Vec3(tp.x - getX(), 0, tp.z - getZ());
        double max = 30;
        if (d.length() > max) tp = new Vec3(getX(), tp.y, getZ()).add(d.normalize().scale(max));
        return groundAt(tp.add(0, 1.0, 0));
    }

    private void slamHit(ServerLevel sl, int k, float pw, float pitch) {
        // 当たるのは予告した所（地面の円）
        Vec3 c = heads[k].target();
        if (geyserBounce(sl, k, c, level().getGameTime())) return;
        for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(HydraHead.SLAM_RADIUS, 3, HydraHead.SLAM_RADIUS))) {
            if (le == this) continue;
            if (le.position().subtract(c).horizontalDistance() > HydraHead.SLAM_RADIUS + le.getBbWidth() * 0.5) continue;
            le.hurt(damageSources().mobAttack(this), 14F * pw);
            le.knockback(1.4, c.x - le.getX(), c.z - le.getZ());
            le.setDeltaMovement(le.getDeltaMovement().add(0, 0.5, 0));
        }
        playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_SLAM_IMPACT.get(), 3F, 0.6F);
        playSound(SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, 2F, 0.5F);
        sl.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 3, 1.5, 0.3, 1.5, 0);
        sl.sendParticles(ParticleTypes.CLOUD, c.x, c.y - 0.5, c.z, 40, 2.5, 0.2, 2.5, 0.15);
        sl.sendParticles(ParticleTypes.SPLASH, c.x, c.y, c.z, 60, 3, 0.3, 3, 0.4);
        // 地面の割れる粒
        net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.containing(c.x, c.y - 1.2, c.z);
        net.minecraft.world.level.block.state.BlockState bs = level().getBlockState(bp);
        if (!bs.isAir()) sl.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, bs), c.x, c.y - 0.8, c.z, 80, 2.5, 0.3, 2.5, 0.2);
    }

    private void spit(ServerLevel sl, int k, float pw, float pitch, @Nullable Player target) {
        HydraHead h = heads[k];
        HydraRig.Pose p = headPose(k, level().getGameTime(), position(), yBodyRot, pitch);
        Vec3 m = worldOf(p.mouth());
        Vec3 aim = target != null ? target.position().add(target.getDeltaMovement().scale(12)) : h.target();
        aim = aim.add(random.nextGaussian() * 1.5, 0, random.nextGaussian() * 1.5);
        HydraVenomBall ball = new HydraVenomBall(level(), this, 7F * pw);
        ball.setPos(m.x, m.y, m.z);
        // 山なりに当てる
        Vec3 d = aim.subtract(m);
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        double speed = Mth.clamp(flat / 22.0, 0.9, 2.4);
        double tFly = flat / speed;
        double vy = (d.y + 0.5 * 0.035 * tFly * tFly) / Math.max(1, tFly);
        ball.setDeltaMovement(d.x / flat * speed, vy, d.z / flat * speed);
        sl.addFreshEntity(ball);
        playSound(SoundEvents.LLAMA_SPIT, 3F, 0.4F);
    }

    /** 高圧の毒液ビーム: 狙いはゆっくり相手を追う（走れば避けられる）。当たると押し流され、毒になる */
    private void beamTick(ServerLevel sl, int k, long e, float pw, float pitch, @Nullable Player target) {
        HydraHead h = heads[k];
        if (target != null) {
            Vec3 want = target.position().add(0, target.getBbHeight() * 0.5, 0);
            Vec3 cur = h.target();
            Vec3 d = want.subtract(cur);
            double len = d.length();
            double sp = 0.42;
            if (len > sp) d = d.scale(sp / len);
            h.tx = cur.x + d.x;
            h.ty = cur.y + d.y;
            h.tz = cur.z + d.z;
            if (e % 3 == 0) sync();
        }
        HydraRig.Pose p = headPose(k, level().getGameTime(), position(), yBodyRot, pitch);
        Vec3 m = worldOf(p.mouth());
        Vec3 dir = h.target().subtract(m).normalize();
        Vec3 far = m.add(dir.scale(72));
        BlockHitResult bh = level().clip(new ClipContext(m, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = bh.getType() == HitResult.Type.MISS ? far : bh.getLocation();
        if (e % 2 == 0) {
            sl.sendParticles(ParticleTypes.SPLASH, end.x, end.y, end.z, 14, 0.8, 0.3, 0.8, 0.3);
            sl.sendParticles(HydraVenomBall.VENOM, end.x, end.y, end.z, 6, 0.8, 0.5, 0.8, 0);
        }
        if (e % 8 == 0) level().playSound(null, end.x, end.y, end.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.5F, 0.5F);
        if (e % 3 != 0) return;
        double L = end.subtract(m).length();
        AABB box = new AABB(m, end).inflate(1.2);
        for (LivingEntity le : level().getEntitiesOfClass(LivingEntity.class, box)) {
            if (le == this) continue;
            Vec3 c = le.position().add(0, le.getBbHeight() * 0.5, 0).subtract(m);
            double along = c.dot(dir);
            if (along < 0 || along > L + 0.5) continue;
            if (c.subtract(dir.scale(along)).length() > 1.0 + le.getBbWidth() * 0.5) continue;
            le.hurt(damageSources().indirectMagic(this, this), 4F * pw);
            le.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 1), this);
            // 高圧で押し流す
            le.setDeltaMovement(le.getDeltaMovement().add(dir.x * 0.5, 0.12, dir.z * 0.5));
            le.hurtMarked = true;
        }
    }

    // ---------------------------------------------------------------- ダメージ

    @Override
    public boolean hurt(DamageSource src, float amount) {
        if (src.getEntity() == this || isInvulnerableTo(src)) return false;
        if (src.is(DamageTypeTags.IS_DROWNING) || src.is(DamageTypeTags.IS_FALL)) return false;
        if (action == ACT_DOWN) amount *= 1.5F;
        boolean r = super.hurt(src, amount);
        if (r) lastBodyHurt = level().getGameTime();
        return r;
    }

    /** 頭に当たった（首 slot の体力を削る。尽きたら首が落ちる） */
    public boolean hurtHead(int slot, DamageSource src, float amount) {
        if (level().isClientSide || !isAlive()) return !level().isClientSide;
        HydraHead h = heads[slot];
        long now = level().getGameTime();
        if (!h.targetable(now)) return false;
        h.hp -= amount;
        h.hit = now;
        sync();
        lastBodyHurt = now;
        Vec3 c = parts[slot].position().add(0, 1.1, 0);
        ServerLevel sl = (ServerLevel) level();
        sl.sendParticles(BLOOD, c.x, c.y, c.z, 10, 0.5, 0.5, 0.5, 0);
        level().playSound(null, c.x, c.y, c.z, SoundEvents.ENDER_DRAGON_HURT, SoundSource.HOSTILE, 1.5F, 1.2F + random.nextFloat() * 0.3F);
        if (h.hp <= 0) cutHead(slot, src);
        return true;
    }

    /** 首を落とす。本体の体力が大きく減り、しばらくすると2本になって生える */
    private void cutHead(int slot, DamageSource src) {
        HydraHead h = heads[slot];
        long now = level().getGameTime();
        boolean burnt = cauterizes(src);
        HydraRig.Pose p = headPose(slot, now, position(), yBodyRot, bodyPitch(1F));
        h.set(HydraHead.DYING, now, worldOf(p.pos));
        h.burnt = burnt;
        h.regrowAt = now + (burnt ? BURNT_DELAY : REGROW_DELAY);
        sync();
        ServerLevel sl = (ServerLevel) level();
        Vec3 c = worldOf(p.center());
        Vec3 stump = worldOf(HydraRig.neckBase(slot, bodyPitch(1F)).add(0, 1.6, 0));
        sl.sendParticles(BLOOD, c.x, c.y, c.z, 80, 1.2, 1.2, 1.2, 0);
        sl.sendParticles(ParticleTypes.DRAGON_BREATH, c.x, c.y, c.z, 40, 1, 1, 1, 0.05);
        sl.sendParticles(BLOOD, stump.x, stump.y, stump.z, 40, 0.6, 0.6, 0.6, 0);
        if (burnt) {
            sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, stump.x, stump.y, stump.z, 30, 0.5, 0.5, 0.5, 0.03);
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, stump.x, stump.y, stump.z, 20, 0.5, 0.5, 0.5, 0.02);
            if (src.getEntity() instanceof Player pl) pl.displayClientMessage(Component.translatable("message.katanacraft.hydra_burnt"), true);
        }
        playSound(SoundEvents.ENDER_DRAGON_GROWL, 5F, 1.3F);
        playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_HEAD_CUT.get(), 3F, 0.5F);
        // 本体の体力が減る
        float hp = getHealth() - CUT_DAMAGE;
        if (hp <= 0) {
            setHealth(0);
            die(src);
        } else {
            setHealth(hp);
        }
    }

    /** 火・魂の攻撃（切り口を焼いて、再生を遅らせる） */
    public static boolean cauterizes(DamageSource src) {
        if (src.is(DamageTypeTags.IS_FIRE)) return true;
        Entity direct = src.getDirectEntity();
        if (direct != null && direct != src.getEntity() && direct.isOnFire()) return true;   // 火矢など
        if (src.getEntity() instanceof LivingEntity le) {
            if (EnchantmentHelper.getFireAspect(le) > 0) return true;
            ItemStack st = le.getMainHandItem();
            if (KatanaTrait.has(st, KatanaTrait.SOUL_BIND)) return true;
            if (st.getItem() instanceof luckytail.katanacraft.item.MeishiItem) return true;
        }
        return false;
    }

    /** 生え変わる: 落ちた首と、もう1本（18本まで） */
    private void regrow(int slot, long now) {
        // 普通に切られた首は2本になって生える。焼かれた（炎・魂）首は1本だけ
        boolean wasBurnt = heads[slot].burnt;
        heads[slot].set(HydraHead.REGROW, now, null);
        heads[slot].burnt = false;
        heads[slot].hp = HEAD_HP;
        int count = 0;
        for (HydraHead h : heads) if (h.mode != HydraHead.NONE) count++;
        if (!wasBurnt && count < MAX_HEADS) {
            for (int k = 0; k < heads.length; k++) {
                if (heads[k].mode == HydraHead.NONE) {
                    heads[k].set(HydraHead.REGROW, now + 6, null);
                    heads[k].hp = HEAD_HP;
                    break;
                }
            }
        }
        sync();
        playSound(SoundEvents.SCULK_SHRIEKER_SHRIEK, 3F, 0.6F);
    }

    // ---------------------------------------------------------------- 倒れる

    @Override
    public void die(DamageSource src) {
        if (isRemoved() || dead) return;
        super.die(src);
        for (HydraGeyser g : geysers) g.discard();
        if (level() instanceof ServerLevel sl) {
            bossEvent.removeAllPlayers();
            playSound(luckytail.katanacraft.registry.ModSounds.HYDRA_DEATH.get(), 6F, 0.6F);
            if (sl.dimension() == MeikaiTravel.MEIKAI) MeikaiLake.onHydraDefeated(sl, this);
        }
    }

    /** 倒れたら、首を垂れて湖へ沈んでいく */
    @Override
    protected void tickDeath() {
        deathTime++;
        setPos(getX(), getY() - 0.06, getZ());
        if (level() instanceof ServerLevel sl && deathTime % 4 == 0) {
            sl.sendParticles(BLOOD, getX(), surfaceY + 1, getZ(), 20, 4, 1, 4, 0);
            sl.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, getX(), surfaceY, getZ(), 20, 4, 0.2, 4, 0.1);
        }
        if (deathTime >= 140 && level() instanceof ServerLevel sl) {
            HydraChest.place(sl, this);
            remove(RemovalReason.KILLED);
        }
    }

    // ---------------------------------------------------------------- 見た目（クライアントの粒）

    private void clientFx() {
        long now = level().getGameTime();
        float pitch = bodyPitch(1F);
        for (int k = 0; k < heads.length; k++) {
            HydraHead h = heads[k];
            long e = now - h.t0;
            if (h.mode == HydraHead.DRINK || (h.mode == HydraHead.BEAM && e < HydraHead.BEAM_CHARGE)) {
                HydraRig.Pose p = headPose(k, now, position(), yBodyRot, pitch);
                Vec3 m = worldOf(p.mouth());
                if (h.mode == HydraHead.DRINK) {
                    level().addParticle(ParticleTypes.SPLASH, m.x + (random.nextDouble() - 0.5), surfaceY + 0.2, m.z + (random.nextDouble() - 0.5), 0, 0.2, 0);
                    level().addParticle(ParticleTypes.BUBBLE, m.x, m.y, m.z, 0, 0.1, 0);
                } else {
                    // 溜め: 口へ毒が集まる
                    for (int i = 0; i < 2; i++) {
                        Vec3 o = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).scale(1.5);
                        level().addParticle(HydraVenomBall.VENOM, m.x + o.x, m.y + o.y, m.z + o.z, -o.x * 0.15, -o.y * 0.15, -o.z * 0.15);
                    }
                }
            } else if (h.mode == HydraHead.DYING && e >= HydraHead.DYING_HEAD && (e - HydraHead.DYING_HEAD) % HydraHead.DYING_STEP == 0) {
                // 頭、そして首の節が、先から1つずつ爆ぜる
                HydraRig.Pose p = headPose(k, now, position(), yBodyRot, pitch);
                Vec3[] pts = HydraRig.neckPoints(p.base, p.pos, p.dir);
                int idx = Mth.clamp(p.segVisible, 1, HydraRig.SEGS - 1);
                Vec3 c = worldOf(e == HydraHead.DYING_HEAD ? p.center() : pts[idx].add(pts[Math.min(idx + 1, HydraRig.SEGS)]).scale(0.5));
                level().addParticle(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 0, 0, 0);
                for (int i = 0; i < 14; i++) {
                    level().addParticle(BLOOD, c.x + random.nextGaussian() * 0.6, c.y + random.nextGaussian() * 0.6, c.z + random.nextGaussian() * 0.6, 0, 0, 0);
                }
                for (int i = 0; i < 6; i++) {
                    level().addParticle(ParticleTypes.POOF, c.x, c.y, c.z, random.nextGaussian() * 0.12, random.nextGaussian() * 0.12, random.nextGaussian() * 0.12);
                }
                if (h.burnt) level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y, c.z, 0, 0.05, 0);
            } else if (h.mode == HydraHead.DEAD) {
                // 切り口（首の付け根の先）
                HydraRig.Pose p = headPose(k, now, position(), yBodyRot, pitch);
                Vec3 tip = worldOf(p.pos.add(p.dir.scale(0.5)));
                Vec3 dw = worldOf(p.pos.add(p.dir)).subtract(worldOf(p.pos)).normalize();
                long since = now - (h.t0 + HydraHead.DYING_TIME);
                if (h.burnt) {
                    // 焼いた切り口: 黒煙が立ちのぼり、火の粉がはぜる
                    int n = since < 200 ? 2 : (random.nextInt(3) == 0 ? 1 : 0);
                    for (int i = 0; i < n; i++) {
                        level().addParticle(ParticleTypes.LARGE_SMOKE, tip.x + random.nextGaussian() * 0.4, tip.y, tip.z + random.nextGaussian() * 0.4,
                                dw.x * 0.04, 0.06 + random.nextDouble() * 0.05, dw.z * 0.04);
                    }
                    if (since < 160 && random.nextInt(3) == 0) {
                        level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, tip.x, tip.y, tip.z, dw.x * 0.02, 0.07, dw.z * 0.02);
                    }
                    if (random.nextInt(6) == 0) level().addParticle(ParticleTypes.LAVA, tip.x, tip.y, tip.z, 0, 0, 0);
                } else if (since < 100) {
                    // 切り口から毒の血が噴き続ける（脈打ちながら、だんだん弱く）
                    double f = 1 - since / 100.0;
                    double beat = 0.6 + 0.4 * Math.max(0, Math.sin(since * 0.6));
                    int n = 1 + (int) (f * beat * 5);
                    for (int i = 0; i < n; i++) {
                        Vec3 v = dw.scale((0.25 + 0.35 * f * beat) * (0.7 + random.nextDouble() * 0.6))
                                .add(random.nextGaussian() * 0.06, 0.08 + random.nextDouble() * 0.08, random.nextGaussian() * 0.06);
                        level().addParticle(luckytail.katanacraft.registry.ModParticles.VENOM_DROP.get(), tip.x, tip.y, tip.z, v.x, v.y, v.z);
                    }
                    if (random.nextInt(2) == 0) level().addParticle(BLOOD, tip.x, tip.y, tip.z, 0, 0.02, 0);
                } else if (random.nextInt(5) == 0) {
                    // そのあとも、ぽたぽた垂れる
                    level().addParticle(luckytail.katanacraft.registry.ModParticles.VENOM_DROP.get(), tip.x, tip.y - 0.2, tip.z, 0, -0.05, 0);
                }
            }
        }
        if (random.nextInt(6) == 0) {
            Vec3 m = worldOf(new Vec3((random.nextDouble() - 0.5) * 6, HydraRig.WATER_REL, (random.nextDouble() - 0.5) * 12));
            level().addParticle(ParticleTypes.DRAGON_BREATH, m.x, surfaceY + 0.1, m.z, 0, 0.02, 0);
        }
    }

    // ---------------------------------------------------------------- いろいろ

    @Override
    @Nullable
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor lv, DifficultyInstance diff, MobSpawnType type, @Nullable SpawnGroupData data, @Nullable CompoundTag tag) {
        if (lv.getLevel().dimension() == MeikaiTravel.MEIKAI) {
            centerX = 0;
            centerZ = 0;
            surfaceY = MeikaiLayout.RES_WATER + 0.9;
            rMin = 70;
            rMax = 150;
        } else {
            // 冥界の外（スポーンエッグ）: 湧いた所を中心に、小さく回る
            centerX = getX();
            centerZ = getZ() + 30;
            surfaceY = getY() + HydraRig.WATER_REL;
            rMin = 26;
            rMax = 40;
        }
        return super.finalizeSpawn(lv, diff, type, data, tag);
    }

    @Override
    public boolean removeWhenFarAway(double d) {
        return false;
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return false;
    }

    /** 体の向き = 向いている方（頭だけ回さない） */
    @Override
    protected net.minecraft.world.entity.ai.control.BodyRotationControl createBodyControl() {
        return new net.minecraft.world.entity.ai.control.BodyRotationControl(this) {
            @Override
            public void clientTick() {
                HydraEntity.this.yBodyRot = HydraEntity.this.getYRot();
                HydraEntity.this.yHeadRot = HydraEntity.this.getYRot();
            }
        };
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity e) {
    }

    @Override
    public boolean canBeAffected(MobEffectInstance e) {
        return e.getEffect() != MobEffects.POISON && e.getEffect() != MobEffects.WITHER && super.canBeAffected(e);
    }

    @Override
    public boolean fireImmune() {
        return false;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        // 水球の水流は遠くまで届くので、撃っている間は広く
        if (action == ACT_ORB) return getBoundingBox().inflate(140, 60, 140);
        return getBoundingBox().inflate(30, 20, 30);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 320 * 320;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getAmbientSound() {
        return SoundEvents.ENDER_DRAGON_AMBIENT;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource src) {
        return SoundEvents.ENDER_DRAGON_HURT;
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getDeathSound() {
        return SoundEvents.ENDER_DRAGON_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return 0.5F;
    }

    @Override
    protected float getSoundVolume() {
        return 5F;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        ListTag l = new ListTag();
        for (HydraHead h : heads) {
            CompoundTag ht = h.save();
            ht.putFloat("hp", h.hp);
            ht.putLong("rg", h.regrowAt);
            l.add(ht);
        }
        t.put("Heads", l);
        t.putDouble("CX", centerX);
        t.putDouble("CZ", centerZ);
        t.putDouble("SY", surfaceY);
        t.putDouble("RMin", rMin);
        t.putDouble("RMax", rMax);
        ListTag bl = new ListTag();
        for (double[] b : boulders) {
            CompoundTag bt = new CompoundTag();
            bt.putDouble("x", b[0]);
            bt.putDouble("y", b[1]);
            bt.putDouble("z", b[2]);
            bt.putDouble("r", b[3]);
            bt.putDouble("h", b[4]);
            bl.add(bt);
        }
        t.put("Boulders", bl);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("Heads")) {
            ListTag l = t.getList("Heads", Tag.TAG_COMPOUND);
            long now = level().getGameTime();
            for (int i = 0; i < Math.min(l.size(), heads.length); i++) {
                CompoundTag ht = l.getCompound(i);
                heads[i].load(ht);
                heads[i].hp = ht.getFloat("hp");
                heads[i].regrowAt = ht.getLong("rg");
                // 動きの途中で保存された首は、構えに戻す
                if (heads[i].mode == HydraHead.DYING) {
                    heads[i].mode = HydraHead.DEAD;
                    if (heads[i].regrowAt <= 0) heads[i].regrowAt = now + REGROW_DELAY;
                } else if (heads[i].mode != HydraHead.NONE && heads[i].mode != HydraHead.DEAD) {
                    heads[i].mode = HydraHead.IDLE;
                    heads[i].t0 = now;
                }
                if (heads[i].mode == HydraHead.DEAD && heads[i].regrowAt > now + BURNT_DELAY) heads[i].regrowAt = now + REGROW_DELAY;
            }
        }
        if (t.contains("CX")) {
            centerX = t.getDouble("CX");
            centerZ = t.getDouble("CZ");
            surfaceY = t.getDouble("SY");
            rMin = t.getDouble("RMin");
            rMax = t.getDouble("RMax");
        }
        if (t.contains("Boulders")) {
            boulders.clear();
            ListTag bl = t.getList("Boulders", Tag.TAG_COMPOUND);
            for (int i = 0; i < bl.size(); i++) {
                CompoundTag bt = bl.getCompound(i);
                boulders.add(new double[]{bt.getDouble("x"), bt.getDouble("y"), bt.getDouble("z"), bt.getDouble("r"), bt.getDouble("h")});
            }
        }
        action = ACT_SWIM;
        sync();
        if (hasCustomName()) bossEvent.setName(getDisplayName());
    }
}
