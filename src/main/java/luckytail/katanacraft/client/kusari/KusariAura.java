package luckytail.katanacraft.client.kusari;

import org.joml.Vector3f;

/**
 * 鎖蛇の刀身がまとう紫の毒の気。鞭の芯から外へ、炎のように揺れる光を立ちのぼらせる。
 * 鞭に沿った帯を、いつもカメラの方を向けて描く（刃の所は広く、鎖の所は細い）。加算で重ねるので、黒い所は見えない。
 * 模様は textures/entity/kusari_aura.png（u = 鞭に沿って・繰り返し、v = 0 芯 → 1 外）。
 */
public final class KusariAura {
    private KusariAura() {}

    /** 頂点を受け取る。4 つで 1 枚 */
    public interface Out {
        void v(float x, float y, float z, float u, float v, float r, float g, float b);
    }

    private static final int MAX = KusariWhip.SEGS * 8 + 2;

    private static float smooth(float x) {
        x = Math.max(0F, Math.min(1F, x));
        return x * x * (3 - 2 * x);
    }

    /**
     * @param front 鍔元からどこまでまとっているか（0〜1）
     * @param power 強さ（0〜1）
     * @param eye   カメラの位置（足もとの座標）
     * @param now   通しの時刻（tick）
     */
    public static void build(KusariWhip w, float front, float power, Vector3f eye, float now, Out out) {
        if (power <= 0.01F || front <= 0.01F) return;
        Vector3f[] p = new Vector3f[MAX];
        float[] rad = new float[MAX], len = new float[MAX];
        int n = 0;
        for (int i = 0; i < KusariWhip.SEGS; i++) {
            Vector3f[] c = w.chain[i];
            if (c[0].distance(c[KusariWhip.SUB]) > 0.03F) {
                for (int k = i == 0 ? 0 : 2; k <= KusariWhip.SUB - 2; k += 2) {
                    p[n] = c[k];
                    rad[n++] = 0.62F * w.grow[i];
                }
            }
            float k0 = w.grow[i], tip = (i == KusariWhip.SEGS - 1 ? 0.45F : 0.92F) * k0;
            p[n] = w.start[i];
            rad[n++] = 0.92F * k0;
            p[n] = new Vector3f(w.start[i]).lerp(w.end[i], 0.5F);
            rad[n++] = 1.15F * k0;
            p[n] = w.end[i];
            rad[n++] = tip;
        }
        for (int i = 1; i < n; i++) len[i] = len[i - 1] + p[i].distance(p[i - 1]);
        float total = Math.max(0.01F, len[n - 1]), size = 0.115F;
        // 帯の横向き（カメラから見て、鞭に垂直な向き）と、カメラの方へ少し寄せた芯
        Vector3f[] side = new Vector3f[n], core = new Vector3f[n];
        float[] lit = new float[n];
        Vector3f d = new Vector3f(), prev = null;
        for (int i = 0; i < n; i++) {
            Vector3f t = new Vector3f(p[Math.min(n - 1, i + 1)]).sub(p[Math.max(0, i - 1)]);
            d.set(eye).sub(p[i]);
            float dist = d.length();
            if (dist > 1.0E-4F) d.div(dist);
            Vector3f s = new Vector3f(t).cross(d);
            // 奥へまっすぐ伸びている所（一人称の叩きつけなど）は、光が重なって刃が見えなくなるので、弱める
            float turn = s.length() / Math.max(1.0E-4F, t.length());
            lit[i] = 0.22F + 0.78F * smooth(turn / 0.75F);
            if (s.lengthSquared() < 1.0E-6F * Math.max(1.0E-4F, t.lengthSquared())) s.set(prev != null ? prev : new Vector3f(1, 0, 0));
            s.normalize();
            if (prev != null && s.dot(prev) < 0) s.negate();
            if (prev != null) s.add(prev.x * 0.6F, prev.y * 0.6F, prev.z * 0.6F).normalize();     // 折れた所で、帯がねじれないように
            side[i] = s;
            // 鍔元はなめらかに立ち上げる。目の前（一人称）では、視界をふさがないように小さく
            rad[i] *= (0.25F + 0.75F * smooth(len[i] / 0.45F)) * (0.45F + 0.55F * smooth((dist - 0.5F) / 1.6F));
            prev = s;
            core[i] = new Vector3f(p[i]).fma(Math.min(0.05F, dist * 0.3F), d);
        }
        // 外の淡い炎と、内の濃い炎。流れる速さを変えて重ねる
        layer(core, side, rad, len, lit, n, total, front, power, size * 1.75F, 0.55F, -0.030F, 0.0F, now, 0.46F, 0.12F, 0.80F, out);
        layer(core, side, rad, len, lit, n, total, front, power, size, 0.95F, -0.055F, 0.37F, now, 0.66F, 0.24F, 0.95F, out);
    }

    private static void layer(Vector3f[] p, Vector3f[] side, float[] rad, float[] len, float[] lit, int n, float total, float front, float power, float size,
                              float uScale, float speed, float shift, float now, float r, float g, float b, Out out) {
        for (int half = -1; half <= 1; half += 2) {
            float ph = shift + (half > 0 ? 0.5F : 0F);
            for (int i = 0; i < n - 1; i++) {
                float k0 = power * edge(len[i] / total, front) * smooth(len[i] / 0.3F) * lit[i], k1 = power * edge(len[i + 1] / total, front) * smooth(len[i + 1] / 0.3F) * lit[i + 1];
                if (k0 <= 0 && k1 <= 0) continue;
                float w0 = width(p[i], side[i], half, rad[i], len[i], size, now), w1 = width(p[i + 1], side[i + 1], half, rad[i + 1], len[i + 1], size, now);
                float u0 = len[i] * uScale + now * speed + ph, u1 = len[i + 1] * uScale + now * speed + ph;
                Vector3f a = p[i], c = p[i + 1];
                float ax = a.x + side[i].x * half * w0, ay = a.y + side[i].y * half * w0, az = a.z + side[i].z * half * w0;
                float cx = c.x + side[i + 1].x * half * w1, cy = c.y + side[i + 1].y * half * w1, cz = c.z + side[i + 1].z * half * w1;
                // 表と裏
                out.v(a.x, a.y, a.z, u0, 0.02F, r * k0, g * k0, b * k0);
                out.v(c.x, c.y, c.z, u1, 0.02F, r * k1, g * k1, b * k1);
                out.v(cx, cy, cz, u1, 0.98F, r * k1, g * k1, b * k1);
                out.v(ax, ay, az, u0, 0.98F, r * k0, g * k0, b * k0);
                out.v(ax, ay, az, u0, 0.98F, r * k0, g * k0, b * k0);
                out.v(cx, cy, cz, u1, 0.98F, r * k1, g * k1, b * k1);
                out.v(c.x, c.y, c.z, u1, 0.02F, r * k1, g * k1, b * k1);
                out.v(a.x, a.y, a.z, u0, 0.02F, r * k0, g * k0, b * k0);
            }
        }
    }

    /** 炎の高さ: 上へ向く側は長く、ゆっくり脈打つ */
    private static float width(Vector3f p, Vector3f side, int half, float rad, float s, float size, float now) {
        float up = side.y * half;
        return size * rad * (1F + 0.75F * Math.max(0F, up) - 0.25F * Math.max(0F, -up)) * (1F + 0.14F * (float) Math.sin(now * 0.35F - s * 2.6F));
    }

    private static float edge(float u, float front) {
        return front >= 1F ? 1F : smooth((front - u) / 0.12F);
    }
}
