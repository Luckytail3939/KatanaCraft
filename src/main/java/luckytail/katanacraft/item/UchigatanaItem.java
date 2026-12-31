package luckytail.katanacraft.item;

import luckytail.katanacraft.combat.AttackHelper;
import luckytail.katanacraft.combat.CombatManager;
import luckytail.katanacraft.combat.InputType;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Tier;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 打刀（紫電の素材を使わずに鍛えた刀）。
 * 固有技「一閃」: 納刀し、下半身をひねって低く構え（視点が下がる）、
 * 地面を一蹴りして 10 ブロックを駆け抜ける抜き打ち。通り道にいた敵をすべて斬る。駆け抜ける間は攻撃を受けない。
 * ルーン: 左 → 左 → 右長押し
 * 強化時: 威力が上がり、斬る幅が広がる
 */
public class UchigatanaItem extends KatanaItem {

    private static final List<InputType> ART_SEQUENCE = List.of(
            InputType.LIGHT_TAP, InputType.LIGHT_TAP, InputType.HEAVY_HOLD);

    /** 刀身が鞘に収まる（先に納刀する）tick */
    public static final int PRE_SHEATHE = 6;
    /** 地面を蹴る tick（ここまで低く構える） */
    public static final int KICK = 14;
    /** 駆け抜ける tick 数 */
    public static final int DASH_TICKS = 5;
    /** 駆け抜ける距離 */
    public static final double DASH_LEN = 10.0;
    /** 攻撃を受けない間（蹴ってから駆け抜けた少し後まで） */
    public static final int INVULN_END = KICK + DASH_TICKS + 2;
    /** 納刀（刀身が鞘に収まる）tick */
    public static final int SHEATHE = 31;
    public static final int DURATION = 34;

    private static final DustParticleOptions STEEL = new DustParticleOptions(new Vector3f(0.82F, 0.82F, 0.88F), 1.1F);

    private record Dash(Vec3 start, Vec3 dir, double len, Set<Integer> hit) {}

    private static final Map<UUID, Dash> DASHES = new ConcurrentHashMap<>();

    public UchigatanaItem(Tier tier, int attackDamageModifier, float attackSpeedModifier, Properties properties) {
        super(tier, attackDamageModifier, attackSpeedModifier, properties);
    }

    @Override
    public List<InputType> getArtSequence() {
        return ART_SEQUENCE;
    }

    @Override
    public int getArtDuration() {
        return DURATION;
    }

    @Override
    public int getArtDrawTick() {
        return KICK - 1; // 蹴り出す直前に鯉口を切る
    }

    @Override
    public int getArtSheatheTick() {
        return SHEATHE;
    }

    @Override
    public int getArtPreSheatheTick() {
        return PRE_SHEATHE;
    }

    @Override
    public int getArtCrouchTicks() {
        return KICK;
    }

    @Override
    public boolean isArtInvulnerable(int tick) {
        return tick >= KICK && tick < INVULN_END;
    }

    @Override
    public String fpArtClip(boolean drawn) {
        return drawn ? "art_uchi_drawn" : "art_uchi";
    }

