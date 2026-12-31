package luckytail.katanacraft.client.mizuchi;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import luckytail.katanacraft.ClientConfig;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientDrawState;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.DepthCopy;
import luckytail.katanacraft.client.KatanaAnimationHooks;
import luckytail.katanacraft.client.ShaderCompat;
import luckytail.katanacraft.client.kusari.KusariClient;
import luckytail.katanacraft.client.magatsu.MagatsuClient;
import luckytail.katanacraft.client.meishi.YomigaeriClient;
import luckytail.katanacraft.client.shinkoku.ShinkokuFx;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.network.S2CWatatsumiPacket;
import luckytail.katanacraft.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import static luckytail.katanacraft.combat.WatatsumiPlan.*;

/**
 * 神格「鎖蛇・海神穿ち」（クライアント側）: 水（WatatsumiWater）を描き、ムービー・音・空の暗さを受け持つ。
 * 鎖が天へ伸びて前へ倒れる動きは、鎖蛇の鞭（KusariClient）に専用の振りを渡して描かせる。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class WatatsumiClient {
    private WatatsumiClient() {}

    /** ClientModEvents で登録: 水のピクセル・削り取られた空間・まわりの空間のゆがみ・空（黒雲と虹）・放つ瞬間の白黒の一コマ・鎖の先の閃光 */
    public static ShaderInstance WATER, RIFT, WARP, SKY, IMPACT, FLASH;

    private static final class Cast {
        final WatatsumiWater water;
        final Vec3 pos;
        final long start;
        final boolean own;
        /** 刀の砕ける音を、もう鳴らしたか */
        boolean broken;
        /** 後で使うシェーダーを、先に 1 回動かしたか */
        boolean warmed;

        Cast(WatatsumiWater water, Vec3 pos, long start, boolean own) {
            this.water = water;
            this.pos = pos;
            this.start = start;
            this.own = own;
        }

        float time(float partial) {
            return ClientKatanaState.clientTicks - start + partial;
        }
    }

    private static final Map<Integer, Cast> CASTS = new HashMap<>();
    private static ClientLevel lastLevel;

    public static void handle(S2CWatatsumiPacket p) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        if (level != lastLevel) {
            CASTS.clear();
            lastLevel = level;
        }
        Player pl = level.getEntity(p.casterId) instanceof Player e ? e : null;
        if (!p.start) {
            Cast c = CASTS.get(p.casterId);
            if (c == null) return;
            if (c.time(0F) < END - 2) CASTS.remove(p.casterId);     // 途中で倒れた
            if (pl != null) {
                KatanaAnimationHooks.stop(pl, 6);
                if (!c.broken) ShinkokuFx.shatterKatana(pl);
            }
            return;
        }
        if (pl == null) return;
        boolean own = pl == mc.player;
        WatatsumiWater w = new WatatsumiWater(p.casterId * 7919L + level.getGameTime(), p.caster.x, p.caster.y, p.caster.z, p.yaw * Mth.DEG_TO_RAD, p.up * Mth.DEG_TO_RAD);
        Cast c = new Cast(w, p.caster, ClientKatanaState.clientTicks, own);
        CASTS.put(p.casterId, c);
        ClientDrawState.forceDraw(pl, 0, END + 4);
        KusariClient.divine(pl, w.clip(), END + 4);
        KatanaAnimationHooks.playNamed(pl, "watatsumi_cast", 3);
        warmUp(p, w);
        if (own) YomigaeriClient.startCamera(c.start, END, p.yaw, new Movie(level, w), WatatsumiClient::title);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CASTS.clear();
    }

    /** 放った瞬間に初めて使う重い計算を、溜めの間に裏で何回か済ませておく（放つ時に引っかからないように） */
    private static void warmUp(S2CWatatsumiPacket p, WatatsumiWater w) {
        Thread th = new Thread(() -> {
            try {
                WatatsumiWater dry = new WatatsumiWater(1, p.caster.x, p.caster.y, p.caster.z, p.yaw * Mth.DEG_TO_RAD, p.up * Mth.DEG_TO_RAD);
                double[] sum = {0};
                MizuchiBody.Out o = (x, y, z, nx, ny, nz, lx, ly, lz, u, v, foam, glow) -> sum[0] += x + glow;
                for (int i = 0; i < 24; i++) {
                    double t = i % 2 == 0 ? FIRE + 20 + i : ARRIVE + 4 + i;
                    dry.rift(t, o);
                    dry.build(t, p.caster.x + 30, p.caster.y + 10, p.caster.z, o);
                    Thread.sleep(40);
                }
            } catch (Throwable ignored) {
                // 下ごしらえだけなので、失敗しても困らない
            }
        }, "KatanaCraft watatsumi warm-up");
        th.setDaemon(true);
        th.setPriority(Thread.MIN_PRIORITY);
        th.start();
    }

    // ------------------------------------------------------------------ ムービー

    /** 首と並んで遠くを飛ぶ場面は、地形にさえぎられるなら、撃った者の後ろから見送る場面に替える */
    private static final class Movie implements YomigaeriClient.Director {
        private final ClientLevel level;
        private final WatatsumiWater water;
        /** 場面 6・7・8・9 が使えるか（0 = まだ調べていない、1 = 使える、-1 = 使えない） */
        private final int[] clear = new int[10];
        private Vec3 from;

        Movie(ClientLevel level, WatatsumiWater water) {
            this.level = level;
            this.water = water;
        }

        private static final float[][] CHECK = {{127, 132, 137, 142, 148}, {150, 155, 160, 165, 170, 175, ARRIVE - 1}, {ARRIVE + 25, 214, 226, BREAK - 11}, {ARRIVE + 1, 188, 196, ARRIVE + 23}};

        @Override
        public YomigaeriClient.Shot shot(float t, float partial) {
            double[] c = water.camera(t);
            int id = (int) c[0];
            from = id >= 6 ? new Vec3(c[4], c[5], c[6]) : null;
            if (id >= 6) {
                if (clear[id] == 0) {
                    clear[id] = 1;
                    for (float s : CHECK[id - 6]) if (blocked(water.camera(s))) clear[id] = -1;
                }
                if (clear[id] < 0) {
                    double[] a = water.world(6.5, 5.5, -11), b = water.axisAt(Math.min(LENGTH, front(t)) * 0.8, FIRE);
                    from = null;
                    return new YomigaeriClient.Shot(11, new Vec3(a[0], a[1], a[2]), new Vec3(b[0], b[1], b[2]), 74F, 0.3F, 0F, (float) c[9]);
                }
            }
            return new YomigaeriClient.Shot(id, new Vec3(c[1], c[2], c[3]), new Vec3(c[4], c[5], c[6]), (float) c[7], (float) c[8], 0F, (float) c[9]);
        }

        private boolean blocked(double[] c) {
            Vec3 a = new Vec3(c[4], c[5], c[6]), b = new Vec3(c[1], c[2], c[3]);
            HitResult h = level.clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, Minecraft.getInstance().player));
            return h.getType() != HitResult.Type.MISS && h.getLocation().distanceTo(a) < a.distanceTo(b) * 0.65;
        }

        @Override
        public Vec3 anchor(Vec3 player) {
            return from == null ? player : from;
        }
    }

    private static final ResourceLocation TITLE_JA = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/watatsumi_title_ja.png");
    private static final ResourceLocation TITLE_EN = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/watatsumi_title_en.png");
    /** 文字の境目（tools/kusari/watatsumi_title.py の出力） */
    private static final float[] SPLIT_JA = {0.159F, 0.295F, 0.432F, 0.568F, 0.705F, 0.841F};
    private static final float[] SPLIT_EN = {0.11F, 0.173F, 0.232F, 0.295F, 0.354F, 0.406F, 0.474F, 0.557F, 0.595F, 0.618F, 0.686F, 0.749F, 0.813F, 0.871F, 0.943F};
    private static final int TITLE = 69;

    /** ムービーの画面: 放った瞬間・弾けた瞬間の光と、技名 */
    private static void title(GuiGraphics g, int w, int h, float t) {
        float f = t - FIRE, b = t - ARRIVE;
        // 放つ: ピカッ →（白黒の一コマ。IMPACT_AT から）→ 残りの光が引いていく。着弾: 白い光が引いていく
        boolean strong = ClientConfig.impactFrame() && IMPACT != null;
        float q = t - IMPACT_AT - IMPACT_LEN + 1F, k = 1 - q / 7, m = 1 - b / 20;
        float a = strong ? (q >= 0 && k > 0 ? 0.35F * k * k : 0F) : f >= -1.5F && f < 8 ? 0.25F * (f < 0 ? (1.5F + f) / 1.5F : (1 - f / 8) * (1 - f / 8)) : 0F;
        if (b >= 0 && m > 0) a = 0.92F * m * m;
        if (a > 0.01F) g.fill(0, 0, w, h, (int) (255 * a) << 24 | 0xD8F4FF);
        float tt = t - TITLE;
        if (tt < 0 || tt >= 42) return;
        boolean ja = Minecraft.getInstance().getLanguageManager().getSelected().startsWith("ja");
        g.flush();
        MagatsuClient.drawBrushTitle(g, w, h, tt, ja ? TITLE_JA : TITLE_EN, ja ? 1760F : 2059F, ja ? 368F : 230F, ja ? SPLIT_JA : SPLIT_EN, ja ? 0.2F : 0.11F);
    }

    // ------------------------------------------------------------------ 毎 tick: 音と、削られる地面

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || CASTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != lastLevel) {
            CASTS.clear();
            return;
        }
        if (mc.isPaused()) return;
        CASTS.values().removeIf(c -> c.time(0F) > END + AFTER);
        for (Cast c : CASTS.values()) {
            int t = (int) c.time(0F);
            sounds(mc, c, t);
            if (t >= FIRE && t < FADE) scrape(mc.level, c, t);
            if (t >= BREAK && !c.broken) {
                c.broken = true;
                play(mc, c, SoundEvents.AMETHYST_CLUSTER_BREAK, 1F, 0.6F);
                play(mc, c, SoundEvents.BEACON_DEACTIVATE, 0.8F, 1.4F);
            }
            rainfall(mc, c, t);
        }
    }

    private static void sounds(Minecraft mc, Cast c, int t) {
        if (t == 7) play(mc, c, SoundEvents.PLAYER_ATTACK_SWEEP, 0.9F, 0.6F);
        if (t == UNLOCK) play(mc, c, SoundEvents.CHAIN_BREAK, 1F, 0.8F);
        if (t >= UNLOCK && t <= UNLOCK + 9) play(mc, c, SoundEvents.CHAIN_HIT, 0.8F, 0.8F + (t - UNLOCK) * 0.09F);
        if (t == GATHER - 6) play(mc, c, ModSounds.WATATSUMI_CHARGE.get(), 1F, 1F);
        if (t == MAX) play(mc, c, SoundEvents.PLAYER_ATTACK_SWEEP, 1F, 0.5F);
        if (t == FIRE + 14 || t == FIRE + 31 || t == FIRE + 47) play(mc, c, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.45F, 1.3F + (t % 3) * 0.15F);
        if (t == ARRIVE + 12) play(mc, c, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.5F, 0.6F);
        if (t >= BREAK + 6 && t <= BREAK + 30 && (t - BREAK) % 8 == 0) play(mc, c, SoundEvents.AMETHYST_BLOCK_CHIME, 0.5F, 1.5F - (t - BREAK) * 0.02F);
        // 時が止まるような「ブーン」（禍津大蜘蛛と同じ音）。8 tick かけてふくらみ、鎖の先が光る瞬間に重なる
        if (t == LIGHT - 8) play(mc, c, ModSounds.MAGATSU_TIME_STOP.get(), 1F, 0.9F);
        if (t == FIRE) play(mc, c, ModSounds.WATATSUMI_ROAR.get(), 0.85F, 1F);
    }

    /** 自分のムービーでは、カメラがどこにいても同じ大きさで鳴らす。ほかの人には、その場所から */
    private static void play(Minecraft mc, Cast c, SoundEvent s, float v, float pitch) {
        if (c.own) mc.getSoundManager().play(new SimpleSoundInstance(s.getLocation(), SoundSource.PLAYERS, v, pitch, SoundInstance.createUnseededRandom(),
                false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        else mc.level.playLocalSound(c.pos.x, c.pos.y + 1.5, c.pos.z, s, SoundSource.PLAYERS, v * 4F, pitch, false);
    }

    /** 雨の、音としぶき */
    private static void rainfall(Minecraft mc, Cast c, int t) {
        float k = (float) WatatsumiWater.rain(t);
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        if (k <= 0.05F || cam.distanceTo(c.pos) > 300 || !mc.level.dimensionType().hasSkyLight()) return;
        RandomSource r = mc.level.random;
        for (int i = 0; i < 12 * k; i++) {
            double x = cam.x + (r.nextDouble() - 0.5) * 24, z = cam.z + (r.nextDouble() - 0.5) * 24, y = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
            if (Math.abs(y - cam.y) < 12) mc.level.addParticle(ParticleTypes.RAIN, x, y + 0.02, z, 0, 0, 0);
        }
        if (t % 4 == 0) mc.level.playLocalSound(cam.x, cam.y + 3, cam.z, SoundEvents.WEATHER_RAIN, SoundSource.WEATHER, 0.22F * k, 1F, false);
    }

    /** 渦の下の地面が削れて、土と水が舞い上がる */
    private static void scrape(ClientLevel level, Cast c, int t) {
        RandomSource r = level.random;
        double head = Math.min(LENGTH, front(t));
        for (int i = 0; i < 44; i++) {
            double s = head * (i < 16 ? 1 - 0.12 * r.nextDouble() : r.nextDouble()), R = radius(s);
            double[] a = c.water.axisAt(s, t);
            double x = a[0] + (r.nextDouble() - 0.5) * R * 1.8, z = a[2] + (r.nextDouble() - 0.5) * R * 1.8;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(a[1]), Mth.floor(z));
            int n = Mth.ceil(R * 1.4) + 1;
            BlockState st = level.getBlockState(p);
            while (n-- > 0 && st.isAir()) st = level.getBlockState(p.move(0, -1, 0));
            if (st.isAir()) continue;
            double y = p.getY() + 1.05;
            if (st.getFluidState().isEmpty()) level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, st), true, x, y, z, (a[0] - x) * 0.05, 0.35 + r.nextDouble() * 0.6, (a[2] - z) * 0.05);
            level.addParticle(ParticleTypes.SPLASH, true, x, y, z, (r.nextDouble() - 0.5) * 0.4, 0.3, (r.nextDouble() - 0.5) * 0.4);
        }
    }

    // ------------------------------------------------------------------ 描く

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent event) {
        if (CASTS.isEmpty() || WATER == null || RIFT == null || ShaderCompat.skip(event)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != lastLevel) return;
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            float d = dark(cam, partial);
            if (d <= 0.01F || MagatsuClient.darkPass()) return;
            MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
            MagatsuClient.dome(event.getPoseStack().last().pose(), buf.getBuffer(FxTypes.DARK), 160F, 0.0F, 0.02F, 0.06F, 0.72F * d);
            buf.endBatch(FxTypes.DARK);
            return;
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS) {
            // 地形も沈めて、光る水を際立たせる
            float d = dark(cam, partial);
            if (d > 0.01F) MagatsuClient.darkScreen(d * (MagatsuClient.darkPass() ? 0.85F : 0.60F));
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Matrix4f view = event.getPoseStack().last().pose();
        for (Cast c : CASTS.values()) {
            float t = c.time(partial);
            if (t < GATHER - 2 || cam.distanceToSqr(c.pos) > 400 * 400) continue;
            float light = Math.max(0.45F, MizuchiClient.light(mc.level, BlockPos.containing(c.pos.add(0, 1, 0)), partial));
            mc.renderBuffers().bufferSource().endBatch();
            Matrix4f vp = new Matrix4f(event.getProjectionMatrix()).mul(view);
            sky(mc, vp, cam, c, t, partial);
            if (!c.warmed && t > GATHER + 6) {
                c.warmed = true;
                warmShaders(mc, vp, view, cam, light);
            }
            if (t >= FIRE) warp(mc, vp, cam, c, t);
            if (t >= FIRE) draw(mc, RIFT, view, cam, t, light, false, o -> c.water.rift(t, o));
            draw(mc, WATER, view, cam, t, light, true, o -> c.water.build(t, cam.x, cam.y, cam.z, o));
            if (WatatsumiWater.rain(t) > 0.01 && cam.distanceTo(c.pos) < 300 && mc.level.dimensionType().hasSkyLight())
                draw(mc, WATER, view, cam, t, light, true, o -> c.water.rain(t, cam.x, cam.y, cam.z, (x, z) -> mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)), o));
            // 白黒の間は、強い光を足さない（人も鎖も白く塗りつぶれるので、光は星形の墨絵で描く）
            float ink = impact(mc, vp, cam, c, t);
            if (ink < 1F) flash(mc, vp, cam, c, t, 1F - ink);
        }
    }

    /** 空の暗さ（0〜1） */
    private static float dark(Vec3 cam, float partial) {
        float d = 0F;
        for (Cast c : CASTS.values()) {
            if (cam.distanceTo(c.pos) > 320) continue;
            float t = c.time(partial), a = Mth.clamp((t - GATHER + 6) / 40F, 0F, 1F), b = Mth.clamp((t - ARRIVE - 46) / 44F, 0F, 1F);
            d = Math.max(d, a * a * (3 - 2 * a) * (1 - b));
        }
        return d;
    }

    private static TextureTarget scene;

    /** 今の画面（と、奥行き）を scene に写す。奥行きが写せたら true */
    private static boolean capture(Minecraft mc, boolean depth) {
        RenderTarget main = mc.getMainRenderTarget();
        if (scene == null || scene.width != main.width || scene.height != main.height || scene.isStencilEnabled() != main.isStencilEnabled()) {
            if (scene != null) scene.destroyBuffers();
            scene = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            if (main.isStencilEnabled()) scene.enableStencil();     // 奥行きを写すには、同じ形式でないといけない
            scene.setFilterMode(GL11.GL_LINEAR);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, scene.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, scene.width, scene.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        boolean ok = depth && DepthCopy.copy(main, scene);
        main.bindWrite(true);
        return ok;
    }

    /** 画面いっぱいに 1 枚描く。Sampler0 = 写した画面、Sampler1 = その奥行き */
    private static void screen(ShaderInstance sh, boolean blend) {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        if (blend) {
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        } else RenderSystem.disableBlend();
        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        RenderSystem.setShaderTexture(0, scene.getColorTextureId());
        RenderSystem.setShaderTexture(1, scene.getDepthTextureId());
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.vertex(-1, -1, 0).uv(0, 0).endVertex();
        b.vertex(1, -1, 0).uv(1, 0).endVertex();
        b.vertex(1, 1, 0).uv(1, 1).endVertex();
        b.vertex(-1, 1, 0).uv(0, 1).endVertex();
        BufferUploader.drawWithShader(b.end());
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    /** 渦のまわりの空間をゆがめる: 今の画面と奥行きを写し、引きずって描き直す */
    private static void warp(Minecraft mc, Matrix4f vp, Vec3 cam, Cast c, float t) {
        float power = (float) WatatsumiWater.warp(t);
        if (WARP == null || power <= 0.01F) return;
        capture(mc, true);
        WARP.safeGetUniform("ViewProj").set(vp);
        WARP.safeGetUniform("Inverse").set(new Matrix4f(vp).invert());
        WARP.safeGetUniform("Time").set(t / 20F);
        WARP.safeGetUniform("Power").set(power);
        double[][] p = c.water.warpLine(t);
        for (int i = 0; i < p.length; i++)
            WARP.safeGetUniform("P" + i).set((float) (p[i][0] - cam.x), (float) (p[i][1] - cam.y), (float) (p[i][2] - cam.z), (float) p[i][3]);
        screen(WARP, false);
    }

    /** 渦・ゆがみ・着弾のシェーダーを、何も変わらない形で 1 回ずつ動かす（初めて使う時の引っかかりを、溜めの間に済ませる） */
    private static void warmShaders(Minecraft mc, Matrix4f vp, Matrix4f view, Vec3 cam, float light) {
        if (WARP != null) {
            capture(mc, true);
            WARP.safeGetUniform("ViewProj").set(vp);
            WARP.safeGetUniform("Inverse").set(new Matrix4f(vp).invert());
            WARP.safeGetUniform("Power").set(0F);
            screen(WARP, false);
        }
        if (FLASH != null) {
            FLASH.safeGetUniform("Tip").set(0F, 0F, 1F, 0F);
            screen(FLASH, true);
        }
        if (IMPACT != null) {
            capture(mc, false);
            IMPACT.safeGetUniform("Screen").set((float) scene.width, (float) scene.height);
            IMPACT.safeGetUniform("Mix").set(0F);
            screen(IMPACT, false);
        }
        draw(mc, RIFT, view, cam, 0F, light, false, o -> {
            for (int i = 0; i < 4; i++) o.v(cam.x, cam.y, cam.z, 0F, 1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F);
        });
    }

    /** 黒雲の渦・雲に開く大穴と光の柱・虹。空のない世界（ネザー・エンド・冥界など）では出さない */
    private static void sky(Minecraft mc, Matrix4f vp, Vec3 cam, Cast c, float t, float partial) {
        float cloud = (float) WatatsumiWater.cloud(t), hole = (float) WatatsumiWater.hole(t), shaft = (float) WatatsumiWater.shaft(t), bow = (float) WatatsumiWater.rainbow(t);
        if (SKY == null || cloud <= 0.005F && shaft <= 0.005F && bow <= 0.005F || !mc.level.dimensionType().hasSkyLight()) return;
        if (!capture(mc, true)) return;     // 奥行きが分からないと、地形の上に雲がかぶる
        double[] m = c.water.cloudAt(t), b = c.water.rainbowAt();
        SKY.safeGetUniform("Inverse").set(new Matrix4f(vp).invert());
        SKY.safeGetUniform("Time").set(t / 20F);
        SKY.safeGetUniform("Day").set(Mth.clamp((mc.level.getSkyDarken(partial) - 0.2F) / 0.8F, 0F, 1F));
        SKY.safeGetUniform("Center").set((float) (m[0] - cam.x), (float) (m[1] - cam.y), (float) (m[2] - cam.z), cloud);
        SKY.safeGetUniform("Hole").set(hole, shaft, (float) (m[1] - 140 - cam.y), 0F);
        double[] f = c.water.rainbowFace();
        SKY.safeGetUniform("Bow").set((float) (b[0] - cam.x), (float) (b[1] - cam.y), (float) (b[2] - cam.z), bow);
        SKY.safeGetUniform("Face").set((float) f[0], (float) f[1]);
        screen(SKY, true);
    }

    /** 鎖の先の閃光: 光の芯・放射する筋・横一文字の光と、照らされる地面や体。色を足していく */
    private static void flash(Minecraft mc, Matrix4f vp, Vec3 cam, Cast c, float t, float power) {
        float k = (float) WatatsumiWater.flash(t) * power * (ClientConfig.impactFrame() ? 1F : 0.35F);      // 強い光が苦手な人の設定なら、弱く
        if (FLASH == null || k <= 0.01F || t > FIRE + 30) return;
        capture(mc, true);
        double[] a = c.water.tip(t);
        FLASH.safeGetUniform("ViewProj").set(vp);
        FLASH.safeGetUniform("Inverse").set(new Matrix4f(vp).invert());
        FLASH.safeGetUniform("Screen").set((float) scene.width, (float) scene.height);
        FLASH.safeGetUniform("Tip").set((float) (a[0] - cam.x), (float) (a[1] - cam.y), (float) (a[2] - cam.z), k);
        FLASH.safeGetUniform("Time").set(t / 20F);
        screen(FLASH, true);
    }

    /** 放つ瞬間の一コマ: 鎖の先がピカッと光ったら、網点と集中線の漫画のコマにする（絵と順番は watatsumi_impact.fsh。設定で切れる）。効きめを返す */
    private static float impact(Minecraft mc, Matrix4f vp, Vec3 cam, Cast c, float t) {
        float w = t - IMPACT_AT;
        if (IMPACT == null || !c.own || w < 0 || w >= IMPACT_LEN || !ClientConfig.impactFrame()) return 0F;
        float ink = 1F - Mth.clamp((w - IMPACT_LEN + 1.2F) / 1.2F, 0F, 1F);
        IMPACT.safeGetUniform("Edge").set(capture(mc, true) ? 1F : 0F);
        double[] a = c.water.tip(t), far = c.water.axisAt(LENGTH, t);
        Vec3 dir = new Vec3(far[0] - a[0], far[1] - a[1], far[2] - a[2]).normalize();
        org.joml.Vector4f p = new org.joml.Vector4f((float) (a[0] - cam.x), (float) (a[1] - cam.y), (float) (a[2] - cam.z), 1F).mul(vp);
        boolean front = p.w > 0.1F;
        IMPACT.safeGetUniform("Screen").set((float) scene.width, (float) scene.height);
        IMPACT.safeGetUniform("Focus").set(front ? p.x / p.w * 0.5F + 0.5F : 0.5F, front ? p.y / p.w * 0.5F + 0.5F : 0.5F);
        IMPACT.safeGetUniform("Inverse").set(new Matrix4f(vp).invert());
        IMPACT.safeGetUniform("Tip").set((float) (a[0] - cam.x), (float) (a[1] - cam.y), (float) (a[2] - cam.z));
        IMPACT.safeGetUniform("Axis").set((float) dir.x, (float) dir.y, (float) dir.z);
        IMPACT.safeGetUniform("Body").set((float) (c.pos.x - cam.x), (float) (c.pos.y - cam.y), (float) (c.pos.z - cam.z));
        IMPACT.safeGetUniform("Time").set(w);
        IMPACT.safeGetUniform("Mix").set(ink);
        screen(IMPACT, false);
        return ink;
    }

    /** 白黒の一コマの始まり（鎖の先が光りきった瞬間）と、長さ（tick） */
    private static final float IMPACT_AT = LIGHT + 1.4F, IMPACT_LEN = 7.2F;

    /** 今の画面を写してから、それを透かして描く。depth: 奥行きを書くか（渦の芯は書かない。中の水が隠れないように） */
    private static void draw(Minecraft mc, ShaderInstance sh, Matrix4f view, Vec3 cam, float t, float light, boolean depth, Consumer<MizuchiBody.Out> shape) {
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        int[] n = {0};
        float half = depth ? 0.5F : 1F;     // 水: 光り方 0〜2 を半分にして渡す
        shape.accept((x, y, z, nx, ny, nz, lx, ly, lz, u, v, foam, glow) -> {
            b.vertex(x - cam.x, y - cam.y, z - cam.z).color(lx, ly, lz, Mth.clamp(glow * half, 0F, 1F)).uv(u, v)
                    .overlayCoords((int) (foam * 255F), 0).uv2(0).normal(nx, ny, nz).endVertex();
            n[0]++;
        });
        BufferBuilder.RenderedBuffer built = b.end();
        if (n[0] == 0) {
            built.release();
            return;
        }
        var copy = MizuchiClient.grab(mc.getMainRenderTarget());
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(depth);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        RenderSystem.setShaderTexture(0, copy.getColorTextureId());
        sh.safeGetUniform("View").set(view);
        sh.safeGetUniform("Screen").set((float) copy.width, (float) copy.height);
        sh.safeGetUniform("Time").set(t / 20F);
        sh.safeGetUniform("Light").set(light);
        BufferUploader.drawWithShader(built);
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }
}
