package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CMizuchiCradlePacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.registry.ModSounds;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 「鎖蛇・水蛟ノ揺籃（ようらん）」（サーバー側）。大きな水の玉に包まれ、中で丸くなって浮かびながら傷を癒やす、手軽な回復技。
 *  - 玉に包まれている間は動けない。敵の攻撃は、水が代わりに受ける。水がなくなると玉は割れ、そこで終わる（治した分は残る）
 *  - シフトを押し直すと、途中で出られる
 *  - 慈雨（MizuchiRainManager）の中では、水が倍になり、早く多く治る
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MizuchiCradleManager {
    private MizuchiCradleManager() {}

    /** 水が玉になるまで・癒える長さ（ふつう / 慈雨の中）・玉から出た後の隙（tick）。体の動き（tools/player_anim/ougi_meishi.py の mizuchi_cradle）と合わせる */
    public static final int FORM = 10, TIME = 60, TIME_RAIN = 40, AFTER = 8;
    /** 治る量（最大体力に対して。ふつう / 慈雨の中） */
    public static final float HEAL = 0.40F, HEAL_RAIN = 0.50F;
    /** 水が受けられるダメージ（+ 魂の段階ごと）・慈雨の中で掛ける値 */
    public static final float WATER = 10F, WATER_PER_LEVEL = 2F, WATER_RAIN = 2F;
    /** 治すのは何 tick ごとか */
    private static final int STEP = 4;

    private static final class Cast {
        final boolean rain;
        final float max;
        float water;
        /** 始めてからの tick・玉が消えた時刻（まだなら -1）・続けて受けない間（tick） */
        int t, over = -1, safe;
        /** 溜める時に押していたシフトを、一度離したか */
        boolean released;

        Cast(boolean rain, float water) {
            this.rain = rain;
            this.max = this.water = water;
        }

        int time() {
            return rain ? TIME_RAIN : TIME;
        }
    }

    private static final Map<UUID, Cast> CASTS = new ConcurrentHashMap<>();
    private static final UUID SLOW_ID = UUID.fromString("c7e2b1d4-90a6-4c3f-8d15-6b2f7ae4039c");

    private static void slow(ServerPlayer p, boolean on) {
        AttributeInstance ai = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (ai == null) return;
        if (ai.getModifier(SLOW_ID) != null) ai.removeModifier(SLOW_ID);
        if (on) ai.addTransientModifier(new AttributeModifier(SLOW_ID, "Mizuchi cradle", -1.0, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    /** 玉の中にいる間（斬る・ガードはできない） */
    public static boolean casting(Entity e) {
        return !e.level().isClientSide && CASTS.containsKey(e.getUUID());
    }

    public static void tryStart(ServerPlayer p) {
        if (MizuchiFangManager.busy(p) || !MeishiTechs.canStart(p, KatanaTechnique.MIZUCHI_CRADLE)) return;
        if (p.getHealth() >= p.getMaxHealth()) {       // 傷がなければ、星を使わない
            p.displayClientMessage(Component.translatable("msg.katanacraft.cradle_full"), true);
            return;
        }
        MeishiTechs.consume(p, KatanaTechnique.MIZUCHI_CRADLE);
        boolean rain = MizuchiRainManager.raining(p);
        float water = WATER + WATER_PER_LEVEL * KatanaSoul.level(p.getMainHandItem());
        Cast c = new Cast(rain, rain ? water * WATER_RAIN : water);
        CASTS.put(p.getUUID(), c);
        CombatState s = CombatManager.get(p);
        s.sheatheTimer = 0;
        s.guardHeld = false;
        s.parryTicks = 0;
        s.dirty = true;
        slow(p, true);
        p.clearFire();
        send(p, S2CMizuchiCradlePacket.FORM, c.time(), 1F);
        sound(p, ModSounds.MIZUCHI_BREATH_IN.get(), 0.9F, 1.25F);
        sound(p, SoundEvents.BUCKET_FILL, 0.8F, 0.7F);
    }

    private static void finish(ServerPlayer p) {
        if (CASTS.remove(p.getUUID()) == null) return;
        slow(p, false);
        CombatManager.get(p).dirty = true;
    }

    /** 玉が消える。how = S2CMizuchiCradlePacket の DONE / BROKEN / LEFT */
    private static void open(ServerPlayer p, Cast c, int how) {
        c.over = c.t;
        slow(p, false);
        send(p, S2CMizuchiCradlePacket.END, how, c.water / c.max);
        if (how == S2CMizuchiCradlePacket.BROKEN) {
            sound(p, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.2F, 0.9F);
            sound(p, SoundEvents.GLASS_BREAK, 0.5F, 0.6F);
        } else {
            sound(p, ModSounds.MIZUCHI_GUARD.get(), 0.9F, 1.1F);
            sound(p, SoundEvents.PLAYER_SPLASH, 0.7F, 1.2F);
            if (how == S2CMizuchiCradlePacket.DONE) sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1.4F, 0.8F);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Cast c = CASTS.get(p.getUUID());
        if (c == null || UltimateManager.isFrozen(p)) return;
        c.t++;
        if (c.safe > 0) c.safe--;
        if (c.over >= 0) {
            if (c.t - c.over >= AFTER || !p.isAlive()) finish(p);
            return;
        }
        if (!p.isAlive() || p.isSpectator()) {
            send(p, S2CMizuchiCradlePacket.END, S2CMizuchiCradlePacket.BROKEN, 0);
            finish(p);
            return;
        }
        p.setSprinting(false);
        p.fallDistance = 0;
        if (!p.isShiftKeyDown()) c.released = true;
        // 刀を持ち替えた・崩された・自分から出た
        if (!KatanaItem.isHoldingKatana(p) || p.hasEffect(ModEffects.GUARD_BREAK.get()) || c.released && p.isShiftKeyDown() && c.t > FORM) {
            open(p, c, S2CMizuchiCradlePacket.LEFT);
            return;
        }
        int h = c.t - FORM;
        if (h > 0 && h % STEP == 0) p.heal(p.getMaxHealth() * (c.rain ? HEAL_RAIN : HEAL) * STEP / c.time());
        if (h > 0 && h % 20 == 10) sound(p, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 0.6F, 1.1F);
        if (h >= c.time()) open(p, c, S2CMizuchiCradlePacket.DONE);
    }

    /** 敵の攻撃は、水が代わりに受ける。奈落・飢え・毒などは防げない */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttacked(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Cast c = CASTS.get(p.getUUID());
        if (c == null || c.over >= 0 || p.isInvulnerable() || p.getAbilities().invulnerable) return;
        DamageSource s = event.getSource();
        if (s.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        boolean doused = s.is(DamageTypeTags.IS_FIRE) || s.is(DamageTypeTags.IS_FALL);
        if (!doused && s.getEntity() == null && s.getDirectEntity() == null && !s.is(DamageTypeTags.IS_EXPLOSION)) return;
        event.setCanceled(true);
        if (doused && s.getEntity() == null || c.safe > 0) return;       // 続けざまの攻撃は、ふつうの無敵時間と同じように 1 回と数える
        c.safe = 10;
        c.water -= event.getAmount();
        if (c.water <= 0) {
            c.water = 0;
            open(p, c, S2CMizuchiCradlePacket.BROKEN);
            return;
        }
        send(p, S2CMizuchiCradlePacket.HIT, 0, c.water / c.max);
        sound(p, SoundEvents.PLAYER_SPLASH, 0.9F, 0.8F);
    }

    private static void send(ServerPlayer p, int kind, int a, float water) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new S2CMizuchiCradlePacket(kind, p.getId(), a, water));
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
