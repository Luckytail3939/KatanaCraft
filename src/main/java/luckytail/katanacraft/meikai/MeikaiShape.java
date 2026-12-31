package luckytail.katanacraft.meikai;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import luckytail.katanacraft.Katanacraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * 冥界第一層の形（ワールドの中心 0,0 を軸にした、ドームの中の世界）。
 * <pre>
 *  ─────── 天井（ドームの屋根）──────┐            ┌──────── 天井 ───────
 *   断崖・森・滝の陸（リング）        │   大穴     │        陸（リング）
 *                         縁の崖 →   │  (半径    │  ← 縁の崖
 *    外壁の斜面 ↗                    │  約3000)  │                ↖ 外壁の斜面
 *                                    │ 浮かぶ貯水池│
 *  ～～～～～～～～～～～～～～～～～～～ 雲海（霧）～～～～～～～～～～～～～～～～～～～
 * </pre>
 * <ul>
 *   <li>大穴: 中心から半径およそ3000（縁は波打つ）。底は雲海で、地面はない。</li>
 *   <li>リング: 半径 3000〜5300 の陸。高低差が大きく、段々の断崖が続く（地形は JSON の terrain）。</li>
 *   <li>外壁: 半径 5300 から外は、斜面がせり上がって天井とつながる。6000 より外は岩の中。</li>
 *   <li>天井: リングの上を覆う。外ほど低い（ドームの形）。大穴の上は開いていて、月が見える。下面はつらら状。</li>
 *   <li>浮かぶ貯水池: 大穴の中心、雲海の少し上。お椀の形の岩に水がたまり、真ん中に陸地。上には滝を落とす浮き岩。</li>
 * </ul>
 * 数値は {@link MeikaiLayout} にまとめてある。
 */
public record MeikaiShape(DensityFunction terrain) implements DensityFunction {
    public static final MapCodec<MeikaiShape> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            DensityFunction.HOLDER_HELPER_CODEC.fieldOf("terrain").forGetter(MeikaiShape::terrain)
    ).apply(i, MeikaiShape::new));
    public static final KeyDispatchDataCodec<MeikaiShape> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

    public static final DeferredRegister<Codec<? extends DensityFunction>> TYPES =
            DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, Katanacraft.MODID);
    public static final RegistryObject<Codec<? extends DensityFunction>> SHAPE = TYPES.register("meikai_shape", () -> CODEC.codec());
    public static final RegistryObject<Codec<? extends DensityFunction>> RING = TYPES.register("meikai_ring", () -> MeikaiRing.CODEC.codec());
    /** 冥界第二層（冥海） */
    public static final RegistryObject<Codec<? extends DensityFunction>> SEA_SHAPE = TYPES.register("meikai_sea_shape",
            () -> luckytail.katanacraft.meikai.sea.MeikaiSeaShape.CODEC.codec());
    public static final RegistryObject<Codec<? extends DensityFunction>> SEA_REGION = TYPES.register("meikai_sea_region",
            () -> luckytail.katanacraft.meikai.sea.MeikaiSeaShape.Region.CODEC.codec());

    @Override
    public double compute(FunctionContext ctx) {
        double x = ctx.blockX(), y = ctx.blockY(), z = ctx.blockZ();
        double r = Math.sqrt(x * x + z * z);
        double ang = Math.atan2(z, x);

        // 浮かぶ貯水池
        if (r < MeikaiLayout.RES_OUTER + 4) return MeikaiLayout.reservoir(r, y, ang, x, z);
        // 大穴（底まで空）
        double rh = MeikaiLayout.holeRadius(ang);
        if (r < rh) return MeikaiLayout.floatingRocks(x, y, z, r, rh);

        double d = terrain.compute(ctx);
        // 縁: 穴に近いほど少し低く、崖の手前に段を作る
        double edge = r - rh;
        if (edge < 140) d -= 0.22 * (1 - edge / 140);
        // 大穴の壁の巣穴（フレースヴェルグのすみか）
        if (edge < 40) {
            double nc = MeikaiLayout.nestCarve(x, y, z, r, ang, edge);
            if (nc > 0) d = Math.min(d, -nc * 1.5 - 0.05);
        }
        // 外壁: せり上がる斜面
        double rw = MeikaiLayout.wallRadius(ang);
        if (r > rw) {
            double k = (r - rw) / 230.0;
            d += k * k * 0.9;
        }
        // 天井
        double ce = MeikaiLayout.ceilingY(r, rh, ang, x, z);
        d = Math.max(d, (y - ce) / 6.0);
        // ワールドの外の縁はすべて岩
        if (r > MeikaiLayout.R_END) d = Math.max(d, (r - MeikaiLayout.R_END) / 8.0);
        return d;
    }

    @Override
    public void fillArray(double[] arr, ContextProvider ctx) {
        ctx.fillAllDirectly(arr, this);
    }

    @Override
    public DensityFunction mapAll(Visitor v) {
        return v.apply(new MeikaiShape(terrain.mapAll(v)));
    }

    @Override
    public double minValue() {
        return -64;
    }

    @Override
    public double maxValue() {
        return 64;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
