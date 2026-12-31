package luckytail.katanacraft.combat;

import luckytail.katanacraft.item.KatanaStats;
import luckytail.katanacraft.item.ShidenItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CFreezePacket;
import luckytail.katanacraft.network.S2CUltimatePacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.SoulEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 奥義「刻断ち」（仮）の本体（サーバー側）。
 *
 * 条件: 奥義を装備した紫電 / 八芒星が8つ灯っている（強化光波を8回）/ ゲージ満タン
 * 操作: シフトを押し続けて溜める（敵をロックオン）→ 右クリックで発動
 *
 * 流れ（tick、20tick = 1秒）
 *   0〜EXPAND   領域が円形に広がり、中の時が止まる（使用者とOP以外のすべて。プレイヤーも）
 *   DRAW        体の正面でゆっくりと抜刀
 *   SLASH       両手で縦に一刀両断 → 光波がロックオンした敵へ飛ぶ
 *   HIT         光波が届き、空間を引き裂く（ダメージはまだ入らず、溜まる）
 *   SHEATHE     ゆっくりと納刀し、鍔が鳴る。技名「理外・刻断ち」が浮かぶ
 *   RESUME      一拍おいて技名が斬り口で割れ、時が動き出す。溜まったダメージがまとめて入る
 *   END         おしまい
 */
public final class UltimateManager {
    private UltimateManager() {}

    // ---- 時間割（クライアントの演出・カメラも同じ値を使う） ----
    public static final int EXPAND = 20;
    public static final int DRAW = 45;
    public static final int RAISE = 66;
    public static final int SLASH = 86;
    public static final int WAVE_TICKS = 12;
    public static final int HIT = SLASH + WAVE_TICKS;
    public static final int SHEATHE = 186;
    /** 鍔が鳴って（チン）から、技名の1文字目が出るまでの間（0.5秒） */
    public static final int TITLE_DELAY = 10;
    /** 技名の1文字目から最後の文字（ち）までの時間（UltTitle.REVEAL の最後と同じ） */
    public static final int TITLE_LENGTH = 22;
    /** 最後の文字が出てから、文字が斬られるまでの一呼吸（1秒） */
    public static final int TITLE_BREATH = 20;
    /** 文字が斬られてから、時が動き出す（大爆発）まで（0.4秒。この間に文字が割れてずれる） */
    public static final int CUT_TO_RESUME = 8;
    /** 鍔が鳴ってから時が動き出すまで: チン → 間 → ダダ、ダダダ → 一呼吸 → 斬 → 爆発 */
    public static final int TITLE_HOLD = TITLE_DELAY + TITLE_LENGTH + TITLE_BREATH + CUT_TO_RESUME;
    /** 文字が斬られる瞬間 */
    public static final int TITLE_CUT = SHEATHE + TITLE_DELAY + TITLE_LENGTH + TITLE_BREATH;
    public static final int RESUME = SHEATHE + TITLE_HOLD;
    public static final int END = RESUME + 12;
    /** 技名を出さない時: 鍔が鳴ってから時が動き出すまで（一呼吸） */
    public static final int NO_TITLE_HOLD = 26;

    /** 時が動き出す tick（技名あり / なし） */
    public static int resumeTick(boolean title) { return SHEATHE + (title ? TITLE_HOLD : NO_TITLE_HOLD); }
    public static int endTick(boolean title) { return resumeTick(title) + 12; }

    /** 領域の半径（ブロック） */
    public static final float RADIUS = 200F;
    /** ロックオンできる距離（射程） */
    public static final double LOCK_RANGE = 100;
    /** ロックオンしていない時、光波が飛ぶ距離 */
    public static final double WAVE_RANGE = 100;
    /** ダメージ倍率（攻撃力×切れ味に掛ける）: ロックオンした敵 / 光波の通り道にいた者 */
    public static final float TARGET_MULT = 60F;
    public static final float PATH_MULT = 15F;
    /** ロックオンした敵へのダメージの最低保証（ウォーデンの体力500を一撃で） */
    public static final float TARGET_MIN_DAMAGE = 520F;
    /** 光波の通り道にいた者へのダメージの最低保証 */
    public static final float PATH_MIN_DAMAGE = 120F;
    /** 一度の奥義で刀が傷む量 */
    public static final int DURABILITY_COST = 8;

