package luckytail.katanacraft.client.arachne;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.client.raiju.RaijuFx;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.network.S2CArachneWarnPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * アラクネの攻撃で地面が割れる演出。
 * <ul>
 *   <li>亀裂: 中心から外へ走り、先ほど細くなる。地形の高さに沿う。黒い溝のまわりに砕けた縁の影。</li>
 *   <li>光: 溝の中が白く灼け、紫へ、暗い紫へと冷めていく。まわりにぼんやりした光の滲み。光は外へ脈打つ。</li>
 *   <li>焦げ跡: 当たった所の地面が黒ずむ。</li>
 *   <li>隆起: 割れ目に沿って、その場の地面のブロックの欠片が斜めに突き出し、終わりに沈んで消える。</li>
 *   <li>瓦礫: 地面のブロックの欠片が飛び散り、転がって止まり、縮んで消える。</li>
 *   <li>衝撃波: 光の壁が外へ広がって薄れる。地面の輪と、中心の閃光。</li>
 * </ul>
 */
public final class ArachneCrackFx {
    private ArachneCrackFx() {}

    /** 亀裂の線分: 世界の中心からのずれで持つ。{x0, z0, x1, z1, 幅0, 幅1, 距離0, 距離1, y0, y1}（y は絶対） */
    private record Crack(Vec3 at, float start, int dur, float reach, float size, int shape, List<float[]> segs, float[] scorch) {}

    /** 突き出した地面の欠片 */
    private record Slab(double x, double y, double z, float yaw, float tilt, float sx, float sy, float sz, BlockState state,
                        float start, int dur, float delay) {}

    /** 飛び散る瓦礫（放物線で飛んで、落ちた所で止まる） */
    private record Rubble(double x, double y, double z, double vx, double vy, double vz, double groundY, float land,
                          float start, int life, float size, BlockState state, Vector3f axis, float spin) {}

    private static final List<Crack> CRACKS = new ArrayList<>();
    private static final List<Slab> SLABS = new ArrayList<>();
    private static final List<Rubble> RUBBLE = new ArrayList<>();
    private static final float G = 0.07F;   // 瓦礫の重さ（1tick あたりの落下の加速）

    static void clear() {
        CRACKS.clear();
        SLABS.clear();
        RUBBLE.clear();
    }

    static boolean isEmpty() {
        return CRACKS.isEmpty() && SLABS.isEmpty() && RUBBLE.isEmpty();
    }

    // ================================================================== 作る

