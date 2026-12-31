package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CTamaguiPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「冥糸・魂喰（たまぐい）」（サーバー側）。まわりの敵へ魂の糸を刺し、脈打つように魂を吸い上げ、最後に一息に引き抜く。
 *  - 与えたダメージの一部が、糸を伝って戻り、体力になる。敵が多いほど大きく治る
 *  - 強い敵 1 体が相手でも治るように、敵の数で決まる最低の回復量がある（floor）
 *  - 途中で倒した敵からは、残りの分をまとめて喰らう
 *  - 吸っている間は歩みが遅く、斬る・ガードはできない。刀を持ち替えるか、崩されると糸が切れる
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class TamaguiManager {
    private TamaguiManager() {}

    /** 糸が刺さる・最初に吸う・吸う間隔・引き抜く・終わり（tick）。体の動き（tools/player_anim/ougi_meishi.py の tamagui）と合わせる */
    public static final int STAB = 13, FIRST = 20, GAP = 8, RIP = 68, END = 84;
    /** 吸う回数（引き抜く前まで） */
    public static final int PULSES = 6;
    /** 魂が、糸を伝って届くまで（tick） */
    public static final int FLOW = 6;
    /** 糸が届く距離・切れる距離・刺せる数 */
    public static final double RANGE = 12, BREAK = 20;
    public static final int MAX = 8;
    /** 1 回の威力（攻撃力に掛ける）・引き抜く時は何回分か */
    private static final float POWER = 0.35F;
    private static final int RIP_UNITS = 3, UNITS = PULSES + RIP_UNITS;
    /** 与えたダメージのうち、体力になる割合 */
    public static final float DRAIN = 0.25F;

    /** 敵の数で決まる、最低の回復量（最大体力に対して。1 体 50%、5 体で 100%） */
    public static float floor(int foes) {
        return Math.min(1F, 0.5F + 0.125F * (foes - 1));
    }

    private static final class Prey {
        final LivingEntity e;
        /** まだ吸っていない回数分 */
        int left = UNITS;

        Prey(LivingEntity e) {
            this.e = e;
        }
    }

    private static final class Cast {
        final float power, share;
        final List<Prey> prey;
        int t;

        Cast(float power, List<Prey> prey) {
            this.power = power;
            this.prey = prey;
            share = floor(prey.size()) / prey.size() / UNITS;
        }
    }

    private static final Map<UUID, Cast> CASTS = new ConcurrentHashMap<>();
    private static final UUID SLOW_ID = UUID.fromString("5f0d9a62-3c7b-4be8-a1f4-e86d2c57b093");

    private static void slow(ServerPlayer p, boolean on) {
        AttributeInstance ai = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (ai == null) return;
        if (ai.getModifier(SLOW_ID) != null) ai.removeModifier(SLOW_ID);
        if (on) ai.addTransientModifier(new AttributeModifier(SLOW_ID, "Tamagui", -0.7, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    /** 魂を吸っている間（斬る・ガードはできない） */
    public static boolean casting(Entity e) {
        return !e.level().isClientSide && CASTS.containsKey(e.getUUID());
    }

    public static void tryStart(ServerPlayer p) {
        if (MizuchiFangManager.busy(p) || !MeishiTechs.canStart(p, KatanaTechnique.TAMAGUI)) return;
        List<Prey> prey = new ArrayList<>();
        p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(RANGE), e -> MeishiTechs.isFoe(p, e) && reach(p, e) <= RANGE && p.hasLineOfSight(e))
                .stream().sorted(Comparator.comparingDouble(e -> reach(p, e))).limit(MAX).forEach(e -> prey.add(new Prey(e)));
        if (prey.isEmpty()) {       // 喰らう魂がなければ、星を使わない
            p.displayClientMessage(Component.translatable("msg.katanacraft.tamagui_none"), true);
            return;
        }
        MeishiTechs.consume(p, KatanaTechnique.TAMAGUI);
        CASTS.put(p.getUUID(), new Cast(MeishiTechs.baseDamage(p) * POWER + KatanaSoul.level(p.getMainHandItem()) * 0.5F, prey));
        CombatState s = CombatManager.get(p);
        s.sheatheTimer = 0;
        s.guardHeld = false;
        s.parryTicks = 0;
        s.dirty = true;
        slow(p, true);
        send(p, S2CTamaguiPacket.START, prey);
        sound(p, SoundEvents.SOUL_ESCAPE, 1.4F, 0.5F);
        sound(p, SoundEvents.SPIDER_AMBIENT, 0.8F, 0.5F);
    }

    /** 体の大きな敵は、体の表面までの距離で測る */
    private static double reach(ServerPlayer p, LivingEntity e) {
        return Math.sqrt(e.getBoundingBox().distanceToSqr(p.getEyePosition()));
    }

    private static void finish(ServerPlayer p) {
        if (CASTS.remove(p.getUUID()) == null) return;
        slow(p, false);
        CombatManager.get(p).dirty = true;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Cast c = CASTS.get(p.getUUID());
        if (c == null || UltimateManager.isFrozen(p)) return;
        int t = ++c.t;
        if (!p.isAlive() || p.isSpectator() || t < RIP && (!KatanaItem.isHoldingKatana(p) || p.hasEffect(ModEffects.GUARD_BREAK.get()))) {
            cut(p);
            return;
        }
        if (t >= END) {
            finish(p);
            return;
        }
        p.setSprinting(false);
        if (t > RIP) return;
        c.prey.removeIf(q -> !q.e.isAlive() || q.e.isRemoved() || q.e.level() != p.level() || reach(p, q.e) > BREAK);
        if (c.prey.isEmpty()) {     // みな倒れた・逃げた
            cut(p);
            return;
        }
        if (t == STAB) {
            for (Prey q : c.prey) {
                q.e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, RIP - STAB, 2, false, false));
                sound(q.e, SoundEvents.SPIDER_HURT, 0.5F, 1.6F);
            }
            sound(p, SoundEvents.WOOL_PLACE, 1.4F, 0.5F);
        }
        if (t >= FIRST && t < RIP && (t - FIRST) % GAP == 0 && (t - FIRST) / GAP < PULSES) pulse(p, c, 1);
        if (t == RIP) {
            pulse(p, c, RIP_UNITS);
            slow(p, false);
        }
    }

    /** ひと脈: すべての糸から魂を吸う */
    private static void pulse(ServerPlayer p, Cast c, int units) {
        boolean rip = units > 1;
        send(p, rip ? S2CTamaguiPacket.RIP : S2CTamaguiPacket.PULSE, c.prey);
        List<Prey> dead = new ArrayList<>();
        float heal = 0;
        for (Prey q : c.prey) {
            float before = q.e.getHealth() + q.e.getAbsorptionAmount();
            q.e.invulnerableTime = 0;
            boolean hit = q.e.hurt(p.damageSources().indirectMagic(p, p), c.power * units);       // 魂から直に奪うので、防具は効かない
            q.e.invulnerableTime = 0;
            int n = Math.min(units, q.left);
            q.left -= n;
            if (!q.e.isAlive()) {
                n += q.left;
                q.left = 0;
                dead.add(q);
            }
            if (!hit) continue;
            float dealt = Math.max(0, before - Math.max(0, q.e.getHealth() + q.e.getAbsorptionAmount()));
            heal += Math.max(dealt * DRAIN, p.getMaxHealth() * c.share * n);
            p.serverLevel().sendParticles(ParticleTypes.SCULK_SOUL, q.e.getX(), q.e.getY(0.6), q.e.getZ(), rip ? 6 : 2, 0.25, 0.3, 0.25, 0.03);
        }
        if (!dead.isEmpty() && !rip) send(p, S2CTamaguiPacket.DEVOUR, dead);
        if (heal > 0) {
            float h = heal;
            MeishiTechs.later(p, FLOW, pl -> {      // 魂が糸を伝って届いてから、体力になる
                pl.heal(h);
                sound(pl, SoundEvents.SOUL_ESCAPE, rip ? 1.6F : 0.8F, rip ? 0.7F : 1.2F);
            });
        }
        sound(p, SoundEvents.WARDEN_HEARTBEAT, rip ? 2F : 1.3F, rip ? 0.7F : 1.1F);
        if (rip) {
            sound(p, SoundEvents.PLAYER_ATTACK_STRONG, 1.2F, 0.5F);
            sound(p, SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.5F, 1.5F);
        }
    }

    /** 糸が切れて終わる */
    private static void cut(ServerPlayer p) {
        send(p, S2CTamaguiPacket.CUT, List.of());
        sound(p, SoundEvents.WOOL_BREAK, 1F, 0.7F);
        finish(p);
    }

    private static void send(ServerPlayer p, int kind, List<Prey> prey) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new S2CTamaguiPacket(kind, p.getId(), prey.stream().mapToInt(q -> q.e.getId()).toArray()));
    }

    private static void sound(Entity e, SoundEvent s, float volume, float pitch) {
        e.level().playSound(null, e.getX(), e.getY() + 1, e.getZ(), s, SoundSource.PLAYERS, volume, pitch);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) finish(p);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) finish(p);
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) finish(p);
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        CASTS.clear();
    }
}
