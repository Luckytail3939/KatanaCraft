package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CMizuchiRainPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.registry.ModSounds;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「鎖蛇・水蛟ノ慈雨（じう）」（サーバー側）。集めた水を蛇にして空へ昇らせ、雨雲を呼ぶ。雨雲は主に付いてきて、雨を降らせ続ける。
 * 効き目は状態異常「慈雨」（ModEffects.RAIN）。雨そのものは傷を負わせず、ほかの水の技を強くする:
 *  - 水蛟ノ匣: 水の減り方が半分になり（45 秒 → 90 秒）、攻撃が強くなる
 *  - 水蛟ノ息吹: 続く長さが倍になる（先に使っていても、雨を呼んだ時に延びる）
 *  - 水蛟ノ牙: 牙が大きくなり、威力・当たる太さ・届く距離・弾ける広さが増す
 *  - 水蛟ノ揺籃: 水の玉が割れにくくなり、早く多く治る（値は MizuchiCradleManager）
 * それぞれの技は raining() で確かめて、下の値を使う。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MizuchiRainManager {
    private MizuchiRainManager() {}

    /** 水を集めて空へ放つまで・放った後の隙（tick）。体の動き（tools/player_anim/ougi_meishi.py の mizuchi_rain）と合わせる */
    public static final int CALL = 22, AFTER = 8;
    /** 続く長さ（tick） */
    public static final int TIME = 1200;

    /** 匣: 水の減り方・攻撃の強さに掛ける値 */
    public static final float BOX_COST = 0.5F, BOX_POWER = 1.25F;
    /** 息吹: 続く長さに掛ける値 */
    public static final int STEAM_TIME = 2;
    /** 牙: 大きさ・威力・届く距離に掛ける値 */
    public static final double FANG_SIZE = 1.8, FANG_RANGE = 1.35;
    public static final float FANG_POWER = 1.5F;

    private static final UUID SLOW_ID = UUID.fromString("a1d3c7e4-5b28-4f90-8e6a-2c9f70b4d815");
    /** 雨を呼んでいる人と、始めてからの tick */
    private static final Map<UUID, Integer> CASTS = new ConcurrentHashMap<>();

    /** 雨の力を受けているか（クライアントでは、自分の分だけ分かる） */
    public static boolean raining(LivingEntity e) {
        return e.hasEffect(ModEffects.RAIN.get());
    }

    /** 雨を呼んでいる間（斬る・ガードはできない） */
    public static boolean casting(Entity e) {
        return !e.level().isClientSide && CASTS.containsKey(e.getUUID());
    }

    public static void tryStart(ServerPlayer p) {
        if (MizuchiFangManager.busy(p) || !MeishiTechs.canStart(p, KatanaTechnique.MIZUCHI_RAIN)) return;
        MeishiTechs.consume(p, KatanaTechnique.MIZUCHI_RAIN);
        CASTS.put(p.getUUID(), 0);
        CombatState s = CombatManager.get(p);
        s.sheatheTimer = 0;
        s.guardHeld = false;
        s.parryTicks = 0;
        s.dirty = true;
        slow(p, true);
        send(p, S2CMizuchiRainPacket.CALL, 0);
        sound(p, ModSounds.MIZUCHI_BREATH_IN.get(), 0.9F, 0.8F);
    }

    private static void slow(ServerPlayer p, boolean on) {
        AttributeInstance ai = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (ai == null) return;
        if (ai.getModifier(SLOW_ID) != null) ai.removeModifier(SLOW_ID);
        if (on) ai.addTransientModifier(new AttributeModifier(SLOW_ID, "Mizuchi rain", -0.7, AttributeModifier.Operation.MULTIPLY_TOTAL));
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
        if (!p.isAlive() || p.isSpectator() || t < CALL && (!KatanaItem.isHoldingKatana(p) || p.hasEffect(ModEffects.GUARD_BREAK.get()))) {
            if (t < CALL) {
                send(p, S2CMizuchiRainPacket.CANCEL, 0);
                sound(p, SoundEvents.PLAYER_SPLASH, 0.6F, 1F);
            }
            finish(p);
            return;
        }
        p.setSprinting(false);
        CASTS.put(p.getUUID(), ++t);
        if (t == CALL) {
            p.addEffect(new MobEffectInstance(ModEffects.RAIN.get(), TIME, 0, false, false, true));
            send(p, S2CMizuchiRainPacket.RISE, TIME);
            sound(p, ModSounds.MIZUCHI_FANG_FIRE.get(), 1.3F, 0.75F);
            MizuchiBreathManager.extend(p);
            slow(p, false);
        }
        if (t >= CALL + AFTER) finish(p);
    }

    // ------------------------------------------------------------------ 雨の見た目を知らせる

    @SubscribeEvent
    public static void onRemoved(MobEffectEvent.Remove event) {
        if (event.getEffect() == ModEffects.RAIN.get() && event.getEntity() instanceof ServerPlayer p) send(p, S2CMizuchiRainPacket.STOP, 0);
    }

    @SubscribeEvent
    public static void onExpired(MobEffectEvent.Expired event) {
        if (event.getEffectInstance() != null && event.getEffectInstance().getEffect() == ModEffects.RAIN.get()
                && event.getEntity() instanceof ServerPlayer p) send(p, S2CMizuchiRainPacket.STOP, 0);
    }

    @SubscribeEvent
    public static void onTrack(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof ServerPlayer p) || !(event.getEntity() instanceof ServerPlayer to)) return;
        MobEffectInstance i = p.getEffect(ModEffects.RAIN.get());
        if (i != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> to), new S2CMizuchiRainPacket(S2CMizuchiRainPacket.RAIN, p.getId(), i.getDuration()));
    }

    private static void send(ServerPlayer p, int kind, int ticks) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new S2CMizuchiRainPacket(kind, p.getId(), ticks));
    }

    private static void sound(ServerPlayer p, SoundEvent s, float volume, float pitch) {
        p.level().playSound(null, p.getX(), p.getY() + 1, p.getZ(), s, SoundSource.PLAYERS, volume, pitch);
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
