package luckytail.katanacraft.client.fp;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * 一人称ビューモデルの刀の軌跡。
 * 毎フレーム、刀の骨から「握りの位置・刀身の向き」を記録し、刀身が速く動いた所にだけ帯を残す。
 * アニメーションの軌道からそのまま作るので、どんな振り方でも刀身とぴったり合う。
 * 記録はカメラ空間（一人称の手と同じ空間）。
 */
final class FpTrail {
    private FpTrail() {}

    /** 刀身のうち帯にする範囲（握りからの距離、ブロック） */
    private static final float BASE = 9F / 16F;
    static final float TIP = 21.5F / 16F;
    /** 今の刀の、握りから切っ先まで（大太刀の間は長い） */
    static float tip = TIP;
    /** 帯が残る時間（tick） */
    private static final float LIFE = 3.0F;
    /** この速さ（切っ先、ブロック/tick）から帯が出はじめ、FULL で最大 */
    private static final float SPEED_MIN = 0.5F, SPEED_FULL = 1.6F;
    private static final float[] CORE = {0.95F, 0.9F, 1.0F};
    private static final float[] GLOW = {0.62F, 0.36F, 1.0F};

    private record Sample(float t, Vector3f grip, Vector3f dir, float speed) {}

    private static final ArrayDeque<Sample> SAMPLES = new ArrayDeque<>();

    /** 刀の骨の行列（原点 = 握り、+Y = 切っ先の向き）を記録する */
    static void record(Matrix4f m, float now) {
        Vector3f grip = m.transformPosition(new Vector3f());
        Vector3f dir = m.transformDirection(new Vector3f(0, 1, 0)).normalize();
        Sample last = SAMPLES.peekLast();
        if (last != null && now - last.t < 1e-3F) return;
        float speed = 0F;
        if (last != null) {
            Vector3f tipNow = new Vector3f(dir).mul(tip).add(grip);
            Vector3f tipThen = new Vector3f(last.dir).mul(tip).add(last.grip);
            speed = tipNow.distance(tipThen) / Math.max(1e-3F, now - last.t);
        }
        SAMPLES.addLast(new Sample(now, grip, dir, speed));
        while (!SAMPLES.isEmpty() && now - SAMPLES.peekFirst().t > LIFE) SAMPLES.removeFirst();
    }

    static void clear() {
        SAMPLES.clear();
    }

    // ------------------------------------------------------------------ 影 MOD（Oculus / Iris）
    // シェーダーパックは頂点の色をなめらかにつながない（三角形ごとに 1 色で塗る）ものがあり、
    // 手と一緒に描くと、軌跡が三角形の欠けた形になる。そこで、手を描いた時のカメラだけ覚えておき、画面が出来上がった後に描く。

    private static final Matrix4f HAND_PROJ = new Matrix4f(), HAND_VIEW = new Matrix4f();
    private static boolean deferred;
    private static float deferredNow;

    static void defer(float now) {
        HAND_PROJ.set(RenderSystem.getProjectionMatrix());
        HAND_VIEW.set(RenderSystem.getModelViewMatrix());
        deferredNow = now;
        deferred = true;
    }