    static void add(S2CArachneWarnPacket p, float now) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel lv = mc.level;
        if (lv == null) return;
        Random rnd = new Random(Float.floatToIntBits(p.x * 31F + p.z * 17F + now));
        List<float[]> local = new ArrayList<>();   // {x0, z0, x1, z1, w0, w1, d0, d1}（技の向きの中）
        float reach = p.a;
        switch (p.shape) {
            case S2CArachneWarnPacket.CRACK_LINE -> {
                float hw = Math.max(0.6F, p.b * 0.5F);
                branch(local, rnd, 0F, 0F, 0F, p.a, 0.34F, 0.15F, 0.7F, 0.22F, 0);
                branch(local, rnd, -hw * 0.45F, 0.5F, 0.06F, p.a * 0.8F, 0.2F, 0.2F, 0.6F, 0.14F, 0);
                branch(local, rnd, hw * 0.45F, 0.5F, -0.06F, p.a * 0.8F, 0.2F, 0.2F, 0.6F, 0.14F, 0);
            }
            case S2CArachneWarnPacket.CRACK_SECTOR -> {
                int n = 5 + (int) (p.a * p.b / 40F);
                float h = p.b * Mth.DEG_TO_RAD;
                for (int i = 0; i < n; i++) {
                    float ang = -h + 2 * h * (i + 0.5F + (rnd.nextFloat() - 0.5F) * 0.6F) / n;
                    float st = 0.6F + rnd.nextFloat() * 0.8F;
                    branch(local, rnd, Mth.sin(ang) * st, Mth.cos(ang) * st, ang, p.a * (0.7F + rnd.nextFloat() * 0.4F) - st, 0.3F, 0.3F, 0.65F, 0.28F, 0);
                }
            }
            default -> {
                int n = 7 + (int) (p.a * 1.3F);
                for (int i = 0; i < n; i++) {
                    float ang = (i + rnd.nextFloat() * 0.6F) * Mth.TWO_PI / n;
                    float st = rnd.nextFloat() * 0.4F;
                    branch(local, rnd, Mth.sin(ang) * st, Mth.cos(ang) * st, ang, p.a * (0.65F + rnd.nextFloat() * 0.45F), 0.36F, 0.32F, 0.65F, 0.3F, 0);
                }
                // 途切れ途切れの輪の割れ
                for (float rr : new float[] {p.a * 0.35F, p.a * 0.68F}) {
                    float ang = rnd.nextFloat() * Mth.TWO_PI;
                    while (ang < Mth.TWO_PI + 0.1F) {
                        float span = 0.25F + rnd.nextFloat() * 0.5F;
                        int k = Math.max(2, (int) (span * rr / 0.5F));
                        for (int j = 0; j < k; j++) {
                            float a0 = ang + span * j / k, a1 = ang + span * (j + 1) / k;
                            float r0 = rr + (rnd.nextFloat() - 0.5F) * 0.3F, r1 = rr + (rnd.nextFloat() - 0.5F) * 0.3F;
                            float w0 = j == 0 ? 0.03F : 0.12F, w1 = j == k - 1 ? 0.03F : 0.12F;
                            local.add(new float[] {Mth.sin(a0) * r0, Mth.cos(a0) * r0, Mth.sin(a1) * r1, Mth.cos(a1) * r1, w0, w1, rr, rr});
                        }
                        ang += span + 0.3F + rnd.nextFloat() * 0.6F;
                    }
                }
            }
        }
        // 技の向きから世界の向きへ回し、地形の高さを拾う（崖や宙に浮く所は描かない）
        float yaw = p.yaw * Mth.DEG_TO_RAD, c = Mth.cos(-yaw), s = Mth.sin(-yaw);
        List<float[]> segs = new ArrayList<>();
        for (float[] l : local) {
            float x0 = l[0] * c + l[1] * s, z0 = -l[0] * s + l[1] * c;
            float x1 = l[2] * c + l[3] * s, z1 = -l[2] * s + l[3] * c;
            float y0 = groundY(lv, p.x + x0, p.y, p.z + z0), y1 = groundY(lv, p.x + x1, p.y, p.z + z1);
            if (Float.isNaN(y0) || Float.isNaN(y1) || Math.abs(y0 - y1) > 1.1F) continue;
            segs.add(new float[] {x0, z0, x1, z1, l[4], l[5], l[6], l[7], y0, y1});
        }
        // 焦げ跡の縁の高さ
        float[] scorch = null;
        if (p.shape != S2CArachneWarnPacket.CRACK_LINE) {
            scorch = new float[24];
            float sr = p.shape == S2CArachneWarnPacket.CRACK ? reach * 0.62F : reach * 0.4F;
            for (int i = 0; i < 24; i++) {
                float a = i * Mth.TWO_PI / 24;
                float gy = groundY(lv, p.x + Mth.sin(a) * sr, p.y, p.z + Mth.cos(a) * sr);
                scorch[i] = Float.isNaN(gy) ? (float) p.y : gy;
            }
        }
        int life = Math.max(40, p.dur);
        float power = p.shape == S2CArachneWarnPacket.CRACK ? Math.max(0.5F, p.b) : 0.8F;
        CRACKS.add(new Crack(new Vec3(p.x, p.y, p.z), now, life, reach, power, p.shape, segs, scorch));
        if (CRACKS.size() > 24) CRACKS.remove(0);
        addSlabs(lv, p, rnd, now, life, power, c, s);
        addRubble(lv, p, rnd, now, power, c, s);
        burst(lv, p, rnd, power, c, s);
    }

    /** ぎざぎざに曲がりながら進む割れ。ときどき枝分かれする（向き ang は +Z から +X 側へ） */
    private static void branch(List<float[]> segs, Random rnd, float x, float z, float ang, float len, float w0,
                               float jitter, float step, float split, int depth) {
        float d0 = Mth.sqrt(x * x + z * z);
        int n = Math.max(1, (int) (len / step));
        float base = ang, drift = 0F;
        for (int i = 0; i < n; i++) {
            drift += (rnd.nextFloat() - 0.5F) * jitter * 0.5F;
            ang = base + drift + (rnd.nextFloat() - 0.5F) * jitter * 2F;
            float l = step * (0.7F + rnd.nextFloat() * 0.6F);
            float nx = x + Mth.sin(ang) * l, nz = z + Mth.cos(ang) * l;
            float wa = w0 * (1F - (float) i / n * 0.85F), wb = w0 * (1F - (float) (i + 1) / n * 0.85F);
            if (i == n - 1) wb = 0.01F;   // 先はとがる
            segs.add(new float[] {x, z, nx, nz, wa, wb, d0 + i * step, d0 + (i + 1) * step});
            if (depth < 2 && rnd.nextFloat() < split && i < n - 1) {
                float side = rnd.nextBoolean() ? 1F : -1F;
                branch(segs, rnd, nx, nz, ang + side * (0.5F + rnd.nextFloat() * 0.5F), (len - i * step) * (0.3F + rnd.nextFloat() * 0.3F),
                        wb * 0.65F, jitter, step * 0.8F, split * 0.5F, depth + 1);
            }
            x = nx;
            z = nz;
        }
    }

    /** その場の地面の上面の高さ（y の近くを上から探す）。見つからなければ NaN */
    private static float groundY(ClientLevel lv, double x, double yRef, double z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int top = Mth.floor(yRef + 1.5);
        boolean airAbove = false;
        for (int y = top; y >= top - 5; y--) {
            m.set(Mth.floor(x), y, Mth.floor(z));
            BlockState st = lv.getBlockState(m);
            VoxelShape sh = st.getCollisionShape(lv, m);
            if (sh.isEmpty()) {
                airAbove = true;
                continue;
            }
            if (!airAbove) return Float.NaN;   // 壁の中
            return y + (float) sh.max(Direction.Axis.Y);
        }
        return Float.NaN;
    }

    /** 欠片に使う地面のブロック（ふつうのブロックでなければ黒い石） */
    private static BlockState groundState(ClientLevel lv, double x, double y, double z) {
        BlockPos bp = BlockPos.containing(x, y - 0.05, z);
        BlockState st = lv.getBlockState(bp);
        if (st.isAir() || st.getRenderShape() != RenderShape.MODEL || !st.isCollisionShapeFullBlock(lv, bp)) {
            return Blocks.BLACKSTONE.defaultBlockState();
        }
        return st;
    }

    private static void addSlabs(ClientLevel lv, S2CArachneWarnPacket p, Random rnd, float now, int life, float power, float c, float s) {
        List<float[]> at = new ArrayList<>();   // {局所 x, 局所 z, 外向きの局所 x, z}
        switch (p.shape) {
            case S2CArachneWarnPacket.CRACK_LINE -> {
                float hw = Math.max(0.7F, p.b * 0.5F);
                for (float z = 1.0F; z < p.a; z += 1.3F + rnd.nextFloat() * 0.6F) {
                    for (float side : new float[] {-1F, 1F}) {
                        if (rnd.nextFloat() < 0.25F) continue;
                        at.add(new float[] {side * hw * (0.45F + rnd.nextFloat() * 0.35F), z, side, 0F});
                    }
                }
            }
            case S2CArachneWarnPacket.CRACK_SECTOR -> {
                float h = p.b * Mth.DEG_TO_RAD;
                int n = Mth.clamp((int) (p.a * 1.2F), 3, 10);
                for (int i = 0; i < n; i++) {
                    float a = -h + 2 * h * rnd.nextFloat(), r = p.a * (0.35F + rnd.nextFloat() * 0.5F);
                    at.add(new float[] {Mth.sin(a) * r, Mth.cos(a) * r, Mth.sin(a), Mth.cos(a)});
                }
            }
            default -> {
                int n = Mth.clamp((int) (p.a * 1.6F * power), 4, 16);
                for (int i = 0; i < n; i++) {
                    float a = (i + rnd.nextFloat() * 0.7F) * Mth.TWO_PI / n, r = p.a * (0.22F + rnd.nextFloat() * 0.45F);
                    at.add(new float[] {Mth.sin(a) * r, Mth.cos(a) * r, Mth.sin(a), Mth.cos(a)});
                }
            }
        }
        float maxR = Math.max(1F, p.a);
        for (float[] q : at) {
            double wx = p.x + q[0] * c + q[1] * s, wz = p.z - q[0] * s + q[1] * c;
            float ox = q[2] * c + q[3] * s, oz = -q[2] * s + q[3] * c;
            float gy = groundY(lv, wx, p.y, wz);
            if (Float.isNaN(gy) || Math.abs(gy - p.y) > 2.5F) continue;
            float big = Mth.clamp(power, 0.6F, 1.8F);
            float w = (0.45F + rnd.nextFloat() * 0.45F) * big, d = (0.55F + rnd.nextFloat() * 0.5F) * big, th = 0.25F + rnd.nextFloat() * 0.2F;
            float dist = Mth.sqrt(q[0] * q[0] + q[1] * q[1]);
            SLABS.add(new Slab(wx, gy, wz, (float) Math.atan2(ox, oz), (0.35F + rnd.nextFloat() * 0.5F), w, th, d,
                    groundState(lv, wx, gy, wz), now, life, 1F + dist / maxR * 4F));
        }
        while (SLABS.size() > 140) SLABS.remove(0);
    }

    private static void addRubble(ClientLevel lv, S2CArachneWarnPacket p, Random rnd, float now, float power, float c, float s) {
        int n = switch (p.shape) {
            case S2CArachneWarnPacket.CRACK_LINE -> (int) Mth.clamp(p.a * 1.2F, 6, 28);
            case S2CArachneWarnPacket.CRACK_SECTOR -> (int) Mth.clamp(p.a * 2F, 5, 18);
            default -> (int) Mth.clamp(p.a * 2.6F * power, 6, 36);
        };
        for (int i = 0; i < n; i++) {
            float lx, lz;
            if (p.shape == S2CArachneWarnPacket.CRACK_LINE) {
                lx = (rnd.nextFloat() - 0.5F) * p.b;
                lz = rnd.nextFloat() * p.a;
            } else {
                float h = p.shape == S2CArachneWarnPacket.CRACK_SECTOR ? p.b * Mth.DEG_TO_RAD : Mth.PI;
                float a = (rnd.nextFloat() * 2F - 1F) * h, rr = Mth.sqrt(rnd.nextFloat()) * p.a * 0.7F;
                lx = Mth.sin(a) * rr;
                lz = Mth.cos(a) * rr;
            }
            double wx = p.x + lx * c + lz * s, wz = p.z - lx * s + lz * c;
            float gy = groundY(lv, wx, p.y, wz);
            if (Float.isNaN(gy)) continue;
            double dl = Math.max(0.3, Math.sqrt((wx - p.x) * (wx - p.x) + (wz - p.z) * (wz - p.z)));
            double out = 0.05 + rnd.nextDouble() * 0.14;
            double vx = (wx - p.x) / dl * out + (rnd.nextDouble() - 0.5) * 0.06, vz = (wz - p.z) / dl * out + (rnd.nextDouble() - 0.5) * 0.06;
            double vy = 0.28 + rnd.nextDouble() * 0.38 * Mth.clamp(power, 0.6F, 1.8F);
            float size = 0.1F + rnd.nextFloat() * 0.22F;
            // 落ちる所の高さ（1回見直す）
            double y0 = gy + 0.1;
            float land = (float) ((vy + Math.sqrt(vy * vy + 2 * G * (y0 - gy))) / G);
            float ly = groundY(lv, wx + vx * land, gy + 1, wz + vz * land);
            double ground = Float.isNaN(ly) ? gy : ly;
            if (ground > y0 + vy * vy / (2 * G) - 0.1) ground = gy;   // 届かない高さなら元の所
            land = (float) ((vy + Math.sqrt(Math.max(0, vy * vy + 2 * G * (y0 - ground)))) / G);
            Vector3f axis = new Vector3f(rnd.nextFloat() - 0.5F, rnd.nextFloat() - 0.5F, rnd.nextFloat() - 0.5F);
            if (axis.lengthSquared() < 1e-4F) axis.set(0, 1, 0);
            axis.normalize();
            RUBBLE.add(new Rubble(wx, y0, wz, vx, vy, vz, ground, land, now, 50 + rnd.nextInt(40), size,
                    groundState(lv, wx, gy, wz), axis, (rnd.nextFloat() - 0.5F) * 0.8F));
        }
        while (RUBBLE.size() > 220) RUBBLE.remove(0);
    }

    /** 当たった瞬間の土煙・紫の火花・魂の炎 */
    private static void burst(ClientLevel lv, S2CArachneWarnPacket p, Random rnd, float power, float c, float s) {
        BlockState st = groundState(lv, p.x, p.y, p.z);
        BlockParticleOption dust = new BlockParticleOption(ParticleTypes.BLOCK, st);
        DustParticleOptions mag = new DustParticleOptions(new Vector3f(0.95F, 0.25F, 0.85F), 1.4F);
        int n = (int) Mth.clamp(p.a * 9F * power, 12, 120);
        for (int i = 0; i < n; i++) {
            float lx, lz;
            if (p.shape == S2CArachneWarnPacket.CRACK_LINE) {
                lx = (rnd.nextFloat() - 0.5F) * p.b;
                lz = rnd.nextFloat() * p.a;
            } else {
                float h = p.shape == S2CArachneWarnPacket.CRACK_SECTOR ? p.b * Mth.DEG_TO_RAD : Mth.PI;
                float a = (rnd.nextFloat() * 2F - 1F) * h, rr = Mth.sqrt(rnd.nextFloat()) * p.a;
                lx = Mth.sin(a) * rr;
                lz = Mth.cos(a) * rr;
            }
            double wx = p.x + lx * c + lz * s, wz = p.z - lx * s + lz * c;
            double dl = Math.max(0.3, Math.sqrt(lx * lx + lz * lz));
            double out = 0.08 + rnd.nextDouble() * 0.12;
            double vx = (wx - p.x) / dl * out, vz = (wz - p.z) / dl * out;
            lv.addParticle(dust, wx, p.y + 0.1, wz, vx, 0.2 + rnd.nextDouble() * 0.3 * power, vz);
            if (i % 2 == 0) lv.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, wx, p.y + 0.2, wz, vx * 0.15, 0.015 + rnd.nextDouble() * 0.02, vz * 0.15);
            if (i % 3 == 0) lv.addParticle(mag, wx, p.y + 0.15, wz, vx * 2, 0.1 + rnd.nextDouble() * 0.3, vz * 2);
            if (i % 4 == 0) lv.addParticle(ParticleTypes.SOUL_FIRE_FLAME, wx, p.y + 0.1, wz, vx * 0.5, 0.05 + rnd.nextDouble() * 0.15, vz * 0.5);
            if (i % 6 == 0) lv.addParticle(ParticleTypes.END_ROD, wx, p.y + 0.2, wz, vx * 1.5, 0.15 + rnd.nextDouble() * 0.25, vz * 1.5);
        }
    }

    // ================================================================== 描く

    static void render(PoseStack ps, MultiBufferSource.BufferSource buf, Vec3 cam, float now) {
        CRACKS.removeIf(k -> now - k.start > k.dur);
        SLABS.removeIf(k -> now - k.start > k.dur);
        RUBBLE.removeIf(k -> now - k.start > k.life);
        if (isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel lv = mc.level;
        if (lv == null) return;

        // 地面の欠片と瓦礫（その場のブロックの見た目で）
        for (Slab sl : SLABS) drawSlab(ps, buf, cam, sl, now, lv, mc);
        for (Rubble r : RUBBLE) drawRubble(ps, buf, cam, r, now, lv, mc);
        buf.endBatch();

        // 焦げ跡と黒い溝
        VertexConsumer dk = buf.getBuffer(FxTypes.DARK);
        for (Crack k : CRACKS) {
            ps.pushPose();
            ps.translate(k.at.x - cam.x, -cam.y, k.at.z - cam.z);
            Matrix4f m = ps.last().pose();
            float age = now - k.start, fade = fade(k, age);
            if (k.scorch != null) scorch(m, dk, k, age, fade);
            for (float[] sg : k.segs) groove(m, dk, sg, grow(k, age), fade);
            ps.popPose();
        }
        buf.endBatch(FxTypes.DARK);

        // 光（溝の中の灼け・滲み）と衝撃波
        VertexConsumer vc = buf.getBuffer(FxTypes.GLOW);
        for (Crack k : CRACKS) {
            ps.pushPose();
            ps.translate(k.at.x - cam.x, -cam.y, k.at.z - cam.z);
            Matrix4f m = ps.last().pose();
            float age = now - k.start, fade = fade(k, age);
            float heat = (float) Math.exp(-age / 20F);
            for (float[] sg : k.segs) glow(m, vc, sg, grow(k, age), fade, heat, age, k.reach);
            ps.popPose();
            if (age < 16F && k.shape != S2CArachneWarnPacket.CRACK_LINE) shock(ps, vc, cam, k, age);
        }
        buf.endBatch(FxTypes.GLOW);
    }

    private static float fade(Crack k, float age) {
        return Mth.clamp((k.dur - age) / (k.dur * 0.35F), 0F, 1F);
    }

    /** 割れが中心から外へ走る（4〜5 tick で端まで） */
    private static float grow(Crack k, float age) {
        float u = Mth.clamp(age / 5F, 0F, 1F);
        return (1F - (1F - u) * (1F - u)) * (k.reach + 0.5F) + 0.2F;
    }

    private static void v(Matrix4f m, VertexConsumer vc, float x, float y, float z, float r, float g, float b, float a) {
        vc.vertex(m, x, y, z).color(r, g, b, a).endVertex();
    }

    /** 線分を、割れが走った所まで切る。返り値 {x1, z1, y1, w1}。まだ届いていなければ null */
    private static float[] clip(float[] sg, float grow) {
        if (sg[6] >= grow) return null;
        if (sg[7] <= grow) return new float[] {sg[2], sg[3], sg[9], sg[5]};
        float t = (grow - sg[6]) / Math.max(1e-3F, sg[7] - sg[6]);
        return new float[] {Mth.lerp(t, sg[0], sg[2]), Mth.lerp(t, sg[1], sg[3]), Mth.lerp(t, sg[8], sg[9]), Mth.lerp(t, sg[4], sg[5]) * 0.6F + 0.01F};
    }

    /**
     * 帯（台形）: 線分の左右に、中心線から off0..off1 の幅で。alpha は内側 aIn → 外側 aOut。
     * 幅は始まり w0、終わり w1 に比例する。
     */
    private static void band(Matrix4f m, VertexConsumer vc, float x0, float z0, float y0, float x1, float z1, float y1,
                             float w0, float w1, float in, float out, float lift, float r, float g, float b, float aIn, float aOut) {
        float dx = x1 - x0, dz = z1 - z0, l = Mth.sqrt(dx * dx + dz * dz);
        if (l < 1e-4F) return;
        float px = -dz / l, pz = dx / l;
        for (float sd : new float[] {-1F, 1F}) {
            float i0 = w0 * in * sd, o0 = w0 * out * sd, i1 = w1 * in * sd, o1 = w1 * out * sd;
            v(m, vc, x0 + px * i0, y0 + lift, z0 + pz * i0, r, g, b, aIn);
            v(m, vc, x0 + px * o0, y0 + lift, z0 + pz * o0, r, g, b, aOut);
            v(m, vc, x1 + px * o1, y1 + lift, z1 + pz * o1, r, g, b, aOut);
            v(m, vc, x1 + px * i1, y1 + lift, z1 + pz * i1, r, g, b, aIn);
        }
    }

    /** 黒い溝と、砕けた縁の影 */
    private static void groove(Matrix4f m, VertexConsumer vc, float[] sg, float grow, float fade) {
        float[] e = clip(sg, grow);
        if (e == null) return;
        // 縁の影（外へ薄く）
        band(m, vc, sg[0], sg[1], sg[8], e[0], e[1], e[2], sg[4], e[3], 0.5F, 1.25F, 0.018F, 0.08F, 0.05F, 0.07F, 0.55F * fade, 0F);
        // 溝（真っ黒）
        band(m, vc, sg[0], sg[1], sg[8], e[0], e[1], e[2], sg[4], e[3], 0F, 0.5F, 0.022F, 0.015F, 0F, 0.025F, 0.95F * fade, 0.9F * fade);
    }

    /** 溝の中の灼け（白 → 紫 → 暗い紫）と、まわりの滲み。外へ光が脈打つ */
    private static void glow(Matrix4f m, VertexConsumer vc, float[] sg, float grow, float fade, float heat, float age, float reach) {
        float[] e = clip(sg, grow);
        if (e == null) return;
        float edge = 1F - 0.55F * sg[6] / Math.max(0.5F, reach);
        float pulse = 0.75F + 0.25F * Mth.sin(sg[6] * 2.2F - age * 0.7F);
        float a = (0.2F + 0.8F * heat) * fade * edge * pulse;
        if (a < 0.02F) return;
        // 色: 熱いほど白く
        float r = 1F, g = Mth.lerp(heat, 0.18F, 0.85F), b = Mth.lerp(heat, 0.7F, 1F);
        if (heat < 0.35F) {
            float k = heat / 0.35F;
            r = Mth.lerp(k, 0.55F, 1F);
            b = Mth.lerp(k, 0.75F, 0.7F);
        }
        // 滲み（太く、外へ消える）
        band(m, vc, sg[0], sg[1], sg[8], e[0], e[1], e[2], sg[4], e[3], 0.1F, 1.4F, 0.03F, 1F, 0.25F, 0.85F, a * 0.35F, 0F);
        // 芯（細く明るい）
        band(m, vc, sg[0], sg[1], sg[8], e[0], e[1], e[2], sg[4], e[3], 0F, 0.2F, 0.034F, r, g, b, a, a * 0.6F);
    }

    /** 焦げ跡（中心ほど黒い）。縁は地形の高さに合わせる */
    private static void scorch(Matrix4f m, VertexConsumer vc, Crack k, float age, float fade) {
        float u = Mth.clamp(age / 3F, 0F, 1F);
        float sr = (k.shape == S2CArachneWarnPacket.CRACK ? k.reach * 0.62F : k.reach * 0.4F) * u;
        float cy = (float) k.at.y + 0.015F;
        float a = 0.6F * fade * Mth.clamp(k.size, 0.5F, 1.2F);
        int n = k.scorch.length;
        for (int i = 0; i < n; i++) {
            float a0 = i * Mth.TWO_PI / n, a1 = (i + 1) * Mth.TWO_PI / n;
            float y0 = k.scorch[i] + 0.015F, y1 = k.scorch[(i + 1) % n] + 0.015F;
            v(m, vc, 0, cy, 0, 0.03F, 0.01F, 0.04F, a);
            v(m, vc, Mth.sin(a1) * sr, y1, Mth.cos(a1) * sr, 0.05F, 0.03F, 0.05F, 0F);
            v(m, vc, Mth.sin(a0) * sr, y0, Mth.cos(a0) * sr, 0.05F, 0.03F, 0.05F, 0F);
            v(m, vc, 0, cy, 0, 0.03F, 0.01F, 0.04F, a);
        }
    }

    /** 衝撃波: 外へ広がる光の壁（下が濃く上へ消える）と、地面の輪、中心の閃光 */
    private static void shock(PoseStack ps, VertexConsumer vc, Vec3 cam, Crack k, float age) {
        float u = age / 16F;
        float e = 1F - (1F - u) * (1F - u);
        float rr = k.reach * 1.3F * e + 0.4F;
        float a = (1F - u) * Mth.clamp(k.size, 0.5F, 1.6F);
        float h = (0.4F + 1.1F * k.size) * (1F - u * 0.6F);
        ps.pushPose();
        ps.translate(k.at.x - cam.x, k.at.y - cam.y + 0.05, k.at.z - cam.z);
        Matrix4f m = ps.last().pose();
        int n = 48;
        for (int i = 0; i < n; i++) {
            float a0 = i * Mth.TWO_PI / n, a1 = (i + 1) * Mth.TWO_PI / n;
            float x0 = Mth.sin(a0) * rr, z0 = Mth.cos(a0) * rr, x1 = Mth.sin(a1) * rr, z1 = Mth.cos(a1) * rr;
            // 壁
            v(m, vc, x0, 0, z0, 1F, 0.45F, 0.9F, 0.55F * a);
            v(m, vc, x0, h, z0, 1F, 0.6F, 1F, 0F);
            v(m, vc, x1, h, z1, 1F, 0.6F, 1F, 0F);
            v(m, vc, x1, 0, z1, 1F, 0.45F, 0.9F, 0.55F * a);
            // 地面の輪（内側へ薄く）
            float ri = Math.max(0F, rr - 0.9F);
            v(m, vc, Mth.sin(a0) * ri, 0.01F, Mth.cos(a0) * ri, 1F, 0.35F, 0.85F, 0F);
            v(m, vc, x0, 0.01F, z0, 1F, 0.5F, 0.95F, 0.8F * a);
            v(m, vc, x1, 0.01F, z1, 1F, 0.5F, 0.95F, 0.8F * a);
            v(m, vc, Mth.sin(a1) * ri, 0.01F, Mth.cos(a1) * ri, 1F, 0.35F, 0.85F, 0F);
        }
        if (age < 5F) {
            float fr = k.reach * 0.45F * (0.5F + age / 8F), fa = 0.85F * (1F - age / 5F);
            for (int i = 0; i < 24; i++) {
                float a0 = i * Mth.TWO_PI / 24, a1 = (i + 1) * Mth.TWO_PI / 24;
                v(m, vc, 0, 0.05F, 0, 1F, 0.85F, 1F, fa);
                v(m, vc, Mth.sin(a1) * fr, 0.05F, Mth.cos(a1) * fr, 1F, 0.4F, 0.9F, 0F);
                v(m, vc, Mth.sin(a0) * fr, 0.05F, Mth.cos(a0) * fr, 1F, 0.4F, 0.9F, 0F);
                v(m, vc, 0, 0.05F, 0, 1F, 0.85F, 1F, fa);
            }
        }
        ps.popPose();
    }

    /** 突き出した地面の欠片: 割れが届いた所から順に、下から突き上がり、終わりに沈む */
    private static void drawSlab(PoseStack ps, MultiBufferSource buf, Vec3 cam, Slab sl, float now, ClientLevel lv, Minecraft mc) {
        float age = now - sl.start - sl.delay;
        if (age < 0) return;
        float up = age < 3F ? 1F - (1F - age / 3F) * (1F - age / 3F) : 1F;
        float overshoot = age >= 3F && age < 7F ? Mth.sin((age - 3F) / 4F * Mth.PI) * 0.08F : 0F;
        float sink = Mth.clamp((sl.dur - sl.delay - age) / (sl.dur * 0.25F), 0F, 1F);
        float k = up * sink;
        if (k <= 0.01F) return;
        ps.pushPose();
        ps.translate(sl.x - cam.x, sl.y - cam.y - 0.55F + (0.42F + overshoot) * k, sl.z - cam.z);
        ps.mulPose(Axis.YP.rotation(sl.yaw));
        ps.mulPose(Axis.XP.rotation(sl.tilt * k));
        ps.scale(sl.sx, sl.sy, sl.sz);
        ps.translate(-0.5, -0.5, -0.5);
        int light = LevelRenderer.getLightColor(lv, BlockPos.containing(sl.x, sl.y + 0.5, sl.z));
        mc.getBlockRenderer().renderSingleBlock(sl.state, ps, buf, light, OverlayTexture.NO_OVERLAY, net.minecraftforge.client.model.data.ModelData.EMPTY, null);
        ps.popPose();
    }

    /** 瓦礫: 放物線で飛び、回りながら落ちて止まり、終わりに縮んで消える */
    private static void drawRubble(PoseStack ps, MultiBufferSource buf, Vec3 cam, Rubble r, float now, ClientLevel lv, Minecraft mc) {
        float t = now - r.start;
        float tf = Math.min(t, r.land);
        double x = r.x + r.vx * tf, z = r.z + r.vz * tf;
        double y = r.y + r.vy * tf - 0.5 * G * tf * tf;
        float roll = r.spin * tf;
        if (t > r.land) {
            // 着地後は少しだけ滑って止まる
            float sl = Math.min(t - r.land, 6F) / 6F;
            x += r.vx * 2.5 * (1 - (1 - sl) * (1 - sl));
            z += r.vz * 2.5 * (1 - (1 - sl) * (1 - sl));
            y = r.groundY;
        }
        float shrink = Mth.clamp((r.life - t) / 15F, 0F, 1F);
        float s = r.size * shrink;
        if (s <= 0.005F) return;
        ps.pushPose();
        ps.translate(x - cam.x, y - cam.y + s * 0.5, z - cam.z);
        ps.mulPose(Axis.of(r.axis).rotation(roll));
        ps.scale(s, s, s);
        ps.translate(-0.5, -0.5, -0.5);
        int light = LevelRenderer.getLightColor(lv, BlockPos.containing(x, y + 0.3, z));
        mc.getBlockRenderer().renderSingleBlock(r.state, ps, buf, light, OverlayTexture.NO_OVERLAY, net.minecraftforge.client.model.data.ModelData.EMPTY, null);
        ps.popPose();
    }
}
