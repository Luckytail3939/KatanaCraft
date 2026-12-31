package luckytail.katanacraft.client.mizuchi;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientDrawState;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.KatanaAnimationHooks;
import luckytail.katanacraft.client.kusari.KusariClient;
import luckytail.katanacraft.combat.KatanaAction;
import luckytail.katanacraft.combat.MizuchiFangManager;
import luckytail.katanacraft.network.S2CMizuchiFangPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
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

/** 「鎖蛇・水蛟ノ牙」（クライアント側）。形は MizuchiFang、描くのは MizuchiClient（水のシェーダーを一緒に使う） */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class MizuchiFangClient {
    private MizuchiFangClient() {}

    /** 溜めている人 */
    private static final class Charge {
        final MizuchiFang body;
        final double size;
        int age;

        Charge(long seed, boolean rain) {
            size = MizuchiFangManager.size(rain);
            body = new MizuchiFang(seed);
        }
    }

    /** 飛んでいる牙 */
    private static final class Flight {
        final MizuchiFang body;
        final Vec3 from, dir;
        final double size, range;
        int age;
        /** 終わった所（まだなら null） */
        Vec3 stop;
        boolean wall;
        int since;

        Flight(MizuchiFang body, boolean rain, Vec3 from, Vec3 dir) {
            size = MizuchiFangManager.size(rain);
            range = MizuchiFangManager.range(rain);
            this.body = body;
            this.from = from;
            this.dir = dir;
        }

        double gone(float t) {
            return MizuchiFangManager.SPEED * t;
        }
    }

    private static final Map<Integer, Charge> CHARGES = new HashMap<>();
    private static final Map<Integer, Flight> FLIGHTS = new HashMap<>();
    private static ClientLevel lastLevel;

    /** 溜め・放つ動きの終わり（clientTicks）。一人称で、この間は PlayerAnimator の腕を見せる */
    private static final Map<Integer, Long> ARMS = new HashMap<>();

    public static boolean arms(Player p) {
        Long end = ARMS.get(p.getId());
        return end != null && ClientKatanaState.clientTicks < end;
    }

    static boolean any() {
        return !CHARGES.isEmpty() || !FLIGHTS.isEmpty();
    }

    public static void handle(S2CMizuchiFangPacket p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (level != lastLevel) clear(level);
        switch (p.kind) {
            case S2CMizuchiFangPacket.CHARGE -> {
                if (!(level.getEntity(p.casterId) instanceof Player pl)) return;
                CHARGES.put(p.casterId, new Charge(pl.getId() * 31L + level.getGameTime(), p.a == 1));
                boolean whip = KusariClient.whip(pl);
                ClientDrawState.onAction(pl, KatanaAction.SHEATHE);      // 刀の形態なら、鞘に納めて柄に手を掛ける
                ARMS.put(p.casterId, ClientKatanaState.clientTicks + 52);
                KatanaAnimationHooks.playNamed(pl, whip ? "mizuchi_fang_drawn" : "mizuchi_fang", 3);
            }
            case S2CMizuchiFangPacket.CANCEL -> {
                CHARGES.remove(p.casterId);
                ARMS.remove(p.casterId);
                if (level.getEntity(p.casterId) instanceof Player pl) KatanaAnimationHooks.stop(pl, 5);
            }
            case S2CMizuchiFangPacket.FIRE -> {
                Charge c = CHARGES.remove(p.casterId);
                FLIGHTS.put(p.seq, new Flight(c != null ? c.body : new MizuchiFang(p.seq), p.a == 1, p.pos, p.dir));
            }
            case S2CMizuchiFangPacket.HIT -> {
                RandomSource r = level.random;
                for (int i = 0; i < 16; i++) level.addParticle(ParticleTypes.SPLASH, p.pos.x, p.pos.y, p.pos.z,
                        p.dir.x * 0.3 + (r.nextDouble() - 0.5) * 0.4, 0.1 + r.nextDouble() * 0.2, p.dir.z * 0.3 + (r.nextDouble() - 0.5) * 0.4);
            }
            case S2CMizuchiFangPacket.END -> {
                Flight f = FLIGHTS.get(p.seq);
                if (f == null || f.stop != null) return;
                f.stop = p.pos;
                f.wall = p.a == 1;
            }
            default -> {
            }
        }
    }

    private static void clear(ClientLevel level) {
        CHARGES.clear();
        FLIGHTS.clear();
        ARMS.clear();
        lastLevel = level;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != lastLevel) clear(level);
        if (level == null || mc.isPaused()) return;
        for (Iterator<Map.Entry<Integer, Charge>> it = CHARGES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Charge> en = it.next();
            // 放った知らせが来ないまま残ったら消す
            if (!(level.getEntity(en.getKey()) instanceof Player p) || ++en.getValue().age > MizuchiFangManager.CHARGE + 10) {
                it.remove();
                continue;
            }
            // 足もとから、水気が渦を巻いて吸い上げられる
            RandomSource r = level.random;
            double a = r.nextDouble() * Math.PI * 2, d = 1.2 + r.nextDouble() * 1.4;
            level.addParticle(ParticleTypes.SPLASH, p.getX() + Math.cos(a) * d, p.getY() + 0.1, p.getZ() + Math.sin(a) * d, -Math.cos(a) * 0.15, 0.2, -Math.sin(a) * 0.15);
        }
        for (Iterator<Flight> it = FLIGHTS.values().iterator(); it.hasNext(); ) {
            Flight f = it.next();
            f.age++;
            if (f.stop != null && ++f.since > MizuchiFang.GRIND + MizuchiFang.BURST || f.stop == null && f.age > f.range / MizuchiFangManager.SPEED + 20) {
                it.remove();
                continue;
            }
            if (f.stop != null) continue;
            RandomSource r = level.random;
            Vec3 at = f.from.add(f.dir.scale(f.gone(f.age)));
            for (int i = 0; i < 3; i++) level.addParticle(ParticleTypes.FALLING_WATER, at.x + (r.nextDouble() - 0.5) * 0.8 * f.size - f.dir.x * i * 0.8,
                    at.y + (r.nextDouble() - 0.5) * 0.8 * f.size - f.dir.y * i * 0.8, at.z + (r.nextDouble() - 0.5) * 0.8 * f.size - f.dir.z * i * 0.8, 0, 0, 0);
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(null);
    }

    /** 1 本ずつ描く相手（MizuchiClient が渡す） */
    interface Painter {
        /** at = 明るさを測る所、thick = 濃さ 0〜255 */
        void paint(Vec3 at, float time, int thick, java.util.function.Consumer<MizuchiBody.Out> body);
    }

    static void render(Minecraft mc, float partial, Vec3 cam, Painter out) {
        for (Map.Entry<Integer, Charge> en : CHARGES.entrySet()) {
            if (mc.level == null || !(mc.level.getEntity(en.getKey()) instanceof Player p)) continue;
            Charge c = en.getValue();
            float t = Math.min(MizuchiFangManager.CHARGE, c.age + partial);
            Vec3 look = p.getViewVector(partial), feet = p.getPosition(partial);
            boolean first = p == mc.player && mc.getCameraEntity() == p && mc.options.getCameraType().isFirstPerson();
            double[][] ax = axes(look);
            Vec3 tail;
            if (first) {
                // 一人称: 狙いをふさがないよう、左下に小さく
                double k = 0.55;
                Vec3 s = new Vec3(ax[1][0], ax[1][1], ax[1][2]), u = new Vec3(ax[2][0], ax[2][1], ax[2][2]);
                tail = p.getEyePosition(partial).add(look.scale(0.95 + 0.5 * (c.size - 1))).add(s.scale(-0.42 - 0.26 * (c.size - 1))).add(u.scale(-0.40 - 0.26 * (c.size - 1)));
                for (double[] a : ax) for (int i = 0; i < 3; i++) a[i] *= k;
            } else tail = MizuchiFangManager.hold(feet, look, c.size);
            if (cam.distanceToSqr(tail) > 80 * 80) continue;
            out.paint(tail, (p.tickCount + partial) / 20F, 255, o -> c.body.charge(t, c.size, arr(tail), ax[0], ax[1], ax[2], o));
        }
        for (Flight f : FLIGHTS.values()) {
            float t = f.age + partial;
            double[][] ax = axes(f.dir);
            // 終わった知らせが来ても、見た目の牙がそこへ着くまでは飛ばす
            Vec3 at = f.from.add(f.dir.scale(f.gone(t)));
            if (f.stop != null) at = f.stop;
            if (cam.distanceToSqr(at) > 110 * 110) continue;
            Vec3 tail = at;
            float s = f.since + partial;
            if (f.stop == null) out.paint(tail, t / 20F, 255, o -> f.body.fly(t, f.gone(t), f.size, arr(tail), ax[0], ax[1], ax[2], o));
            else out.paint(tail, t / 20F, 255, o -> f.body.end(s, f.wall, f.size, arr(tail), ax[0], ax[1], ax[2], o));
        }
    }

    private static double[] arr(Vec3 v) {
        return new double[] {v.x, v.y, v.z};
    }

    /** 向き f に対する {前, 右, 上} */
    private static double[][] axes(Vec3 f) {
        Vec3 s = new Vec3(-f.z, 0, f.x);
        s = s.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : s.normalize();
        Vec3 u = s.cross(f).normalize();
        return new double[][] {arr(f), arr(s), arr(u)};
    }
}
