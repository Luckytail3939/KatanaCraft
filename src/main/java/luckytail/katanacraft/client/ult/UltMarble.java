package luckytail.katanacraft.client.ult;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.combat.UltimateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.HashMap;
import java.util.Map;

/**
 * 固有結界（ウユニ塩湖）。敵も地形も動かさず、「見え方」だけを描き替える。
 *
 * 時の中から見ている間、
 *  1. 地形（不透明なブロック）を描いた直後に、画面を果てしなく平らな塩の湖と暗い空で塗り替える
 *     （奥行きも湖面のもので上書きするので、丘や壁に隠れていた敵も見えるようになる）
 *  2. 範囲内の生き物は、足元の地面が湖面の高さに来るように、描く位置だけ上下にずらす
 *     （洞窟の中や丘の上の敵も、湖の上に立って見える）
 *  3. 地形より後に描かれるもの（チェストなどのブロックエンティティ、水・ガラス）は、
 *     取っておいた画面を描き戻して消す
 * 時が動き出すと、元の景色に戻る。
 *
 * 結界は中心から広がる（EXPAND の間に半径 radius まで、その後は地平線の先まで）。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class UltMarble {
    private UltMarble() {}

    /** ClientModEvents で登録（assets/katanacraft/shaders/core/ult_marble.json） */
    public static ShaderInstance SHADER;

    private static TextureTarget terrainDepth, snap;

    // このフレームの状態（AFTER_SOLID_BLOCKS で決める）
    private static UltClient.ClientDomain dom;
    private static float reach;
    private static double planeY;
    private static float framePartial;

    /** 生き物ごとの「足元の地面の高さ」（tick ごとに作り直す） */
    private static final Map<Integer, Double> GROUND = new HashMap<>();
    private static long groundTick = -1;

    // ------------------------------------------------------------------ 状態

    /** 結界が描かれているか（このフレーム） */
    public static boolean active() {
        return dom != null && SHADER != null;
    }

    /** 湖面の高さ（ワールド座標） */
    public static double planeY() {
        return planeY;
    }

    /** その位置が今の結界の中か（水平距離） */
    public static boolean covers(double x, double z) {
        if (!active()) return false;
        if (reach > 1.0e4F) return true;
        double dx = x - dom.center.x, dz = z - dom.center.z;
        return dx * dx + dz * dz < reach * reach;
    }

    /** 地面に貼る物（焦げ跡など）を湖面の高さに合わせる */
    public static Vec3 snap(Vec3 p, double lift) {
        if (!covers(p.x, p.z)) return p;
        return new Vec3(p.x, planeY + lift, p.z);
    }

    /** 生き物を描く位置のずれ（上下、ブロック）。結界の外や結界が無い時は 0 */
    public static double offset(Entity e, float partial) {
        if (!active()) return 0;
        Vec3 p = e.getPosition(partial);
        if (!covers(p.x, p.z)) return 0;
        return planeY - groundOf(e);
    }

    /** 時の中から見ていて、まだ時が動き出していない領域 */
    private static UltClient.ClientDomain pick() {
        for (UltClient.ClientDomain d : UltClient.DOMAINS) {
            if (d.ended || d.resumeAt >= 0) continue;
            if (!UltSounds.inside(d)) continue;
            return d;
        }
        return null;
    }

    private static float reachOf(UltClient.ClientDomain d, float partial) {
        float t = d.time(partial);
        if (t >= UltimateManager.EXPAND) return 1.0e6F;
        float f = Mth.clamp(t / UltimateManager.EXPAND, 0F, 1F);
        return d.radius * (1F - (1F - f) * (1F - f));
    }

    // ------------------------------------------------------------------ 足元の地面

    private static double groundOf(Entity e) {
        long now = ClientKatanaState.clientTicks;
        if (now != groundTick) {
            GROUND.clear();
            groundTick = now;
        }
        Double g = GROUND.get(e.getId());
        if (g == null) {
            g = ground(e.level() instanceof ClientLevel cl ? cl : null, e.getX(), e.getY(), e.getZ());
            GROUND.put(e.getId(), g);
        }
        return g;
    }

    /** (x, y, z) から下へたどって、最初に立てる面の高さ。見つからなければ y */
    public static double ground(ClientLevel level, double x, double y, double z) {
        if (level == null) return y;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int top = Mth.floor(y + 0.05);
        int x0 = Mth.floor(x), z0 = Mth.floor(z);
        for (int by = top; by > top - 64 && by >= level.getMinBuildHeight(); by--) {
            pos.set(x0, by, z0);
            BlockState st = level.getBlockState(pos);
            if (st.isAir()) continue;
            VoxelShape s = st.getCollisionShape(level, pos);
            if (s.isEmpty()) continue;
            double surf = by + s.max(Direction.Axis.Y);
            if (surf <= y + 0.6) return surf;
        }
        return y;
    }

    // ------------------------------------------------------------------ 描画

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onStage(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage st = event.getStage();
        float partial = event.getPartialTick();
        if (st == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            framePartial = partial;
            dom = SHADER == null ? null : pick();
            if (dom != null) {
                reach = reachOf(dom, partial);
                Vec3 cam = event.getCamera().getPosition();
                // カメラが湖面より下に来たら、湖面をカメラの少し下まで下げる（下から湖を見上げないように）
                planeY = Math.min(dom.center.y, cam.y - 0.3);
            }
            return;
        }
        if (dom == null) return;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        if (st == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) {
            terrainDepth = ensure(terrainDepth, main);
            terrainDepth.copyDepthFrom(main);
            main.bindWrite(false);
            draw(0, event.getPoseStack(), event.getProjectionMatrix(), event.getCamera().getPosition());
        } else if (st == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            snap = ensure(snap, main);
            copy(main, snap);
        } else if (st == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            if (snap == null) return;
            // ブロックエンティティを消す → 生き物の半透明な部分などを先に描き切る → もう一度取っておく
            draw(1, event.getPoseStack(), event.getProjectionMatrix(), event.getCamera().getPosition());
            mc.renderBuffers().bufferSource().endBatch();
            copy(main, snap);
        } else if (st == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            if (snap == null) return;
            // 水やガラスを消す
            draw(1, event.getPoseStack(), event.getProjectionMatrix(), event.getCamera().getPosition());
        }
    }

    /** 結界に引き込むのは、技を放った者とロックオンした敵だけ */
    public static boolean pulledIn(Entity e) {
        return dom != null && (e.getId() == dom.casterId || e.getId() == dom.targetId);
    }

    /**
     * 結界の中: 技を放った者とロックオンした敵だけを、湖面の上に立つ位置で描く（本当の位置は変えない）。
     * ほかの生き物は結界の外にいるので描かない（見ている自分は除く）。
     */
    @SubscribeEvent
    public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
        if (!active()) return;
        Entity e = event.getEntity();
        if (!pulledIn(e)) {
            if (e != Minecraft.getInstance().player && covers(e.getX(), e.getZ())) event.setCanceled(true);
            return;
        }
        double off = offset(e, event.getPartialTick());
        if (Math.abs(off) > 1.0e-3) event.getPoseStack().translate(0, off, 0);
    }

    /** GeckoLib で描くもの（雷獣など）も同じように: ロックオンした敵なら湖面へ、ほかは描かない */
    @SubscribeEvent
    public static void onRenderGeo(software.bernie.geckolib.event.GeoRenderEvent.Entity.Pre event) {
        if (!active()) return;
        Entity e = event.getEntity();
        if (e == null) return;
        if (!pulledIn(e)) {
            if (covers(e.getX(), e.getZ())) event.setCanceled(true);
            return;
        }
        double off = offset(e, event.getPartialTick());
        if (Math.abs(off) > 1.0e-3) event.getPoseStack().translate(0, off, 0);
    }

    private static TextureTarget ensure(TextureTarget t, RenderTarget main) {
        if (t == null || t.width != main.width || t.height != main.height) {
            if (t != null) t.destroyBuffers();
            t = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        }
        return t;
    }

    /** 色と奥行きをまとめて写す */
    private static void copy(RenderTarget from, RenderTarget to) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, from.width, from.height, 0, 0, to.width, to.height,
                GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
    }

    private static void draw(int mode, PoseStack ps, Matrix4f proj, Vec3 cam) {
        ShaderInstance sh = SHADER;
        if (sh == null || terrainDepth == null) return;
        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderTexture(0, terrainDepth.getDepthTextureId());
        if (snap != null) {
            RenderSystem.setShaderTexture(1, snap.getColorTextureId());
            RenderSystem.setShaderTexture(2, snap.getDepthTextureId());
        }
        sh.safeGetUniform("Mode").set((float) mode);
        sh.safeGetUniform("Reach").set(reach);
        sh.safeGetUniform("PlaneH").set((float) (planeY - cam.y));
        sh.safeGetUniform("Center").set((float) (dom.center.x - cam.x), (float) (dom.center.y - cam.y), (float) (dom.center.z - cam.z));
        sh.safeGetUniform("CamMod").set((float) Math.floorMod((long) Math.floor(cam.x), 1024L) + (float) (cam.x - Math.floor(cam.x)),
                (float) Math.floorMod((long) Math.floor(cam.z), 1024L) + (float) (cam.z - Math.floor(cam.z)));
        sh.safeGetUniform("SkyColor").set(0.05F, 0.015F, 0.02F);
        Matrix4f view = new Matrix4f(ps.last().pose());
        sh.safeGetUniform("ViewM").set(view);
        sh.safeGetUniform("InvViewM").set(new Matrix4f(view).invert());
        sh.safeGetUniform("ProjM").set(proj);
        sh.safeGetUniform("InvProjM").set(new Matrix4f(proj).invert());

        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        RenderSystem.depthMask(true);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.vertex(-1, -1, 0).uv(0, 0).endVertex();
        b.vertex(1, -1, 0).uv(1, 0).endVertex();
        b.vertex(1, 1, 0).uv(1, 1).endVertex();
        b.vertex(-1, 1, 0).uv(0, 1).endVertex();
        BufferUploader.drawWithShader(b.end());
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.enableCull();
    }
}
