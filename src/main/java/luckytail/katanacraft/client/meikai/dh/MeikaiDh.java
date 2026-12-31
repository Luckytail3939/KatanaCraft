package luckytail.katanacraft.client.meikai.dh;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.rendering.EDhApiBlockMaterial;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiCustomRenderRegister;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiRenderableBoxGroup;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.objects.math.DhApiVec3d;
import com.seibel.distanthorizons.api.objects.render.DhApiRenderableBox;
import com.seibel.distanthorizons.api.objects.render.DhApiRenderableBoxGroupShading;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.meikai.MeikaiLayout;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * Distant Horizons が入っている時だけ使う: 冥界第一層の、遠くの雲海と天井の霧。
 *
 * ふつうの描画（模様つきの雲の層）は、Distant Horizons の遠くの地形の奥行きを知らないので、
 * 遠くの地形の上に重なって「地形が透けて雲海が見える」。そこで描画距離より外の雲は、
 * Distant Horizons 自身の仕組み（雲と同じ「箱のまとまり」）で描いてもらう。地形にちゃんと隠れる。
 * 雲は 256 ブロック四方の区画ごとにまとめ、描画距離の内側の区画は消す（内側はふつうの雲の層が描く）。
 *
 * このクラスは Distant Horizons が入っている時だけ読み込まれる（MeikaiSky から呼ぶ）。
 */
public final class MeikaiDh {
    private MeikaiDh() {}

    private static final int TILE = 256, CELL = 32;
    private static IDhApiLevelWrapper registeredFor;
    private static final List<Tile> TILES = new ArrayList<>();

    private record Tile(IDhApiRenderableBoxGroup g, double cx, double cz) {}

    /** クライアントの毎 tick（冥界にいる時）。nearReach: ふつうの雲の層が描く距離 */
    public static void tick(Vec3 cam, double nearReach) {
        try {
            if (DhApi.Delayed.worldProxy == null || DhApi.Delayed.customRenderObjectFactory == null) return;
            if (!DhApi.Delayed.worldProxy.worldLoaded()) return;
            IDhApiLevelWrapper w = find();
            if (w == null) return;
            if (w != registeredFor) {
                TILES.clear();
                build(w.getRenderRegister());
                registeredFor = w;
            }
            for (Tile t : TILES) {
                double dx = t.cx - cam.x, dz = t.cz - cam.z;
                boolean far = Math.sqrt(dx * dx + dz * dz) > nearReach;
                if (t.g.isActive() != far) t.g.setActive(far);
            }
        } catch (Throwable e) {
            // Distant Horizons の版が違うなど: 以後は使わない
            Katanacraft.LOGGER.warn("[KatanaCraft] Distant Horizons clouds disabled: {}", e.toString());
            disabled = true;
        }
    }

    public static boolean disabled;

    private static IDhApiLevelWrapper find() {
        for (IDhApiLevelWrapper w : DhApi.Delayed.worldProxy.getAllLoadedLevelWrappers()) {
            String n = w.getDimensionName();
            // 第一層だけ（"katanacraft:meikai_sea" などの別の層には出さない）
            if (n != null && (n.equals("katanacraft:meikai") || n.endsWith("katanacraft:meikai") || n.endsWith("katanacraft/meikai"))) return w;
        }
        return null;
    }

    private static void build(IDhApiCustomRenderRegister reg) {
        double ext = MeikaiLayout.R_HOLE + 400;
        int n0 = (int) Math.floor(-ext / TILE), n1 = (int) Math.ceil(ext / TILE);
        // 天井の霧: 2 枚（切れ間から月）。雲海は雲のブロックなので、Distant Horizons がそのまま描く
        Color ceil = new Color(205, 205, 222, 175), ceil2 = new Color(188, 188, 208, 150);
        int made = 0;
        for (int tx = n0; tx < n1; tx++) {
            for (int tz = n0; tz < n1; tz++) {
                List<DhApiRenderableBox> boxes = new ArrayList<>();
                int x0 = tx * TILE, z0 = tz * TILE;
                int[] cl = MeikaiLayout.CEIL_LAYERS;
                layer(boxes, x0, z0, cl[1], 5, 0.50, 37, ceil, true);
                layer(boxes, x0, z0, cl[3] - 4, 6, 0.48, 51, ceil2, true);
                if (boxes.isEmpty()) continue;
                IDhApiRenderableBoxGroup g = DhApi.Delayed.customRenderObjectFactory.createAbsolutePositionedGroup(
                        Katanacraft.MODID + ":meikai_clouds_" + tx + "_" + tz, boxes);
                g.setSkyLight(15);
                g.setBlockLight(15);
                g.setSsaoEnabled(false);
                g.setShading(DhApiRenderableBoxGroupShading.getUnshaded());
                g.setActive(false);
                reg.add(g);
                TILES.add(new Tile(g, x0 + TILE / 2.0, z0 + TILE / 2.0));
                made++;
            }
        }
        Katanacraft.LOGGER.info("[KatanaCraft] Distant Horizons clouds: {} tiles", made);
    }

    /**
     * 区画の中の 1 枚の雲の層。雲のある升目を横につなげて、長い箱にまとめる。
     * ceiling: 天井の霧（大穴の上の開いた所）か、雲海（大穴の上だけ）か
     */
    private static void layer(List<DhApiRenderableBox> out, int x0, int z0, int y, int h, double thr, int salt, Color c, boolean ceiling) {
        for (int z = z0; z < z0 + TILE; z += CELL) {
            // 「まだ始まっていない」の印（座標はマイナスにもなるので -1 は使えない）
            int run = Integer.MIN_VALUE;
            for (int x = x0; x <= x0 + TILE; x += CELL) {
                boolean on = false;
                if (x < x0 + TILE) {
                    double mx = x + CELL / 2.0, mz = z + CELL / 2.0;
                    double r = Math.sqrt(mx * mx + mz * mz), rh = MeikaiLayout.holeRadius(Math.atan2(mz, mx));
                    boolean inside = ceiling ? r < rh + 200 : r < rh + 40;
                    on = inside && noise(mx, mz, salt) > thr;
                }
                if (on && run == Integer.MIN_VALUE) run = x;
                if (!on && run != Integer.MIN_VALUE) {
                    out.add(new DhApiRenderableBox(new DhApiVec3d(run, y, z), new DhApiVec3d(x, y + h, z + CELL), c, EDhApiBlockMaterial.UNKNOWN));
                    run = Integer.MIN_VALUE;
                }
            }
        }
    }

    /** なめらかな値ノイズ（0..1）。大きな雲のかたまりと、小さなちぎれ */
    private static double noise(double x, double z, int salt) {
        return 0.65 * vn(x / 300, z / 300, salt) + 0.35 * vn(x / 90, z / 90, salt + 7);
    }

    private static double vn(double x, double z, int salt) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = x - ix, fz = z - iz;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = h(ix, iz, salt), b = h(ix + 1, iz, salt), c = h(ix, iz + 1, salt), d = h(ix + 1, iz + 1, salt);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fz;
    }

    private static double h(int x, int z, int salt) {
        long v = x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L;
        v ^= v >>> 31;
        v *= 0xBF58476D1CE4E5B9L;
        v ^= v >>> 29;
        return (v >>> 11) * 0x1.0p-53;
    }
}
