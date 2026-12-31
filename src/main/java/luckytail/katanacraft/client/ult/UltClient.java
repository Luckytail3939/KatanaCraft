package luckytail.katanacraft.client.ult;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.combat.UltimateManager;
import luckytail.katanacraft.item.ShidenItem;
import luckytail.katanacraft.network.C2SUltimatePacket;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CFreezePacket;
import luckytail.katanacraft.network.S2CUltimatePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 奥義のクライアント側。
 *  - 溜め（シフト長押し）とロックオン、右クリックで発動
 *  - 届いた領域（ClientDomain）の時間管理。演出・カメラ・白黒はこの時間を見て描く
 *  - 止まった時の中にいる間は、動けない・視点も動かせない
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class UltClient {
    private UltClient() {}

    /** 溜めにかかる時間 (ticks) */
    public static final int CHARGE_TICKS = 20;

    /** 届いた領域 */
    public static final class ClientDomain {
        public final int casterId;
        public final Vec3 center;
        public final float yaw;
        public final int targetId;
        public Vec3 targetPos;
        public final float radius;
        /** 技名を出すか（サーバーの設定） */
        public final boolean title;
        public final long start;
        public long resumeAt = -1;
        public boolean local;
        public boolean ended;
        public long endAt = -1;
        final java.util.Set<String> played = new java.util.HashSet<>();

        ClientDomain(S2CUltimatePacket p, long now) {
            this.casterId = p.casterId;
            this.center = p.center;
            this.yaw = p.yaw;
            this.targetId = p.targetId;
            Vec3 tp = p.targetPos;
            // 固有結界では、狙った敵は湖面（技を放つ者の足元の高さ）に立って見える。演出もそこに合わせる
            net.minecraft.client.multiplayer.ClientLevel lv = net.minecraft.client.Minecraft.getInstance().level;
            if (lv != null && p.targetId >= 0) {
                double g = UltMarble.ground(lv, tp.x, tp.y, tp.z);
                tp = new Vec3(tp.x, tp.y + (p.center.y - g), tp.z);
            }
            this.targetPos = tp;
            this.radius = p.radius;
            this.title = p.title;
            this.start = now;
        }

        /** 時が動き出す tick / おしまいの tick / 文字が斬られる tick（技名なしなら来ない） */
        public int resumeTick() { return luckytail.katanacraft.combat.UltimateManager.resumeTick(title); }
        public int endTick() { return luckytail.katanacraft.combat.UltimateManager.endTick(title); }

        /** 始まってからの時間（ticks、小数あり） */
        public float time(float partial) {
            return ClientKatanaState.clientTicks - start + partial;
        }

        /** 時が動き出してからの時間（まだなら -1） */
        public float sinceResume(float partial) {
            return resumeAt < 0 ? -1F : ClientKatanaState.clientTicks - resumeAt + partial;
        }

        /** 今の領域の半径（ブロック） */
        public float currentRadius(float partial) {
            if (resumeAt >= 0) return 0F;
            float f = Mth.clamp(time(partial) / UltimateManager.EXPAND, 0F, 1F);
            return radius * (1F - (1F - f) * (1F - f));
        }

        /** 正面（使用者→敵）の向き（水平） */
        public Vec3 forward() {
            float r = yaw * Mth.DEG_TO_RAD;
            return new Vec3(-Mth.sin(r), 0, Mth.cos(r));
        }

        /** 1回だけ実行したい演出の印 */
        boolean once(String key) {
            return played.add(key);
        }
    }

    public static final List<ClientDomain> DOMAINS = new ArrayList<>();

    // ---- 自分の状態 ----
    public static float charge;          // 0〜1（溜め）
    public static float chargeO;
    public static int lockedId = -1;     // ロックオンしている敵
    public static long lockTime = -1000;
    private static boolean chargeSoundPlayed;
    public static boolean frozenLocal;
    private static float lockYaw, lockPitch;
    private static boolean sent;

    public static boolean charged() {
        return charge >= 1F;
    }

    @Nullable
    public static ClientDomain localCast() {
        for (ClientDomain d : DOMAINS) if (d.local && !d.ended) return d;
        return null;
    }

    /** 自分が奥義を放っている、または時の中で止まっている（操作できない） */
    public static boolean inputLocked() {
        return frozenLocal || localCast() != null || luckytail.katanacraft.client.goku.GokuClient.localActive()
                || luckytail.katanacraft.client.raiei.RaieiClient.localActive()
                || luckytail.katanacraft.client.jorogumo.JorogumoClient.localActive()
                || luckytail.katanacraft.client.shinkoku.ShinkokuClient.localActive()
                || luckytail.katanacraft.client.magatsu.MagatsuClient.localActive()
                || luckytail.katanacraft.client.meishi.YomigaeriClient.localActive();
    }

    // ------------------------------------------------------------------ 通信

    public static void handle(S2CUltimatePacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        long now = ClientKatanaState.clientTicks;
        switch (p.event) {
            case S2CUltimatePacket.START -> {
                DOMAINS.removeIf(d -> d.casterId == p.casterId);
                ClientDomain d = new ClientDomain(p, now);
                d.local = p.casterId == mc.player.getId();
                DOMAINS.add(d);
                if (d.local) {
                    charge = 0F;
                    sent = false;
                    UltCamera.begin(d);
                }
            }
            case S2CUltimatePacket.RESUME -> {
                for (ClientDomain d : DOMAINS) if (d.casterId == p.casterId && d.resumeAt < 0) d.resumeAt = now;
            }
            case S2CUltimatePacket.END -> {
                for (ClientDomain d : DOMAINS) {
                    if (d.casterId != p.casterId) continue;
                    if (d.resumeAt < 0) d.resumeAt = now;
                    d.ended = true;
                    d.endAt = now;
                }
                UltCamera.endIf(p.casterId);
            }
            default -> {
            }
        }
    }

    public static void handleFreeze(S2CFreezePacket p) {
        frozenLocal = p.frozen;
        lockYaw = p.yaw;
        lockPitch = p.pitch;
    }

    // ------------------------------------------------------------------ 溜めとロックオン

    private static boolean canCharge(Minecraft mc) {
        LocalPlayer p = mc.player;
        return p != null && mc.screen == null && !p.isSpectator() && p.isShiftKeyDown()
                && p.getMainHandItem().getItem() instanceof luckytail.katanacraft.item.KatanaItem
                && ClientKatanaState.ultReady() && !inputLocked();
    }

    /** 右クリック（ClientForgeEvents から）。溜め終えていれば、八芒星で選んだ技を発動して true */
    public static boolean tryRelease() {
        Minecraft mc = Minecraft.getInstance();
        luckytail.katanacraft.soul.KatanaTechnique tech = ClientKatanaState.selectedTech();
        if (!charged() || !canCharge(mc) || sent || !ClientKatanaState.techReady(tech)) return false;
        boolean toki = tech == luckytail.katanacraft.soul.KatanaTechnique.TOKITACHI || tech == luckytail.katanacraft.soul.KatanaTechnique.SHINKOKU
                || tech == luckytail.katanacraft.soul.KatanaTechnique.MAGATSU;
        int[] locks = new int[0];
        if (tech == luckytail.katanacraft.soul.KatanaTechnique.RAIEI) {
            // 雷影乱舞: 刻断ちと同じく、溜めている間にロックオンした敵へ
            if (lockedId < 0) {
                if (mc.player != null) mc.player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("message.katanacraft.raiei.no_lock"), true);
                return true;
            }
            locks = new int[] {lockedId};
        } else if (tech == luckytail.katanacraft.soul.KatanaTechnique.GOKUJIRAISOU) {
            // 極磁雷葬: シフトで狙った敵がいなければ放たない
            locks = luckytail.katanacraft.client.goku.GokuClient.lockIds();
            if (locks.length == 0) {
                if (mc.player != null) mc.player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable(tech == luckytail.katanacraft.soul.KatanaTechnique.RAIEI
                                ? "message.katanacraft.raiei.no_lock" : "message.katanacraft.gokujiraisou.no_lock"), true);
                return true;
            }
            luckytail.katanacraft.client.goku.GokuClient.clearLocks();
        }
        ModNetwork.CHANNEL.sendToServer(new C2SUltimatePacket(toki ? lockedId : -1, tech.ordinal(), locks));
        sent = true;
        if (tech != luckytail.katanacraft.soul.KatanaTechnique.TOKITACHI) {
            charge = 0F;
            lockedId = -1;
        }
        return true;
    }

    /** 刻断ちを放てる（ロックオンする） */
    private static boolean tokitachiReady() {
        // 刻断ち・雷影乱舞: シフトで溜めている間、視線の先の敵を自動でロックオンする
        var sel = ClientKatanaState.selectedTech();
        return (sel == luckytail.katanacraft.soul.KatanaTechnique.TOKITACHI || sel == luckytail.katanacraft.soul.KatanaTechnique.RAIEI
                || sel == luckytail.katanacraft.soul.KatanaTechnique.SHINKOKU || sel == luckytail.katanacraft.soul.KatanaTechnique.MAGATSU)
                && ClientKatanaState.techReady(sel);
    }

    /** 視線の先（25度以内）で、見えている一番近い向きの敵 */
    @Nullable
    private static LivingEntity findTarget(LocalPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        double best = Math.cos(Math.toRadians(25));
        LivingEntity found = null;
        AABB box = p.getBoundingBox().inflate(UltimateManager.LOCK_RANGE);
        for (Entity e : p.level().getEntities(p, box, e -> e instanceof LivingEntity le && le.isAlive() && !e.isSpectator())) {
            Vec3 to = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(eye);
            double dist = to.length();
            if (dist > UltimateManager.LOCK_RANGE || dist < 0.5) continue;
            double dot = to.scale(1 / dist).dot(look);
            if (dot > best && visible(p, (LivingEntity) e)) {
                best = dot;
                found = (LivingEntity) e;
            }
        }
        return found;
    }

    /** ロックオンを続けられるか（見つける時より緩い: 40度・体のどこかが見えていればよい） */
    private static boolean stillLockable(LocalPlayer p, LivingEntity e) {
        if (!e.isAlive() || e.isRemoved()) return false;
        Vec3 eye = p.getEyePosition();
        Vec3 c = e.position().add(0, e.getBbHeight() * 0.5, 0);
        Vec3 to = c.subtract(eye);
        double dist = to.length();
        if (dist > UltimateManager.LOCK_RANGE + 2 || dist < 0.3) return false;
        if (to.scale(1 / dist).dot(p.getLookAngle()) < Math.cos(Math.toRadians(40))) return false;
        return visible(p, e);
    }

    /** 目から敵の頭・胴・足のどれかが見えるか */
    private static boolean visible(LocalPlayer p, LivingEntity e) {
        Vec3 eye = p.getEyePosition();
        for (double f : new double[] {0.9, 0.5, 0.1}) {
            Vec3 pt = e.position().add(0, e.getBbHeight() * f, 0);
            var hit = p.level().clip(new net.minecraft.world.level.ClipContext(eye, pt,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return true;
        }
        return false;
    }

    @Nullable
    public static Entity lockedEntity() {
        Minecraft mc = Minecraft.getInstance();
        return lockedId >= 0 && mc.level != null ? mc.level.getEntity(lockedId) : null;
    }

    // ------------------------------------------------------------------ 毎tick

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) {
            reset();
            return;
        }
        long now = ClientKatanaState.clientTicks;

        // 溜め
        chargeO = charge;
        if (canCharge(mc)) {
            charge = Math.min(1F, charge + 1F / luckytail.katanacraft.enchant.KatanaEnchants.chargeTicks(p, CHARGE_TICKS));
            if (charge < 1F && p.tickCount % 3 == 0) {
                double a = p.getRandom().nextDouble() * Math.PI * 2;
                p.level().addParticle(ParticleTypes.END_ROD, p.getX() + Math.cos(a) * 1.2, p.getY() + 0.1, p.getZ() + Math.sin(a) * 1.2,
                        -Math.cos(a) * 0.05, 0.08, -Math.sin(a) * 0.05);
            }
            if (charged()) {
                if (!chargeSoundPlayed) {
                    chargeSoundPlayed = true;
                    p.playSound(SoundEvents.BEACON_POWER_SELECT, 0.8F, 1.4F);
                    p.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1F, 0.6F);
                    VfxBridge.play("ult_charge", p.position(), p.getYRot(), 1F);
                }
                // 狙った敵は、視界から大きく外れるまで離さない（ちらつかないように）。ロックオンは刻断ちだけ
                Entity cur = lockedEntity();
                LivingEntity t = !tokitachiReady() ? null
                        : cur instanceof LivingEntity le && stillLockable(p, le) ? le : findTarget(p);
                int id = t != null ? t.getId() : -1;
                if (id != lockedId) {
                    lockedId = id;
                    lockTime = now;
                    if (id >= 0) p.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.5F, 2F);
                }
            }
        } else {
            charge = 0F;
            chargeSoundPlayed = false;
            if (localCast() == null) lockedId = -1;
            sent = false;
        }

        // 止まっている間は視点も固定
        if (frozenLocal) {
            p.setYRot(lockYaw);
            p.setXRot(lockPitch);
            p.yRotO = lockYaw;
            p.xRotO = lockPitch;
        }

        // 演出のきっかけ（AAA Particles）と、終わった領域の片付け
        for (ClientDomain d : DOMAINS) {
            UltSounds.tick(d);           // 奥義の音（時間割どおりに鳴らす）
            UltRenderer.tickEffects(d);  // 粒子・焦げ跡など
        }
        DOMAINS.removeIf(d -> {
            boolean gone = d.ended && now - d.endAt > 20;
            if (gone) RiftRenderer.forget(d);
            return gone;
        });
    }

    private static void reset() {
        DOMAINS.clear();
        ScorchMarks.clear();
        charge = 0F;
        lockedId = -1;
        frozenLocal = false;
        sent = false;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
        UltCamera.forceEnd();
    }

    /** 領域の中で、時が止まっているか（クライアント側の見た目用） */
    public static boolean frozenAt(Vec3 pos, @Nullable Entity e) {
        for (ClientDomain d : DOMAINS) {
            if (d.resumeAt >= 0 || (e != null && e.getId() == d.casterId)) continue;
            if (e != null && e.getId() == d.targetId) return true; // ロックオンした敵は領域の外でも止まる
            float r = d.currentRadius(0F);
            if (pos.distanceToSqr(d.center) <= r * r) return true;
        }
        return false;
    }

    /** 止まった時の中の生き物は、手足も止める（クライアント側の見た目） */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!e.level().isClientSide || e instanceof Player || DOMAINS.isEmpty()) return;
        if (frozenAt(e.position(), e)) event.setCanceled(true);
    }

    // ------------------------------------------------------------------ 操作の禁止

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!inputLocked()) return;
        // 走っていた勢いも止めて、その場で静止する（落ちる時だけは落ちる）
        net.minecraft.world.entity.player.Player pl = event.getEntity();
        net.minecraft.world.phys.Vec3 v = pl.getDeltaMovement();
        pl.setDeltaMovement(0, Math.min(0, v.y), 0);
        pl.setSprinting(false);
        var in = event.getInput();
        in.leftImpulse = 0;
        in.forwardImpulse = 0;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (inputLocked()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (localCast() != null) {
            event.setCanceled(true); // 奥義の間は持ち替えない
            return;
        }
        // シフト + ホイール: 八芒星の次の星（技）を選ぶ（技の円で選ぶ設定の時は使わない）
        if (luckytail.katanacraft.ClientConfig.radial()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.screen != null || !p.isShiftKeyDown() || p.isSpectator() || sent) return;
        java.util.List<luckytail.katanacraft.soul.KatanaTechnique> slots = ClientKatanaState.ultSlots();
        if (slots.isEmpty()) return;
        event.setCanceled(true);
        if (slots.size() < 2 || event.getScrollDelta() == 0) return;
        int dir = event.getScrollDelta() > 0 ? -1 : 1;
        ClientKatanaState.selectedSlot = Math.floorMod(ClientKatanaState.selectedSlot + dir, slots.size());
        ClientKatanaState.selectTime = ClientKatanaState.clientTicks;
        lockedId = -1;
        playSelectSound(p, slots.get(ClientKatanaState.selectedSlot));
    }

    /** 技ごとに違う選択音（戦いの最中でも耳で分かるように） */
    public static void playSelectSound(LocalPlayer p, luckytail.katanacraft.soul.KatanaTechnique t) {
        net.minecraft.sounds.SoundEvent s;
        float v, pitch;
        switch (t) {
            case TOKITACHI -> { s = net.minecraft.sounds.SoundEvents.BELL_BLOCK; v = 0.6F; pitch = 1.4F; }             // 時の鐘
            case JINRAI -> { s = net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_IMPACT; v = 0.35F; pitch = 1.9F; }     // 雷
            case CHIKURAI -> { s = net.minecraft.sounds.SoundEvents.RESPAWN_ANCHOR_CHARGE; v = 0.6F; pitch = 1.6F; }    // 溜める
            case RAIKYO -> { s = net.minecraft.sounds.SoundEvents.SHIELD_BLOCK; v = 0.7F; pitch = 1.5F; }               // 鏡・受け
            case GOKUJIRAISOU -> { s = net.minecraft.sounds.SoundEvents.ANVIL_LAND; v = 0.3F; pitch = 1.8F; }           // 磁力・金属
            case RAIEI -> { s = net.minecraft.sounds.SoundEvents.ILLUSIONER_MIRROR_MOVE; v = 0.7F; pitch = 1.2F; }      // 分身
            case JOROGUMO -> { s = net.minecraft.sounds.SoundEvents.SPIDER_AMBIENT; v = 0.6F; pitch = 1.4F; }          // 雷の蜘蛛
            case KUMOJIN -> { s = net.minecraft.sounds.SoundEvents.ENCHANTMENT_TABLE_USE; v = 0.8F; pitch = 1.0F; }     // 魔法陣
            case YOMIYAIBA -> { s = net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP; v = 0.7F; pitch = 0.7F; }     // 斬撃
            case YOMIGUMO -> { s = net.minecraft.sounds.SoundEvents.SILVERFISH_AMBIENT; v = 0.6F; pitch = 1.3F; }       // 子蜘蛛
            case GETSURIN -> { s = net.minecraft.sounds.SoundEvents.SOUL_ESCAPE; v = 1.0F; pitch = 0.8F; }              // 冥蜘蛛の脚
            case YOMIGAERI -> { s = net.minecraft.sounds.SoundEvents.WARDEN_SONIC_CHARGE; v = 0.5F; pitch = 0.9F; }     // 冥界の亀裂
            case JOROGUMO_MEISHI -> { s = net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT; v = 0.9F; pitch = 1.0F; }  // 黄泉の門
            case MIZUCHI_BREATH -> { s = net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH; v = 0.35F; pitch = 1.5F; }  // 蒸気
            case MIZUCHI_RAIN -> { s = net.minecraft.sounds.SoundEvents.WEATHER_RAIN; v = 0.5F; pitch = 1.2F; }         // 雨
            case MIZUCHI_CRADLE -> { s = net.minecraft.sounds.SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE; v = 0.8F; pitch = 1.1F; }    // 泡
            case TAMAGUI -> { s = net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT; v = 0.9F; pitch = 1.3F; }          // 魂の脈
            case MIZUCHI_FANG -> { s = net.minecraft.sounds.SoundEvents.BUCKET_FILL; v = 0.7F; pitch = 1.3F; }          // 水の牙
            case MIZUCHI -> { s = net.minecraft.sounds.SoundEvents.BUCKET_FILL; v = 0.8F; pitch = 0.8F; }               // 水
            case SHINKOKU -> { s = net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT; v = 0.8F; pitch = 0.6F; }
            case WATATSUMI -> { s = net.minecraft.sounds.SoundEvents.CONDUIT_ACTIVATE; v = 0.9F; pitch = 0.7F; }
            case MAGATSU -> { s = net.minecraft.sounds.SoundEvents.WARDEN_SONIC_CHARGE; v = 0.6F; pitch = 0.6F; }
            default -> { s = net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_HIT; v = 0.5F; pitch = 1.6F; }
        }
        p.playSound(s, v, pitch);
    }
}
