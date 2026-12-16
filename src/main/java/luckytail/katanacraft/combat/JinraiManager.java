package luckytail.katanacraft.combat;

import luckytail.katanacraft.Config;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.ShidenItem;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CJinraiPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 奥義「紫電・迅雷降臨」（サーバー側）。
 *  刀に宿る雷獣の力を身に降ろし、雷の速さで駆ける。
 *  - 八芒星4つ・ゲージ満タンで発動。発動中はゲージが減り続け、尽きると終わる（最大20秒）
 *  - シフト長押しで途中解除
 *  - 刀の段階で速くなる。一人で遊んでいる時は、Lv.3 以上で周りの時間が遅くなる
 *  - 空中でジャンプすると、視線の方へ瞬く（クライアント側で動かし、ここでは落下距離を消す）
 *  - 終わった後、使った時間に応じて最大体力が一時的に減る（雷の反動）
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class JinraiManager {
    private JinraiManager() {}

    /** 最大の長さ (ticks)。ゲージ満タンがこの時間で尽きる */
    public static final int MAX_TICKS = 400;
    /** シフトをこの時間押し続けると解除 */
    public static final int CANCEL_HOLD = 14;
    /** ゲージが尽きるこの時間前から、終わりの音を鳴らし始める（音の長さ 約1.9秒） */
    public static final int END_SOUND_LEAD = 30;
    /** 時間を遅くする範囲 */
    public static final double SLOW_RANGE = 96;

    private static final UUID SPEED_ID = UUID.fromString("9d2c7a51-3f0e-4b6a-8e1d-5a7c2b9f0e44");
    private static final UUID ARMOR_ID = UUID.fromString("2b6e1f93-8c4d-4a7e-b5f0-3d9a6c1e7b25");
    private static final UUID TOUGH_ID = UUID.fromString("7e3a9c14-5b2f-4d8e-9a61-0c4f8b2d6e39");
    /** Lv.5 で、気付かれていない敵に狙われなくなる範囲（発動時に、すでに狙っている敵を調べる） */
    private static final double AWARE_RANGE = 64;
    private static final DustParticleOptions GREEN = new DustParticleOptions(new Vector3f(0.45F, 1F, 0.6F), 0.8F);
    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.7F, 0.45F, 1F), 0.8F);

    /** 刀の段階ごとの速さ（基本の移動速度に足す割合） Lv.0〜5 */
    private static final double[] SPEED = {0.5, 0.5, 0.5, 0.7, 0.9, 1.1};
    /** 刀の段階ごとの防御（防具ポイント / 防具強度） Lv.0〜5 */
    private static final double[] ARMOR = {4, 4, 4, 6, 8, 10};
    private static final double[] TOUGHNESS = {1, 1, 1, 2, 3, 4};
    /** この段階から、気付かれていない敵に狙われなくなる */
    public static final int STEALTH_LEVEL = 5;
    /** 発動中の体幹の減り（攻撃・ガードで削られる量）の倍率 */
    public static final float POSTURE_COST_MULT = 0.65F;

    /** 1回の空中で瞬ける回数（刀の段階 - 1。Lv.2 で1回、Lv.5 で4回） */
    public static int blinks(int level) {
        return Math.max(1, level - 1);
    }
    /** 刀の段階ごとの、周りの時間の遅さ（0.3 = 30% 遅い） */
    private static final float[] SLOW = {0F, 0F, 0F, 0.3F, 0.5F, 0.8F};

    static final class Active {
        final int level;
        final float slow;
        int ticks;
        int sneak;
        /** Lv.5: こちらに気付いている敵（発動時に狙っていた・こちらから攻撃した） */
        final java.util.Set<UUID> aware = new java.util.HashSet<>();
        /** 終わりの音（スローモーション終了）を鳴らしたか */
        boolean endSound;
        Active(int level, float slow) {
            this.level = level;
            this.slow = slow;
        }
    }

    private static final Map<UUID, Active> ACTIVE = new ConcurrentHashMap<>();

    public static boolean isActive(Entity e) {
        return !e.level().isClientSide && ACTIVE.containsKey(e.getUUID());
    }

    // ------------------------------------------------------------------ 発動

    public static boolean canStart(ServerPlayer p) {
        ItemStack st = p.getMainHandItem();
        CombatState s = CombatManager.get(p);
        return p.isAlive() && !p.isSpectator() && !isActive(p) && !UltimateManager.isBusy(p) && !ChikuraiManager.isActive(p) && !RaikyoManager.isActive(p)
                && st.getItem() instanceof luckytail.katanacraft.item.KatanaItem && KatanaSoul.isActive(st, KatanaTechnique.JINRAI)
                && KatanaSoul.stars(st) >= KatanaTechnique.JINRAI.starCost
                && s.ultGauge >= CombatManager.ULT_GAUGE_MAX
                && !p.hasEffect(ModEffects.GUARD_BREAK.get());
    }

    public static void tryStart(ServerPlayer p) {
        if (!canStart(p)) return;
        ItemStack st = p.getMainHandItem();
        int level = KatanaSoul.level(st);
        boolean solo = p.server.getPlayerCount() <= 1 && Config.JINRAI_SLOW_TIME.get();
        float slow = solo ? SLOW[Mth.clamp(level, 0, SLOW.length - 1)] : 0F;

        KatanaSoul.setStars(st, KatanaSoul.stars(st) - KatanaTechnique.JINRAI.starCost);
        luckytail.katanacraft.enchant.KatanaEnchants.refundStars(p, st, KatanaTechnique.JINRAI.starCost);
        CombatState s = CombatManager.get(p);
        s.ultGauge = CombatManager.ULT_GAUGE_MAX;
        s.dirty = true;
        Active act = new Active(level, slow);
        ACTIVE.put(p.getUUID(), act);
        ServerLevel sl = p.serverLevel();
        if (level >= STEALTH_LEVEL) {
            // すでにこちらを狙っている敵は「気付いている」
            for (net.minecraft.world.entity.Mob m : sl.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(AWARE_RANGE))) {
                if (m.getTarget() == p) act.aware.add(m.getUUID());
            }
        }

        int lv = Mth.clamp(level, 0, SPEED.length - 1);
        modifier(p, Attributes.MOVEMENT_SPEED, SPEED_ID, SPEED[lv], AttributeModifier.Operation.MULTIPLY_BASE);
        modifier(p, Attributes.ARMOR, ARMOR_ID, ARMOR[lv], AttributeModifier.Operation.ADDITION);
        modifier(p, Attributes.ARMOR_TOUGHNESS, TOUGH_ID, TOUGHNESS[lv], AttributeModifier.Operation.ADDITION);

        sl.playSound(null, p.getX(), p.getY(), p.getZ(), luckytail.katanacraft.registry.ModSounds.JINRAI_START.get(), SoundSource.PLAYERS, 1.2F, 1F);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.4F, 1.8F);
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY(1.0), p.getZ(), 80, 0.6, 1.0, 0.6, 0.6);
        sl.sendParticles(GREEN, p.getX(), p.getY(0.5), p.getZ(), 40, 0.8, 0.8, 0.8, 0.0);
        p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);

        send(p, true, slow, level);
    }

    private static void modifier(ServerPlayer p, net.minecraft.world.entity.ai.attributes.Attribute attr, UUID id, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        inst.removeModifier(id);
        inst.addTransientModifier(new AttributeModifier(id, "katanacraft_jinrai", amount, op));
    }

    private static void unmodifier(ServerPlayer p, net.minecraft.world.entity.ai.attributes.Attribute attr, UUID id) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst != null) inst.removeModifier(id);
    }

    /** 終わる。使った時間に応じて雷の反動（最大体力の減少）を受ける */
    public static void end(ServerPlayer p, boolean penalty) {
        Active a = ACTIVE.remove(p.getUUID());
        if (a == null) return;
        unmodifier(p, Attributes.MOVEMENT_SPEED, SPEED_ID);
        unmodifier(p, Attributes.ARMOR, ARMOR_ID);
        unmodifier(p, Attributes.ARMOR_TOUGHNESS, TOUGH_ID);
        // ゲージは減ったところまで（途中で解除したら、残りはそのまま）
        CombatState s = CombatManager.get(p);
        s.dirty = true;
        if (!a.endSound && p.isAlive()) playEnd(p);

        if (penalty && p.isAlive()) {
            float f = Mth.clamp(a.ticks / (float) MAX_TICKS, 0F, 1F);
            int maxHearts = Config.JINRAI_MAX_HEARTS_LOST.get();
            int hearts = maxHearts <= 0 ? 0 : Mth.clamp(Mth.ceil(maxHearts * f), 1, maxHearts);
            int duration = Math.max(100, Math.round(Config.JINRAI_MAX_PENALTY_SECONDS.get() * 20 * f));
            // 最大体力 1 ハートは残す
            hearts = Math.min(hearts, Math.max(0, (int) ((p.getMaxHealth() - 2F) / 2F)));
            if (hearts > 0) {
                MobEffectInstance old = p.getEffect(ModEffects.JINRAI_BACKLASH.get());
                if (old != null) {
                    hearts = Math.max(hearts, old.getAmplifier() + 1);
                    duration = Math.max(duration, old.getDuration());
                    p.removeEffect(ModEffects.JINRAI_BACKLASH.get());
                }
                p.addEffect(new MobEffectInstance(ModEffects.JINRAI_BACKLASH.get(), duration, hearts - 1, false, false, true));
            }
            ServerLevel sl = p.serverLevel();
            sl.sendParticles(ParticleTypes.SMOKE, p.getX(), p.getY(1.0), p.getZ(), 20, 0.4, 0.6, 0.4, 0.02);
        }
        send(p, false, 0F, 0);
    }

    private static void playEnd(ServerPlayer p) {
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), luckytail.katanacraft.registry.ModSounds.JINRAI_END.get(),
                SoundSource.PLAYERS, 1.2F, 1F);
    }

    private static void send(ServerPlayer p, boolean active, float slow, int level) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new S2CJinraiPacket(p.getId(), active, slow, level));
    }

    /** 空中の瞬き（クライアントから） */
    public static void onDash(ServerPlayer p) {
        if (!isActive(p)) return;
        p.fallDistance = 0F;
        ServerLevel sl = p.serverLevel();
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.PLAYERS, 0.7F, 1.9F);
        sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.PLAYERS, 0.5F, 1.6F);
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY(0.5), p.getZ(), 25, 0.3, 0.5, 0.3, 0.4);
    }

    // ------------------------------------------------------------------ 毎tick

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a == null) return;
        if (!p.isAlive() || !(p.getMainHandItem().getItem() instanceof luckytail.katanacraft.item.KatanaItem) || UltimateManager.isBusy(p)) {
            end(p, p.isAlive());
            return;
        }
        a.ticks++;
        p.fallDistance = Math.min(p.fallDistance, 3F); // 雷の速さで駆けても、落下はやわらかく

        CombatState s = CombatManager.get(p);
        s.ultGauge = Math.max(0F, s.ultGauge - CombatManager.ULT_GAUGE_MAX / MAX_TICKS);
        if (p.tickCount % 4 == 0) s.dirty = true;

        // ゲージが尽きる少し前から、終わりの音
        float perTick = CombatManager.ULT_GAUGE_MAX / MAX_TICKS;
        if (!a.endSound && s.ultGauge <= perTick * END_SOUND_LEAD) {
            a.endSound = true;
            playEnd(p);
        }

        // シフト長押しで解除
        a.sneak = p.isShiftKeyDown() ? a.sneak + 1 : 0;
        if (s.ultGauge <= 0F || a.sneak >= CANCEL_HOLD) {
            end(p, true);
            return;
        }

        // 体から散る雷
        ServerLevel sl = p.serverLevel();
        if (p.tickCount % 2 == 0) {
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY(0.5), p.getZ(), 2, 0.35, 0.5, 0.35, 0.15);
            sl.sendParticles(p.tickCount % 4 == 0 ? GREEN : VIOLET, p.getX(), p.getY(0.4), p.getZ(), 1, 0.3, 0.4, 0.3, 0.0);
        }
        if (p.tickCount % 23 == 0) {
            sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIREWORK_ROCKET_TWINKLE_FAR, SoundSource.PLAYERS, 0.25F, 1.8F);
        }
    }

    /**
     * 迅雷降臨の間は落下ダメージを受けない。
     * （ゲーム速度方式では、サーバーの1tickの間に手元の移動が何回も届くので、tick ごとに落下距離を
     *   抑えるだけでは着地までに落下距離がたまってしまう。着地の時に直接打ち消す）
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFall(net.minecraftforge.event.entity.living.LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && ACTIVE.containsKey(p.getUUID())) {
            event.setDistance(0F);
            event.setDamageMultiplier(0F);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) end(p, false);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) end(p, true);
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) end(p, true);
    }

    /** 新しく見え始めたプレイヤーにも、迅雷降臨の最中であることを伝える */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer viewer) {
            Active a = ACTIVE.get(target.getUUID());
            if (a != null) ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), new S2CJinraiPacket(target.getId(), true, a.slow, a.level));
        }
    }

    // ------------------------------------------------------------------ Lv.5: 気付かれていなければ狙われない

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onChangeTarget(net.minecraftforge.event.entity.living.LivingChangeTargetEvent event) {
        if (!(event.getNewTarget() instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a == null || a.level < STEALTH_LEVEL) return;
        if (!a.aware.contains(event.getEntity().getUUID())) event.setCanceled(true);
    }

    /** こちらから攻撃した敵には気付かれる */
    @SubscribeEvent
    public static void onHurt(net.minecraftforge.event.entity.living.LivingHurtEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p)) return;
        Active a = ACTIVE.get(p.getUUID());
        if (a != null) a.aware.add(event.getEntity().getUUID());
    }

    // ------------------------------------------------------------------ 周りの時間を遅くする（一人の時だけ）

    /** この世界で、周りの時間がどれだけ遅いか（0 = 普通）。近くにいる迅雷降臨の使用者 */
    private static float slowAt(Level level, Vec3 pos) {
        if (ACTIVE.isEmpty()) return 0F;
        float best = 0F;
        for (Player pl : level.players()) {
            Active a = ACTIVE.get(pl.getUUID());
            if (a != null && a.slow > best && pl.position().distanceToSqr(pos) < SLOW_RANGE * SLOW_RANGE) best = a.slow;
        }
        return best;
    }

    /** 迅雷降臨の遅い時間の影響を受けないもの: 加速している（残像が出ている）第二形態の雷獣 */
    public static boolean immuneToSlow(Entity e) {
        return e instanceof luckytail.katanacraft.entity.raiju.RaijuEntity r && r.isPhase2() && !r.isDeadOrDying();
    }

    /** この tick を飛ばすか（旧方式。今は使わない） */
    public static boolean skipTick(long gameTime, float slow) {
        return false;
    }

    // ---- ゲーム速度: サーバーの1tickを長くして、世界ごと遅くする ----
    //  使用者は手元（クライアント）で動くので普段の速さのまま。刀の動き・ゲージなど使用者の処理は、
    //  遅くなった分だけ余分に進めて、実際の時間どおりにする。第二形態の雷獣と、自分の飛び道具も同じ。

    private static java.lang.reflect.Field nextTickField;
    private static boolean nextTickTried;
    private static long tickStart;
    private static double extraAcc;

    /** 今、世界をどれだけ遅くしているか（一人で遊んでいて、迅雷降臨 Lv.3 以上の時だけ） */
    public static float worldSlow(net.minecraft.server.MinecraftServer server) {
        if (ACTIVE.isEmpty() || server.getPlayerCount() != 1) return 0F;
        float best = 0F;
        for (Active a : ACTIVE.values()) best = Math.max(best, a.slow);
        return best;
    }

    /** MinecraftServer の「次の tick の時刻」（ミリ秒）の欄 */
    private static java.lang.reflect.Field nextTickField(net.minecraft.server.MinecraftServer server) {
        if (nextTickTried) return nextTickField;
        nextTickTried = true;
        for (String n : new String[] {"nextTickTime", "f_129726_"}) {
            try {
                java.lang.reflect.Field f = net.minecraft.server.MinecraftServer.class.getDeclaredField(n);
                if (f.getType() == long.class) {
                    f.setAccessible(true);
                    return nextTickField = f;
                }
            } catch (Throwable ignored) {
            }
        }
        // 名前が変わっている環境（配布版）: getNextTickTime() と同じ値を持つ欄を探す（tick の始まりなら1つに決まる）
        long want = server.getNextTickTime();
        for (java.lang.reflect.Field f : net.minecraft.server.MinecraftServer.class.getDeclaredFields()) {
            if (f.getType() != long.class || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            try {
                f.setAccessible(true);
                if (f.getLong(server) == want) {
                    nextTickField = f;
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        Katanacraft.LOGGER.info("[KatanaCraft] next tick field: {}", nextTickField != null ? nextTickField.getName() : "not found");
        return nextTickField;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        net.minecraft.server.MinecraftServer server = event.getServer();
        if (event.phase == TickEvent.Phase.START) {
            tickStart = net.minecraft.Util.getMillis();
            nextTickField(server); // 書き換える前に一度見つけておく
            return;
        }
        float slow = worldSlow(server);
        if (slow <= 0F) {
            extraAcc = 0;
            return;
        }
        double speed = Math.max(0.05, 1.0 - slow);
        java.lang.reflect.Field f = nextTickField(server);
        if (f != null) {
            try {
                long want = tickStart + Math.round(50.0 / speed);
                if (f.getLong(server) < want) f.setLong(server, want);
            } catch (Throwable ignored) {
            }
        }
        // 遅くなった分を取り戻す（使用者・自分の飛び道具・第二形態の雷獣）
        extraAcc += 1.0 / speed - 1.0;
        int extra = (int) extraAcc;
        extraAcc -= extra;
        for (int k = 0; k < extra; k++) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (!ACTIVE.containsKey(p.getUUID())) continue;
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new TickEvent.PlayerTickEvent(TickEvent.Phase.START, p));
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, p));
                if (!ACTIVE.containsKey(p.getUUID())) continue;
                ServerLevel sl = p.serverLevel();
                for (Entity e : sl.getEntities((Entity) null, p.getBoundingBox().inflate(SLOW_RANGE),
                        e -> !e.isRemoved() && !e.isPassenger() && (immuneToSlow(e)
                                || (e instanceof Projectile pr && pr.getOwner() != null && ACTIVE.containsKey(pr.getOwner().getUUID()))))) {
                    e.setOldPosAndRot();
                    e.tickCount++;
                    e.tick();
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        releaseAll();
    }

    public static void releaseAll() {
        ACTIVE.clear();
        extraAcc = 0;
    }
}
