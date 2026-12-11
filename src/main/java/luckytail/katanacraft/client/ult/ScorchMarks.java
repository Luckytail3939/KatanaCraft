package luckytail.katanacraft.client.ult;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 地面に残る焦げ跡（クライアント側の見た目だけ。ブロックそのものは変えない）。
 *  - 光波の通り道: 地面に沿って続く1本の帯（重なりが無いので、ちらつかない）。
 *    テクスチャは縦につながる絵を繰り返して貼り、帯の両端は色ごと透明になって地面に溶け込む
 *  - 敵のいた場所: 丸い焦げ跡（外ほど透明）
 * 最初はふちが赤く燻り（燃えさし）、だんだん冷めて黒い跡だけになり、2分ほどで消える。
 */
public final class ScorchMarks {
    private ScorchMarks() {}

    private static final ResourceLocation BAND = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/fx/scorch.png");
    private static final ResourceLocation BAND_EMBER = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/fx/scorch_ember.png");
    private static final ResourceLocation ROUND = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/fx/scorch_round.png");
    private static final ResourceLocation ROUND_EMBER = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/fx/scorch_round_ember.png");
    private static final ResourceLocation FOOT = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/fx/scorch_foot.png");
    private static final ResourceLocation FOOT_EMBER = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/fx/scorch_foot_ember.png");

    /** 残っている時間 / 消え始め / 燃えさしが冷めるまで (ticks) */
    public static final int LIFE = 2400, FADE = 400, EMBER = 300;
    /** 帯のテクスチャ1枚が覆う長さ（ブロック） */
    private static final double TILE = 2.4;
    /** 帯の点の間隔 / 段差がこれ以上なら帯を切る */
    private static final double STEP = 0.35, MAX_STEP_Y = 0.7;
    /** 帯の端で透明になっていく長さ */
    private static final double END_FADE = 2.0;

    /** 帯の1点: 地面の位置・横向き・半分の幅・テクスチャの縦位置・濃さ */
    private record Pt(Vec3 pos, Vec3 side, double half, double v, float alpha) {}

    private static final class Mark {
        final List<Pt> strip;       // 帯（丸い跡なら null）
        final Vec3 pos, along, across;
        final long born, tag;
        long emberFrom = -1;        // 燃えさしが光り始める時刻（-1 = まだ）
        boolean foot;               // 足跡

        Mark(List<Pt> strip, Vec3 pos, Vec3 along, Vec3 across, long born, long tag) {
            this.strip = strip; this.pos = pos; this.along = along; this.across = across; this.born = born; this.tag = tag;
        }

        boolean round() { return strip == null; }

        int kind() { return strip != null ? 0 : foot ? 2 : 1; }
    }

    private static final List<Mark> MARKS = new ArrayList<>();

    /** 地面を探す（上から下へ）。見つからなければ null */
    private static Vec3 ground(ClientLevel level, Vec3 p) {
        Vec3 from = p.add(0, 2.0, 0), to = p.add(0, -6.0, 0);
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
        if (hit.getType() == HitResult.Type.MISS || hit.getDirection() != Direction.UP) return null;
        return hit.getLocation();
    }

    /** 光波の通り道に焦げた帯を残す。tag = どの奥義の跡か */
    /** 焦げ跡が重なってもちらつかないように、跡ごとに少しずつ高さをずらす */
    private static int layer;

    /** 焦げ跡の描き方（奥行きを書かないので、重なってもちらつかない） */
    private static final RenderType[] SCORCH_TYPES = {FxTypes.scorch(BAND), FxTypes.scorch(ROUND), FxTypes.scorch(FOOT)};

    private static double nextLift() {
        return 0.006 * (layer++ % 9);
    }

    public static void addPath(Vec3 from, Vec3 to, long tag, long seed) {
        addPath(from, to, tag, seed, 1.0, false);
    }

    /** 幅 width（ブロック）の焼け筋。taper = 始点ほど太く、先へ細る */
    public static void addPath(Vec3 from, Vec3 to, long tag, long seed, double width, boolean taper) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Vec3 d = new Vec3(to.x - from.x, 0, to.z - from.z);
        double len = d.length();
        if (len < 1.0) return;
        Vec3 dir = d.scale(1 / len);
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        Random r = new Random(seed);
        double ph1 = r.nextDouble() * 10, ph2 = r.nextDouble() * 10;
        long now = ClientKatanaState.clientTicks;
        double lift = nextLift();

