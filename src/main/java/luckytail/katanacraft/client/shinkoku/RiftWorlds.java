package luckytail.katanacraft.client.shinkoku;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import luckytail.katanacraft.combat.ShinkokuPlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 裂け目の向こうに見える、ブロックでできた別の世界。
 *  0 = 歯車の浮かぶ剣の荒野 / 1 = 砂漠を埋め尽くす軍勢 / 2 = 雲の上の天空の玉座 / 3 = 地獄
 * 世界はブロックを並べて一度だけ組み立て（VertexBuffer に焼き込む）、毎フレーム別の画面（portal）に描いてから、
 * 裂け目の形にだけ貼り付ける。だから裂け目の向こうに、遠く広がる世界が見える。
 */
public final class RiftWorlds {
    private RiftWorlds() {}

    public static final int COUNT = 4;

    /** ClientModEvents で登録（assets/katanacraft/shaders/core/shinkoku_portal.json） */
    public static ShaderInstance PORTAL_SHADER;

    static final class Scene {
        VertexBuffer main, gear;
        float scale;
        float[] sky;
        float fogStart, fogEnd;
        /** 裂け目の奥へずらす距離・地面の高さ（ブロック、本物の世界の単位） */
        double back, yOff;
        /** 歯車: {x, y, z, 大きさ, 回る速さ} */
        final List<float[]> gears = new ArrayList<>();
    }

    private static final Scene[] SCENES = new Scene[COUNT];
    private static TextureTarget portal;

    /** 使う前に組み立てておく（発動した瞬間に呼ぶ。最初の1回だけ少し時間がかかる） */
    public static void prepare(int world) {
        if (world < 0 || world >= COUNT || SCENES[world] != null) return;
        SCENES[world] = build(world);
    }

    /** リソースの読み直し（テクスチャの並びが変わる）で作り直す */
    public static void invalidate() {
        for (int i = 0; i < COUNT; i++) {
            if (SCENES[i] != null) {
                if (SCENES[i].main != null) SCENES[i].main.close();
                if (SCENES[i].gear != null) SCENES[i].gear.close();
                SCENES[i] = null;
            }
        }
    }

    // ------------------------------------------------------------------ 組み立て

    private static final class Grid {
        final Map<Long, BlockState> m = new HashMap<>();
        void set(int x, int y, int z, BlockState s) { m.put(BlockPos.asLong(x, y, z), s); }
        BlockState get(int x, int y, int z) { return m.get(BlockPos.asLong(x, y, z)); }
    }

    private static Scene build(int world) {
        Scene sc = new Scene();
        Grid g = new Grid();
        switch (world) {
            case 0 -> ubw(sc, g);
            case 1 -> army(sc, g);
            case 2 -> throne(sc, g);
            default -> hell(sc, g);
        }
        sc.main = compile(g);
        if (world == 0) sc.gear = compile(gearGrid());
        return sc;
    }