    private record Frozen(Entity entity, Vec3 pos, Vec3 velocity, boolean noGravity, int fuse) {}

    private static final class Domain {
        final UUID caster;
        final int casterId;
        final ServerLevel level;
        final Vec3 center;
        final float yaw;
        final int targetId;
        Vec3 targetPos;
        final Vec3 waveFrom;
        int tick;
        /** 技名を出すか（設定。使った時点の値で決める） */
        final boolean title = luckytail.katanacraft.Config.ULT_SHOW_TITLE.get();
        float baseDamage;
        boolean resumed;
        final Map<UUID, Frozen> frozen = new LinkedHashMap<>();
        final Map<Integer, Float> pending = new HashMap<>();

        Domain(ServerPlayer p, Vec3 center, float yaw, int targetId, Vec3 targetPos) {
            this.caster = p.getUUID();
            this.casterId = p.getId();
            this.level = p.serverLevel();
            this.center = center;
            this.yaw = yaw;
            this.targetId = targetId;
            this.targetPos = targetPos;
            this.waveFrom = center.add(0, 1.3, 0);
        }

        float radius() {
            if (resumed) return 0F;
            float f = Mth.clamp(tick / (float) EXPAND, 0F, 1F);
            return RADIUS * (1F - (1F - f) * (1F - f)); // ease out
        }
    }

    private static final List<Domain> DOMAINS = new ArrayList<>();
    private static final Set<UUID> FROZEN = new HashSet<>();
    private static final Set<UUID> CASTERS = new HashSet<>();

    /** 止まった時の中にいる（サーバー側） */
    public static boolean isFrozen(Entity e) {
        return !e.level().isClientSide && FROZEN.contains(e.getUUID());
    }

    /** 奥義を放っている最中（サーバー側） */
    public static boolean isCasting(Entity e) {
        return !e.level().isClientSide && CASTERS.contains(e.getUUID());
    }

    public static boolean isBusy(Entity e) {
        return isFrozen(e) || isCasting(e) || GokuManager.isActive(e) || RaieiManager.isActive(e) || ShinkokuManager.isActive(e) || MizuchiManager.casting(e)
                || WatatsumiManager.isActive(e);
    }

    // ------------------------------------------------------------------ 発動

    public static boolean canStart(ServerPlayer p) {
        ItemStack stack = p.getMainHandItem();
        CombatState s = CombatManager.get(p);
        return p.isAlive() && !p.isSpectator() && !isBusy(p)
                && stack.getItem() instanceof luckytail.katanacraft.item.KatanaItem && KatanaSoul.isActive(stack, luckytail.katanacraft.soul.KatanaTechnique.TOKITACHI)
                && !JinraiManager.isActive(p) && !ChikuraiManager.isActive(p) && !RaikyoManager.isActive(p)
                && KatanaSoul.stars(stack) >= KatanaSoul.MAX_STARS
                && s.ultGauge >= CombatManager.ULT_GAUGE_MAX
                && s.action != KatanaAction.ART
                && !p.hasEffect(ModEffects.GUARD_BREAK.get());
    }

