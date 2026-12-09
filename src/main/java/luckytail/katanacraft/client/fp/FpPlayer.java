package luckytail.katanacraft.client.fp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 一人称ビューモデルのアニメーション再生（自前）。
 * animations/fp_katana.animation.json（Blockbench / GeckoLib 形式）をそのまま読み、
 *  - 前にしか進まない時計（クライアントの tick ＋ フレーム内の割合）で再生する
 *  - 段（一回だけ / 繰り返し / 最後で止める）を順につなぐ
 *  - 動きを切り替えた時は、直前の姿勢から 2tick かけてなめらかにつなぐ
 * GeckoLib の時計は物以外だと戻ることがあり、動きが繰り返されて見えたため。
 */
public final class FpPlayer {
    private FpPlayer() {}

    enum Mode { ONCE, LOOP, HOLD }

    record Stage(String clip, Mode mode) {}

    /** 骨ごとのキーフレーム（時刻は tick。値は JSON のまま: 回転は度、位置はピクセル） */
    private record Track(float[] t, float[][] rot, float[][] pos) {}

    private record Clip(float length, Map<String, Track> bones) {}

    private static Map<String, Clip> clips;
    private static final float BLEND = 2F;

    private static List<Stage> stages = List.of();
    private static double start;
    /** 切り替えの直前の姿勢（骨ごとに rot3 + pos3） */
    private static final Map<String, float[]> from = new HashMap<>();
    private static final Map<String, float[]> last = new HashMap<>();
    private static boolean blending;

    /** 前にしか進まない時計（tick） */
    static double now() {
        Minecraft mc = Minecraft.getInstance();
        return luckytail.katanacraft.client.ClientKatanaState.clientTicks + (double) mc.getFrameTime();
    }

    public static void invalidate() {
        clips = null;
    }

    private static Map<String, Clip> clips() {
        if (clips != null) return clips;
        Map<String, Clip> out = new HashMap<>();
        try {
            Optional<Resource> r = Minecraft.getInstance().getResourceManager().getResource(FpModel.ANIM);
            if (r.isPresent()) {
                try (Reader rd = r.get().openAsReader()) {
                    JsonObject anims = JsonParser.parseReader(rd).getAsJsonObject().getAsJsonObject("animations");
                    for (Map.Entry<String, JsonElement> e : anims.entrySet()) out.put(e.getKey(), parse(e.getValue().getAsJsonObject()));
                }
            }
        } catch (Exception ex) {
            luckytail.katanacraft.Katanacraft.LOGGER.error("一人称のアニメーションを読めませんでした", ex);
        }
        clips = out;
        return out;
    }

    private static Clip parse(JsonObject a) {
        float len = a.get("animation_length").getAsFloat() * 20F;
        Map<String, Track> bones = new HashMap<>();
        JsonObject b = a.getAsJsonObject("bones");
        for (Map.Entry<String, JsonElement> e : b.entrySet()) {
            JsonObject ch = e.getValue().getAsJsonObject();
            List<Float> ts = new ArrayList<>();
            List<float[]> rots = new ArrayList<>();
            for (Map.Entry<String, JsonElement> k : ch.getAsJsonObject("rotation").entrySet()) {
                ts.add(Float.parseFloat(k.getKey()) * 20F);
                rots.add(vec(k.getValue()));
            }
            float[][] pos = null;
            if (ch.has("position")) {
                List<float[]> ps = new ArrayList<>();
                for (Map.Entry<String, JsonElement> k : ch.getAsJsonObject("position").entrySet()) ps.add(vec(k.getValue()));
                pos = ps.toArray(new float[0][]);
            }
            float[] t = new float[ts.size()];
            for (int i = 0; i < t.length; i++) t[i] = ts.get(i);
            bones.put(e.getKey(), new Track(t, rots.toArray(new float[0][]), pos));
        }
        return new Clip(len, bones);
    }

    private static float[] vec(JsonElement e) {
        var a = e.getAsJsonArray();
        return new float[] {a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
    }

    /** 動きの長さ（tick）。無ければ 0 */
    static float length(String clip) {
        Clip c = clips().get(clip);
        return c != null ? c.length : 0F;
    }

    static void play(List<Stage> s) {
        from.clear();
        from.putAll(last);       // 無い骨（使っていなかった時）は静止姿勢＝画面の下から
        blending = true;
        stages = s;
        start = now();
    }

    static void stop() {
        stages = List.of();
        last.clear();
        from.clear();
        blending = false;
    }

    static double elapsed() {
        return now() - start;
    }

    /** 今の姿勢を骨に書き込む */
    static void apply(BakedGeoModel model) {
        if (stages.isEmpty()) return;
        double el = elapsed();
        // どの段の、どの時刻か
        String clipName = null;
        double t = 0;
        double rest = el;
        for (Stage st : stages) {
            float len = length(st.clip);
            if (len <= 0) continue;
            if (st.mode == Mode.LOOP) {
                clipName = st.clip;
                t = rest % len;
                break;
            }
            if (st.mode == Mode.HOLD || rest < len) {
                clipName = st.clip;
                t = Math.min(rest, len);
                break;
            }
            rest -= len;
        }
        if (clipName == null) return;
        Clip c = clips().get(clipName);
        if (c == null) return;
        float k = blending ? (float) Mth.clamp(el / BLEND, 0, 1) : 1F;
        if (k >= 1F) blending = false;
        for (Map.Entry<String, Track> e : c.bones.entrySet()) {
            Optional<GeoBone> ob = model.getBone(e.getKey());
            if (ob.isEmpty()) continue;
            float[] v = sample(e.getValue(), (float) t);
            float[] f = from.getOrDefault(e.getKey(), new float[6]);
            if (k < 1F) {
                float s = k * k * (3 - 2 * k);
                for (int i = 0; i < 6; i++) v[i] = Mth.lerp(s, f[i], v[i]);
            }
            last.put(e.getKey(), v.clone());
            GeoBone bone = ob.get();
            // GeckoLib と同じ約束: 回転の X・Y は反転、位置はそのまま（描く時に X が反転される）
            bone.setRotX(-v[0] * Mth.DEG_TO_RAD);
            bone.setRotY(-v[1] * Mth.DEG_TO_RAD);
            bone.setRotZ(v[2] * Mth.DEG_TO_RAD);
            bone.setPosX(v[3]);
            bone.setPosY(v[4]);
            bone.setPosZ(v[5]);
        }
    }

    private static float[] sample(Track tr, float t) {
        float[] out = new float[6];
        int n = tr.t.length;
        int i = 0;
        if (t <= tr.t[0]) i = -1;
        else if (t >= tr.t[n - 1]) i = n - 1;
        else {
            int lo = 0, hi = n - 1;
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (tr.t[mid] <= t) lo = mid; else hi = mid;
            }
            i = lo;
        }
        if (i < 0 || i >= n - 1) {
            int j = Math.max(0, Math.min(n - 1, i));
            System.arraycopy(tr.rot[j], 0, out, 0, 3);
            if (tr.pos != null) System.arraycopy(tr.pos[j], 0, out, 3, 3);
            return out;
        }
        float u = (t - tr.t[i]) / (tr.t[i + 1] - tr.t[i]);
        for (int a = 0; a < 3; a++) out[a] = Mth.lerp(u, tr.rot[i][a], tr.rot[i + 1][a]);
        if (tr.pos != null) for (int a = 0; a < 3; a++) out[3 + a] = Mth.lerp(u, tr.pos[i][a], tr.pos[i + 1][a]);
        return out;
    }
}
