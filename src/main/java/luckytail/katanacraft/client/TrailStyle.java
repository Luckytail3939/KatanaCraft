package luckytail.katanacraft.client;

import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.item.MeishiItem;
import luckytail.katanacraft.item.UchigatanaItem;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemStack;

/**
 * 刀ごとの軌跡の色。
 *  紫電: 紫の光（加算）／打刀: 灰色の光（加算）／冥糸: 黒い墨のような軌跡（半透明で重ねる。加算では黒は出ない）
 */
public record TrailStyle(float[] core, float[] glow, boolean dark) {
    public static final TrailStyle SHIDEN = new TrailStyle(new float[] {0.92F, 0.86F, 1.0F}, new float[] {0.62F, 0.36F, 1.0F}, false);
    public static final TrailStyle UCHIGATANA = new TrailStyle(new float[] {0.82F, 0.82F, 0.86F}, new float[] {0.42F, 0.42F, 0.47F}, false);
    public static final TrailStyle MEISHI = new TrailStyle(new float[] {0.02F, 0.01F, 0.03F}, new float[] {0.10F, 0.04F, 0.14F}, true);

    public static TrailStyle of(ItemStack stack) {
        if (stack.getItem() instanceof MeishiItem) return MEISHI;
        if (stack.getItem() instanceof UchigatanaItem) return UCHIGATANA;
        return SHIDEN;
    }

    /** 描くときの種類（黒は半透明、光は加算。どちらも奥行きは書かない） */
    public RenderType renderType() {
        return dark ? FxTypes.DARK : FxTypes.GLOW;
    }

    /** 黒い軌跡は少し濃くしないと見えにくい */
    public float alphaScale() {
        return dark ? 1.15F : 1F;
    }
}
