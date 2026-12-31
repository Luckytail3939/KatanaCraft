package luckytail.katanacraft.client.charon;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.entity.charon.CharonEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * カロンの描画だけの飾り（クライアント）:
 *  - オールの刃と尾の先が通った跡（振りが速いほど濃い、青白い帯）
 *  - 突っこむ時の残像（少し前の位置）
 */
final class CharonTrails {
    private CharonTrails() {}

    /** 帯の1つの点: 根もと a と先 b（世界の位置）と時刻（tick） */
    record Sample(Vec3 a, Vec3 b, float time) {
    }

    static final class State {
        final ArrayDeque<Sample> oar = new ArrayDeque<>(), tail = new ArrayDeque<>();
        final ArrayDeque<Sample> pos = new ArrayDeque<>();   // a = 体の位置
        // このフレームで目印の骨から取った位置（なければ null）
        Vec3 oarMid, oarTip, tailMid, tailTip;
    }

    private static final Map<CharonEntity, State> STATES = new WeakHashMap<>();

    static State of(CharonEntity e) {
        return STATES.computeIfAbsent(e, k -> new State());
    }

    /** 帯の残る長さ（tick） */
    static final float OAR_LIFE = 4.5F, TAIL_LIFE = 4F, POS_LIFE = 8F;

    /** このフレームの目印を、跡に足す */
    static void record(CharonEntity e, Vec3 at, float time) {
        State s = of(e);
        boolean oarOn = e.getPhase() >= 1 && !e.oarOut();
        add(s.oar, oarOn ? s.oarMid : null, s.oarTip, time, OAR_LIFE);
        add(s.tail, e.getPhase() >= 2 ? s.tailMid : null, s.tailTip, time, TAIL_LIFE);
        add(s.pos, at, at, time, POS_LIFE);
        s.oarMid = s.oarTip = s.tailMid = s.tailTip = null;
    }

    private static void add(ArrayDeque<Sample> q, Vec3 a, Vec3 b, float time, float life) {
        while (!q.isEmpty() && (time - q.peekFirst().time() > life || q.peekFirst().time() > time)) q.pollFirst();
        if (a == null || b == null) {
            q.clear();
            return;
        }
        Sample last = q.peekLast();
        if (last != null && time - last.time() < 0.08F) return;   // 同じ瞬間を何度も足さない
        q.addLast(new Sample(a, b, time));
    }

    /** 跡を描く（ps は体の位置が原点） */
    static void draw(CharonEntity e, PoseStack ps, MultiBufferSource buf, Vec3 org, float time) {
        State s = of(e);
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(CharonFx.BEAM));
        strip(ps, vc, s.oar, org, time, OAR_LIFE, 0.55F, 0.8F, 1.0F, 0.35F);
        strip(ps, vc, s.tail, org, time, TAIL_LIFE, 0.75F, 0.85F, 1.0F, 0.45F);
    }

    /** 速く動いた所だけ濃くなる帯。minSpeed（ブロック/tick）より遅いと見えない */
    private static void strip(PoseStack ps, VertexConsumer vc, ArrayDeque<Sample> q, Vec3 org, float time, float life,
                              float r, float g, float b, float minSpeed) {
        if (q.size() < 2) return;
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        Iterator<Sample> it = q.iterator();
        Sample p = it.next();
        float pa = 0;
        while (it.hasNext()) {
            Sample c = it.next();
            float dt = Math.max(0.05F, c.time() - p.time());
            float speed = (float) c.b().distanceTo(p.b()) / dt;
            float fast = clamp((speed - minSpeed) / 0.7F);
            float ca = fast * clamp(1 - (time - c.time()) / life);
            if (ca > 0.01F || pa > 0.01F) {
                float a0 = pa * 0.85F, a1 = ca * 0.85F;
                Vec3 pa_ = p.a().subtract(org), pb = p.b().subtract(org), qa = c.a().subtract(org), qb = c.b().subtract(org);
                CharonFx.v(vc, m, n, pa_, 0.2F, 0, r, g, b, a0 * 0.35F);
                CharonFx.v(vc, m, n, pb, 0.8F, 0, 1F, 1F, 1F, a0);
                CharonFx.v(vc, m, n, qb, 0.8F, 1, 1F, 1F, 1F, a1);
                CharonFx.v(vc, m, n, qa, 0.2F, 1, r, g, b, a1 * 0.35F);
            }
            pa = ca;
            p = c;
        }
    }

    /** 少し前（ago tick 前）の体の位置。なければ null */
    static Vec3 posAgo(CharonEntity e, float time, float ago) {
        State s = of(e);
        Sample best = null;
        for (Sample x : s.pos) if (time - x.time() >= ago) best = x;
        return best == null ? null : best.a();
    }

    private static float clamp(float x) {
        return Math.max(0F, Math.min(1F, x));
    }
}
