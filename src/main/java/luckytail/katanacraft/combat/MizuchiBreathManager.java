package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CMizuchiBreathPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.registry.ModSounds;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「鎖蛇・水蛟ノ息吹」（サーバー側）。まわりの水を身に取り込み、蒸気機関のように体の中で沸かして、体を強くする。
 * 効き目は状態異常「蒸気」（ModEffects.STEAM）: 移動が速くなり、受ける傷が少し減る。それだけの、単純な強化。
 * 慈雨（MizuchiRainManager）の間に使うと、倍の長さになる。
 * 刀を持ち替えても続く。もう一度使うと、残り時間が満ちた長さに戻る。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MizuchiBreathManager {
    private MizuchiBreathManager() {}

    /** 水を取り込む長さ・蒸気が噴いた後の隙（tick）。体の動き（tools/player_anim/ougi_meishi.py の mizuchi_breath）と合わせる */
    public static final int INHALE = 26, AFTER = 6;
    /** 続く長さ（tick） */
    public static final int TIME = 600;
    /** 移動の速さに足す割合・受ける傷の減る割合 */
    public static final double SPEED = 0.4;
    public static final float RESIST = 0.2F;

    private static final UUID SLOW_ID = UUID.fromString("0c9e4f57-3a1b-4d86-b2f7-81d5e6a3c920");
    /** 取り込んでいる人と、始めてからの tick */
    private static final Map<UUID, Integer> CASTS = new ConcurrentHashMap<>();

    /** 取り込んでいる間（斬る・ガードはできない） */
    public static boolean casting(Entity e) {
        return !e.level().isClientSide && CASTS.containsKey(e.getUUID());
    }

    public static void tryStart(ServerPlayer p) {
        if (MizuchiFangManager.busy(p) || !MeishiTechs.canStart(p, KatanaTechnique.MIZUCHI_BREATH)) return;
        MeishiTechs.consume(p, KatanaTechnique.MIZUCHI_BREATH);
        CASTS.put(p.getUUID(), 0);
        CombatState s = CombatManager.get(p);
        s.sheatheTimer = 0;
        s.guardHeld = false;
        s.parryTicks = 0;
        s.dirty = true;
        slow(p, true);
        send(p, S2CMizuchiBreathPacket.INHALE, 0);
        sound(p, ModSounds.MIZUCHI_BREATH_IN.get(), 0.9F);
    }

    private static void slow(ServerPlayer p, boolean on) {
        AttributeInstance ai = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (ai == null) return;
        if (ai.getModifier(SLOW_ID) != null) ai.removeModifier(SLOW_ID);
        if (on) ai.addTransientModifier(new AttributeModifier(SLOW_ID, "Mizuchi breath", -0.7, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    private static void finish(ServerPlayer p) {
        if (CASTS.remove(p.getUUID()) == null) return;
        slow(p, false);
        CombatManager.get(p).dirty = true;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Integer t = CASTS.get(p.getUUID());
        if (t == null || UltimateManager.isFrozen(p)) return;
        // 刀を持ち替えた・崩された: 水は散る
        if (!p.isAlive() || p.isSpectator() || t < INHALE && (!KatanaItem.isHoldingKatana(p) || p.hasEffect(ModEffects.GUARD_BREAK.get()))) {
            if (t < INHALE) {
                send(p, S2CMizuchiBreathPacket.CANCEL, 0);
                sound(p, SoundEvents.PLAYER_SPLASH, 0.6F);
            }
            finish(p);
            return;
        }
        p.setSprinting(false);
        CASTS.put(p.getUUID(), ++t);
        if (t == INHALE) {
            // 粒（渦巻き）は出さず、蒸気だけを見せる
            int time = MizuchiRainManager.raining(p) ? TIME * MizuchiRainManager.STEAM_TIME : TIME;
            p.addEffect(new MobEffectInstance(ModEffects.STEAM.get(), time, 0, false, false, true));
            send(p, S2CMizuchiBreathPacket.IGNITE, time);
            sound(p, ModSounds.MIZUCHI_STEAM.get(), 1.1F);
            sound(p, SoundEvents.FIRE_EXTINGUISH, 0.5F);
            slow(p, false);
        }
        if (t >= INHALE + AFTER) finish(p);
    }

    /** 雨を呼んだ: もう蒸気をまとっていれば、雨の中で使った時と同じだけ延ばす */
    static void extend(ServerPlayer p) {
        MobEffectInstance i = p.getEffect(ModEffects.STEAM.get());
        if (i == null) return;
        int time = Math.min(TIME * MizuchiRainManager.STEAM_TIME, i.getDuration() + TIME * (MizuchiRainManager.STEAM_TIME - 1));
        if (time <= i.getDuration()) return;
        p.addEffect(new MobEffectInstance(ModEffects.STEAM.get(), time, 0, false, false, true));
        send(p, S2CMizuchiBreathPacket.STEAM, time);
    }

    /** 受ける傷が少し減る（奈落・飢えなど、耐性の効かないものは別） */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide || !e.hasEffect(ModEffects.STEAM.get())) return;
        if (event.getSource().is(DamageTypeTags.BYPASSES_RESISTANCE) || event.getSource().is(DamageTypeTags.BYPASSES_EFFECTS)) return;
        event.setAmount(event.getAmount() * (1F - RESIST));
    }

    // ------------------------------------------------------------------ 蒸気の見た目を知らせる

    @SubscribeEvent
    public static void onRemoved(MobEffectEvent.Remove event) {
        if (event.getEffect() == ModEffects.STEAM.get() && event.getEntity() instanceof ServerPlayer p) stop(p);
    }

    @SubscribeEvent
    public static void onExpired(MobEffectEvent.Expired event) {
        if (event.getEffectInstance() != null && event.getEffectInstance().getEffect() == ModEffects.STEAM.get()
                && event.getEntity() instanceof ServerPlayer p) stop(p);
    }

    private static void stop(ServerPlayer p) {
        send(p, S2CMizuchiBreathPacket.STOP, 0);
    }

    @SubscribeEvent
    public static void onTrack(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof ServerPlayer p) || !(event.getEntity() instanceof ServerPlayer to)) return;
        MobEffectInstance i = p.getEffect(ModEffects.STEAM.get());
        if (i != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), new S2CMizuchiBreathPacket(S2CMizuchiBreathPacket.STEAM, p.getId(), i.getDuration()));
    }

    private static void send(ServerPlayer p, int kind, int ticks) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new S2CMizuchiBreathPacket(kind, p.getId(), ticks));
    }

    private static void sound(ServerPlayer p, SoundEvent s, float volume) {
        p.level().playSound(null, p.getX(), p.getY() + 1, p.getZ(), s, SoundSource.PLAYERS, volume, 1F);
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