    public static void tryStart(ServerPlayer p, int targetId) {
        if (!canStart(p)) return;
        ServerLevel level = p.serverLevel();

        // ロックオンした敵（遠すぎる・死んでいる・見えないものは無効）
        Entity t = targetId >= 0 ? level.getEntity(targetId) : null;
        boolean locked = t instanceof LivingEntity le && le.isAlive() && t != p
                && t.distanceTo(p) <= LOCK_RANGE && p.hasLineOfSight(t);
        float yaw = p.getYRot();
        Vec3 targetPos;
        if (locked) {
            targetPos = t.position().add(0, t.getBbHeight() * 0.5, 0);
            Vec3 d = targetPos.subtract(p.position());
            yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        } else {
            float r = yaw * Mth.DEG_TO_RAD;
            targetPos = p.position().add(-Mth.sin(r) * WAVE_RANGE, 1.3, Mth.cos(r) * WAVE_RANGE);
        }
        // 敵の方を向く
        p.connection.teleport(p.getX(), p.getY(), p.getZ(), yaw, 0F);
        p.setYHeadRot(yaw);

        Domain d = new Domain(p, p.position(), yaw, locked ? t.getId() : -1, targetPos);
        d.baseDamage = (float) p.getAttributeValue(Attributes.ATTACK_DAMAGE) * KatanaStats.sharpnessMultiplier(p.getMainHandItem());
        DOMAINS.add(d);
        CASTERS.add(p.getUUID());
        // ロックオンした敵は、領域の外（最大100m先）でも時を止める
        if (locked && canFreeze(t, p)) freeze(d, t);

        int spentStars = KatanaSoul.stars(p.getMainHandItem());
        KatanaSoul.setStars(p.getMainHandItem(), 0);
        luckytail.katanacraft.enchant.KatanaEnchants.refundStars(p, p.getMainHandItem(), spentStars);
        CombatManager.beginUltimate(p);
        p.setDeltaMovement(Vec3.ZERO);
        p.setSprinting(false);
        p.hurtMarked = true;
        broadcast(d, S2CUltimatePacket.START);

        // 音はクライアント側（UltSounds）で、演出に合わせて鳴らす（時が止まっている間は他の音を消すため）
    }

