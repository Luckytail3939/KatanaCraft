package luckytail.katanacraft.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import luckytail.katanacraft.Katanacraft;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.BusBuilder;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * 影MOD（Oculus / Iris のシェーダーパック）への対応。
 *
 * シェーダーパックが動いている間は、世界の描画がシェーダーパックの仕組みに置き換わるので、
 * このMODの光の演出は暗く薄くなり、画面全体を塗り替える演出（白黒・鏡・ゆがみ・裂け目の向こうの世界）は上書きされて消えてしまう。
 *
 * そこでシェーダーパックが動いている間だけ、演出を「世界の描画が全部終わった後（画面に絵が出来上がった後）」へ回す。
 *  1. 世界の描画中は、このMODの演出を描かない（skip）。カメラの向き・投影・奥行き（地形の前後）だけ覚えておく
 *  2. 画面のUIを描く直前に、覚えておいたカメラで、同じ演出をもう一度呼び出して描く（replay）
 *  3. 一人称の刀身の軌跡は、世界の段ではなく手と一緒に描くものなので、手を描いた時のカメラを覚えて最後に描く（FpTrail）
 * これでシェーダーパックの影や光の上に、演出がそのままの明るさで乗る。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class ShaderCompat {
    private ShaderCompat() {}

    /** 後回しにして描き直す時の印 */
    public static final class Replay extends RenderLevelStageEvent {
        Replay(Stage stage, LevelRenderer lr, PoseStack ps, Matrix4f proj, int tick, float partial, Camera cam, Frustum fr) {
            super(stage, lr, ps, proj, tick, partial, cam, fr);
        }
    }

    /** 描き直す演出のクラス（世界の描画の段ごとに呼ばれるもの） */
    private static final Class<?>[] FX = {
            luckytail.katanacraft.client.ClientSlashFx.class,
            luckytail.katanacraft.client.arachne.ArachneFx.class,
            luckytail.katanacraft.client.hydra.HydraClientFx.class,
            luckytail.katanacraft.client.chikurai.ChikuraiClient.class,
            luckytail.katanacraft.client.goku.GokuClient.class,
            luckytail.katanacraft.client.jinrai.JinraiClient.class,
            luckytail.katanacraft.client.jorogumo.JorogumoClient.class,
            luckytail.katanacraft.client.meishi.MeishiFx.class,
            luckytail.katanacraft.client.raiei.RaieiClient.class,
            luckytail.katanacraft.client.ult.UltRenderer.class,
            luckytail.katanacraft.client.shinkoku.ShinkokuClient.class,
            luckytail.katanacraft.client.shinkoku.ShinkokuFx.class,
            luckytail.katanacraft.client.magatsu.MagatsuClient.class,
            luckytail.katanacraft.client.meishi.YomigaeriClient.class,
            luckytail.katanacraft.client.meishi.TamaguiClient.class,
            luckytail.katanacraft.client.mizuchi.WatatsumiClient.class,
            luckytail.katanacraft.client.mizuchi.MizuchiClient.class,
            luckytail.katanacraft.client.meikai.MeikaiMoon.class};

    /** 描き直す段（本来の順番どおり） */
    private static final RenderLevelStageEvent.Stage[] STAGES = {
            RenderLevelStageEvent.Stage.AFTER_ENTITIES,
            RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS,
            RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS,
            RenderLevelStageEvent.Stage.AFTER_PARTICLES,
            RenderLevelStageEvent.Stage.AFTER_LEVEL};

    private static IEventBus bus;

    private static IEventBus bus() {
        if (bus == null) {
            bus = BusBuilder.builder().build();
            for (Class<?> c : FX) {
                try {
                    bus.register(c);
                } catch (Throwable t) {
                    Katanacraft.LOGGER.warn("[KatanaCraft] could not register {} for shader replay: {}", c.getSimpleName(), t.toString());
                }
            }
        }
        return bus;
    }

    // ------------------------------------------------------------------ シェーダーパックが動いているか

    private static boolean irisChecked;
    private static Object irisApi;
    private static java.lang.reflect.Method inUse;
    private static long lastFrame = -1;
    private static boolean active;

    /** シェーダーパックが動いているか（Oculus / Iris。無ければいつも false） */
    public static boolean shaderPack() {
        long f = frame;
        if (f == lastFrame) return active;
        lastFrame = f;
        if (!irisChecked) {
            irisChecked = true;
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisApi = api.getMethod("getInstance").invoke(null);
                inUse = api.getMethod("isShaderPackInUse");
            } catch (Throwable ignored) {
                irisApi = null;
            }
        }
        boolean a = false;
        if (irisApi != null) {
            try {
                a = (Boolean) inUse.invoke(irisApi);
            } catch (Throwable ignored) {
                a = false;
            }
        }
        active = a;
        return a;
    }

    /** この段の描画を飛ばすか（シェーダーパックが動いていて、後で描き直す時） */
    public static boolean skip(RenderLevelStageEvent event) {
        return !(event instanceof Replay) && shaderPack();
    }

    // ------------------------------------------------------------------ 世界の描画中: カメラと奥行きを覚える

    private static long frame;
    private static Matrix4f proj, pose;
    private static org.joml.Matrix3f normal;
    private static Camera camera;
    private static Frustum frustum;
    private static LevelRenderer levelRenderer;
    private static int renderTick;
    private static float partial;
    private static long capturedFrame = -1, depthFrame = -1;
    private static TextureTarget depthCopy;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onStage(RenderLevelStageEvent event) {
        if (event instanceof Replay) return;
        RenderLevelStageEvent.Stage st = event.getStage();
        if (!shaderPack()) return;
        if (st == RenderLevelStageEvent.Stage.AFTER_PARTICLES || capturedFrame != frame) {
            proj = new Matrix4f(event.getProjectionMatrix());
            pose = new Matrix4f(event.getPoseStack().last().pose());
            normal = new org.joml.Matrix3f(event.getPoseStack().last().normal());
            camera = event.getCamera();
            frustum = event.getFrustum();
            levelRenderer = event.getLevelRenderer();
            renderTick = event.getRenderTick();
            partial = event.getPartialTick();
            capturedFrame = frame;
        }
        if (st == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            // 地形の奥行きを取っておく（後で演出が地形に隠れるように）
            RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
            if (depthCopy == null || depthCopy.width != main.width || depthCopy.height != main.height) {
                if (depthCopy != null) depthCopy.destroyBuffers();
                depthCopy = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            }
            depthFrame = DepthCopy.copy(main, depthCopy) ? frame : -1;
            main.bindWrite(false);
        }
    }

    private static void clearErrors() {
        for (int i = 0; i < 16 && GlStateManager._getError() != GL11.GL_NO_ERROR; i++) {
            // 前に溜まったエラーを捨てる
        }
    }

    @SubscribeEvent
    public static void onRenderTick(net.minecraftforge.event.TickEvent.RenderTickEvent event) {
        if (event.phase == net.minecraftforge.event.TickEvent.Phase.START) frame++;
    }

    // ------------------------------------------------------------------ 画面が出来上がった後: 演出を描き直す

    private static long replayedFrame = -1;

    /** UIを描く直前（UIが出ている時） */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onGuiPre(RenderGuiEvent.Pre event) {
        replay();
    }

    /** UIを隠している時（F1）は、UIの描画が呼ばれないので、ここで描く */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderTickEnd(net.minecraftforge.event.TickEvent.RenderTickEvent event) {
        if (event.phase == net.minecraftforge.event.TickEvent.Phase.END) replay();
    }

    private static void replay() {
        if (!shaderPack() || capturedFrame != frame || replayedFrame == frame || proj == null || camera == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        replayedFrame = frame;
        RenderTarget main = mc.getMainRenderTarget();
        // 奥行きを戻す（戻せなければ消して、演出を手前に重ねる）
        boolean depthOk = false;
        if (depthFrame == frame && depthCopy != null) {
            depthOk = DepthCopy.copy(depthCopy, main);
        }
        main.bindWrite(true);
        if (!depthOk) RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);

        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(proj, VertexSorting.DISTANCE_TO_ORIGIN);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        try {
            for (RenderLevelStageEvent.Stage st : STAGES) {
                PoseStack ps = new PoseStack();
                ps.last().pose().set(pose);
                ps.last().normal().set(normal);
                bus().post(new Replay(st, levelRenderer, ps, new Matrix4f(proj), renderTick, partial, camera, frustum));
            }
            mc.renderBuffers().bufferSource().endBatch();
            luckytail.katanacraft.client.fp.FpViewmodel.replayTrail(depthOk);   // 一人称の刀身の軌跡（手と同じく、一番最後）
        } catch (Throwable t) {
            Katanacraft.LOGGER.warn("[KatanaCraft] shader replay failed: {}", t.toString());
        } finally {
            mc.renderBuffers().bufferSource().endBatch();
            mv.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            main.bindWrite(true);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
        }
    }
}
