package luckytail.katanacraft.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/**
 * 鋼・刀身が持つ「中身」のデータ（NBT "Steel"）。工程が進むたびに値が増えていき、段階5で刀の性能になる。
 *
 *  Carbon      炭素量（0.01% 単位。65 = 0.65%）… 玉鋼・皮鉄・心鉄
 *  Impurity    不純物（0〜100。少ないほど良い）
 *  Folds       折り返した回数（層の数 = 2^Folds）
 *  Shiden      紫電の素材か
 *  EdgeCarbon  刃（皮鉄）の炭素量 / CoreCarbon 芯（心鉄）の炭素量 … 甲伏せ以降
 *  Forge       鍛えの出来（0〜100）… 叩きの評価の積み重ね
 *  Shape       素延べ・火造りの出来（0〜100）
 *  Clay        土置きの土の量（0〜100%）/ EdgeClay 刃先に乗った土（0〜100%）
 *  Hardness    焼き入れで付いた刃の硬さ（0〜100）/ Cracked 焼き入れで刃切れが出た
 *  Polish      荒研ぎの出来（0〜100）/ OverGround 研ぎすぎた割合（0〜100%）
 */
public final class SteelData {
    private SteelData() {}

    public static final String TAG = "Steel";

    public static CompoundTag get(ItemStack stack) {
        CompoundTag root = stack.getTag();
        return root != null && root.contains(TAG) ? root.getCompound(TAG) : new CompoundTag();
    }

    public static CompoundTag getOrCreate(ItemStack stack) {
        CompoundTag root = stack.getOrCreateTag();
        if (!root.contains(TAG)) root.put(TAG, new CompoundTag());
        return root.getCompound(TAG);
    }

    public static boolean has(ItemStack stack, String key) {
        return get(stack).contains(key);
    }

    public static int getInt(ItemStack stack, String key, int fallback) {
        CompoundTag t = get(stack);
        return t.contains(key) ? t.getInt(key) : fallback;
    }

    /** 冥糸の素材か（冥蜘蛛の糸を混ぜた玉鋼から） */
    public static boolean isMeishi(ItemStack stack) {
        return get(stack).getBoolean("Meishi");
    }

    /** 鎖蛇の素材か（ヒュドラの牙を混ぜた玉鋼から） */
    public static boolean isKusari(ItemStack stack) {
        return get(stack).getBoolean("Kusari");
    }

    /** 前の鎖蛇の鱗・毒袋・鎖が残っているか（折れた鎖蛇を打ち直した刀身は、組む時に新しいものが要らない） */
    public static boolean keepsFittings(ItemStack stack) {
        return get(stack).getBoolean("KusariFit");
    }

    public static boolean isShiden(ItemStack stack) {
        return get(stack).getBoolean("Shiden");
    }

    /** 前の工程のデータを丸ごと引き継ぐ */
    public static void copy(ItemStack from, ItemStack to) {
        getOrCreate(to).merge(get(from).copy());
    }

    /** 炭素量の表示 "0.65%" */
    public static String carbonText(int carbon) {
        return String.format("%d.%02d%%", carbon / 100, Math.abs(carbon % 100));
    }
}