        List<Pt> cur = new ArrayList<>();
        Vec3 last = null;
        double v = 0;
        double step = STEP * Math.max(1, width * 0.5);
        for (double s = 0.6; s <= len + 1.0; s += step) {
            double f = Math.min(1, s / len);
            // 中心線はなめらかに揺らす（点ごとの乱数だとギザギザになる）
            double wobble = (0.12 * Math.sin(s * 0.9 + ph1) + 0.06 * Math.sin(s * 2.3 + ph2)) * Math.max(1, width * 0.6);
            Vec3 p = from.add(to.subtract(from).scale(f)).add(side.scale(wobble));
            Vec3 g = ground(level, new Vec3(p.x, Math.max(p.y, from.y), p.z));
            if (g == null || (last != null && Math.abs(g.y - last.y) > MAX_STEP_Y)) {
                flush(cur, now, tag);
                cur = new ArrayList<>();
                last = g;
                if (g == null) continue;
            }
            if (last != null && !cur.isEmpty()) v += g.distanceTo(cur.get(cur.size() - 1).pos()) / (TILE * Math.max(1, width * 0.7));
            double shape = taper ? (1.15 - 0.85 * f) : (0.9 + 0.6 * Math.sin(Math.PI * f));
            double half = 0.5 * width * (shape + 0.15 * Math.sin(s * 1.7 + ph2));
            cur.add(new Pt(g.add(0, 0.012 + lift, 0), side, half, v, 1F));
            last = g;
        }
        flush(cur, now, tag);
        trim();
    }

    /** 帯を登録する（両端は透明に） */
    private static void flush(List<Pt> pts, long now, long tag) {
        if (pts.size() < 2) return;
        double total = 0;
        double[] acc = new double[pts.size()];
        for (int i = 1; i < pts.size(); i++) {
            total += pts.get(i).pos().distanceTo(pts.get(i - 1).pos());
            acc[i] = total;
        }
        List<Pt> out = new ArrayList<>();
        for (int i = 0; i < pts.size(); i++) {
            double fromEnd = Math.min(acc[i], total - acc[i]);
            float a = (float) Mth.clamp(fromEnd / END_FADE, 0, 1);
            a = a * a * (3 - 2 * a);
            Pt p = pts.get(i);
            out.add(new Pt(p.pos(), p.side(), p.half(), p.v(), a));
        }
        MARKS.add(new Mark(out, null, null, null, now, tag));
    }

    /** 丸い焦げ跡 */
    public static void addRound(Vec3 at, double radius, long tag, long seed) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Vec3 g = ground(level, at.add(0, 0.5, 0));
        if (g == null) return;
        double ang = new Random(seed).nextDouble() * Math.PI * 2;
        Vec3 a = new Vec3(Math.cos(ang), 0, Math.sin(ang)), c = new Vec3(-a.z, 0, a.x);
        MARKS.add(new Mark(null, g.add(0, 0.015 + nextLift(), 0), a.scale(radius), c.scale(radius), ClientKatanaState.clientTicks, tag));
        trim();
    }

    /**
     * 焦げた足跡（速すぎる踏み込み）。forward = つま先の向き。すぐに燻り始める
     */
    public static void addFootprint(Vec3 at, Vec3 forward, double size, long tag) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Vec3 g = ground(level, at.add(0, 0.5, 0));
        if (g == null) return;
        Vec3 f = new Vec3(forward.x, 0, forward.z);
        f = f.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : f.normalize();
        Vec3 side = new Vec3(-f.z, 0, f.x);
        // テクスチャの上（v=0）がつま先
        Mark m = new Mark(null, g.add(0, 0.07 + nextLift() * 0.5, 0), f.scale(size), side.scale(size * 0.5), ClientKatanaState.clientTicks, tag);
        m.foot = true;
        m.emberFrom = ClientKatanaState.clientTicks;
        MARKS.add(m);
        trim();
    }

    /** 時が動き出した: その奥義の焦げ跡を燻らせる */
    public static void ignite(long tag) {
        long now = ClientKatanaState.clientTicks;
        for (Mark m : MARKS) if (m.tag == tag && m.emberFrom < 0) m.emberFrom = now;
    }

    /** 焦げ跡の位置をいくつか（煙を立てる用） */
    public static List<Vec3> positions(long tag) {
        List<Vec3> out = new ArrayList<>();
        for (Mark m : MARKS) {
            if (m.tag != tag) continue;
            if (m.strip == null) out.add(m.pos);
            else for (int i = 0; i < m.strip.size(); i += 3) out.add(m.strip.get(i).pos());
        }
        return out;
    }

    private static void trim() {
        while (MARKS.size() > 420) MARKS.remove(0);
    }

    public static void clear() {
        MARKS.clear();
    }

    public static boolean isEmpty() {
        return MARKS.isEmpty();
    }

    // ------------------------------------------------------------------ 描画

    public static void render(PoseStack ps, Vec3 cam, float partial) {
        if (MARKS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        long now = ClientKatanaState.clientTicks;
        MARKS.removeIf(m -> now - m.born > LIFE);

        MultiBufferSource.BufferSource src = mc.renderBuffers().bufferSource();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        for (int pass = 0; pass < 6; pass++) {
            int kind = pass / 2;
            boolean round = kind != 0, ember = pass % 2 == 1;
            RenderType rt = ember ? RenderType.eyes(kind == 0 ? BAND_EMBER : kind == 1 ? ROUND_EMBER : FOOT_EMBER)
                    : SCORCH_TYPES[kind];
            VertexConsumer vc = null;
            for (Mark mk : MARKS) {
                if (mk.kind() != kind) continue;
                float age = now - mk.born + partial;
                float a = Mth.clamp(age > LIFE - FADE ? 1F - (age - (LIFE - FADE)) / FADE : 1F, 0F, 1F);
                if (ember) {
                    if (mk.emberFrom < 0) continue;
                    float e = now - mk.emberFrom + partial;
                    float glow = e < 6 ? e / 6F : Math.max(0F, 1F - (e - 6) / EMBER);
                    glow *= 0.8F + 0.2F * Mth.sin(age * 0.3F + mk.tag % 7);
                    a = glow;
                }
                if (a <= 0.01F) continue;
                if (vc == null) vc = src.getBuffer(rt);
                if (round) drawRound(vc, m, n, level, mk, a, ember);
                else drawStrip(vc, m, n, level, mk, a, ember);
            }
            if (vc != null) src.endBatch(rt);
        }
        ps.popPose();
    }

    private static void drawStrip(VertexConsumer vc, Matrix4f m, Matrix3f n, ClientLevel level, Mark mk, float a, boolean ember) {
        List<Pt> s = mk.strip;
        for (int i = 0; i < s.size() - 1; i++) {
            Pt p0 = s.get(i), p1 = s.get(i + 1);
            int l0 = ember ? 0xF000F0 : light(level, p0.pos());
            int l1 = ember ? 0xF000F0 : light(level, p1.pos());
            float a0 = a * p0.alpha(), a1 = a * p1.alpha();
            vert(vc, m, n, p0.pos().subtract(p0.side().scale(p0.half())), 0, (float) p0.v(), l0, a0, ember);
            vert(vc, m, n, p0.pos().add(p0.side().scale(p0.half())), 1, (float) p0.v(), l0, a0, ember);
            vert(vc, m, n, p1.pos().add(p1.side().scale(p1.half())), 1, (float) p1.v(), l1, a1, ember);
            vert(vc, m, n, p1.pos().subtract(p1.side().scale(p1.half())), 0, (float) p1.v(), l1, a1, ember);
        }
    }

    private static void drawRound(VertexConsumer vc, Matrix4f m, Matrix3f n, ClientLevel level, Mark mk, float a, boolean ember) {
        int light = ember ? 0xF000F0 : light(level, mk.pos);
        Vec3 p = mk.pos, al = mk.along, ac = mk.across;
        vert(vc, m, n, p.subtract(al).subtract(ac), 0, 1, light, a, ember);
        vert(vc, m, n, p.subtract(al).add(ac), 1, 1, light, a, ember);
        vert(vc, m, n, p.add(al).add(ac), 1, 0, light, a, ember);
        vert(vc, m, n, p.add(al).subtract(ac), 0, 0, light, a, ember);
    }

    private static int light(ClientLevel level, Vec3 p) {
        return LevelRenderer.getLightColor(level, BlockPos.containing(p.add(0, 0.2, 0)));
    }

    private static void vert(VertexConsumer vc, Matrix4f m, Matrix3f n, Vec3 p, float u, float v, int light, float alpha, boolean ember) {
        int c = (int) (Mth.clamp(alpha, 0F, 1F) * 255);
        p = UltMarble.snap(p, 0.05); // 固有結界の中では湖面に貼る
        // 燃えさし（eyes）は加算なので、明るさを色で表す
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z)
                .color(ember ? c : 255, ember ? c : 255, ember ? c : 255, ember ? 255 : c)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(n, 0, 1, 0)
                .endVertex();
    }
}
