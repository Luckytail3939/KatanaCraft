package luckytail.katanacraft.item;

import luckytail.katanacraft.forge.Smithing;
import luckytail.katanacraft.soul.KatanaSoul;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * 完成した刀の性能（NBT "Katana"）。作業台で 研ぎ上げた刀身＋鍔＋柄＋鞘 を組み付けた時に、
 * 刀身に積み重ねてきた値（SteelData）から一度だけ計算して保存する。
 *
 *  攻撃力 … 刃の硬さ・皮鉄の炭素・不純物・鍛え（叩き）の出来で決まる。
 *            土を置きすぎ（軟らかい）・研ぎ減りで下がる
 *  耐久   … 心鉄の炭素（粘り）・心鉄の折り返し回数・不純物・鍔の出来で決まる。
 *            土が少なすぎ／硬すぎ（脆い）で下がり、刃切れがあると半分
 *  切れ味 … 研ぎ上がり・研ぎのムラ・皮鉄の折り返し（地肌）・刃の硬さで決まる。
 *            攻撃のたびに最大 +25% のダメージになる
 *
 * 組み付けていない刀（クリエイティブで出したもの等）はこのデータを持たず、普通の剣と同じ値になる。
 */
public final class KatanaStats {
    private KatanaStats() {}

    public static final String TAG = "Katana";

    /** 刀ごとの基本値（ここから出来で上下する） */
    public record Base(float attack, int durability) {}

    public static final Base UCHIGATANA = new Base(7.0F, 1000);
    public static final Base SHIDEN = new Base(8.5F, 1500);
    public static final Base MEISHI = new Base(8.0F, 1300);
    public static final Base KUSARIHEBI = new Base(8.0F, 1400);

    public static boolean has(ItemStack stack) {
        return stack.getTag() != null && stack.getTag().contains(TAG);
    }

    public static CompoundTag get(ItemStack stack) {
        return has(stack) ? stack.getTag().getCompound(TAG) : new CompoundTag();
    }

    public static float attack(ItemStack stack) { return get(stack).getFloat("Attack"); }
    public static int durability(ItemStack stack) { return get(stack).getInt("Durability"); }
    public static int sharpness(ItemStack stack) { return get(stack).getInt("Sharpness"); }

    /** 切れ味によるダメージ倍率（切れ味100で1.25倍） */
    public static float sharpnessMultiplier(ItemStack stack) {
        return has(stack) ? 1F + sharpness(stack) / 100F * 0.25F : 1F;
    }

    /** 組み付けた時に性能を計算して out に書き込む */
    public static void compute(ItemStack out, ItemStack blade, ItemStack tsuba, Base base) {
        CompoundTag s = SteelData.get(blade);
        int hardness = s.contains("Hardness") ? s.getInt("Hardness") : 70;
        int edgeC = s.contains("EdgeCarbon") ? s.getInt("EdgeCarbon") : 65;
        int coreC = s.contains("CoreCarbon") ? s.getInt("CoreCarbon") : 28;
        int impurity = s.getInt("Impurity");
        int folds = s.getInt("Folds"), coreFolds = s.getInt("CoreFolds");
        int forge = s.contains("Forge") ? s.getInt("Forge") : 50;
        int shape = s.contains("Shape") ? s.getInt("Shape") : 50;
        int clay = s.contains("Clay") ? s.getInt("Clay") : 55;
        int finish = s.getInt("Finish"), finishEven = s.getInt("FinishEven"), wear = s.getInt("Wear");
        boolean cracked = s.getBoolean("Cracked");
        int tsubaQ = ForgedPartItem.getQuality(tsuba);

        // ---- 攻撃力 ----
        float hardF = Smithing.bandScore(hardness, 60, 80, 40);
        float edgeF = Smithing.bandScore(edgeC, 55, 75, 40);
        float atk = base.attack() * (0.75F + 0.15F * hardF + 0.10F * edgeF);
        atk *= 1F - Math.max(0, clay - 65) * 0.006F;              // 土の置きすぎ: 軟らかい
        atk *= 1F - impurity * 0.0015F;                           // 不純物
        atk *= 1F + ((forge + shape) / 2F - 50F) * 0.002F;        // 鍛え・火造りの出来（±10%）
        atk *= 1F - Smithing.attackLoss(wear) / 100F;             // 研ぎ減り
        atk = Mth.clamp(atk, base.attack() * 0.5F, base.attack() * 1.3F);

        // ---- 耐久 ----
        float coreF = Smithing.bandScore(coreC, 15, 35, 30);
        float coreFoldF = Smithing.bandScore(coreFolds, 3, 8, 5);
        float dur = base.durability() * (0.6F + 0.25F * coreF + 0.15F * coreFoldF);
        dur *= 1F - Math.max(0, 45 - clay) * 0.01F;               // 土が少なすぎ: 脆い
        dur *= 1F - Math.max(0, hardness - 85) * 0.02F;           // 硬すぎ: 脆い
        dur *= 1F - impurity * 0.004F;
        dur *= 1F + (tsubaQ - 50) * 0.003F;                       // 鍔の出来（±15%）
        if (cracked) dur *= 0.5F;                                 // 刃切れ
        int durability = Mth.clamp(Math.round(dur), 150, Math.round(base.durability() * 1.4F));

        // ---- 切れ味 ----
        float sharp = 40F * finish / 100F + 20F * finishEven / 100F
                + 20F * Smithing.bandScore(folds, 10, 15, 6)
                + 20F * Smithing.bandScore(hardness, 65, 85, 30);
        int sharpness = Mth.clamp(Math.round(sharp), 0, 100);

        CompoundTag k = new CompoundTag();
        k.putFloat("Attack", Math.round(atk * 10F) / 10F);
        k.putInt("Durability", durability);
        k.putInt("Sharpness", sharpness);
        k.putInt("Quality", Math.round(0.85F * ForgedPartItem.getQuality(blade) + 0.15F * tsubaQ));
        if (cracked) k.putBoolean("Cracked", true);
        k.putInt("AttackLoss", Smithing.attackLoss(wear));
        CompoundTag history = s.copy();
        history.remove(KatanaSoul.TAG);
        k.put("Steel", history); // 刀身の来歴（あとから見返せるように）
        out.getOrCreateTag().put(TAG, k);
        // 再鍛造した刀身なら、魂を新しい刀に宿す
        if (s.contains(KatanaSoul.TAG)) out.getTag().put(KatanaSoul.TAG, s.getCompound(KatanaSoul.TAG).copy());
    }
}