    @Override
    public void artTick(ServerPlayer p, int tick, boolean empowered) {
        ServerLevel sl = p.serverLevel();
        if (tick == 0) {
            DASHES.remove(p.getUUID());
            AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.6F, 0.7F);
        }
        if (tick == PRE_SHEATHE) AttackHelper.sound(p, SoundEvents.ARMOR_EQUIP_IRON, 0.9F, 1.9F); // 納刀
        if (tick > PRE_SHEATHE && tick < KICK) {
            // 低く構えて溜める: 柄のまわりに光
            p.setDeltaMovement(p.getDeltaMovement().multiply(0.3, 1, 0.3));
            p.hurtMarked = true;
            if (tick % 2 == 0) {
                Vec3 look = AttackHelper.flatLook(p);
                Vec3 left = new Vec3(look.z, 0, -look.x);
                sl.sendParticles(ParticleTypes.ENCHANTED_HIT, p.getX() + left.x * 0.35 + look.x * 0.3, p.getY(0.45),
                        p.getZ() + left.z * 0.35 + look.z * 0.3, 3, 0.15, 0.15, 0.15, 0.03);
            }
            if (tick == KICK - 4) AttackHelper.sound(p, SoundEvents.ARMOR_EQUIP_CHAIN, 0.8F, 0.6F);
        }
        if (tick == KICK) kick(p, sl);
        if (tick >= KICK && tick < KICK + DASH_TICKS) dashStep(p, sl, tick - KICK, empowered);
        if (tick == KICK + DASH_TICKS) {
            // 駆け抜けた: 勢いを殺して止まる
            Vec3 v = p.getDeltaMovement();
            p.setDeltaMovement(v.x * 0.12, Math.min(v.y, 0.0), v.z * 0.12);
            p.hurtMarked = true;
            AttackHelper.particles(p, ParticleTypes.CLOUD, 8, 0.4, 0.04);
            AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.1F, 0.55F);
        }
        if (tick == SHEATHE) {
            AttackHelper.sound(p, SoundEvents.ARMOR_EQUIP_IRON, 1.0F, 1.7F); // チン
            AttackHelper.sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 0.8F, 1.4F);
            DASHES.remove(p.getUUID());
        }
    }

    /** 地面を一蹴りする: 進む道（壁の手前まで）を決める */
    private static void kick(ServerPlayer p, ServerLevel sl) {
        Vec3 dir = AttackHelper.flatLook(p);
        Vec3 start = p.position();
        Vec3 from = start.add(0, 0.6, 0);
        HitResult hr = sl.clip(new ClipContext(from, from.add(dir.scale(DASH_LEN)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        double len = DASH_LEN;
        if (hr.getType() != HitResult.Type.MISS) len = Math.max(0.0, hr.getLocation().distanceTo(from) - 0.5);
        DASHES.put(p.getUUID(), new Dash(start, dir, len, new HashSet<>()));
        sl.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.1, p.getZ(), 14, 0.4, 0.05, 0.4, 0.08);
        sl.sendParticles(ParticleTypes.SWEEP_ATTACK, p.getX(), p.getY() + 0.2, p.getZ(), 1, 0, 0, 0, 0);
        AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0F, 0.6F);
        AttackHelper.sound(p, SoundEvents.TRIDENT_RIPTIDE_1, 0.7F, 1.8F);
        p.swing(InteractionHand.MAIN_HAND, true);
    }

    /** 駆け抜ける1tick分: 速度を与え、この tick に通る区間にいる敵を斬る */
    private static void dashStep(ServerPlayer p, ServerLevel sl, int k, boolean empowered) {
        Dash d = DASHES.get(p.getUUID());
        if (d == null) return;
        double step = d.len / DASH_TICKS;
        p.setDeltaMovement(d.dir.x * step, -0.08, d.dir.z * step);
        p.hurtMarked = true;
        p.fallDistance = 0;

        double a = step * k, b = step * (k + 1) + 0.8; // 少し先まで
        double width = empowered ? 2.2 : 1.6;
        Vec3 pa = d.start.add(d.dir.scale(a)), pb = d.start.add(d.dir.scale(Math.min(d.len + 1.0, b)));
        AABB box = new AABB(pa, pb).inflate(width, 1.2, width).expandTowards(0, 1.2, 0);
        float base = (float) p.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float dmg = base * (empowered ? 3.4F : 2.6F) * KatanaStats.sharpnessMultiplier(p.getMainHandItem());
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, t -> t != p && t.isAlive() && !t.isSpectator()
                && !d.hit.contains(t.getId()) && !p.isAlliedTo(t)
                && !(t instanceof TamableAnimal ta && ta.isOwnedBy(p)))) {
            Vec3 rel = e.position().subtract(d.start);
            double along = rel.x * d.dir.x + rel.z * d.dir.z;
            double side = Math.abs(rel.x * d.dir.z - rel.z * d.dir.x);
            if (along < a - 1.0 || along > b || side > width + e.getBbWidth() * 0.5) continue;
            d.hit.add(e.getId());
            e.invulnerableTime = 0;
            if (e.hurt(p.damageSources().playerAttack(p), dmg)) {
                CombatManager.addUltGauge(p, CombatManager.ULT_PER_HIT);
                e.knockback(0.35, -d.dir.x, -d.dir.z);
                sl.sendParticles(ParticleTypes.SWEEP_ATTACK, e.getX(), e.getY(0.55), e.getZ(), 1, 0, 0, 0, 0);
                sl.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY(0.55), e.getZ(), 12, 0.3, 0.3, 0.3, 0.4);
                AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_CRIT, 0.9F, 0.8F + sl.random.nextFloat() * 0.3F);
            }
        }
        // 駆け抜けた跡: 鋼色の筋と土ぼこり
        int n = 8;
        for (int i = 0; i < n; i++) {
            Vec3 q = d.start.add(d.dir.scale(a + (Math.min(b, d.len) - a) * i / n));
            sl.sendParticles(STEEL, q.x, q.y + 0.7, q.z, 1, 0.05, 0.12, 0.05, 0);
            if (i % 3 == 0) sl.sendParticles(ParticleTypes.CLOUD, q.x, q.y + 0.1, q.z, 1, 0.15, 0.02, 0.15, 0.02);
        }
    }
}
