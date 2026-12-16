package luckytail.katanacraft.meikai;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * 冥界第一層の「中心からどのあたりか」（バイオームを選ぶのに使う。ノイズルーターの continents に入れる）。
 * <ul>
 *   <li>-1.6: 浮かぶ貯水池のあたり（半径 300 まで）</li>
 *   <li>-1 〜 -0.06: 大穴の上（雲海）</li>
 *   <li>-0.05 〜 1: 穴の縁 → リング → 外壁（外ほど大きい）</li>
 * </ul>
 */
public final class MeikaiRing implements DensityFunction.SimpleFunction {
    public static final MeikaiRing INSTANCE = new MeikaiRing();
    public static final KeyDispatchDataCodec<MeikaiRing> CODEC = KeyDispatchDataCodec.of(MapCodec.unit(INSTANCE));

    private MeikaiRing() {}

    @Override
    public double compute(FunctionContext ctx) {
        double x = ctx.blockX(), z = ctx.blockZ();
        double r = Math.sqrt(x * x + z * z);
        if (r < 300) return -1.6;
        double rh = MeikaiLayout.holeRadius(Math.atan2(z, x));
        if (r < rh) return -1.0 + 0.94 * (r / rh);
        double c = (r - rh) / (MeikaiLayout.R_END - rh);
        return Math.min(1.0, -0.05 + c * 1.05);
    }

    @Override
    public double minValue() {
        return -1.6;
    }

    @Override
    public double maxValue() {
        return 1.0;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