    private static VertexBuffer compile(Grid g) {
        BlockRenderDispatcher br = Minecraft.getInstance().getBlockRenderer();
        BufferBuilder bb = COMPILE;
        bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
        RandomSource rnd = RandomSource.create(42);
        PoseStack ps = new PoseStack();
        Direction[] dirs = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null};
        for (Map.Entry<Long, BlockState> e : g.m.entrySet()) {
            BlockState st = e.getValue();
            long key = e.getKey();
            int x = BlockPos.getX(key), y = BlockPos.getY(key), z = BlockPos.getZ(key);
            BakedModel model = br.getBlockModel(st);
            ps.pushPose();
            ps.translate(x, y, z);
            for (Direction d : dirs) {
                if (d != null && st.canOcclude()) {
                    BlockState nb = g.get(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ());
                    if (nb != null && nb.canOcclude()) continue; // 隠れた面は描かない
                }
                rnd.setSeed(42);
                for (BakedQuad q : model.getQuads(st, d, rnd)) {
                    float r = 1F, gg = 1F, b = 1F;
                    if (q.isTinted()) { r = 0.55F; gg = 0.78F; b = 0.35F; }
                    bb.putBulkData(ps.last(), q, r, gg, b, 0xF000F0, OverlayTexture.NO_OVERLAY);
                }
            }
            ps.popPose();
        }
        BufferBuilder.RenderedBuffer rb = bb.end();
        VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
        vb.bind();
        vb.upload(rb);
        VertexBuffer.unbind();
        return vb;
    }

    /** 地面を作る（表面と、段差で見える側面だけ） */
    private static void terrain(Grid g, int x0, int x1, int z0, int z1, int[][] h, BlockState top, BlockState under) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                int hh = h[x - x0][z - z0];
                int low = hh;
                if (x > x0) low = Math.min(low, h[x - 1 - x0][z - z0]);
                if (x < x1) low = Math.min(low, h[x + 1 - x0][z - z0]);
                if (z > z0) low = Math.min(low, h[x - x0][z - 1 - z0]);
                if (z < z1) low = Math.min(low, h[x - x0][z + 1 - z0]);
                for (int y = Math.min(low, hh - 1) - 1; y < hh; y++) g.set(x, y, z, y == hh - 1 ? top : under);
            }
        }
    }

    private static int[][] heights(int x0, int x1, int z0, int z1, java.util.function.IntBinaryOperator f) {
        int[][] h = new int[x1 - x0 + 1][z1 - z0 + 1];
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) h[x - x0][z - z0] = f.applyAsInt(x, z);
        return h;
    }

    private static void sphere(Grid g, double cx, double cy, double cz, double rx, double ry, double rz, BlockState s) {
        for (int x = (int) Math.floor(cx - rx); x <= cx + rx; x++)
            for (int y = (int) Math.floor(cy - ry); y <= cy + ry; y++)
                for (int z = (int) Math.floor(cz - rz); z <= cz + rz; z++) {
                    double dx = (x - cx) / rx, dy = (y - cy) / ry, dz = (z - cz) / rz;
                    if (dx * dx + dy * dy + dz * dz <= 1) g.set(x, y, z, s);
                }
    }

    // ---- 0: 歯車の浮かぶ剣の荒野（夕焼け）
    private static void ubw(Scene sc, Grid g) {
        sc.scale = 4F; sc.sky = new float[] {0.88F, 0.42F, 0.17F}; sc.fogStart = 140F; sc.fogEnd = 560F; sc.back = 30; sc.yOff = -40;
        int W = 50, D = 95;
        int[][] h = heights(-W, W, 0, D, (x, z) -> (int) Math.round(3 + 2.5 * Math.sin(x * 0.15) + 2 * Math.sin(z * 0.11 + 1) + 1.5 * Math.sin((x + z) * 0.07)));
        terrain(g, -W, W, 0, D, h, Blocks.RED_SAND.defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState());
        Random r = new Random(1);
        BlockState rod = Blocks.LIGHTNING_ROD.defaultBlockState();
        for (int i = 0; i < 700; i++) {
            int x = -W + r.nextInt(2 * W + 1), z = r.nextInt(D + 1);
            int y = h[x + W][z];
            int n = 1 + r.nextInt(2);
            for (int k = 0; k < n; k++) g.set(x, y + k, z, rod);
        }
        // 大きな剣が何本も突き立つ
        for (int i = 0; i < 14; i++) {
            int x = -W + 6 + r.nextInt(2 * W - 12), z = 10 + r.nextInt(D - 20);
            int y = h[x + W][z];
            int len = 8 + r.nextInt(8);
            for (int k = 0; k < len; k++) g.set(x, y + k, z, Blocks.IRON_BLOCK.defaultBlockState());
            for (int k = -2; k <= 2; k++) g.set(x + k, y + len, z, Blocks.GOLD_BLOCK.defaultBlockState());
            for (int k = 1; k <= 3; k++) g.set(x, y + len + k, z, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
            g.set(x, y + len + 4, z, Blocks.GOLD_BLOCK.defaultBlockState());
        }
        // 空の歯車
        float[][] gs = {{-30, 34, 40, 1.4F, 0.6F}, {-8, 48, 60, 2.0F, -0.4F}, {22, 36, 45, 1.2F, 0.8F}, {40, 56, 75, 1.7F, -0.5F},
                {5, 26, 30, 0.8F, 1.1F}, {-45, 58, 80, 1.5F, 0.45F}, {28, 70, 90, 2.4F, -0.3F}, {-20, 72, 95, 1.1F, 0.7F}};
        for (float[] gg : gs) sc.gears.add(gg);
    }

    private static Grid gearGrid() {
        Grid g = new Grid();
        BlockState body = Blocks.WAXED_EXPOSED_CUT_COPPER.defaultBlockState(), rim = Blocks.WAXED_COPPER_BLOCK.defaultBlockState(),
                hub = Blocks.WAXED_WEATHERED_COPPER.defaultBlockState();
        int R = 10;
        for (int x = -R - 2; x <= R + 2; x++) {
            for (int y = -R - 2; y <= R + 2; y++) {
                double d = Math.sqrt(x * x + y * y);
                double a = Math.atan2(y, x);
                boolean tooth = d > R && d <= R + 2 && Math.cos(a * 16) > 0.3;
                boolean ring = d > R - 2 && d <= R;
                boolean spoke = d < R - 2 && d > 2.5 && (Math.abs(Math.sin(a * 3)) < 0.28 / Math.max(1, d * 0.12));
                boolean center = d <= 2.5;
                if (tooth || ring) g.set(x, y, 0, rim);
                else if (spoke) g.set(x, y, 0, body);
                else if (center) { g.set(x, y, 0, hub); g.set(x, y, -1, hub); g.set(x, y, 1, hub); }
            }
        }
        return g;
    }

    // ---- 1: 砂漠を埋め尽くす軍勢（青空）
    private static void army(Scene sc, Grid g) {
        sc.scale = 2.5F; sc.sky = new float[] {0.52F, 0.72F, 1.0F}; sc.fogStart = 160F; sc.fogEnd = 620F; sc.back = 30; sc.yOff = -30;
        int W = 80, D = 130;
        int[][] h = heights(-W, W, 0, D, (x, z) -> (int) Math.round(2 + 1.6 * Math.sin(x * 0.09) + 2.2 * Math.sin(z * 0.07 + 0.5) + 1.2 * Math.sin((x - z) * 0.05)));
        terrain(g, -W, W, 0, D, h, Blocks.SAND.defaultBlockState(), Blocks.SANDSTONE.defaultBlockState());
        Random r = new Random(2);
        BlockState legs = Blocks.BROWN_WOOL.defaultBlockState(), head = Blocks.SMOOTH_SANDSTONE.defaultBlockState(),
                spear = Blocks.LIGHTNING_ROD.defaultBlockState(), fence = Blocks.OAK_FENCE.defaultBlockState(), flag = Blocks.RED_WOOL.defaultBlockState();
        BlockState[] torsos = {Blocks.IRON_BLOCK.defaultBlockState(), Blocks.RED_WOOL.defaultBlockState(), Blocks.YELLOW_TERRACOTTA.defaultBlockState()};
        int unit = 0;
        for (int z = 14; z <= D - 4; z += 3) {
            unit++;
            BlockState torso = torsos[(unit / 4) % torsos.length];
            for (int x = -W + 3; x <= W - 3; x += 2) {
                if (r.nextFloat() < 0.12F) continue;
                int xx = x + (r.nextFloat() < 0.3F ? 1 : 0);
                int y = h[xx + W][z];
                g.set(xx, y, z, legs);
                g.set(xx, y + 1, z, torso);
                g.set(xx, y + 2, z, head);
                if (r.nextFloat() < 0.6F) g.set(xx, y + 3, z, spear);
                if (r.nextInt(16) == 0) {
                    for (int k = 3; k <= 6; k++) g.set(xx + 1, y + k, z, fence);
                    g.set(xx + 2, y + 6, z, flag);
                    g.set(xx + 2, y + 5, z, flag);
                    g.set(xx + 3, y + 6, z, flag);
                }
            }
        }
        // 王（大きな騎馬の像）
        int y0 = h[W][8];
        for (int x = -2; x <= 2; x++) for (int z = 6; z <= 11; z++) for (int y = 0; y < 3; y++) g.set(x, y0 + y, z, Blocks.BROWN_TERRACOTTA.defaultBlockState());
        for (int y = 3; y < 7; y++) for (int x = -1; x <= 1; x++) g.set(x, y0 + y, 8, Blocks.GOLD_BLOCK.defaultBlockState());
        for (int k = 3; k <= 12; k++) g.set(2, y0 + k, 8, fence);
        for (int x = 3; x <= 6; x++) for (int y = 9; y <= 12; y++) g.set(x, y0 + y, 8, flag);
        // 太陽
        sphere(g, 40, 110, D + 40, 7, 7, 7, Blocks.GLOWSTONE.defaultBlockState());
    }

    // ---- 2: 雲の上の天空の玉座
    private static void throne(Scene sc, Grid g) {
        sc.scale = 3F; sc.sky = new float[] {1.0F, 0.93F, 0.74F}; sc.fogStart = 110F; sc.fogEnd = 480F; sc.back = 30; sc.yOff = -36;
        int W = 60, D = 110;
        int[][] h = heights(-W, W, 0, D, (x, z) -> (int) Math.round(1.5 + 1.5 * Math.sin(x * 0.21 + z * 0.13) + Math.sin(z * 0.27)));
        terrain(g, -W, W, 0, D, h, Blocks.SNOW_BLOCK.defaultBlockState(), Blocks.WHITE_WOOL.defaultBlockState());
        Random r = new Random(3);
        for (int i = 0; i < 40; i++) {
            double x = -W + r.nextDouble() * 2 * W, z = r.nextDouble() * D, y = 3 + r.nextDouble() * 4;
            if (Math.abs(x) < 14) continue;
            sphere(g, x, y, z, 3 + r.nextDouble() * 5, 1.5 + r.nextDouble() * 2, 3 + r.nextDouble() * 4, Blocks.WHITE_WOOL.defaultBlockState());
        }
        for (int i = 0; i < 25; i++) {
            double x = -W + r.nextDouble() * 2 * W, z = 20 + r.nextDouble() * D, y = 30 + r.nextDouble() * 40;
            sphere(g, x, y, z, 4 + r.nextDouble() * 7, 1.5 + r.nextDouble() * 2, 3 + r.nextDouble() * 4, Blocks.WHITE_WOOL.defaultBlockState());
        }
        // 白い道と、両側に並ぶ柱
        for (int x = -7; x <= 7; x++) for (int z = 4; z <= 74; z++) g.set(x, 3, z, Blocks.SMOOTH_QUARTZ.defaultBlockState());
        for (int z = 8; z <= 70; z += 8) {
            for (int s = -1; s <= 1; s += 2) {
                int x = s * 10;
                for (int y = 4; y < 18; y++) g.set(x, y, z, Blocks.QUARTZ_PILLAR.defaultBlockState());
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    g.set(x + dx, 18, z + dz, Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState());
                    g.set(x + dx, 3, z + dz, Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState());
                }
                g.set(x, 19, z, Blocks.GLOWSTONE.defaultBlockState());
            }
        }
        // 金の階段と玉座
        for (int k = 0; k < 12; k++) for (int x = -6; x <= 6; x++) for (int y = 3; y <= 3 + k; y++) g.set(x, y, 75 + k, Blocks.GOLD_BLOCK.defaultBlockState());
        for (int x = -9; x <= 9; x++) for (int z = 87; z <= 97; z++) for (int y = 3; y <= 15; y++) g.set(x, y, z, Blocks.QUARTZ_BLOCK.defaultBlockState());
        for (int x = -3; x <= 3; x++) for (int z = 90; z <= 92; z++) { g.set(x, 16, z, Blocks.GOLD_BLOCK.defaultBlockState()); g.set(x, 17, z, Blocks.RED_WOOL.defaultBlockState()); }
        for (int x = -3; x <= 3; x++) for (int y = 16; y <= 27; y++) g.set(x, y, 93, Blocks.GOLD_BLOCK.defaultBlockState());
        for (int y = 16; y <= 19; y++) { g.set(-4, y, 91, Blocks.GOLD_BLOCK.defaultBlockState()); g.set(4, y, 91, Blocks.GOLD_BLOCK.defaultBlockState()); }
        for (int x = -2; x <= 2; x++) g.set(x, 28, 93, Blocks.GLOWSTONE.defaultBlockState());
        g.set(0, 29, 93, Blocks.GLOWSTONE.defaultBlockState());
        // 玉座の後ろの光輪
        for (int i = 0; i < 160; i++) {
            double a = i / 160.0 * Math.PI * 2;
            for (double rr = 14; rr <= 15.5; rr += 0.8) g.set((int) Math.round(Math.cos(a) * rr), 24 + (int) Math.round(Math.sin(a) * rr), 99, Blocks.GLOWSTONE.defaultBlockState());
        }
    }

    // ---- 3: 地獄
    private static void hell(Scene sc, Grid g) {
        sc.scale = 3F; sc.sky = new float[] {0.28F, 0.04F, 0.02F}; sc.fogStart = 70F; sc.fogEnd = 420F; sc.back = 30; sc.yOff = -36;
        int W = 60, D = 110;
        int[][] h = heights(-W, W, 0, D, (x, z) -> (int) Math.round(4 + 3 * Math.sin(x * 0.13 + 0.7) * Math.cos(z * 0.09) + 2.5 * Math.sin((x + 2 * z) * 0.05) + Math.sin(x * 0.5) * 0.8));
        Random r = new Random(4);
        for (int x = -W; x <= W; x++) {
            for (int z = 0; z <= D; z++) {
                int hh = h[x + W][z];
                if (hh < 3) h[x + W][z] = 3; // 溶岩の湖
            }
        }
        terrain(g, -W, W, 0, D, h, Blocks.NETHERRACK.defaultBlockState(), Blocks.NETHERRACK.defaultBlockState());
        int[][] raw = heights(-W, W, 0, D, (x, z) -> (int) Math.round(4 + 3 * Math.sin(x * 0.13 + 0.7) * Math.cos(z * 0.09) + 2.5 * Math.sin((x + 2 * z) * 0.05) + Math.sin(x * 0.5) * 0.8));
        for (int x = -W; x <= W; x++) for (int z = 0; z <= D; z++) {
            if (raw[x + W][z] < 3) g.set(x, 2, z, (x * 7 + z * 13) % 11 == 0 ? Blocks.SHROOMLIGHT.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState());
        }
        // 火
        BlockState fire = Blocks.FIRE.defaultBlockState();
        for (int i = 0; i < 260; i++) {
            int x = -W + r.nextInt(2 * W + 1), z = r.nextInt(D + 1);
            if (raw[x + W][z] < 3) continue;
            g.set(x, h[x + W][z], z, fire);
        }
        // 玄武岩の柱
        for (int i = 0; i < 40; i++) {
            int x = -W + r.nextInt(2 * W + 1), z = 8 + r.nextInt(D - 8);
            int y = h[x + W][z];
            int len = 8 + r.nextInt(22);
            int rad = r.nextInt(2);
            for (int dx = -rad; dx <= rad; dx++) for (int dz = -rad; dz <= rad; dz++)
                for (int k = 0; k < len - Math.abs(dx) * 3; k++) g.set(x + dx, y + k, z + dz, Blocks.BASALT.defaultBlockState());
        }
        // 枯れた深紅の木
        for (int i = 0; i < 30; i++) {
            int x = -W + r.nextInt(2 * W + 1), z = 5 + r.nextInt(D - 5);
            int y = h[x + W][z];
            if (raw[x + W][z] < 3) continue;
            int len = 5 + r.nextInt(5);
            for (int k = 0; k < len; k++) g.set(x, y + k, z, Blocks.CRIMSON_STEM.defaultBlockState());
            for (int k = 1; k <= 3; k++) { g.set(x + k, y + len - 1 + k / 2, z, Blocks.CRIMSON_STEM.defaultBlockState()); g.set(x, y + len - 2 + k / 2, z - k, Blocks.CRIMSON_STEM.defaultBlockState()); }
        }
        // 空から垂れ下がる鎖
        BlockState chain = Blocks.CHAIN.defaultBlockState();
        for (int i = 0; i < 70; i++) {
            int x = -W + r.nextInt(2 * W + 1), z = 10 + r.nextInt(D - 10);
            int bot = 18 + r.nextInt(25);
            for (int y = bot; y < 75; y++) g.set(x, y, z, chain);
            if (r.nextBoolean()) g.set(x, bot - 1, z, Blocks.SOUL_LANTERN.defaultBlockState());
        }
    }

    // ------------------------------------------------------------------ 描画

    /**
     * 向こうの世界を別の画面に描き、裂け目の形（strip）にだけ貼り付ける。
     * strip: カメラから見た位置の頂点を POSITION_COLOR の四角で並べたもの（アルファで縁を薄く）
     */
    public static void render(PoseStack ps, Vec3 cam, ShinkokuPlan plan, float t, int world, BufferBuilder.RenderedBuffer strip) {
        Scene sc = SCENES[world];
        if (sc == null || PORTAL_SHADER == null) {
            prepare(world);
            sc = SCENES[world];
            if (sc == null || PORTAL_SHADER == null) {
                strip.release();
                return;
            }
        }
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        if (portal == null || portal.width != main.width || portal.height != main.height) {
            if (portal != null) portal.destroyBuffers();
            portal = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        }
        // 1. 向こうの世界を描く
        portal.setClearColor(sc.sky[0], sc.sky[1], sc.sky[2], 1F);
        portal.clear(Minecraft.ON_OSX);
        portal.bindWrite(true);
        float fs = RenderSystem.getShaderFogStart(), fe = RenderSystem.getShaderFogEnd();
        float[] fc = RenderSystem.getShaderFogColor().clone();
        FogShape shape = RenderSystem.getShaderFogShape();
        RenderSystem.setShaderFogStart(sc.fogStart);
        RenderSystem.setShaderFogEnd(sc.fogEnd);
        RenderSystem.setShaderFogColor(sc.sky[0], sc.sky[1], sc.sky[2], 1F);
        RenderSystem.setShaderFogShape(FogShape.SPHERE);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);

        Vec3 mid = plan.riftMid();
        Vec3 origin = new Vec3(mid.x, plan.center.y + sc.yOff, mid.z).add(plan.fwd.scale(sc.back));
        Matrix4f base = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(ps.last().pose())
                .translate((float) (origin.x - cam.x), (float) (origin.y - cam.y), (float) (origin.z - cam.z))
                .rotate(Axis.YP.rotationDegrees(-plan.yaw))
                .scale(sc.scale);
        Matrix4f proj = RenderSystem.getProjectionMatrix();
        RenderType rt = RenderType.entityCutout(InventoryMenu.BLOCK_ATLAS);
        rt.setupRenderState();
        ShaderInstance sh = RenderSystem.getShader();
        if (sh != null) {
            sc.main.bind();
            sc.main.drawWithShader(base, proj, sh);
            if (sc.gear != null) {
                sc.gear.bind();
                for (float[] gg : sc.gears) {
                    Matrix4f m = new Matrix4f(base).translate(gg[0], gg[1], gg[2]).scale(gg[3])
                            .rotate(Axis.ZP.rotationDegrees(t * gg[4] * 2F));
                    sc.gear.drawWithShader(m, proj, sh);
                }
            }
            VertexBuffer.unbind();
        }
        rt.clearRenderState();
        RenderSystem.setShaderFogStart(fs);
        RenderSystem.setShaderFogEnd(fe);
        RenderSystem.setShaderFogColor(fc[0], fc[1], fc[2], fc[3]);
        RenderSystem.setShaderFogShape(shape);

        // 2. 裂け目の形に貼る（手前の地形には隠れる）
        main.bindWrite(true);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> PORTAL_SHADER);
        RenderSystem.setShaderTexture(0, portal.getColorTextureId());
        BufferUploader.drawWithShader(strip);
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    /** 裂け目の形の四角を並べる入れ物（POSITION_COLOR） */
    /** ネイティブのメモリを使うので、使い回す（毎フレーム作ると漏れる） */
    private static final BufferBuilder COMPILE = new BufferBuilder(1 << 20), STRIP = new BufferBuilder(16384);

    public static BufferBuilder beginStrip() {
        BufferBuilder b = STRIP;
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        return b;
    }

    @SuppressWarnings("unused")
    private static float clamp01(float v) {
        return Mth.clamp(v, 0F, 1F);
    }
}
