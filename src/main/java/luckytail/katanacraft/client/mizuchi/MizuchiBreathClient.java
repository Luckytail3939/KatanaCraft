package luckytail.katanacraft.client.mizuchi;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientDrawState;
import luckytail.katanacraft.client.KatanaAnimationHooks;
import luckytail.katanacraft.client.fp.FpViewmodel;
import luckytail.katanacraft.client.kusari.KusariClient;
import luckytail.katanacraft.combat.KatanaAction;
import luckytail.katanacraft.combat.MizuchiBreathManager;
import luckytail.katanacraft.network.S2CMizuchiBreathPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.registry.ModParticles;
import luckytail.katanacraft.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** 「鎖蛇・水蛟ノ息吹」（クライアント側）: 吸いこまれる水（MizuchiBreath）と、体から噴き出す蒸気（SteamParticle） */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class MizuchiBreathClient {
    private MizuchiBreathClient() {}

    private static final class Inhale {
        final MizuchiBreath water;
        int age;

        Inhale(long seed) {
            water = new MizuchiBreath(seed);
        }
    }

    private static final class Steam {
        /** 残り（tick） */
        int left;
        /** ピストンの進み（0〜1 で 1 回噴く）と、噴く側 */
        float stroke;
        boolean right;

        Steam(int left) {
            this.left = left;
        }
    }

    private static final Map<Integer, Inhale> INHALES = new HashMap<>();
    private static final Map<Integer, Steam> STEAMS = new HashMap<>();
    private static ClientLevel lastLevel;

    static boolean any() {
        return !INHALES.isEmpty();
    }

    public static void handle(S2CMizuchiBreathPacket p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (level != lastLevel) clear(level);
        if (!(level.getEntity(p.casterId) instanceof Player pl)) return;
        switch (p.kind) {
            case S2CMizuchiBreathPacket.INHALE -> {
                INHALES.put(p.casterId, new Inhale(pl.getId() * 17L + level.getGameTime()));
                boolean whip = KusariClient.whip(pl);
                ClientDrawState.onAction(pl, KatanaAction.SHEATHE);      // 刀の形態なら、鞘に納める
                if (pl == Minecraft.getInstance().player && !whip) FpViewmodel.stop();
                KatanaAnimationHooks.playThirdPerson(pl, whip ? "mizuchi_breath_drawn" : "mizuchi_breath", 3);
            }
            case S2CMizuchiBreathPacket.CANCEL -> {
                INHALES.remove(p.casterId);
                KatanaAnimationHooks.stop(pl, 5);
            }
            case S2CMizuchiBreathPacket.IGNITE -> {
                INHALES.remove(p.casterId);
                STEAMS.put(p.casterId, new Steam(p.ticks));
                burst(level, pl);
            }
            case S2CMizuchiBreathPacket.STEAM -> STEAMS.put(p.casterId, new Steam(p.ticks));
            case S2CMizuchiBreathPacket.STOP -> STEAMS.remove(p.casterId);
            default -> {
            }
        }
    }

    private static void clear(ClientLevel level) {
        INHALES.clear();
        STEAMS.clear();
        lastLevel = level;
    }

    private static boolean firstPerson(Player p) {
        Minecraft mc = Minecraft.getInstance();
        return p == mc.player && mc.getCameraEntity() == p && mc.options.getCameraType().isFirstPerson();
    }

    private static void puff(ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
        level.addParticle(ModParticles.STEAM.get(), x, y, z, vx, vy, vz);
    }

    /** 蒸気が一気に噴き出す: 足もとに輪、体から四方へ */
    private static void burst(ClientLevel level, Player p) {
        RandomSource r = level.random;
        boolean fp = firstPerson(p);
        for (int i = 0; i < 28; i++) {
            double a = i / 28.0 * Math.PI * 2 + r.nextDouble() * 0.2, v = 0.34 + r.nextDouble() * 0.14;
            puff(level, p.getX() + Math.cos(a) * 0.35, p.getY() + 0.15, p.getZ() + Math.sin(a) * 0.35, Math.cos(a) * v, 0.02, Math.sin(a) * v);
        }
        for (int i = 0; i < 34; i++) {
            double a = r.nextDouble() * Math.PI * 2, v = 0.12 + r.nextDouble() * 0.22, h = (fp ? 0.4 : 0.6) + r.nextDouble() * (fp ? 0.5 : 1.0);
            puff(level, p.getX() + Math.cos(a) * 0.3, p.getY() + h, p.getZ() + Math.sin(a) * 0.3, Math.cos(a) * v, 0.04 + r.nextDouble() * 0.12, Math.sin(a) * v);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != lastLevel) clear(level);
        if (level == null || mc.isPaused()) return;
        INHALES.entrySet().removeIf(en -> !(level.getEntity(en.getKey()) instanceof Player) || ++en.getValue().age > MizuchiBreath.INHALE + 10);
        // 自分の分は、かかっている効果そのものを見る（入り直した時も続くように）
        if (mc.player != null) {
            MobEffectInstance i = mc.player.getEffect(ModEffects.STEAM.get());
            if (i == null) STEAMS.remove(mc.player.getId());
            else STEAMS.computeIfAbsent(mc.player.getId(), k -> new Steam(0)).left = i.getDuration();
        }
        for (Iterator<Map.Entry<Integer, Steam>> it = STEAMS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Steam> en = it.next();
            Steam s = en.getValue();
            if (!(level.getEntity(en.getKey()) instanceof Player p) || !p.isAlive() || s.left-- <= 0) {
                it.remove();
                continue;
            }
            if (!p.isSpectator() && !p.isInvisible()) steam(level, p, s);
        }
    }

    /** 蒸気機関のように: 走るほど速く、左右の肩から交互に「シュッ」と噴く。その間も、体じゅうから薄く立ちのぼる */
    private static void steam(ClientLevel level, Player p, Steam s) {
        RandomSource r = level.random;
        double dx = p.getX() - p.xo, dz = p.getZ() - p.zo;
        float go = (float) Math.min(1, Math.sqrt(dx * dx + dz * dz) / 0.35), fade = Mth.clamp(s.left / 80F, 0.25F, 1F);     // 終わりが近いと弱まる
        boolean fp = firstPerson(p);
        float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
        // 前 f・右 r
        double fx = -Mth.sin(yaw), fz = Mth.cos(yaw), rx = -fz, rz = fx;
        double low = p.isCrouching() ? -0.3 : 0;
        for (int k = 0; k < 2; k++) if (r.nextFloat() < (fp ? 0.35F : 0.75F) * fade) {
            double a = r.nextDouble() * Math.PI * 2, h = fp ? 0.3 + r.nextDouble() * 0.6 : 0.5 + r.nextDouble() * 1.0;
            puff(level, p.getX() + Math.cos(a) * 0.32 + dx, p.getY() + h + low, p.getZ() + Math.sin(a) * 0.32 + dz, Math.cos(a) * 0.02 + dx * 0.4, 0.03, Math.sin(a) * 0.02 + dz * 0.4);
        }
        s.stroke += 1F / Mth.lerp(go, 16F, 6F);
        if (s.stroke < 1) return;
        s.stroke -= 1;
        s.right = !s.right;
        double side = s.right ? 1 : -1;
        // 肩の後ろの噴き口（一人称では見えない後ろ側なので、そのままで視界をふさがない）
        double x = p.getX() + rx * side * 0.34 - fx * 0.16, y = p.getY() + 1.32 + low, z = p.getZ() + rz * side * 0.34 - fz * 0.16;
        int n = Math.round(8 * fade);
        for (int i = 0; i < n; i++) {
            double v = 0.10 + 0.20 * r.nextDouble();
            puff(level, x, y, z, rx * side * v * 0.8 - fx * v + dx * 0.5 + (r.nextDouble() - 0.5) * 0.05, 0.05 + v * 0.7, rz * side * v * 0.8 - fz * v + dz * 0.5 + (r.nextDouble() - 0.5) * 0.05);
        }
        level.playLocalSound(p.getX(), p.getY() + 1, p.getZ(), ModSounds.MIZUCHI_PUFF.get(), SoundSource.PLAYERS, (0.10F + 0.10F * go) * fade, 0.92F + 0.16F * r.nextFloat() + (s.right ? 0.06F : 0F), false);
    }

    /** 吸いこまれる水を描く（MizuchiClient から。水のシェーダーを一緒に使う） */
    static void render(Minecraft mc, float partial, Vec3 cam, MizuchiFangClient.Painter out) {
        for (Map.Entry<Integer, Inhale> en : INHALES.entrySet()) {
            if (mc.level == null || !(mc.level.getEntity(en.getKey()) instanceof Player p)) continue;
            Vec3 at = p.getPosition(partial);
            if (cam.distanceToSqr(at) > 80 * 80) continue;
            Inhale c = en.getValue();
            float t = Math.min(MizuchiBreathManager.INHALE, c.age + partial);
            double eye = firstPerson(p) ? p.getEyeHeight() : -1;
            out.paint(at.add(0, 1, 0), (p.tickCount + partial) / 20F, 255, o -> c.water.build(t, at.x, at.y, at.z, eye, o));
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(null);
    }
}
