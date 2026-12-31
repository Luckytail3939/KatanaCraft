package luckytail.katanacraft.client.mizuchi;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientDrawState;
import luckytail.katanacraft.client.KatanaAnimationHooks;
import luckytail.katanacraft.client.fp.FpViewmodel;
import luckytail.katanacraft.client.kusari.KusariClient;
import luckytail.katanacraft.combat.KatanaAction;
import luckytail.katanacraft.network.S2CMizuchiRainPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 「鎖蛇・水蛟ノ慈雨」（クライアント側）。形は MizuchiRain、描くのは MizuchiClient（水のシェーダーを一緒に使う）。
 * 雲は主を少し遅れて追いかけ、天井があればその下に浮く。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class MizuchiRainClient {
    private MizuchiRainClient() {}

    /** 雨が上がる時、薄れて消えるまで（tick） */
    private static final int FADE = 40;
    /** 雨が届く下の端（主の足もとから） */
    private static final double LOW = 8;

    /** 手の上に集まる水と、昇る蛇 */
    private static final class Call {
        final MizuchiRain water;
        /** 水を集め始めてからの tick */
        int age;
        boolean up;
        /** 昇り始めた所（主の足もと） */
        Vec3 from;

        Call(long seed) {
            water = new MizuchiRain(seed);
        }
    }

    /** 雨雲と、降る雨 */
    private static final class Sky {
        final MizuchiRain water;
        final MizuchiCloud cloud;
        VertexBuffer mesh;
        boolean empty = true;
        /** 雲ができ始めてからの tick（蛇が着くまでは負）・蛇が弾けてからの tick（かけ直すと、雲はそのままで、こちらだけ戻る） */
        int age, splash;
        /** 残り（tick）・上がり始めてからの tick（まだなら -1） */
        int left, ending = -1;
        /** 雲の真ん中 */
        double x, y, z, xo, yo, zo;
        /** 天井を考えた、雲の高さ（足もとから） */
        double high = MizuchiRain.HIGH;
        /** 主の足もとの高さ。跳んでいる間は動かさない（雲が上下に揺れないように） */
        double floor;
        /** 柱ごとの、雨が当たる高さと、調べた時刻 */
        final Map<Long, double[]> columns = new HashMap<>();

        Sky(ClientLevel level, Player p, int age, int left) {
            water = new MizuchiRain(p.getId() * 23L);
            cloud = new MizuchiCloud(p.getId() * 23L);
            this.age = splash = age;
            this.left = left;
            x = xo = p.getX();
            z = zo = p.getZ();
            high = ceiling(level, p);
            floor = p.getY();
            y = yo = floor + high;
        }

        void close() {
            if (mesh != null) mesh.close();
            mesh = null;
        }

        /** 残り具合 0〜1 */
        double rest(float partial) {
            return ending < 0 ? 1 : Mth.clamp(1 - (ending + partial) / FADE, 0, 1);
        }
    }

    private static final Map<Integer, Call> CALLS = new HashMap<>();
    private static final Map<Integer, Sky> SKIES = new HashMap<>();
    private static ClientLevel lastLevel;

    static boolean any() {
        return !SKIES.isEmpty() || !CALLS.isEmpty();
    }

    public static void handle(S2CMizuchiRainPacket p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (level != lastLevel) clear(level);
        if (!(level.getEntity(p.casterId) instanceof Player pl)) return;
        switch (p.kind) {
            case S2CMizuchiRainPacket.CALL -> {
                Call c = new Call(pl.getId() * 23L + level.getGameTime());
                c.from = pl.position();
                CALLS.put(p.casterId, c);
                boolean whip = KusariClient.whip(pl);
                ClientDrawState.onAction(pl, KatanaAction.SHEATHE);      // 刀の形態なら、鞘に納める
                if (pl == Minecraft.getInstance().player && !whip) FpViewmodel.stop();
                KatanaAnimationHooks.playThirdPerson(pl, whip ? "mizuchi_rain_drawn" : "mizuchi_rain", 3);
            }
            case S2CMizuchiRainPacket.CANCEL -> {
                CALLS.remove(p.casterId);
                KatanaAnimationHooks.stop(pl, 5);
            }
            case S2CMizuchiRainPacket.RISE -> {
                Call c = CALLS.computeIfAbsent(p.casterId, k -> new Call(k));
                c.up = true;
                c.age = MizuchiRain.CALL;
                c.from = pl.position();
                Sky s = SKIES.get(p.casterId);
                if (s != null && s.ending < 0) {        // かけ直した: 雲はそのまま
                    s.left = p.ticks;
                    s.splash = -MizuchiRain.CLIMB;
                } else put(p.casterId, new Sky(level, pl, -MizuchiRain.CLIMB, p.ticks));
                RandomSource r = level.random;
                for (int i = 0; i < 24; i++) {
                    double a = r.nextDouble() * Math.PI * 2, v = 0.1 + r.nextDouble() * 0.2;
                    level.addParticle(ParticleTypes.SPLASH, pl.getX(), pl.getY() + MizuchiRain.HAND, pl.getZ(), Math.cos(a) * v, 0.1, Math.sin(a) * v);
                }
            }
            // もう降っている雨（入り直した・遠くから近づいた）
            case S2CMizuchiRainPacket.RAIN -> put(p.casterId, new Sky(level, pl, 40, p.ticks));
            case S2CMizuchiRainPacket.STOP -> {
                Sky s = SKIES.get(p.casterId);
                if (s != null && s.ending < 0) s.ending = 0;
            }
            default -> {
            }
        }
    }

    /** 入れ替える（前の雲は捨てる） */
    private static void put(int id, Sky s) {
        Sky old = SKIES.put(id, s);
        if (old != null) old.close();
    }

    private static void clear(ClientLevel level) {
        CALLS.clear();
        SKIES.values().forEach(Sky::close);
        SKIES.clear();
        lastLevel = level;
    }

    /** 雲が浮く高さ（足もとから）。天井が低ければ、その下 */
    private static double ceiling(ClientLevel level, Player p) {
        Vec3 eye = p.getEyePosition(), up = p.position().add(0, MizuchiRain.HIGH + 1.5, 0);
        HitResult h = level.clip(new ClipContext(eye, up, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return h.getType() == HitResult.Type.MISS ? MizuchiRain.HIGH : Math.max(2.6, h.getLocation().y - p.getY() - 1.2);
    }

    /** その柱で、雲から落ちた雨が当たる高さ。雲が壁や岩の中なら、雨は落ちない */
    private static double ground(ClientLevel level, Sky s, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        long now = level.getGameTime();
        double[] c = s.columns.computeIfAbsent(BlockPos.asLong(bx, 0, bz), k -> new double[] {0, Long.MIN_VALUE});
        // 建てたり壊したりにも追いつくよう、ときどき調べ直す（柱ごとに時刻をずらす）
        if (now >= c[1]) {
            c[0] = scan(level, bx, bz, s.y);
            c[1] = now + 24 + ((bx * 7 + bz * 13) & 15);
        }
        return c[0];
    }

    private static double scan(ClientLevel level, int x, int z, double from) {
        int top = Mth.floor(from), low = top - Mth.ceil(MizuchiRain.HIGH + LOW);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = top; y >= low; y--) {
            var st = level.getBlockState(p.set(x, y, z));
            if (st.isAir()) continue;
            double h = Math.max(st.getCollisionShape(level, p).max(net.minecraft.core.Direction.Axis.Y), st.getFluidState().getHeight(level, p));
            if (h > 0.01) return y == top ? 1.0E6 : y + h;
        }
        return -1.0E6;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != lastLevel) clear(level);
        if (level == null || mc.isPaused()) return;
        for (Iterator<Map.Entry<Integer, Call>> it = CALLS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Call> en = it.next();
            Call c = en.getValue();
            // 放った知らせが来ないまま残ったら消す
            if (!(level.getEntity(en.getKey()) instanceof Player p) || ++c.age > (c.up ? MizuchiRain.CALL + MizuchiRain.CLIMB + 10 : MizuchiRain.CALL + 10)) {
                it.remove();
                continue;
            }
            if (c.up) continue;
            c.from = p.position();
            // 足もとから、水気が渦を巻いて吸い上げられる
            RandomSource r = level.random;
            double a = r.nextDouble() * Math.PI * 2, d = 1.2 + r.nextDouble() * 1.6;
            level.addParticle(ParticleTypes.SPLASH, p.getX() + Math.cos(a) * d, p.getY() + 0.1, p.getZ() + Math.sin(a) * d, -Math.cos(a) * 0.1, 0.25, -Math.sin(a) * 0.1);
        }
        // 自分の分は、かかっている効果そのものを見る（入り直した時も続くように）
        if (mc.player != null) {
            MobEffectInstance i = mc.player.getEffect(ModEffects.RAIN.get());
            Sky s = SKIES.get(mc.player.getId());
            if (i != null && !CALLS.containsKey(mc.player.getId()) && (s == null || s.ending >= 0)) put(mc.player.getId(), s = new Sky(level, mc.player, 40, 0));
            if (i != null && s != null) s.left = i.getDuration();
        }
        for (Iterator<Map.Entry<Integer, Sky>> it = SKIES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Sky> en = it.next();
            Sky s = en.getValue();
            if (!(level.getEntity(en.getKey()) instanceof Player p) || s.ending >= 0 && ++s.ending > FADE) {
                s.close();
                it.remove();
                continue;
            }
            s.age++;
            s.splash++;
            if (s.ending < 0 && (--s.left <= 0 || !p.isAlive())) s.ending = 0;
            follow(level, p, s);
            mold(level, s);
            shower(mc, level, s);
        }
    }

    /** 雲が、主を少し遅れて追いかける。遠くへ飛んだ時（瞬間移動など）は、すぐ頭上へ */
    private static void follow(ClientLevel level, Player p, Sky s) {
        s.xo = s.x;
        s.yo = s.y;
        s.zo = s.z;
        if (p.onGround() || Math.abs(p.getY() - s.floor) > 3) {
            s.floor = p.getY();
            if ((s.age & 3) == 0) s.high = ceiling(level, p);
        }
        double dx = p.getX() - s.x, dz = p.getZ() - s.z, ty = s.floor + s.high;
        if (dx * dx + dz * dz > 40 * 40 || Math.abs(ty - s.y) > 40) {
            s.x = s.xo = p.getX();
            s.z = s.zo = p.getZ();
            s.y = s.yo = ty;
            s.columns.clear();
            return;
        }
        if (s.age < 0) return;
        s.x += dx * 0.07;
        s.z += dz * 0.07;
        double oy = Math.floor(s.y);
        s.y += Mth.clamp((ty - s.y) * 0.10, -0.6, 0.6);
        if (Math.floor(s.y) != oy) s.columns.clear();      // 高さが変わると、落ち始める所も変わる
        if (s.columns.size() > 4000) s.columns.clear();
    }

    /** 雨の強さ 0〜1 */
    private static double strength(Sky s, float partial) {
        return Mth.clamp((s.age + partial - 5) / 22, 0, 1) * s.rest(partial);
    }

    /** 音・地面のしぶき */
    private static void shower(Minecraft mc, ClientLevel level, Sky s) {
        double k = strength(s, 0);
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double away = Math.sqrt((cam.x - s.x) * (cam.x - s.x) + (cam.z - s.z) * (cam.z - s.z));
        if (s.splash == 0) {
            level.playLocalSound(s.x, s.y, s.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 1.2F, 0.75F, false);
            level.playLocalSound(s.x, s.y, s.z, ModSounds.MIZUCHI_GUARD.get(), SoundSource.PLAYERS, 3F, 0.6F, false);
        }
        if (k < 0.05 || away > 70) return;
        RandomSource r = level.random;
        for (int i = 0; i < 9 * k; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = MizuchiRain.RADIUS * 0.95 * Math.sqrt(r.nextDouble()), x = s.x + Math.cos(a) * d, z = s.z + Math.sin(a) * d, y = ground(level, s, x, z);
            if (y > -1.0E5 && y < 1.0E5) level.addParticle(ParticleTypes.RAIN, x, y + 0.02, z, 0, 0, 0);
        }
        if (s.age % 4 == 0) level.playLocalSound(cam.x, cam.y + 3, cam.z, SoundEvents.WEATHER_RAIN, SoundSource.WEATHER, (float) (0.16 * k * Mth.clamp((MizuchiRain.RADIUS + 14 - away) / 16, 0, 1)), 1F, false);
    }

    /** 雨雲の形を作り直して、GPU に送っておく。広がる間・消える間は毎 tick、あとは 4 tick に 1 回 */
    private static void mold(ClientLevel level, Sky s) {
        int risen = s.age;
        if (risen < 0 || risen > 45 && s.ending < 0 && s.mesh != null && (s.age & 3) != 0) return;
        s.cloud.shape(risen, s.rest(0));
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int[] n = {0};
        s.cloud.build(level.getSkyDarken(1F), (float) (Math.exp(-risen / 6.0) * 0.9), (x, y, z, r, g, bl) -> {
            b.vertex((float) x, (float) y, (float) z).color(r, g, bl, 0.88F).endVertex();
            n[0]++;
        });
        BufferBuilder.RenderedBuffer done = b.end();
        s.empty = n[0] == 0;
        if (s.empty) {
            done.release();
            return;
        }
        if (s.mesh == null) s.mesh = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        s.mesh.bind();
        s.mesh.upload(done);
        VertexBuffer.unbind();
    }

    /** 雨雲を描く。少し透けるので、先に奥行きだけを書いて、いちばん手前の面だけを塗る */
    private static void clouds(Matrix4f view, Vec3 cam, float partial) {
        for (Sky s : SKIES.values()) {
            double x = Mth.lerp(partial, s.xo, s.x) - cam.x, y = Mth.lerp(partial, s.yo, s.y) - cam.y, z = Mth.lerp(partial, s.zo, s.z) - cam.z;
            if (s.mesh == null || s.empty || x * x + z * z > 130 * 130) continue;
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            ShaderInstance sh = GameRenderer.getPositionColorShader();
            Matrix4f at = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(view).translate((float) x, (float) y, (float) z);
            s.mesh.bind();
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(false, false, false, false);
            s.mesh.drawWithShader(at, RenderSystem.getProjectionMatrix(), sh);
            RenderSystem.colorMask(true, true, true, true);
            s.mesh.drawWithShader(at, RenderSystem.getProjectionMatrix(), sh);
            VertexBuffer.unbind();
            RenderSystem.enableCull();
        }
    }

    /** MizuchiClient から（水より先に。水ごしに雲が透けて見えるよう、画面を写す前に描く） */
    static void renderClouds(Minecraft mc, Matrix4f view, float partial, Vec3 cam) {
        if (!SKIES.isEmpty() && mc.level != null) clouds(view, cam, partial);
    }

    /** MizuchiClient から */
    static void render(Minecraft mc, float partial, Vec3 cam, MizuchiFangClient.Painter out) {
        if (mc.level == null) return;
        for (Map.Entry<Integer, Call> en : CALLS.entrySet()) {
            if (!(mc.level.getEntity(en.getKey()) instanceof Player p)) continue;
            Call c = en.getValue();
            Vec3 at = c.up ? c.from : p.getPosition(partial);
            if (cam.distanceToSqr(at) > 110 * 110) continue;
            float t = c.up ? c.age + partial : Math.min(c.age + partial, MizuchiRain.CALL);
            Sky s = SKIES.get(en.getKey());
            double top = s != null ? s.y : at.y + MizuchiRain.HIGH;
            out.paint(at.add(0, 3, 0), (p.tickCount + partial) / 20F, 255, o -> c.water.call(t, at.x, at.y, at.z, top, cam.x, cam.y, cam.z, o));
        }
        for (Map.Entry<Integer, Sky> en : SKIES.entrySet()) {
            Sky s = en.getValue();
            if (!(mc.level.getEntity(en.getKey()) instanceof Player p)) continue;
            Vec3 feet = p.getPosition(partial);
            if (cam.distanceToSqr(feet) > 110 * 110) continue;
            float time = (p.tickCount + partial) / 20F, burst = s.splash + partial;
            double x = Mth.lerp(partial, s.xo, s.x), y = Mth.lerp(partial, s.yo, s.y), z = Mth.lerp(partial, s.zo, s.z), k = strength(s, partial);
            // 柱の長さは、8 ブロック刻みでしか変えない（少しずつ変えると、粒が飛ぶ）
            double tall = Math.ceil(s.high / 8) * 8 + LOW;
            Vec3 at = new Vec3(x, y - 0.5, z);
            if (burst >= 0 && burst < 22) out.paint(at, time, 255, o -> s.water.burst(burst, x, y, z, o));
            if (k > 0.01) out.paint(at, time, 255, o -> s.water.rain(mc.level.getGameTime() % 24000 + partial, k, x, y, z, cam.x, cam.y, cam.z, tall, (a, b) -> ground(mc.level, s, a, b), o));
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(null);
    }
}
