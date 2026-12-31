package luckytail.katanacraft.meikai.sea;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * 冥海（第二層）の地形の密度。列ごとの高さ（{@link MeikaiSeaLayout#column}）より下が岩。
 * 海の水はノイズ設定の sea_level（{@link MeikaiSeaLayout#SEA_Y}）で自動で満たされ、
 * 小皿の水と滝は {@link MeikaiSeaWatersFeature} が置く。
 */
public final class MeikaiSeaShape implements DensityFunction.SimpleFunction {
    public static final MeikaiSeaShape INSTANCE = new MeikaiSeaShape();
    public static final KeyDispatchDataCodec<MeikaiSeaShape> CODEC = KeyDispatchDataCodec.of(MapCodec.unit(INSTANCE));

    private MeikaiSeaShape() {}

    @Override
    public double compute(FunctionContext ctx) {
        int y = ctx.blockY();
        MeikaiSeaLayout.Column c = MeikaiSeaLayout.column(ctx.blockX(), ctx.blockZ());
        if (c.solid(y)) {
            // 山の崖だけ、少しえぐれた形に
            if (c.region == 2 && y > c.ground - 12) {
                double n = MeikaiSeaLayout.vnoise(ctx.blockX() / 11.0 + y / 23.0, ctx.blockZ() / 11.0 - y / 17.0, 31) - 0.5;
                if ((c.ground + 0.5 - y) / 4.0 + n * 0.9 <= 0) return -1;
            }
            return 1;
        }
        return -1;
    }

    @Override
    public double minValue() {
        return -8;
    }

    @Override
    public double maxValue() {
        return 8;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }

    /** バイオームを選ぶための「どこか」: -1 海 / -0.3 小皿 / 0.4 山 / 1.2 門の谷 */
    public static final class Region implements DensityFunction.SimpleFunction {
        public static final Region INSTANCE = new Region();
        public static final KeyDispatchDataCodec<Region> CODEC = KeyDispatchDataCodec.of(MapCodec.unit(INSTANCE));

        private Region() {}

        @Override
        public double compute(FunctionContext ctx) {
            MeikaiSeaLayout.Column c = MeikaiSeaLayout.column(ctx.blockX(), ctx.blockZ());
            return switch (c.region) {
                case 1 -> -0.3;
                case 2 -> 0.4;
                case 3 -> 1.2;
                default -> -1.0;
            };
        }

        @Override
        public double minValue() {
            return -1;
        }

        @Override
        public double maxValue() {
            return 1.2;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            return CODEC;
        }
    }
}