    /** depthOk: 奥行きが、影 MOD が描いた時のまま残っているか */
    static void replay(boolean depthOk) {
        if (!deferred) return;
        deferred = false;
        if (SAMPLES.size() < 2) return;
        // 手の奥行きが手前に押しこめて描かれているなら、腕や刀に隠れる所は隠す。そうでなければ、地形に埋もれないよう一番手前に描く
        if (!depthOk || Math.abs(HAND_PROJ.m22()) > 0.5F) RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.setProjectionMatrix(new Matrix4f(HAND_PROJ), VertexSorting.DISTANCE_TO_ORIGIN);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.last().pose().set(HAND_VIEW);
        RenderSystem.applyModelViewMatrix();
        try {
            MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            render(buffers, deferredNow);
            buffers.endBatch();
        } finally {
            mv.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    static void render(MultiBufferSource buffers, float now) {
        if (SAMPLES.size() < 2) return;
        // 刀ごとの色（紫電: 紫／打刀: 灰／冥糸: 黒）。奥行きは書かない（影 MOD で影が消えたり水が透けたりしないように）
        var mcp = net.minecraft.client.Minecraft.getInstance().player;
        luckytail.katanacraft.client.TrailStyle style = mcp == null ? luckytail.katanacraft.client.TrailStyle.SHIDEN
                : luckytail.katanacraft.client.TrailStyle.of(mcp.getMainHandItem());
        VertexConsumer vc = buffers.getBuffer(style.renderType());
        Matrix4f id = new Matrix4f();
        Iterator<Sample> it = SAMPLES.iterator();
        Sample a = it.next();
        while (it.hasNext()) {
            Sample b = it.next();
            float strength = Mth.clamp((b.speed - SPEED_MIN) / (SPEED_FULL - SPEED_MIN), 0F, 1F);
            if (strength > 0.01F) {
                // 2つの記録の間を、握りを中心に刀身を回して細かく埋める（弧になる）
                float ang = (float) Math.acos(Mth.clamp(a.dir.dot(b.dir), -1F, 1F));
                int steps = Math.max(1, (int) Math.ceil(Math.toDegrees(ang) / 6.0));
                Quaternionf qa = new Quaternionf(), qb = new Quaternionf().rotationTo(a.dir, b.dir);
                Vector3f pBase = null, pTip = null;
                float pAl = 0F;
                for (int i = 0; i <= steps; i++) {
                    float u = i / (float) steps;
                    Vector3f g = new Vector3f(a.grip).lerp(b.grip, u);
                    Vector3f d = new Quaternionf(qa).slerp(qb, u).transform(new Vector3f(a.dir));
                    Vector3f base = new Vector3f(d).mul(BASE).add(g), end = new Vector3f(d).mul(tip).add(g);
                    float t = Mth.lerp(u, a.t, b.t);
                    float life = 1F - (now - t) / LIFE;
                    float al = life <= 0 ? 0F : life * life * strength;
                    if (pBase != null && (al > 0.005F || pAl > 0.005F)) ribbon(vc, id, style, pBase, pTip, base, end, pAl * style.alphaScale(), al * style.alphaScale());
                    pBase = base;
                    pTip = end;
                    pAl = al;
                }
            }
            a = b;
        }
    }

    /** 刀身の根元側は透明、切っ先側ほど明るい帯（芯と、紫のにじみ） */
    private static void ribbon(VertexConsumer vc, Matrix4f m, luckytail.katanacraft.client.TrailStyle st, Vector3f b0, Vector3f t0, Vector3f b1, Vector3f t1, float a0, float a1) {
        Vector3f c0 = new Vector3f(b0).lerp(t0, 0.82F), c1 = new Vector3f(b1).lerp(t1, 0.82F);
        // にじみ: 根元(透明) → 芯の手前
        quad(vc, m, b0, b1, c1, c0, st.glow(), 0F, 0F, a1 * 0.55F, a0 * 0.55F);
        // 芯: 切っ先寄りの細い明るい帯
        quad(vc, m, c0, c1, t1, t0, st.core(), a0 * 0.9F, a1 * 0.9F, a1, a0);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float[] col,
                             float aa, float ab, float ac, float ad) {
        v(vc, m, a, col, aa); v(vc, m, b, col, ab); v(vc, m, c, col, ac); v(vc, m, d, col, ad);
        v(vc, m, d, col, ad); v(vc, m, c, col, ac); v(vc, m, b, col, ab); v(vc, m, a, col, aa);
    }

    private static void v(VertexConsumer vc, Matrix4f m, Vector3f p, float[] col, float al) {
        vc.vertex(m, p.x, p.y, p.z).color(col[0], col[1], col[2], Mth.clamp(al, 0F, 1F)).endVertex();
    }
}
