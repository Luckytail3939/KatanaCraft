package luckytail.katanacraft.client.raiju;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** 雷の線を描く道具（RenderType.lightning 用: 位置と色だけ） */
public final class RaijuFx {
    private RaijuFx() {}

    /**
     * a から b へギザギザの雷を描く。どの向きから見ても見えるよう、十字に交差した帯にする。
     * @param jag 横へのぶれの大きさ（ブロック）
     */
    public static void bolt(PoseStack.Pose pose, VertexConsumer vc, Vec3 a, Vec3 b, long seed, float width, int segs, float jag,
                            float r, float g, float bl, float alpha) {
        // 1区間・ぶれ無しの線なら乱数はいらない（毎回作ると重い）
        RandomSource rnd = segs > 1 && jag != 0F ? RandomSource.create(seed) : null;
        Vec3 d = b.subtract(a);
        Vec3 dir = d.normalize();
        Vec3 up = Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 s1 = dir.cross(up).normalize();
        Vec3 s2 = dir.cross(s1).normalize();
        Vec3 prev = a;
        Matrix4f m = pose.pose();
        for (int i = 1; i <= segs; i++) {
            float t = i / (float) segs;
            Vec3 p = a.add(d.scale(t));
            if (i < segs && rnd != null) {
                float k = jag * Mth.sin(t * Mth.PI);
                p = p.add(s1.scale((rnd.nextFloat() - 0.5F) * 2 * k)).add(s2.scale((rnd.nextFloat() - 0.5F) * 2 * k));
            }
            float w = width * (0.6F + 0.4F * Mth.sin(t * Mth.PI));
            quad(m, vc, prev, p, s1.scale(w), r, g, bl, alpha);
            quad(m, vc, prev, p, s2.scale(w), r, g, bl, alpha);
            prev = p;
        }
    }

    /**
     * 軽い光の粒: 3方向に交差した小さな板（orb の代わりに、たくさん描く所で使う）。
     */
    public static void spark(PoseStack.Pose pose, VertexConsumer vc, Vec3 c, float radius, float alpha) {
        if (radius <= 0.005F || alpha <= 0.01F) return;
        Matrix4f m = pose.pose();
        float r = radius;
        quad(m, vc, c.add(-r, 0, 0), c.add(r, 0, 0), new Vec3(0, r * 0.35, 0), 0.75F, 0.45F, 1F, alpha * 0.5F);
        quad(m, vc, c.add(0, -r, 0), c.add(0, r, 0), new Vec3(r * 0.35, 0, 0), 0.75F, 0.45F, 1F, alpha * 0.5F);
        quad(m, vc, c.add(0, 0, -r), c.add(0, 0, r), new Vec3(0, r * 0.35, 0), 0.75F, 0.45F, 1F, alpha * 0.5F);
        float k = r * 0.45F;
        quad(m, vc, c.add(-k, 0, 0), c.add(k, 0, 0), new Vec3(0, 0, k), 1F, 0.95F, 1F, alpha);
    }

    /** 分割数を決められる輪（遠くのものや、たくさん描く所は少なく） */
    public static void ring(PoseStack.Pose pose, VertexConsumer vc, float radius, float w, float y, float r, float g, float b, float a, int n) {
        Matrix4f m = pose.pose();
        for (int i = 0; i < n; i++) {
            float a0 = i / (float) n * Mth.TWO_PI, a1 = (i + 1) / (float) n * Mth.TWO_PI;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            float ri = radius - w, ro = radius;
            vc.vertex(m, c0 * ri, y, s0 * ri).color(r, g, b, a).endVertex();
            vc.vertex(m, c1 * ri, y, s1 * ri).color(r, g, b, a).endVertex();
            vc.vertex(m, c1 * ro, y, s1 * ro).color(r, g, b, a).endVertex();
            vc.vertex(m, c0 * ro, y, s0 * ro).color(r, g, b, a).endVertex();
            vc.vertex(m, c0 * ro, y, s0 * ro).color(r, g, b, a).endVertex();
            vc.vertex(m, c1 * ro, y, s1 * ro).color(r, g, b, a).endVertex();
            vc.vertex(m, c1 * ri, y, s1 * ri).color(r, g, b, a).endVertex();
            vc.vertex(m, c0 * ri, y, s0 * ri).color(r, g, b, a).endVertex();
        }
    }

