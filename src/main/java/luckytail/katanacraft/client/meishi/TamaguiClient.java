package luckytail.katanacraft.client.meishi;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientDrawState;
import luckytail.katanacraft.client.KatanaAnimationHooks;
import luckytail.katanacraft.client.ShaderCompat;
import luckytail.katanacraft.client.fp.FpViewmodel;
import luckytail.katanacraft.client.raiju.RaijuFx;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.combat.KatanaAction;
import luckytail.katanacraft.combat.TamaguiManager;
import luckytail.katanacraft.network.S2CTamaguiPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** 「冥糸・魂喰」（クライアント側）。糸の形は SoulDrain */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class TamaguiClient {
    private TamaguiClient() {}

    /** 糸が切れてから・引き抜いてから、消えるまで（tick） */
    private static final int CUT_FADE = 12, LAST = TamaguiManager.END + 12;

    private static final class Drain {
        /** 相手の番号 → 糸 */
        final Map<Integer, SoulDrain.Line> lines = new LinkedHashMap<>();
        int age, cut = -1;
        /** 最後に魂が届いた時刻と、その重さ */
        double fed = -1, load;
        /** これから届く {時刻, 重さ} */
        final java.util.ArrayDeque<double[]> coming = new java.util.ArrayDeque<>();
    }

    private static final Map<Integer, Drain> DRAINS = new HashMap<>();
    private static ClientLevel lastLevel;

    public static void handle(S2CTamaguiPacket p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (level != lastLevel) clear(level);
        if (!(level.getEntity(p.casterId) instanceof Player pl)) return;
        Drain d = DRAINS.get(p.casterId);
        switch (p.kind) {
            case S2CTamaguiPacket.START -> {
                d = new Drain();
                for (int id : p.ids) {
                    SoulDrain.Line l = new SoulDrain.Line(id);
                    Entity e = level.getEntity(id);
                    if (e == null) continue;
                    place(l, e, 1F);
                    d.lines.put(id, l);
                }
                DRAINS.put(p.casterId, d);
                ClientDrawState.onAction(pl, KatanaAction.SHEATHE);
                if (pl == Minecraft.getInstance().player) FpViewmodel.stop();
                KatanaAnimationHooks.playThirdPerson(pl, "tamagui", 2);
            }
            case S2CTamaguiPacket.PULSE, S2CTamaguiPacket.RIP, S2CTamaguiPacket.DEVOUR -> {
                if (d == null) return;
                double w = p.kind == S2CTamaguiPacket.PULSE ? 1 : 3;
                if (p.kind == S2CTamaguiPacket.RIP) d.age = TamaguiManager.RIP;
                java.util.Set<Integer> now = new java.util.HashSet<>();
                for (int id : p.ids) {
                    now.add(id);
                    SoulDrain.Line l = d.lines.get(id);
                    if (l == null) continue;
                    l.beat(d.age, w);
                    if (p.kind == S2CTamaguiPacket.DEVOUR) l.cut = d.age + SoulDrain.FLOW;      // 塊が届いてから、糸がほどける
                }
                // ここに名前のない相手は、倒れたか逃げた
                if (p.kind != S2CTamaguiPacket.DEVOUR) for (Map.Entry<Integer, SoulDrain.Line> en : d.lines.entrySet())
                    if (!now.contains(en.getKey()) && en.getValue().cut < 0) en.getValue().cut = d.age;
                d.coming.add(new double[] {d.age + SoulDrain.FLOW, w});
            }
            case S2CTamaguiPacket.CUT -> {
                if (d == null) return;
                d.cut = d.age;
                for (SoulDrain.Line l : d.lines.values()) if (l.cut < 0) l.cut = d.age;
                KatanaAnimationHooks.stop(pl, 6);
            }
            default -> {
            }
        }
    }

    private static void place(SoulDrain.Line l, Entity e, float partial) {
        Vec3 at = e.getPosition(partial);
        l.x = at.x;
        l.y = at.y + e.getBbHeight() * 0.58;
        l.z = at.z;
        l.size = Mth.clamp((e.getBbWidth() + e.getBbHeight() * 0.5) / 1.5, 0.5, 3.5);
    }

    private static void clear(ClientLevel level) {
        DRAINS.clear();
        lastLevel = level;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != lastLevel) clear(level);
        if (level == null || mc.isPaused()) return;
        DRAINS.entrySet().removeIf(en -> {
            Drain d = en.getValue();
            if (!(level.getEntity(en.getKey()) instanceof Player p)) return true;
            d.age++;
            while (!d.coming.isEmpty() && d.coming.peek()[0] <= d.age) {
                double[] c = d.coming.poll();
                d.fed = d.age;
                d.load = c[1];
                for (int i = 0; i < 3 + 4 * c[1]; i++) level.addParticle(ParticleTypes.SOUL, p.getRandomX(0.7), p.getY() + 0.3 + level.random.nextDouble() * 1.3, p.getRandomZ(0.7), 0, 0.05, 0);
                if (c[1] > 1) for (int i = 0; i < 6; i++) level.addParticle(ParticleTypes.HEART, p.getRandomX(0.9), p.getY() + 0.9 + level.random.nextDouble(), p.getRandomZ(0.9), 0, 0.05, 0);
            }
            return d.age > LAST || d.cut >= 0 && d.age - d.cut > CUT_FADE;
        });
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (DRAINS.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ShaderCompat.skip(event)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        // 足もとの巣は、いちばん下に
        VertexConsumer floor = buf.getBuffer(FxTypes.GROUND);
        for (Map.Entry<Integer, Drain> en : DRAINS.entrySet()) if (mc.level.getEntity(en.getKey()) instanceof Player p) {
            Drain d = en.getValue();
            SoulDrain.web(d.age + partial, d.cut < 0 ? TamaguiManager.RIP + 6 : d.cut, MeishiFx.silk(ps, floor, p.getPosition(partial).add(0, 0.05, 0).subtract(cam)));
        }
        buf.endBatch(FxTypes.GROUND);
        for (int pass = 0; pass < 2; pass++) {
            boolean dark = pass == 0;
            VertexConsumer vc = buf.getBuffer(dark ? FxTypes.DARK : FxTypes.GLOW);
            SoulDrain.Out out = new SoulDrain.Out() {
                @Override
                public void line(double ax, double ay, double az, double bx, double by, double bz, double w, float r, float g, float b, float a) {
                    if (a > 0.01F && w > 0.001) RaijuFx.bolt(ps.last(), vc, new Vec3(ax - cam.x, ay - cam.y, az - cam.z), new Vec3(bx - cam.x, by - cam.y, bz - cam.z), 0, (float) w / 0.6F, 1, 0F, r, g, b, a);
                }

                @Override
                public void spark(double x, double y, double z, double r, float a) {
                    RaijuFx.spark(ps.last(), vc, new Vec3(x - cam.x, y - cam.y, z - cam.z), (float) r, Mth.clamp(a, 0F, 1F));
                }
            };
            for (Map.Entry<Integer, Drain> en : DRAINS.entrySet())
                if (mc.level.getEntity(en.getKey()) instanceof Player p) draw(mc, p, en.getValue(), partial, dark, out);
            buf.endBatch(dark ? FxTypes.DARK : FxTypes.GLOW);
        }
    }

    private static void draw(Minecraft mc, Player p, Drain d, float partial, boolean dark, SoulDrain.Out out) {
        double t = d.age + partial;
        Vec3 at = p.getPosition(partial);
        boolean fp = p == mc.player && mc.getCameraEntity() == p && mc.options.getCameraType().isFirstPerson();
        double[] h = SoulDrain.hand(t);
        Vec3 hand, chest;
        if (fp) {
            // 一人称: 画面の左下から糸が伸びる。手繰る動きに合わせて、手前へ引く
            Vec3 look = p.getViewVector(partial), side = look.cross(new Vec3(0, 1, 0));
            side = side.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : side.normalize();
            Vec3 up = side.cross(look);
            hand = p.getEyePosition(partial).add(look.scale(0.25 + 0.75 * Math.max(0, h[2]))).add(side.scale(-0.42)).add(up.scale(-0.36));
            chest = p.getEyePosition(partial).add(look.scale(0.9)).add(up.scale(-0.75));
        } else {
            float yaw = Mth.lerp(partial, p.yBodyRotO, p.yBodyRot) * Mth.DEG_TO_RAD;
            double fx = -Mth.sin(yaw), fz = Mth.cos(yaw), low = p.isCrouching() ? -0.2 : 0;
            hand = at.add(-fz * h[0] + fx * h[2], h[1] + low, fx * h[0] + fz * h[2]);
            chest = at.add(fx * 0.12, 1.22 + low, fz * 0.12);
        }
        for (Map.Entry<Integer, SoulDrain.Line> en : d.lines.entrySet()) {
            Entity e = mc.level.getEntity(en.getKey());
            if (e != null) place(en.getValue(), e, partial);        // 消えた相手の糸は、最後の場所に残す
            SoulDrain.thread(en.getValue(), t, hand.x, hand.y, hand.z, dark, out);
        }
        SoulDrain.self(t, at.x, at.y, at.z, chest.x, chest.y, chest.z, d.fed, d.load, fp, dark, out);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(null);
    }
}
