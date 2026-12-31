package luckytail.katanacraft.client.mizuchi;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientDrawState;
import luckytail.katanacraft.client.KatanaAnimationHooks;
import luckytail.katanacraft.client.fp.FpViewmodel;
import luckytail.katanacraft.client.kusari.KusariClient;
import luckytail.katanacraft.combat.KatanaAction;
import luckytail.katanacraft.network.S2CMizuchiCradlePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/** 「鎖蛇・水蛟ノ揺籃」（クライアント側）。形は MizuchiCradle、描くのは MizuchiClient（水のシェーダーを一緒に使う） */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class MizuchiCradleClient {
    private MizuchiCradleClient() {}

    private static final class Cradle {
        final MizuchiCradle orb;
        final int time;
        final boolean whip;
        int age, over = -1;
        boolean broken;
        /** 残りの水と、見えている水・震え */
        float water = 1, shown = 1, shownO = 1, hit, hitO;

        Cradle(long seed, int time, boolean whip) {
            orb = new MizuchiCradle(seed);
            this.time = time;
            this.whip = whip;
        }
    }

    private static final Map<Integer, Cradle> CRADLES = new HashMap<>();
    private static ClientLevel lastLevel;

    static boolean any() {
        return !CRADLES.isEmpty();
    }

    public static void handle(S2CMizuchiCradlePacket p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (level != lastLevel) clear(level);
        if (!(level.getEntity(p.casterId) instanceof Player pl)) return;
        Cradle c = CRADLES.get(p.casterId);
        switch (p.kind) {
            case S2CMizuchiCradlePacket.FORM -> {
                boolean whip = KusariClient.whip(pl);
                CRADLES.put(p.casterId, new Cradle(pl.getId() * 29L + level.getGameTime(), p.a, whip));
                ClientDrawState.onAction(pl, KatanaAction.SHEATHE);      // 刀の形態なら、鞘に納める
                if (pl == Minecraft.getInstance().player && !whip) FpViewmodel.stop();
                KatanaAnimationHooks.playThirdPerson(pl, whip ? "mizuchi_cradle_drawn" : "mizuchi_cradle", 3);
            }
            case S2CMizuchiCradlePacket.HIT -> {
                if (c == null) return;
                c.water = p.water;
                c.hit = 1;
                splash(level, pl, 14, 0.16);
            }
            case S2CMizuchiCradlePacket.END -> {
                if (c == null) return;
                c.over = 0;
                c.broken = p.a == S2CMizuchiCradlePacket.BROKEN;
                KatanaAnimationHooks.playThirdPerson(pl, c.whip ? "mizuchi_cradle_out_drawn" : "mizuchi_cradle_out", 2);
                splash(level, pl, c.broken ? 40 : 24, c.broken ? 0.30 : 0.18);
                if (p.a == S2CMizuchiCradlePacket.DONE) for (int i = 0; i < 5; i++)
                    level.addParticle(ParticleTypes.HEART, pl.getRandomX(0.9), pl.getY() + 0.8 + level.random.nextDouble(), pl.getRandomZ(0.9), 0, 0.05, 0);
            }
            default -> {
            }
        }
    }

    private static void splash(ClientLevel level, Player p, int n, double v) {
        RandomSource r = level.random;
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, h = r.nextDouble() * 1.8 - 0.8, w = Math.sqrt(Math.max(0, 1 - h * h));
            level.addParticle(ParticleTypes.SPLASH, p.getX() + Math.cos(a) * w * MizuchiCradle.RADIUS, p.getY() + MizuchiCradle.MID + h * MizuchiCradle.RADIUS,
                    p.getZ() + Math.sin(a) * w * MizuchiCradle.RADIUS, Math.cos(a) * v, 0.1, Math.sin(a) * v);
        }
    }

    private static void clear(ClientLevel level) {
        CRADLES.clear();
        lastLevel = level;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != lastLevel) clear(level);
        if (level == null || mc.isPaused()) return;
        CRADLES.entrySet().removeIf(en -> {
            Cradle c = en.getValue();
            if (!(level.getEntity(en.getKey()) instanceof Player p)) return true;
            c.age++;
            c.shownO = c.shown;
            c.shown += (c.water - c.shown) * 0.22F;
            c.hitO = c.hit;
            c.hit *= 0.82F;
            if (c.over >= 0) return ++c.over > MizuchiCradle.FADE;
            // 終わりの知らせが来ないまま残ったら消す
            if (c.age > MizuchiCradle.FORM + c.time + 20) return true;
            // 玉の底から、しずくが垂れる
            if (level.random.nextInt(3) == 0) level.addParticle(ParticleTypes.FALLING_WATER, p.getRandomX(0.8), p.getY() + 0.15, p.getRandomZ(0.8), 0, 0, 0);
            return false;
        });
    }

    /** 玉の中では動けない（シフトだけは、途中で出る合図に使うので残す） */
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        Cradle c = CRADLES.get(event.getEntity().getId());
        if (c == null || c.over >= 0) return;
        Vec3 v = event.getEntity().getDeltaMovement();
        event.getEntity().setDeltaMovement(0, Math.min(0, v.y), 0);
        event.getEntity().setSprinting(false);
        var in = event.getInput();
        in.leftImpulse = 0;
        in.forwardImpulse = 0;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
    }

    /** MizuchiClient から */
    static void render(Minecraft mc, float partial, Vec3 cam, MizuchiFangClient.Painter out) {
        for (Map.Entry<Integer, Cradle> en : CRADLES.entrySet()) {
            if (mc.level == null || !(mc.level.getEntity(en.getKey()) instanceof Player p)) continue;
            Vec3 at = p.getPosition(partial);
            if (cam.distanceToSqr(at) > 80 * 80) continue;
            Cradle c = en.getValue();
            boolean inside = p == mc.player && mc.getCameraEntity() == p && mc.options.getCameraType().isFirstPerson();
            float water = Mth.lerp(partial, c.shownO, c.shown), hit = Mth.lerp(partial, c.hitO, c.hit);
            out.paint(at.add(0, 1, 0), (p.tickCount + partial) / 20F, inside ? 110 : 255,
                    o -> c.orb.build(c.age + partial, water, hit, c.over < 0 ? -1 : c.over + partial, c.broken, at.x, at.y, at.z, inside, o));
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(null);
    }
}