    /** 幅の広い薄い光＋細い明るい芯 */
    public static void glowBolt(PoseStack.Pose pose, VertexConsumer vc, Vec3 a, Vec3 b, long seed, float width, int segs, float jag, float alpha) {
        bolt(pose, vc, a, b, seed, width * 3.5F, segs, jag, 0.45F, 0.15F, 0.75F, alpha * 0.35F);
        bolt(pose, vc, a, b, seed, width * 1.6F, segs, jag, 0.70F, 0.40F, 1.00F, alpha * 0.7F);
        bolt(pose, vc, a, b, seed, width * 0.6F, segs, jag, 1.00F, 0.92F, 1.00F, alpha);
    }

    private static void quad(Matrix4f m, VertexConsumer vc, Vec3 a, Vec3 b, Vec3 s, float r, float g, float bl, float al) {
        // 両面から見えるように表と裏
        v(m, vc, a.subtract(s), r, g, bl, al); v(m, vc, a.add(s), r, g, bl, al);
        v(m, vc, b.add(s), r, g, bl, al); v(m, vc, b.subtract(s), r, g, bl, al);
        v(m, vc, b.subtract(s), r, g, bl, al); v(m, vc, b.add(s), r, g, bl, al);
        v(m, vc, a.add(s), r, g, bl, al); v(m, vc, a.subtract(s), r, g, bl, al);
    }

