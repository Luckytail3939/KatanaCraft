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
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientDrawState;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.KatanaAnimationHooks;
import luckytail.katanacraft.client.ShaderCompat;
import luckytail.katanacraft.client.kusari.KusariClient;
import luckytail.katanacraft.client.magatsu.MagatsuClient;
import luckytail.katanacraft.client.meishi.YomigaeriClient;
import luckytail.katanacraft.combat.KatanaAction;
import luckytail.katanacraft.combat.MizuchiRainManager;
import luckytail.katanacraft.network.S2CMizuchiPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 奥義「鎖蛇・水蛟ノ匣」（クライアント側）: 水の立方体（MizuchiBody）を動かして描き、画面の左端に残りのゲージを出す。
 * 水は、描く前の画面を写しておいて、それを曲げて透かして描く（shaders/core/mizuchi_fluid）。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class MizuchiClient {
    private MizuchiClient() {}

    /** ClientModEvents で登録 */
    public static ShaderInstance FLUID;

    /** 相手を追いかける攻撃 */
    private record Aim(MizuchiBody.Strike strike, int target, Vec3 off) {}

    private static final class State {
        final MizuchiBody body;
        /** 顕現のムービー（もう出ている物を見せられただけなら null） */
        MizuchiSpring spring;
        boolean guard, closing;
        final List<Aim> aims = new ArrayList<>();

        State(long seed) {
            body = new MizuchiBody(seed);
        }
    }

    private static final Map<Integer, State> STATES = new HashMap<>();
    private static ClientLevel lastLevel;

    // ------------------------------------------------------------------ 通信

    public static void handle(S2CMizuchiPacket p) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        if (level != lastLevel) {
            STATES.clear();
            lastLevel = level;
        }
        boolean mine = mc.player != null && p.casterId == mc.player.getId();
        if (p.kind == S2CMizuchiPacket.OPEN) {
            if (!(level.getEntity(p.casterId) instanceof Player pl)) return;
            State s = new State(pl.getId() * 7919L + level.getGameTime());
            STATES.put(p.casterId, s);
            if (p.a == 0) movie(s, pl, new Vec3(p.x, p.y, p.z), p.f, mine);
            else {
                Vec3 a = anchor(pl, 0);
                float yaw = pl.yBodyRot * Mth.DEG_TO_RAD;
                // 左腰の鞘口から湧く
                double lx = Mth.cos(yaw) * 0.30 - Mth.sin(yaw) * 0.12, lz = Mth.sin(yaw) * 0.30 + Mth.cos(yaw) * 0.12;
                s.body.begin(pl.getX() + lx, pl.getY() + 0.88, pl.getZ() + lz, a.x, a.y, a.z, yaw);
            }
            if (mine) {
                energy = shown = shownO = ghost = ghostO = p.a == 0 ? 1F : p.f;
                if (p.a == 0) shown = shownO = ghost = ghostO = 0;       // 球に水が満ちていく
                flash = 1;
                slosh = 1;
            }
            return;
        }
        State s = STATES.get(p.casterId);
        if (s == null) return;
        switch (p.kind) {
            case S2CMizuchiPacket.CLOSE -> {
                s.closing = true;
                s.aims.clear();
                s.body.end();
                if (mine) energy = 0;
            }
            case S2CMizuchiPacket.ENERGY -> {
                if (!mine) return;
                if (p.a == 1) {
                    flash = Math.min(1F, flash + 0.45F + Math.max(0F, energy - p.f) * 6F);
                    slosh = Math.min(1F, slosh + 0.35F);
                }
                energy = p.f;
            }
            case S2CMizuchiPacket.SPEAR, S2CMizuchiPacket.SWEEP -> {
                Vec3 off = new Vec3(p.x, p.y, p.z);
                Entity t = level.getEntity(p.a);
                if (t == null || s.closing) return;
                Vec3 at = t.position().add(off);
                boolean sweep = p.kind == S2CMizuchiPacket.SWEEP;
                MizuchiBody.Strike k = new MizuchiBody.Strike(sweep, at.x, at.y, at.z, p.f, p.f);
                if (s.body.strike(k)) s.aims.add(new Aim(k, p.a, off));
            }
            case S2CMizuchiPacket.GUARD -> {
                s.guard = p.a == 1;
                s.aims.clear();
            }
            case S2CMizuchiPacket.HIT -> {
                Entity e = level.getEntity(p.casterId);
                if (e != null) s.body.ripple(e.getX() + p.x, e.getY() + p.y, e.getZ() + p.z);
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------ 顕現のムービー

    private static void movie(State s, Player pl, Vec3 at, float yawDeg, boolean mine) {
        ClientLevel level = lastLevel;
        float yaw = yawDeg * Mth.DEG_TO_RAD;
        // 立方体ができる高さ。天井が低ければ下げる
        Vec3 eye = at.add(0, 1.5, 0), up = at.add(-Mth.sin(yaw) * 0.75, 3.35, Mth.cos(yaw) * 0.75);
        HitResult h = level.clip(new ClipContext(eye, up, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pl));
        double top = h.getType() == HitResult.Type.MISS ? 2.65 : Mth.clamp(h.getLocation().y - at.y - 0.6, 1.95, 2.65);
        Map<Long, Double> columns = new HashMap<>();
        s.spring = new MizuchiSpring(pl.getId() * 7919L + level.getGameTime(), at.x, at.y, at.z, yaw, top, (x, z) -> ground(level, columns, x, at.y, z));
        s.body.begin(s.spring);
        ClientDrawState.onAction(pl, KatanaAction.SHEATHE);      // 刀の形態なら、鞘に納めて手を掛ける
        if (mine) YomigaeriClient.startCamera(ClientKatanaState.clientTicks, MizuchiSpring.MOVIE, yawDeg, (t, partial) -> {
            double[] c = s.spring.camera(t);
            return new YomigaeriClient.Shot((int) c[0], new Vec3(c[1], c[2], c[3]), new Vec3(c[4], c[5], c[6]), (float) c[7], (float) c[8], 0F, (float) c[9]);
        }, MizuchiClient::title);
        KatanaAnimationHooks.playNamed(pl, KusariClient.whip(pl) ? "mizuchi_cast_drawn" : "mizuchi_cast", 3);
    }

    /** 地面（水面も含む）の高さ。主の足もとの近くで探し、無ければ NaN */
    private static double ground(ClientLevel level, Map<Long, Double> columns, double x, double y, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z), by = Mth.floor(y + 0.01);
        return columns.computeIfAbsent(BlockPos.asLong(bx, 0, bz), k -> {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            double t = top(level, p.set(bx, by, bz));
            if (t <= 0.01) {
                // 足もとの高さが空いている: 下へ
                for (int j = by - 1; j >= by - 6; j--) if ((t = top(level, p.set(bx, j, bz))) > 0.01) return j + t;
                return Double.NaN;
            }
            // 埋まっている（坂や壁）: 空いている所まで上へ
            for (int j = by; j < by + 5; j++) {
                double n = top(level, p.set(bx, j + 1, bz));
                if (n <= 0.01) return j + t;
                t = n;
            }
            return Double.NaN;
        });
    }

    /** ブロックか水の、上の面の高さ 0〜1（何も無ければ 0 以下） */
    private static double top(ClientLevel level, BlockPos p) {
        BlockState st = level.getBlockState(p);
        return Math.max(st.getCollisionShape(level, p).max(Direction.Axis.Y), st.getFluidState().getHeight(level, p));
    }

    private static final ResourceLocation TITLE_JA = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/mizuchi_title_ja.png");
    private static final ResourceLocation TITLE_EN = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/mizuchi_title_en.png");
    /** 文字の境目（tools/kusari/mizuchi_title.py の出力） */
    private static final float[] SPLIT_JA = {0.159F, 0.295F, 0.432F, 0.568F, 0.705F, 0.841F};
    private static final float[] SPLIT_EN = {0.114F, 0.157F, 0.216F, 0.293F, 0.359F, 0.439F, 0.481F, 0.507F, 0.583F, 0.656F, 0.682F, 0.762F, 0.832F, 0.905F};

    /** ムービーの画面: 完成の瞬間の光と、技名 */
    private static void title(GuiGraphics g, int w, int h, float t) {
        float f = t - MizuchiSpring.FORM;
        if (f >= 0 && f < 6) g.fill(0, 0, w, h, (int) (110 * (1 - f / 6)) << 24 | 0xCDEBFF);
        float tt = f - 1.5F;
        if (tt < 0 || tt >= 42) return;
        boolean ja = Minecraft.getInstance().getLanguageManager().getSelected().startsWith("ja");
        g.flush();
        MagatsuClient.drawBrushTitle(g, w, h, tt, ja ? TITLE_JA : TITLE_EN, ja ? 1760F : 1841F, ja ? 368F : 230F, ja ? SPLIT_JA : SPLIT_EN, ja ? 0.2F : 0.11F);
    }

    /** 水が染み出す所のしぶき（毎 tick） */
    private static void springFx(ClientLevel level, Player p, MizuchiSpring s, int t) {
        var r = level.random;
        double d = (t - MizuchiSpring.TOUCH) / 1.25;
        if (d > 0.5 && d < 9) for (int i = 0; i < 10; i++) {        // 広がる波紋に沿って
            double a = r.nextDouble() * Math.PI * 2, x = p.getX() + Math.cos(a) * d, z = p.getZ() + Math.sin(a) * d;
            double y = s.ground(x, z);
            if (!Double.isNaN(y)) level.addParticle(ParticleTypes.SPLASH, x, y + 0.1, z, Math.cos(a) * 0.1, 0.1, Math.sin(a) * 0.1);
        }
        if (t == MizuchiSpring.FORM) for (int i = 0; i < 60; i++) {
            double a = r.nextDouble() * Math.PI * 2, v = 0.1 + r.nextDouble() * 0.3;
            level.addParticle(ParticleTypes.SPLASH, s.cx + Math.cos(a) * 0.5, s.cy + (r.nextDouble() - 0.5) * 0.8, s.cz + Math.sin(a) * 0.5, Math.cos(a) * v, 0.1, Math.sin(a) * v);
        }
        if (t > MizuchiSpring.FORM && t < MizuchiSpring.MOVIE && r.nextInt(2) == 0)
            level.addParticle(ParticleTypes.FALLING_WATER, s.cx + (r.nextDouble() - 0.5) * 3, s.cy - r.nextDouble() * 0.6, s.cz + (r.nextDouble() - 0.5) * 3, 0, 0, 0);
    }

    // ------------------------------------------------------------------

    /** 立方体が浮く所: 主の右前の、少し上。壁があれば手前に寄せる */
    private static Vec3 anchor(Player p, int age) {
        float yaw = p.getYRot() * Mth.DEG_TO_RAD;
        double f = 2.5, r = 2.0, up = 2.3 + 0.07 * Math.sin(age * 0.09);
        Vec3 eye = p.getEyePosition();
        Vec3 at = new Vec3(p.getX() - Mth.sin(yaw) * f - Mth.cos(yaw) * r, p.getY() + up, p.getZ() + Mth.cos(yaw) * f - Mth.sin(yaw) * r);
        HitResult h = p.level().clip(new ClipContext(eye, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (h.getType() == HitResult.Type.MISS) return at;
        double d = h.getLocation().distanceTo(eye), l = at.distanceTo(eye);
        return eye.add(at.subtract(eye).scale(Math.max(0.15, (d - 0.65) / l)));
    }

    // ------------------------------------------------------------------ 毎 tick

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || level != lastLevel) {
            STATES.clear();
            lastLevel = level;
        }
        if (level == null || mc.isPaused()) return;
        for (Iterator<Map.Entry<Integer, State>> it = STATES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, State> en = it.next();
            State s = en.getValue();
            if (!(level.getEntity(en.getKey()) instanceof Player p) || s.body.finished()) {
                it.remove();
                continue;
            }
            s.aims.removeIf(a -> {
                Entity t = level.getEntity(a.target);
                if (t != null && t.isAlive()) {
                    a.strike.tx = t.getX() + a.off.x;
                    a.strike.ty = t.getY() + a.off.y;
                    a.strike.tz = t.getZ() + a.off.z;
                }
                return a.strike.over();
            });
            if (s.spring != null && !s.closing) springFx(level, p, s.spring, s.body.age);
            // ムービーの間は、屈んだ主の頭上に留まる
            Vec3 a = s.spring != null && s.body.age < MizuchiSpring.RELEASE ? new Vec3(s.spring.cx, s.spring.cy, s.spring.cz) : anchor(p, s.body.age);
            s.body.tick(a.x, a.y, a.z, s.body.yaw + 0.15F, p.getX(), p.getY(), p.getZ(), s.guard && !s.closing, p.getY());
        }
        tickHud(mc);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        STATES.clear();
    }

    // ------------------------------------------------------------------ 描く

    private static TextureTarget copy;

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || STATES.isEmpty() && !MizuchiFangClient.any() && !MizuchiBreathClient.any() && !MizuchiRainClient.any() && !MizuchiCradleClient.any() || FLUID == null || ShaderCompat.skip(event)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != lastLevel) return;
        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        if (MizuchiRainClient.any()) {
            mc.renderBuffers().bufferSource().endBatch();
            MizuchiRainClient.renderClouds(mc, event.getPoseStack().last().pose(), partial, cam);
        }
        boolean copied = false;
        for (Map.Entry<Integer, State> en : STATES.entrySet()) {
            MizuchiBody body = en.getValue().body;
            if (cam.distanceToSqr(body.cx, body.cy, body.cz) > 80 * 80) continue;
            if (!copied) {
                mc.renderBuffers().bufferSource().endBatch();
                grab(mc.getMainRenderTarget());
                copied = true;
            }
            // 自分の一人称で覆われている間は、外が見えるように薄くする
            boolean inside = mc.player != null && en.getKey() == mc.player.getId() && mc.getCameraEntity() == mc.player
                    && mc.options.getCameraType().isFirstPerson() && body.shielding();
            draw(mc, body, event.getPoseStack().last().pose(), cam, partial, inside ? 80 : 255);
        }
        if (!MizuchiFangClient.any() && !MizuchiBreathClient.any() && !MizuchiRainClient.any() && !MizuchiCradleClient.any()) return;
        if (!copied) {
            mc.renderBuffers().bufferSource().endBatch();
            grab(mc.getMainRenderTarget());
        }
        Matrix4f view = event.getPoseStack().last().pose();
        MizuchiFangClient.Painter paint = (at, time, thick, body) -> draw(mc, view, cam, partial, thick, at, time, 0F, body);
        MizuchiFangClient.render(mc, partial, cam, paint);
        MizuchiBreathClient.render(mc, partial, cam, paint);
        MizuchiRainClient.render(mc, partial, cam, paint);
        MizuchiCradleClient.render(mc, partial, cam, paint);
    }

    /** 今の画面を写す（水ごしに見える景色） */
    static TextureTarget grab(RenderTarget main) {
        if (copy == null || copy.width != main.width || copy.height != main.height) {
            if (copy != null) copy.destroyBuffers();
            copy = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            copy.setFilterMode(GL11.GL_LINEAR);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, copy.width, copy.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        main.bindWrite(true);
        return copy;
    }

    private static void draw(Minecraft mc, MizuchiBody body, Matrix4f view, Vec3 cam, float partial, int thick) {
        draw(mc, view, cam, partial, thick, new Vec3(body.cx, body.cy, body.cz), (body.age + partial) / 20F,
                body.shielding() ? 0F : Mth.lerp(partial, body.oYaw, body.yaw), o -> body.build(partial, o));
    }

    /** 水の立方体の集まりを描く（at = 明るさを測る所、yaw = 立方体の向き） */
    private static void draw(Minecraft mc, Matrix4f view, Vec3 cam, float partial, int thick, Vec3 at, float time, float yaw, java.util.function.Consumer<MizuchiBody.Out> shape) {
        ShaderInstance sh = FLUID;
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        int[] n = {0};
        shape.accept((x, y, z, nx, ny, nz, lx, ly, lz, u, v, loose, glow) -> {
            b.vertex(x - cam.x, y - cam.y, z - cam.z).color(lx, ly, lz, Mth.clamp(glow, 0F, 1F)).uv(u, v)
                    .overlayCoords((int) (Mth.clamp(loose, 0F, 1F) * 255F), thick).uv2(0).normal(nx, ny, nz).endVertex();
            n[0]++;
        });
        if (n[0] == 0) {
            b.end().release();
            return;
        }
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        RenderSystem.setShaderTexture(0, copy.getColorTextureId());
        sh.safeGetUniform("View").set(view);
        sh.safeGetUniform("Screen").set((float) copy.width, (float) copy.height);
        sh.safeGetUniform("Time").set(time);
        sh.safeGetUniform("Yaw").set(yaw);
        sh.safeGetUniform("Light").set(light(mc.level, BlockPos.containing(at), partial));
        BufferUploader.drawWithShader(b.end());
        RenderSystem.enableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    static float light(ClientLevel level, BlockPos p, float partial) {
        float sky = level.getBrightness(LightLayer.SKY, p) * level.getSkyDarken(partial), block = level.getBrightness(LightLayer.BLOCK, p);
        return Mth.clamp(Math.max(sky, block) / 15F, 0F, 1F);
    }

    // ------------------------------------------------------------------ 残りのゲージ（画面の左端の、水の入った球。ドット絵）

    private static float energy;
    /** 見えている水の量・減った分の泡・出てくる具合・使った瞬間の光・波の荒さ・水面の傾き */
    private static float shown, shownO, ghost, ghostO, fade, fadeO, flash, flashO, slosh, sloshO, tilt, tiltO, tiltV, guard, guardO;
    private static int ghostWait;
    private static float lastYaw;

    private static void tickHud(Minecraft mc) {
        LocalPlayer p = mc.player;
        State s = p == null ? null : STATES.get(p.getId());
        boolean on = s != null && !s.closing && (s.spring == null || s.body.age >= MizuchiSpring.MOVIE);      // ムービーの後に現れる
        shownO = shown;
        ghostO = ghost;
        fadeO = fade;
        flashO = flash;
        sloshO = slosh;
        tiltO = tilt;
        guardO = guard;
        if (p == null) return;
        if (on) energy = Math.max(0F, energy - (MizuchiRainManager.raining(p) ? MizuchiRainManager.BOX_COST : 1F) / luckytail.katanacraft.combat.MizuchiManager.LIFE);    // 次の知らせまで、同じ速さで減らしておく
        float before = shown;
        shown += Mth.clamp(energy - shown, -0.05F, 0.045F);
        if (shown < before - 0.004F) ghostWait = 8;     // 急に減った: 泡がしばらく残って、後から減る
        if (ghostWait > 0) ghostWait--;
        else ghost -= Math.min(0.012F, Math.max(0F, ghost - shown));
        ghost = Math.max(ghost, shown);
        fade = Mth.clamp(fade + (on ? 0.08F : shown < 0.01F ? -0.05F : 0F), 0F, 1F);
        flash *= 0.80F;
        slosh = Math.max(0.10F, slosh * 0.93F);
        guard += ((on && s.guard ? 1F : 0F) - guard) * 0.3F;
        // 視点を振る・走ると、水面が揺れる
        float turn = Mth.wrapDegrees(p.getYRot() - lastYaw);
        lastYaw = p.getYRot();
        tiltV += Mth.clamp(turn, -30F, 30F) * 0.0045F - tilt * 0.16F;
        tiltV *= 0.86F;
        tilt = Mth.clamp(tilt + tiltV, -0.55F, 0.55F);
        slosh = Math.min(1F, slosh + Math.abs(turn) * 0.004F + (float) p.getDeltaMovement().horizontalDistance() * 0.05F);
    }

    private static final ResourceLocation GAUGE_TEX = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/mizuchi_gauge.png");
    /** 球の大きさ（ドット）と、水が入る所の半径。絵は tools/kusari/mizuchi_gauge.py */
    private static final int BALL = 26;
    private static final double INNER = 10.45;

    /** ClientModEvents で登録。ドット絵: 1 ドット = GUI の 1 ドット。水は縦 1 列ずつ、水面の高さまで絵を写す */
    public static final IGuiOverlay GAUGE = (gui, g, partial, width, height) -> {
        Minecraft mc = Minecraft.getInstance();
        float f = Mth.lerp(partial, fadeO, fade);
        if (f <= 0.005F || mc.player == null || mc.options.hideGui) return;
        float in = 1F - (1F - f) * (1F - f), fl = Mth.lerp(partial, flashO, flash);
        // コマ送り（1 秒に 10 コマ）
        int frame = mc.player.tickCount / 2;
        int x0 = Math.round(Mth.lerp(in, -BALL - 2F, 8F)) + (fl > 0.35F ? frame % 2 * 2 - 1 : 0), y0 = height / 2 - BALL / 2;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(GAUGE_TEX, x0, y0, 0, 0, BALL, BALL, 128, 64);
        if (Mth.lerp(partial, guardO, guard) > 0.4F) g.blit(GAUGE_TEX, x0, y0, 52, 0, BALL, BALL, 128, 64);
        float level = Mth.lerp(partial, shownO, shown), lost = Mth.lerp(partial, ghostO, ghost);
        float rough = 0.55F + 1.5F * Mth.lerp(partial, sloshO, slosh), lean = Mth.lerp(partial, tiltO, tilt);
        boolean low = level < 0.2F;
        double c = (BALL - 1) / 2.0;
        // fill は描いた後に半透明を切るので、絵を写し終えてから、泡と水面を塗る
        for (int pass = 0; pass < 2; pass++) for (int x = 3; x < BALL - 3; x++) {
            double half = Math.sqrt(INNER * INNER - (x - c) * (x - c)), wave = Math.sin(frame * 0.55 + x * 0.55) * rough + (x - c) * lean;
            int top = (int) Math.ceil(c - half), bottom = (int) Math.floor(c + half), s = surface(level, wave), q = surface(lost, wave), y = Math.max(s, top);
            if (pass == 0) {
                if (y <= bottom) g.blit(GAUGE_TEX, x0 + x, y0 + y, (low ? 0 : BALL) + x, (low ? BALL : 0) + y, 1, bottom + 1 - y, 128, 64);
                continue;
            }
            // 減った分: うすい泡が、少し遅れて引いていく
            if (Math.max(q, top) < Math.min(s, bottom + 1)) g.fill(x0 + x, y0 + Math.max(q, top), x0 + x + 1, y0 + Math.min(s, bottom + 1), 0x80D8F4FF);
            if (s >= top && s <= bottom) g.fill(x0 + x, y0 + s, x0 + x + 1, y0 + s + 1, low ? 0xFFFFB9C4 : 0xFFBFEBFF);     // 水面
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        // 泡がふたつ、のぼっていく
        int floor = surface(level, 0) + 2, b1 = 20 - frame % 14, b2 = 21 - (frame + 6) % 17;
        if (b1 > floor) g.blit(GAUGE_TEX, x0 + 9 + frame / 3 % 2, y0 + b1, 0, 52, 3, 3, 128, 64);
        if (b2 > floor) g.blit(GAUGE_TEX, x0 + 16 - frame / 4 % 2, y0 + b2, 4, 52, 1, 1, 128, 64);
        g.blit(GAUGE_TEX, x0, y0, BALL, BALL, BALL, BALL, 128, 64);
        RenderSystem.disableBlend();
    };

    /** 水面の高さ（球の絵の上から何ドット目か）。空なら球の下 */
    private static int surface(float level, double wave) {
        if (level <= 0.004F) return BALL;
        double calm = Math.min(1, Math.min(level, 1 - level) * 8);      // 満杯・空の近くでは波を抑える
        return (int) Math.round(22.6 - level * 20.1 + wave * calm);
    }
}