    private static void broadcast(Domain d, int event) {
        S2CUltimatePacket pkt = new S2CUltimatePacket(event, d.casterId, d.center, d.yaw, d.targetId, d.targetPos, RADIUS, d.title);
        for (ServerPlayer sp : d.level.players()) {
            if (sp.distanceToSqr(d.center) < (RADIUS + 64) * (RADIUS + 64)) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), pkt);
        }
    }

    private static void sound(Domain d, Vec3 pos, SoundEvent s, float vol, float pitch) {
        d.level.playSound(null, pos.x, pos.y, pos.z, s, SoundSource.PLAYERS, vol, pitch);
    }

    // ------------------------------------------------------------------ 毎tick

    public static void tick(ServerLevel level) {
        Iterator<Domain> it = DOMAINS.iterator();
        while (it.hasNext()) {
            Domain d = it.next();
            if (d.level != level) continue;
            ServerPlayer caster = level.getServer().getPlayerList().getPlayer(d.caster);
            boolean casterOk = caster != null && caster.isAlive() && caster.level() == level;
            if (!casterOk && !d.resumed) {
                release(d, null, false); // 使用者がいなくなった: 何も起きずに時が動き出す
            }
            if (!casterOk || d.tick >= endTick(d.title)) {
                if (!d.resumed) release(d, caster, false);
                broadcast(d, S2CUltimatePacket.END);
                CASTERS.remove(d.caster);
                it.remove();
                continue;
            }
            step(d, caster);
            d.tick++;
        }
    }

    private static void step(Domain d, ServerPlayer caster) {
        int t = d.tick;
        // 使用者はその場から動かない（発動した位置へ戻す。斬撃を放つ場所からずれないように）
        caster.setDeltaMovement(0, Math.min(0, caster.getDeltaMovement().y), 0);
        double dx = caster.getX() - d.center.x, dz = caster.getZ() - d.center.z;
        if (dx * dx + dz * dz > 0.01) caster.teleportTo(d.center.x, caster.getY(), d.center.z);

        if (!d.resumed) {
            // 広がっている間は毎tick、広がり切ったら5tickごとに、新しく入ってきたものを止める（範囲が広いので軽くする）
            if (d.tick <= EXPAND + 1 || d.tick % 5 == 0) freezeInside(d, caster);
            holdFrozen(d);
        }

        // 光波が向かう先（ロックオンした敵）は止まっているが、念のため追う
        if (d.targetId >= 0 && d.level.getEntity(d.targetId) instanceof LivingEntity le && le.isAlive()) {
            d.targetPos = le.position().add(0, le.getBbHeight() * 0.5, 0);
        }

        if (t == HIT) {
            cut(d, caster);
        } else if (t == resumeTick(d.title)) {
            release(d, caster, true);
        }
    }

    /** 領域の中のものを止める（広がる途中で入ったものも） */
    private static void freezeInside(Domain d, ServerPlayer caster) {
        float r = d.radius();
        if (r <= 0.1F) return;
        AABB box = new AABB(d.center, d.center).inflate(r);
        for (Entity e : d.level.getEntities((Entity) null, box, e -> canFreeze(e, caster))) {
            if (e.position().distanceToSqr(d.center) > r * r) continue;
            freeze(d, e);
        }
    }

    static boolean canFreeze(Entity e, ServerPlayer caster) {
        if (e == caster || !e.isAlive() || FROZEN.contains(e.getUUID()) || CASTERS.contains(e.getUUID())) return false;
        if (e instanceof HangingEntity || e instanceof Marker || e instanceof Display) return false;
        if (e.isSpectator()) return false;
        if (e instanceof ServerPlayer sp && sp.hasPermissions(2)) return false; // OP は対象外
        return true;
    }

    private static void freeze(Domain d, Entity e) {
        int fuse = e instanceof PrimedTnt tnt ? tnt.getFuse() : 0;
        d.frozen.put(e.getUUID(), new Frozen(e, e.position(), e.getDeltaMovement(), e.isNoGravity(), fuse));
        FROZEN.add(e.getUUID());
        e.setDeltaMovement(Vec3.ZERO);
        if (!(e instanceof LivingEntity)) e.setNoGravity(true);
        e.hurtMarked = true;
        if (e instanceof ServerPlayer sp) {
            sp.setSprinting(false);
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new S2CFreezePacket(true, sp.getYRot(), sp.getXRot()));
        }
    }

    /** 止めたものをその場に留める（矢・アイテム・TNT など、tick が止まらないもの） */
    private static void holdFrozen(Domain d) {
        Iterator<Frozen> it = d.frozen.values().iterator();
        while (it.hasNext()) {
            Frozen f = it.next();
            Entity e = f.entity();
            if (e.isRemoved()) {
                FROZEN.remove(e.getUUID());
                it.remove();
                continue;
            }
            if (e instanceof ServerPlayer sp) {
                if (sp.position().distanceToSqr(f.pos()) > 0.04) {
                    sp.connection.teleport(f.pos().x, f.pos().y, f.pos().z, sp.getYRot(), sp.getXRot());
                }
            } else if (!(e instanceof LivingEntity)) {
                e.setPos(f.pos());
                e.setDeltaMovement(Vec3.ZERO);
                if (e instanceof PrimedTnt tnt) tnt.setFuse(f.fuse());
            }
        }
    }

    /** 光波が届いた: 敵と、通り道にいた者に「斬られた」印を付ける（ダメージは時が動き出した時） */
    private static void cut(Domain d, ServerPlayer caster) {
        Vec3 a = d.waveFrom, b = d.targetPos;
        if (d.targetId >= 0) d.pending.merge(d.targetId, Math.max(TARGET_MIN_DAMAGE, d.baseDamage * TARGET_MULT), Float::sum);
        AABB box = new AABB(a, b).inflate(2.5);
        for (LivingEntity e : d.level.getEntitiesOfClass(LivingEntity.class, box, e -> e != caster && e.isAlive()
                && e.getId() != d.targetId && !(e instanceof ServerPlayer sp && sp.hasPermissions(2)))) {
            if (distToSegment(e.position().add(0, e.getBbHeight() * 0.5, 0), a, b) <= 2.0) {
                d.pending.merge(e.getId(), Math.max(PATH_MIN_DAMAGE, d.baseDamage * PATH_MULT), Float::sum);
            }
        }
        d.level.sendParticles(ParticleTypes.ELECTRIC_SPARK, b.x, b.y, b.z, 40, 0.3, 1.5, 0.3, 0.4);
        d.level.sendParticles(ParticleTypes.END_ROD, b.x, b.y, b.z, 30, 0.2, 1.8, 0.2, 0.05);
    }

    private static double distToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double len = ab.lengthSqr();
        double t = len < 1e-6 ? 0 : Mth.clamp(p.subtract(a).dot(ab) / len, 0, 1);
        return p.distanceTo(a.add(ab.scale(t)));
    }

    /** 時が動き出す。applyDamage なら溜まったダメージをまとめて入れる */
    private static void release(Domain d, @Nullable ServerPlayer caster, boolean applyDamage) {
        if (d.resumed) return;
        d.resumed = true;
        for (Frozen f : d.frozen.values()) {
            Entity e = f.entity();
            FROZEN.remove(e.getUUID());
            if (e.isRemoved()) continue;
            if (!(e instanceof LivingEntity)) e.setNoGravity(f.noGravity());
            e.setDeltaMovement(f.velocity());
            e.hurtMarked = true;
            if (e instanceof ServerPlayer sp) {
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> sp), new S2CFreezePacket(false, 0F, 0F));
            }
        }
        d.frozen.clear();
        broadcast(d, S2CUltimatePacket.RESUME);
        if (!applyDamage || caster == null) return;

        DamageSource src = caster.damageSources().playerAttack(caster);
        for (Map.Entry<Integer, Float> en : d.pending.entrySet()) {
            if (!(d.level.getEntity(en.getKey()) instanceof LivingEntity e) || !e.isAlive()) continue;
            e.invulnerableTime = 0;
            if (e.hurt(src, en.getValue())) {
                Vec3 away = e.position().subtract(d.center);
                e.knockback(1.2, -away.x, -away.z);
                d.level.sendParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY(0.5), e.getZ(), 4, 0.4, 0.6, 0.4, 0);
            }
        }
        // 大爆発: 裂け目の高さ全体と、その周りで
        Vec3 b = d.targetPos;
        for (int i = 0; i < 12; i++) {
            d.level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, b.x, b.y - 3 + i * 4, b.z, 1, 0, 0, 0, 0);
        }
        for (int i = 0; i < 10; i++) {
            double a = Math.PI * 2 * i / 10;
            d.level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, b.x + Math.cos(a) * 7, b.y - 0.5, b.z + Math.sin(a) * 7, 1, 0, 0, 0, 0);
        }
        d.level.sendParticles(ParticleTypes.FLASH, b.x, b.y + 4, b.z, 4, 1, 3, 1, 0);
        d.level.sendParticles(ParticleTypes.ELECTRIC_SPARK, b.x, b.y + 18, b.z, 300, 4, 16, 4, 1.2);
        d.level.sendParticles(ParticleTypes.LARGE_SMOKE, b.x, b.y, b.z, 120, 4, 1, 4, 0.25);
        SoulEvents.damageKatana(caster, caster.getMainHandItem(), DURABILITY_COST);
    }

    /** サーバー停止・プレイヤーの退出などで、すべて元に戻す */
    public static void releaseAll() {
        for (Domain d : DOMAINS) release(d, null, false);
        DOMAINS.clear();
        FROZEN.clear();
        CASTERS.clear();
    }

    /** 止まっていたプレイヤーが抜けた */
    public static void forget(Entity e) {
        FROZEN.remove(e.getUUID());
        for (Domain d : DOMAINS) d.frozen.remove(e.getUUID());
    }
}