    private static void v(Matrix4f m, VertexConsumer vc, Vec3 p, float r, float g, float b, float a) {
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, a).endVertex();
    }

    /**
     * 雷の玉: 中心から四方へ伸びる光の棘を重ね、まわりに 3 方向の輪と、玉の表面を走る雷を描く。
     * @param c 玉の中心（描く場所から見た位置）
     */
    public static void orb(PoseStack.Pose pose, VertexConsumer vc, Vec3 c, float radius, long seed, float alpha) {
        if (radius <= 0.01F || alpha <= 0.01F) return;
        Matrix4f m = pose.pose();
        RandomSource rnd = RandomSource.create(seed);
        // 光の棘（芯ほど白く、外ほど紫）
        int spikes = 40;
        for (int i = 0; i < spikes; i++) {
            Vec3 d = new Vec3(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).normalize();
            float len = radius * (0.7F + rnd.nextFloat() * 0.6F);
            Vec3 tip = c.add(d.scale(len));
            Vec3 up = Math.abs(d.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            Vec3 s1 = d.cross(up).normalize().scale(radius * 0.35F);
            Vec3 s2 = d.cross(s1).normalize().scale(radius * 0.35F);
            boolean core = i < 14;
            float r = core ? 1F : 0.65F, g = core ? 0.9F : 0.35F, b = 1F, a = alpha * (core ? 0.55F : 0.3F);
            quad(m, vc, c, tip, s1, r, g, b, a);
            quad(m, vc, c, tip, s2, r, g, b, a);
        }
        // 3 方向の輪
        for (int k = 0; k < 3; k++) {
            float rr = radius * (1.15F + 0.1F * k);
            int n = 32;
            Vec3 ax = k == 0 ? new Vec3(1, 0, 0) : k == 1 ? new Vec3(0, 1, 0) : new Vec3(0.7, 0.7, 0).normalize();
            Vec3 u = Math.abs(ax.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0).cross(ax).normalize();
            Vec3 w = ax.cross(u).normalize();
            float spin = rnd.nextFloat() * Mth.TWO_PI;
            for (int i = 0; i < n; i++) {
                float a0 = spin + i / (float) n * Mth.TWO_PI, a1 = spin + (i + 1) / (float) n * Mth.TWO_PI;
                Vec3 p0 = c.add(u.scale(Mth.cos(a0) * rr)).add(w.scale(Mth.sin(a0) * rr));
                Vec3 p1 = c.add(u.scale(Mth.cos(a1) * rr)).add(w.scale(Mth.sin(a1) * rr));
                quad(m, vc, p0, p1, ax.scale(radius * 0.06F), 0.8F, 0.55F, 1F, alpha * 0.6F);
            }
        }
        // 表面を走る雷
        for (int i = 0; i < 6; i++) {
            Vec3 a = new Vec3(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).normalize().scale(radius * 1.05F);
            Vec3 b = new Vec3(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).normalize().scale(radius * 1.25F);
            bolt(pose, vc, c.add(a), c.add(b), seed + i * 7, radius * 0.05F, 6, radius * 0.35F, 0.95F, 0.85F, 1F, alpha);
        }
    }

    /**
     * 帯電: 体のまわりに小さな雷がパリパリ走る。2 tick ごとに場所が変わる。
     * @param half 体の大きさの半分（横・高さ・奥行き）、center 体の中心（描く場所から見た位置）
     */
    public static void crackles(PoseStack.Pose pose, VertexConsumer vc, Vec3 center, Vec3 half, float yawDeg, int count, long seed, float alpha) {
        RandomSource rnd = RandomSource.create(seed);
        for (int i = 0; i < count; i++) {
            Vec3 local = new Vec3((rnd.nextFloat() * 2 - 1) * half.x, (rnd.nextFloat() * 2 - 1) * half.y, (rnd.nextFloat() * 2 - 1) * half.z);
            Vec3 a = center.add(local.yRot(-yawDeg * Mth.DEG_TO_RAD));
            Vec3 d = new Vec3(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).normalize();
            float len = 0.5F + rnd.nextFloat() * 1.2F;
            Vec3 b = a.add(d.scale(len));
            glowBolt(pose, vc, a, b, seed * 31 + i, 0.025F + rnd.nextFloat() * 0.02F, 4, len * 0.3F, alpha * (0.6F + rnd.nextFloat() * 0.4F));
            // 枝
            if (rnd.nextBoolean()) {
                Vec3 m = a.lerp(b, 0.5);
                Vec3 d2 = new Vec3(rnd.nextGaussian(), rnd.nextGaussian(), rnd.nextGaussian()).normalize().scale(len * 0.5F);
                glowBolt(pose, vc, m, m.add(d2), seed * 17 + i, 0.018F, 3, len * 0.2F, alpha * 0.6F);
            }
        }
    }

    /** 濃い紫の雷（加算でない半透明の帯で描く: RenderType.debugQuads 用） */
    public static void darkBolt(PoseStack.Pose pose, VertexConsumer vc, Vec3 a, Vec3 b, long seed, float width, int segs, float jag, float alpha) {
        bolt(pose, vc, a, b, seed, width, segs, jag, 0.30F, 0.04F, 0.50F, alpha);
    }

    /** 地面の輪（予兆） */
    public static void ring(PoseStack.Pose pose, VertexConsumer vc, float radius, float w, float y, float r, float g, float b, float a) {
        Matrix4f m = pose.pose();
        int n = 40;
        for (int i = 0; i < n; i++) {
            float a0 = i / (float) n * Mth.TWO_PI, a1 = (i + 1) / (float) n * Mth.TWO_PI;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            float ri = radius - w, ro = radius;
            vc.vertex(m, c0 * ri, y, s0 * ri).color(r, g, b, a).endVertex();
            vc.vertex(m, c1 * ri, y, s1 * ri).color(r, g, b, a).endVertex();
            vc.vertex(m, c1 * ro, y, s1 * ro).color(r, g, b, a).endVertex();
            vc.vertex(m, c0 * ro, y, s0 * ro).color(r, g, b, a).endVertex();
            vc.vertex(m, c0 * ro, y, s0 * ro).color(r, g, b, a).endVertex();
            vc.vertex(m, c1 * ro, y, s1 * ro).color(r, g, b, a).endVertex();
            vc.vertex(m, c1 * ri, y, s1 * ri).color(r, g, b, a).endVertex();
            vc.vertex(m, c0 * ri, y, s0 * ri).color(r, g, b, a).endVertex();
        }
    }
}
