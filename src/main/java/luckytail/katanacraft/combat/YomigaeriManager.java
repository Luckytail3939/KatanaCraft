package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.SlashWaveEntity;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.network.S2CMeishiPacket;
import luckytail.katanacraft.registry.ModEntities;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 奥義「冥糸・黄泉還り」（強化。サーバー側）。
 *
 * ムービー: 刀を腰へ引き、左手を前へかざすと、目の前に黒い門（歪んだ空間。動かない）が開く（GATE_T）
 *          → 踏み込みながら、腕で刀を門へ突き入れ、手首まで押しこむ（INSERT）→ 門の中で黄泉の力が刀に宿る
 *          → 引き抜くと大太刀になっている（PULL〜REVEAL）→ 門を斬り上げて、掲げる（MOVIE で終わり）
 * 強化（BUFF の間）: 斬撃の届く距離 +REACH、攻撃力 ×(1 + DAMAGE)。刀身から黒い靄。
 *   月輪八脚 → 脚が12本、月の輪が光波になって飛ぶ（MeishiTechs）
 *   黄泉刃   → 刀身が赤黒く光り、大きな光波を放つ（ムービー無し。動ける）。その後 CRIMSON の間、通常攻撃にも光波が乗る
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class YomigaeriManager {
    private YomigaeriManager() {}

    // ---- ムービー（tick）。体の動きは tools/player_anim/yomigaeri_insert.py の時刻と合わせる
    public static final int READY = 4;            // 体の動きを始める（刀を腰へ引き、左手をかざす）
    public static final int GATE_T = 20;          // 目の前に門が開く
    public static final int GATE_OPEN = 9;        // 門が開ききるまで
    public static final int INSERT = 35;          // 踏み込んで、刀を突き入れる
    public static final int INSERT_LEN = 15;      // 手首まで押しこむまで
    public static final int PULL = 68;            // 門の中で大太刀になる（ここから強化）。続けて引き抜く
    public static final int REVEAL_LEN = 18;      // 引き抜いて、門を斬り上げるまで
    public static final int MOVIE = 128;
    /** 門の中心（体からの前への距離・高さ・右への距離）。突き入れた時に、ちょうど手首が来る所 */
    public static final double GATE_DIST = 1.14, GATE_Y = 1.15, GATE_SIDE = 0.32;

    // ---- 強化
    public static final int BUFF = 1600;          // 80秒
    public static final double REACH = 3.0;      // 届く距離 +3 ブロック
    public static final double DAMAGE = 0.5;     // 攻撃力 1.5倍

    // ---- 強化版 黄泉刃
    public static final int YOMI_CHARGE = 14;    // 溜めて放つまで（ふつうの黄泉刃と同じ）
    public static final int CRIMSON = 200;       // 通常攻撃に光波が乗る（10秒）

    private static final UUID ENTITY_REACH_ID = UUID.fromString("6b3f1c2e-9a7d-4e51-8c0b-2f4d7a1e9b31");
    private static final UUID DAMAGE_ID = UUID.fromString("6b3f1c2e-9a7d-4e51-8c0b-2f4d7a1e9b32");

    private static final DustParticleOptions BLACK = new DustParticleOptions(new Vector3f(0.04F, 0.0F, 0.06F), 1.8F);
    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.55F, 0.2F, 0.9F), 1.3F);
    private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(0.9F, 0.06F, 0.12F), 1.4F);

    private static final class Movie {
        final Vec3 pos;
        final float yaw;
        int t;
        Movie(Vec3 pos, float yaw) {
            this.pos = pos;
            this.yaw = yaw;
        }
    }

    private static final class Buff {
        int left = BUFF;
        int crimson;
        boolean applied;
    }

    /** 強化版 黄泉刃（溜めている間） */
    private static final class Yomi {
        final int level;
        int t;
        Yomi(int level) {
            this.level = level;
        }
    }

    private static final Map<UUID, Movie> MOVIES = new ConcurrentHashMap<>();
    private static final Map<UUID, Buff> BUFFS = new ConcurrentHashMap<>();
    private static final Map<UUID, Yomi> YOMI = new ConcurrentHashMap<>();

    /** ムービー・黄泉刃の溜めの最中（ほかの技を撃てない） */
    public static boolean busy(Player p) {
        return MOVIES.containsKey(p.getUUID()) || YOMI.containsKey(p.getUUID());
    }

    /** 大太刀の強化中 */
    public static boolean buffed(Player p) {
        return BUFFS.containsKey(p.getUUID());
    }

    /** 斬撃の届く距離の上乗せ（強化中に刀を持っている時だけ） */
    public static double reachBonus(Player p) {
        return buffed(p) && KatanaItem.isHoldingKatana(p) ? REACH : 0;
    }

    private static void sound(ServerPlayer p, SoundEvent s, float v, float pitch) {
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, v, pitch);
    }

    private static Vec3 fwd(float yaw) {
        float r = yaw * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(r), 0, Mth.cos(r));
    }

    // ================================================================== 発動

    public static void tryStart(ServerPlayer p) {
        if (!MeishiTechs.canStart(p, KatanaTechnique.YOMIGAERI) || buffed(p) || busy(p)) return;
        MeishiTechs.consume(p, KatanaTechnique.YOMIGAERI);
        // 刀を向ける先: 前にいる一番近い敵（いなければ見ている向き）
        float yaw = p.getYRot();
        Vec3 look = fwd(yaw);
        LivingEntity best = null;
        double bd = 24 * 24;
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(24, 8, 24), e -> MeishiTechs.isFoe(p, e))) {
            Vec3 to = e.position().subtract(p.position()).multiply(1, 0, 1);
            double d = to.lengthSqr();
            if (d < 1e-4 || d > bd || to.normalize().dot(look) < 0.35) continue;
            bd = d;
            best = e;
        }
        if (best != null) yaw = (float) (Mth.atan2(-(best.getX() - p.getX()), best.getZ() - p.getZ()) * Mth.RAD_TO_DEG);
        Movie m = new Movie(p.position(), yaw);
        MOVIES.put(p.getUUID(), m);
        MeishiTechs.send(p, new S2CMeishiPacket(S2CMeishiPacket.YOMIGAERI_MOVIE, p.getId(), MOVIE, m.pos.x, m.pos.y, m.pos.z, m.yaw, 0));
        sound(p, SoundEvents.SOUL_ESCAPE, 1.5F, 0.4F);
        sound(p, SoundEvents.WARDEN_HEARTBEAT, 1.2F, 0.7F);
        sound(p, SoundEvents.BEACON_POWER_SELECT, 0.8F, 0.5F);
    }

    private static void tickMovie(ServerPlayer p, Movie m) {
        int t = ++m.t;
        // その場に止まる（向きも固定）
        if (p.position().distanceToSqr(m.pos) > 1e-3) p.teleportTo(m.pos.x, m.pos.y, m.pos.z);
        p.setYRot(m.yaw);
        p.setYHeadRot(m.yaw);
        p.yBodyRot = m.yaw;
        p.setXRot(0F);
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked = true;
        ServerLevel sl = p.serverLevel();
        Vec3 f = fwd(m.yaw), rt = new Vec3(-f.z, 0, f.x);
        Vec3 gate = m.pos.add(f.scale(GATE_DIST)).add(rt.scale(GATE_SIDE)).add(0, GATE_Y, 0);
        // 構え: 黒い靄が体へ集まる
        if (t < GATE_T) {
            if (t % 3 == 0) sl.sendParticles(BLACK, p.getX(), p.getY() + 1.0, p.getZ(), 6, 1.2, 0.8, 1.2, 0);
            if (t == GATE_T - 8) {
                sound(p, SoundEvents.WARDEN_SONIC_CHARGE, 0.7F, 0.8F);
                sound(p, SoundEvents.ARMOR_EQUIP_IRON, 1.0F, 0.5F);
            }
        }
        if (t == GATE_T) {
            // 左手をかざした先に、黒い門が開く
            sound(p, SoundEvents.END_PORTAL_SPAWN, 0.5F, 1.8F);
            sound(p, SoundEvents.BEACON_ACTIVATE, 1.0F, 0.5F);
            sound(p, SoundEvents.SOUL_ESCAPE, 1.4F, 0.5F);
            sl.sendParticles(VIOLET, gate.x, gate.y, gate.z, 30, 0.1, 0.6, 0.6, 0);
        }
        if (t > GATE_T && t < PULL + REVEAL_LEN && t % 3 == 0) {
            sl.sendParticles(ParticleTypes.SOUL, gate.x, gate.y, gate.z, 2, 0.1, 0.6, 0.6, 0.02);
            sl.sendParticles(BLACK, gate.x, gate.y, gate.z, 3, 0.1, 0.7, 0.7, 0);
        }
        if (t == INSERT) {
            // 踏み込んで、突き入れる
            sound(p, SoundEvents.TRIDENT_THROW, 1.2F, 0.5F);
            sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 0.5F);
        }
        if (t == INSERT + 3) {
            // 刀が門の水面へ沈みこむ
            sound(p, SoundEvents.HONEY_BLOCK_SLIDE, 1.4F, 0.4F);
            sound(p, SoundEvents.PLAYER_SPLASH, 0.4F, 0.4F);
            sl.sendParticles(BLACK, gate.x, gate.y, gate.z, 24, 0.1, 0.4, 0.4, 0);
        }
        if (t == INSERT + INSERT_LEN) {
            // 手首まで入った
            sound(p, SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.6F, 0.5F);
            sound(p, SoundEvents.SOUL_ESCAPE, 1.6F, 0.4F);
            sound(p, SoundEvents.WOOL_PLACE, 1.2F, 0.5F);
            sound(p, SoundEvents.WARDEN_HEARTBEAT, 1.4F, 0.6F);
        }
        if (t == INSERT + INSERT_LEN + 9) sound(p, SoundEvents.WARDEN_HEARTBEAT, 1.6F, 0.55F);
        if (t == PULL) {
            // 門の中で大太刀になる
            startBuff(p);
            sound(p, SoundEvents.WARDEN_ROAR, 0.6F, 1.4F);
            sound(p, SoundEvents.ANVIL_LAND, 0.5F, 0.4F);
            sound(p, SoundEvents.SOUL_ESCAPE, 1.6F, 0.3F);
            sl.sendParticles(ParticleTypes.SQUID_INK, gate.x, gate.y, gate.z, 30, 0.2, 0.7, 0.7, 0.1);
        }
        if (t == PULL + 4) sound(p, SoundEvents.TRIDENT_RETURN, 1.4F, 0.4F);   // 大太刀を引き抜く
        if (t == PULL + REVEAL_LEN + 1) sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.6F, 0.4F);   // 斬り上げ
        if (t == PULL + REVEAL_LEN) {
            // 門を斬り上げて、砕く
            sound(p, SoundEvents.GLASS_BREAK, 1.0F, 0.3F);
            sound(p, SoundEvents.GENERIC_EXPLODE, 0.6F, 0.7F);
            sl.sendParticles(ParticleTypes.SOUL, gate.x, gate.y, gate.z, 24, 0.3, 0.7, 0.7, 0.08);
            sl.sendParticles(BLACK, p.getX(), p.getY() + 1, p.getZ(), 40, 1.5, 1.0, 1.5, 0);
        }
        if (t >= MOVIE) MOVIES.remove(p.getUUID());
    }

    // ================================================================== 強化

    private static void startBuff(ServerPlayer p) {
        BUFFS.put(p.getUUID(), new Buff());
        applyModifiers(p, true);
        MeishiTechs.send(p, new S2CMeishiPacket(S2CMeishiPacket.ODACHI, p.getId(), BUFF, p.getX(), p.getY(), p.getZ(), 0, 0));
    }

    private static void endBuff(ServerPlayer p) {
        Buff b = BUFFS.remove(p.getUUID());
        applyModifiers(p, false);
        if (b == null) return;
        MeishiTechs.send(p, new S2CMeishiPacket(S2CMeishiPacket.ODACHI, p.getId(), 0, p.getX(), p.getY(), p.getZ(), 0, 0));
        if (b.crimson > 0) MeishiTechs.send(p, new S2CMeishiPacket(S2CMeishiPacket.CRIMSON, p.getId(), 0, p.getX(), p.getY(), p.getZ(), 0, 0));
        sound(p, SoundEvents.SOUL_ESCAPE, 1.2F, 0.6F);
        sound(p, SoundEvents.AMETHYST_BLOCK_BREAK, 1.0F, 0.5F);
        p.serverLevel().sendParticles(BLACK, p.getX(), p.getY() + 1, p.getZ(), 30, 0.6, 0.8, 0.6, 0);
    }

    private static void applyModifiers(ServerPlayer p, boolean on) {
        mod(p.getAttribute(Attributes.ATTACK_DAMAGE), DAMAGE_ID, "Yomigaeri damage", DAMAGE, AttributeModifier.Operation.MULTIPLY_TOTAL, on);
        mod(p.getAttribute(ForgeMod.ENTITY_REACH.get()), ENTITY_REACH_ID, "Yomigaeri reach", REACH, AttributeModifier.Operation.ADDITION, on);
    }

    private static void mod(AttributeInstance ai, UUID id, String name, double amount, AttributeModifier.Operation op, boolean on) {
        if (ai == null) return;
        if (ai.getModifier(id) != null) ai.removeModifier(id);
        if (on) ai.addTransientModifier(new AttributeModifier(id, name, amount, op));
    }

    private static void tickBuff(ServerPlayer p, Buff b) {
        if (!p.isAlive() || --b.left <= 0) {
            endBuff(p);
            return;
        }
        // 刀を持っている時だけ強い（持ち替えたら外す）
        boolean holding = KatanaItem.isHoldingKatana(p);
        if (holding != b.applied) {
            applyModifiers(p, holding);
            b.applied = holding;
        }
        if (b.crimson > 0 && --b.crimson == 0) {
            MeishiTechs.send(p, new S2CMeishiPacket(S2CMeishiPacket.CRIMSON, p.getId(), 0, p.getX(), p.getY(), p.getZ(), 0, 0));
            sound(p, SoundEvents.FIRE_EXTINGUISH, 0.8F, 0.6F);
        }
        if (b.left == 60) sound(p, SoundEvents.WARDEN_HEARTBEAT, 1.0F, 1.2F); // もうすぐ切れる
    }

    // ================================================================== 強化版 黄泉刃

    /** 刀身が赤黒く光り、見ている向きへ大きな光波を放つ（ムービー無し）。その後しばらく、通常攻撃にも光波が乗る */
    public static void yomiyaibaEmpowered(ServerPlayer p) {
        Buff b = BUFFS.get(p.getUUID());
        if (b == null || busy(p)) return;
        MeishiTechs.consume(p, KatanaTechnique.YOMIYAIBA);
        int level = KatanaSoul.level(p.getMainHandItem());
        YOMI.put(p.getUUID(), new Yomi(level));
        b.crimson = YOMI_CHARGE + CRIMSON;
        MeishiTechs.send(p, new S2CMeishiPacket(S2CMeishiPacket.CRIMSON, p.getId(), b.crimson, p.getX(), p.getY(), p.getZ(), 0, 0));
        CombatManager.performMove(p, KatanaAction.HEAVY);
        MeishiTechs.motion(p, S2CMeishiPacket.MOTION_YOMIYAIBA);
        sound(p, SoundEvents.BLAZE_SHOOT, 0.8F, 0.4F);
        sound(p, SoundEvents.SOUL_ESCAPE, 1.4F, 0.4F);
        sound(p, SoundEvents.WARDEN_HEARTBEAT, 1.2F, 0.9F);
    }

    private static void tickYomi(ServerPlayer p, Yomi y) {
        int t = ++y.t;
        if (!(p.getMainHandItem().getItem() instanceof KatanaItem)) {
            YOMI.remove(p.getUUID());
            return;
        }
        if (t < YOMI_CHARGE) {
            if (t % 3 == 0) p.serverLevel().sendParticles(RED, p.getX(), p.getY() + 1.1, p.getZ(), 6, 0.6, 0.5, 0.6, 0);
            return;
        }
        YOMI.remove(p.getUUID());
        Vec3 look = p.getLookAngle();
        SlashWaveEntity w = new SlashWaveEntity(ModEntities.SLASH_WAVE.get(), p.level());
        w.setOwner(p);
        w.setDamage(MeishiTechs.baseDamage(p) * 2.6F + y.level * 1.5F);
        w.setWaveScale(2.6F);
        w.setDeathBlade(y.level >= 4 ? 2 : 1);
        w.setStyle(SlashWaveEntity.STYLE_CRIMSON);
        w.setPos(p.getX() + look.x * 1.0, p.getY() + 0.1, p.getZ() + look.z * 1.0);
        w.setDeltaMovement(look.scale(SlashWaveEntity.SPEED * 1.1));
        p.level().addFreshEntity(w);
        sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.6F, 0.3F);
        sound(p, SoundEvents.PLAYER_ATTACK_STRONG, 1.4F, 0.5F);
        sound(p, SoundEvents.WITHER_SHOOT, 0.6F, 0.6F);
        sound(p, SoundEvents.SOUL_ESCAPE, 1.6F, 0.4F);
        sound(p, SoundEvents.WARDEN_SONIC_BOOM, 0.5F, 0.7F);
    }

    // ================================================================== 赤黒く光る間: 通常攻撃に光波が乗る

    /** 刀の動きを始めた時（CombatManager から）。赤黒く光る間は、斬撃に光波が乗る */
    public static void onAttackMove(ServerPlayer p, KatanaAction action) {
        Buff b = BUFFS.get(p.getUUID());
        if (b == null || b.crimson <= 0 || YOMI.containsKey(p.getUUID())) return;
        int delay;
        float mult, scale;
        switch (action) {
            case LIGHT_1 -> { delay = 3; mult = 0.8F; scale = 1.3F; }
            case LIGHT_2 -> { delay = 2; mult = 0.8F; scale = 1.3F; }
            case LIGHT_3 -> { delay = 6; mult = 1.1F; scale = 1.7F; }
            case HEAVY -> { delay = 14; mult = 1.4F; scale = 2.0F; }
            default -> { return; }
        }
        MeishiTechs.later(p, delay, pl -> {
            if (!(pl.getMainHandItem().getItem() instanceof KatanaItem)) return;
            Vec3 look = pl.getLookAngle();
            SlashWaveEntity w = new SlashWaveEntity(ModEntities.SLASH_WAVE.get(), pl.level());
            w.setOwner(pl);
            w.setDamage(MeishiTechs.baseDamage(pl) * mult);
            w.setWaveScale(scale);
            w.setStyle(SlashWaveEntity.STYLE_CRIMSON);
            // 斬り方に合わせて傾ける（袈裟・斬り上げ・唐竹・横一文字）
            w.setRoll(switch (action) { case LIGHT_1 -> -35F; case LIGHT_2 -> 35F; case LIGHT_3 -> 90F; default -> 0F; });
            w.setPos(pl.getX() + look.x * 0.8, pl.getY() + 0.25, pl.getZ() + look.z * 0.8);
            w.setDeltaMovement(look.scale(SlashWaveEntity.SPEED * 0.9));
            pl.level().addFreshEntity(w);
            pl.serverLevel().playSound(null, pl.getX(), pl.getY(), pl.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.6F);
            pl.serverLevel().playSound(null, pl.getX(), pl.getY(), pl.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.4F, 0.8F);
        });
    }

    // ================================================================== 毎tick・後始末

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Movie m = MOVIES.get(p.getUUID());
        if (m != null) tickMovie(p, m);
        Yomi y = YOMI.get(p.getUUID());
        if (y != null) tickYomi(p, y);
        Buff b = BUFFS.get(p.getUUID());
        if (b != null) tickBuff(p, b);
    }

    /** ムービーの間は傷を負わない */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttacked(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && MOVIES.containsKey(p.getUUID())) event.setCanceled(true);
    }

    private static void clear(ServerPlayer p) {
        MOVIES.remove(p.getUUID());
        YOMI.remove(p.getUUID());
        endBuff(p);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) clear(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) clear(p);
    }

    @SubscribeEvent
    public static void onChangeDim(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) clear(p);
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        MOVIES.clear();
        YOMI.clear();
        BUFFS.clear();
    }
}
