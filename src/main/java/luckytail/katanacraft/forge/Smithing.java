package luckytail.katanacraft.forge;

import luckytail.katanacraft.item.ForgedPartItem;
import luckytail.katanacraft.item.SteelData;
import luckytail.katanacraft.registry.ModItems;
import luckytail.katanacraft.soul.KatanaSoul;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 鍛錬の各工程で「何ができるか」を決める（炭素量・不純物・土・硬さ などの計算）。
 *
 * 折り返し鍛錬（FOLD）
 *  ・3回叩くごとに1回折り返す。折り返すたびに 炭素 −0.05%（脱炭）、不純物は叩きの出来に応じて減る
 *  ・理想の温度より 40℃以上熱いと「過熱」… 炭素がさらに抜ける（火花となって燃える）
 *  ・理想の温度より低いと「鍛接不良」… 不純物が減らず、逆に増える
 *  ・皮鉄の目安: 10〜15回・炭素0.60〜0.70%（15回を超えると軟らかく、地肌が無地に近づく）
 *  ・心鉄の目安: 3〜8回・炭素0.20〜0.35%（折りすぎると粘りが無くなる）
 */
public final class Smithing {
    private Smithing() {}

    public static final int HITS_PER_FOLD = 3;
    public static final int MAX_FOLDS = 20;
    public static final float DECARB_PER_FOLD = 5F;      // 0.05%
    public static final float DECARB_OVERHEAT = 6F;      // 過熱でさらに 0.06%
    public static final int OVERHEAT_MARGIN = 40;

    /** 折り返しの目安（炭素の範囲・回数の範囲） */
    public record FoldTarget(int carbonMin, int carbonMax, int foldMin, int foldMax) {}

    public static FoldTarget foldTarget(Blueprints.Blueprint bp) {
        if (bp == Blueprints.SHINGANE) return new FoldTarget(20, 35, 3, 8);
        if (bp == Blueprints.REFORGE) return new FoldTarget(60, 70, 5, 10);
        return new FoldTarget(60, 70, 10, 15);
    }

    // ------------------------------------------------------------------ 材料の値

    /** 材料の炭素量（0.01%単位）。鉄インゴットは軟鉄として 0.10% */
    public static int carbonOf(ItemStack s) {
        if (s.is(Items.IRON_INGOT)) return 10;
        return SteelData.getInt(s, "Carbon", 130);
    }

    public static int impurityOf(ItemStack s) {
        if (s.is(Items.IRON_INGOT)) return 45;
        return SteelData.getInt(s, "Impurity", 50);
    }

    /** 3×3 の材料のうち、炭素を持つものの平均 */
    public static float averageCarbon(Blueprints.Blueprint bp, Container inv, int offset) {
        float sum = 0; int n = 0;
        for (int i = 0; i < 9; i++) {
            if (!bp.needs(i)) continue;
            sum += carbonOf(inv.getItem(offset + i)); n++;
        }
        return n == 0 ? 0 : sum / n;
    }

    public static float averageImpurity(Blueprints.Blueprint bp, Container inv, int offset) {
        float sum = 0; int n = 0;
        for (int i = 0; i < 9; i++) {
            if (!bp.needs(i)) continue;
            sum += impurityOf(inv.getItem(offset + i)); n++;
        }
        return n == 0 ? 0 : sum / n;
    }

    /** 鎖蛇になるか: 蛇牙の玉鋼を使ったか、鎖蛇の鋼をふつうの玉鋼で打っている */
    public static boolean anyKusari(Blueprints.Blueprint bp, Container inv, int offset) {
        boolean steel = false, other = false;
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getItem(offset + i);
            if (s.is(ModItems.KUSARI_TAMAHAGANE.get())) return true;
            if (SteelData.isKusari(s)) steel = true;
            if (s.is(ModItems.MEISHI_TAMAHAGANE.get()) || s.is(ModItems.SHIDEN_TAMAHAGANE.get())) other = true;
        }
        return steel && !other;
    }

    public static boolean anyMeishi(Blueprints.Blueprint bp, Container inv, int offset) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getItem(offset + i);
            if (s.is(ModItems.MEISHI_TAMAHAGANE.get()) || SteelData.isMeishi(s)) return true;
        }
        return false;
    }

    public static boolean anyShiden(Blueprints.Blueprint bp, Container inv, int offset) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getItem(offset + i);
            if (s.is(ModItems.SHIDEN_TAMAHAGANE.get()) || SteelData.isShiden(s)) return true;
        }
        return false;
    }

    /** 3×3 から、指定のアイテムを1つ探す */
    public static ItemStack find(Container inv, int offset, net.minecraft.world.item.Item item) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getItem(offset + i);
            if (s.is(item)) return s;
        }
        return ItemStack.EMPTY;
    }

    // ------------------------------------------------------------------ 温度と点数

    /**
     * 叩いた瞬間の鋼の温度による倍率。
     *  理想の温度帯 … 1.0
     *  低め（作業できる最低温度〜理想の下限）… 0.55〜0.95（冷えているほど低い）
     *  高すぎ … 150℃超えるごとに下がり、最低 0.6
     */
    public static float hitHeatFactor(Blueprints.Blueprint bp, float heat) {
        if (heat >= bp.idealMin() && heat <= bp.idealMax()) return 1F;
        if (heat < bp.idealMin()) {
            float span = Math.max(1F, bp.idealMin() - bp.forgeMin());
            return Mth.clamp(0.55F + 0.4F * (heat - bp.forgeMin()) / span, 0.55F, 0.95F);
        }
        return Math.max(0.6F, 1F - (heat - bp.idealMax()) / 150F);
    }

    /** これより冷えると焼き入れできない（自動で熱し直しになる） */
    public static int quenchMin(Blueprints.Blueprint bp) {
        return bp == Blueprints.YAKIIRE ? bp.idealMin() - 40 : bp.forgeMin() - 150;
    }

    /** 部品の焼き入れの瞬間の温度による倍率（作業温度以上なら 1、冷めるほど 0.7 まで下がる） */
    public static float quenchHeatFactor(Blueprints.Blueprint bp, float heat) {
        if (heat >= bp.forgeMin()) return 1F;
        float span = Math.max(1F, bp.forgeMin() - quenchMin(bp));
        return Mth.clamp(0.7F + 0.3F * (heat - quenchMin(bp)) / span, 0.7F, 1F);
    }

    /** 値が [min,max] なら 1、外れるほど下がる（range 外れると 0） */
    public static float bandScore(float v, float min, float max, float range) {
        if (v >= min && v <= max) return 1F;
        float d = v < min ? min - v : v - max;
        return Mth.clamp(1F - d / range, 0F, 1F);
    }

    // ------------------------------------------------------------------ 各工程の完成品

    /** 玉鋼: 炭素はばらつき（1.10〜1.50%）、不純物は砂鉄の純度の裏返し */
    public static void tamahagane(ItemStack out, Blueprints.Blueprint bp, int purity, float quality, RandomSource random) {
        ForgedPartItem.setQuality(out, Math.round(quality * 100F));
        CompoundTag s = SteelData.getOrCreate(out);
        s.putInt("Carbon", 110 + random.nextInt(41));
        s.putInt("Impurity", Mth.clamp(100 - purity, 0, 100));
        if (bp == Blueprints.SHIDEN_TAMAHAGANE) s.putBoolean("Shiden", true);
        if (bp == Blueprints.MEISHI_TAMAHAGANE) s.putBoolean("Meishi", true);
        if (bp == Blueprints.KUSARI_TAMAHAGANE) s.putBoolean("Kusari", true);
    }

    /** 皮鉄・心鉄（折り返しの仕上げ） */
    public static void folded(ItemStack out, Blueprints.Blueprint bp, float carbon, float impurity, int folds, float hitAvg, boolean shiden,
                              boolean meishi, boolean kusari, ItemStack broken) {
        FoldTarget t = foldTarget(bp);
        float carbonScore = bandScore(carbon, t.carbonMin(), t.carbonMax(), 30F);
        float foldScore = bandScore(folds, t.foldMin(), t.foldMax(), 4F);
        float q = 0.35F * hitAvg + 0.25F * carbonScore + 0.2F * foldScore + 0.2F * (1F - impurity / 100F);
        ForgedPartItem.setQuality(out, Math.round(q * 100F));
        CompoundTag s = SteelData.getOrCreate(out);
        s.putInt("Carbon", Math.max(0, Math.round(carbon)));
        s.putInt("Impurity", Mth.clamp(Math.round(impurity), 0, 100));
        s.putInt("Folds", folds);
        if (kusari) {
            s.putBoolean("Kusari", true);
            if (SteelData.keepsFittings(broken)) s.putBoolean("KusariFit", true);
        } else if (meishi) s.putBoolean("Meishi", true);
        else if (shiden) s.putBoolean("Shiden", true); // 冥糸の糸を混ぜると冥糸になる（紫電の雷は特性として受け継ぐ）
        // 再鍛造: 折れた刀の魂を、出来栄えに応じた割合で受け継ぐ（会得した技はすべて、特性は出来栄えに応じて）
        if (!broken.isEmpty() && KatanaSoul.has(broken)) {
            net.minecraft.world.item.Item from = broken.hasTag() && broken.getTag().contains("From")
                    ? net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                    net.minecraft.resources.ResourceLocation.tryParse(broken.getTag().getString("From"))) : null;
            luckytail.katanacraft.soul.KatanaTrait own = kusari ? luckytail.katanacraft.soul.KatanaTrait.SERPENT : meishi ? luckytail.katanacraft.soul.KatanaTrait.SOUL_BIND
                    : shiden ? luckytail.katanacraft.soul.KatanaTrait.RAIDEN : null;
            s.put(KatanaSoul.TAG, KatanaSoul.reforged(KatanaSoul.get(broken), ForgedPartItem.getQuality(out), from, own));
        }
    }

    /** 叩いて仕上げる工程（甲伏せ・素延べ）。焼き入れの無い FORGE */
    public static void forged(ItemStack out, Blueprints.Blueprint bp, Container inv, int offset, float hitAvg) {
        if (bp == Blueprints.KOBUSE) {
            ItemStack k = find(inv, offset, ModItems.KAWAGANE.get());
            ItemStack sh = find(inv, offset, ModItems.SHINGANE.get());
            int kq = ForgedPartItem.getQuality(k), sq = ForgedPartItem.getQuality(sh);
            CompoundTag s = SteelData.getOrCreate(out);
            s.putInt("EdgeCarbon", carbonOf(k));
            s.putInt("CoreCarbon", carbonOf(sh));
            s.putInt("Impurity", Math.round(0.7F * impurityOf(k) + 0.3F * impurityOf(sh)));
            s.putInt("Folds", SteelData.getInt(k, "Folds", 0));
            s.putInt("CoreFolds", SteelData.getInt(sh, "Folds", 0));
            if (SteelData.isShiden(k)) s.putBoolean("Shiden", true);
            if (SteelData.isMeishi(k)) s.putBoolean("Meishi", true);
            if (SteelData.isKusari(k)) s.putBoolean("Kusari", true);
            if (SteelData.keepsFittings(k)) s.putBoolean("KusariFit", true);
            if (SteelData.get(k).contains(KatanaSoul.TAG)) s.put(KatanaSoul.TAG, SteelData.get(k).getCompound(KatanaSoul.TAG).copy());
            s.putInt("Forge", Math.round(hitAvg * 50F + kq * 0.25F + sq * 0.25F));
            ForgedPartItem.setQuality(out, Math.round((kq + sq + hitAvg * 100F) / 3F));
        } else { // 素延べ・火造り
            ItemStack billet = find(inv, offset, ModItems.KOBUSE_BILLET.get());
            SteelData.copy(billet, out);
            int shape = Math.round(hitAvg * 100F);
            SteelData.getOrCreate(out).putInt("Shape", shape);
            ForgedPartItem.setQuality(out, Math.round(0.7F * ForgedPartItem.getQuality(billet) + 0.3F * shape));
        }
    }

    /**
     * 土置き。clay = 塗った土の量(%)、edge = 刃先に乗った土（区画ごとに見て、いちばん多い所の%）、even = 均一さ(0〜100)
     *  目安は 土45〜65%・刃先20%以下・均一さ70以上（刃先は薄く、棟側は元から先まで同じ厚さで）
     *  多すぎ → 焼きが入りにくく軟らかい（攻撃力↓） / 少なすぎ → 硬すぎて折れやすい（耐久↓）
     *  ムラがある → 焼きにムラが出て、焼き入れで刃切れしやすい … 段階5で反映
     */
    public static void clay(ItemStack out, ItemStack blade, int clay, int edge, int even) {
        SteelData.copy(blade, out);
        CompoundTag s = SteelData.getOrCreate(out);
        s.putInt("Clay", Mth.clamp(clay, 0, 100));
        s.putInt("EdgeClay", Mth.clamp(edge, 0, 100));
        s.putInt("ClayEven", Mth.clamp(even, 0, 100));
        float score = bandScore(clay, 45, 65, 40) * 0.4F + bandScore(edge, 0, 20, 60) * 0.25F
                + bandScore(even, 70, 100, 70) * 0.35F;
        ForgedPartItem.setQuality(out, Math.round(0.8F * ForgedPartItem.getQuality(blade) + 0.2F * score * 100F));
    }

    /** 焼き入れ: 刃の硬さと刃切れ */
    public static void yakiire(ItemStack out, Blueprints.Blueprint bp, ItemStack blade, int grade, float heat, RandomSource random) {
        SteelData.copy(blade, out);
        CompoundTag s = SteelData.getOrCreate(out);
        int edgeCarbon = s.contains("EdgeCarbon") ? s.getInt("EdgeCarbon") : 65;
        float hardness = edgeCarbon * 1.1F + new float[] {-25F, -10F, 0F, 8F}[grade] - s.getInt("EdgeClay") * 0.4F;
        boolean cracked = false;
        if (heat < bp.idealMin() - 40) hardness -= 15F;                 // 温度不足: 焼きが入らない
        if (heat > bp.idealMax() + 30) { hardness += 5F; if (random.nextFloat() < 0.5F) cracked = true; } // 過熱
        if (grade == 0 && random.nextFloat() < 0.5F) cracked = true;     // 急冷の失敗
        if (s.getInt("Clay") < 25 && random.nextFloat() < 0.3F) cracked = true; // 土が少なすぎ
        int even = s.contains("ClayEven") ? s.getInt("ClayEven") : 70;
        hardness -= Math.max(0, 70 - even) * 0.1F;                        // ムラ: 焼きが揃わない
        if (even < 40 && random.nextFloat() < 0.3F) cracked = true;
        s.putInt("Hardness", Mth.clamp(Math.round(hardness), 0, 100));
        if (cracked) s.putBoolean("Cracked", true);
        float q = 0.75F * ForgedPartItem.getQuality(blade) + 0.25F * ForgeData.QUENCH_SCORE[grade] * 100F - (cracked ? 25F : 0F);
        ForgedPartItem.setQuality(out, Mth.clamp(Math.round(q), 0, 100));
    }

    /** 荒研ぎ・本研ぎを途中でやめた（中止・画面を閉じた・刀身を抜いた）時に失う経験値レベル */
    public static final int ABORT_XP_LEVELS = 3;

    /** 研ぎを途中でやめた時の経験値の消費（クリエイティブでは消費しない） */
    public static void chargeAbort(net.minecraft.server.level.ServerPlayer player) {
        if (player.getAbilities().instabuild) return;
        player.giveExperienceLevels(-ABORT_XP_LEVELS);
        player.displayClientMessage(Component.translatable("message.katanacraft.abort_xp", ABORT_XP_LEVELS)
                .withStyle(net.minecraft.ChatFormatting.RED), true);
        player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.GLASS_BREAK,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.5F, 0.8F);
    }

    /** 刃の減りがこれを超えると攻撃力が下がる(%) */
    public static final int WEAR_LIMIT = 40;

    /** 刃の減りによる攻撃力の低下(%)。減り40%までは0、そこから1%ごとに0.8%下がる（最大50%） */
    public static int attackLoss(int wear) {
        return Mth.clamp(Math.round((wear - WEAR_LIMIT) * 0.8F), 0, 50);
    }

    /**
     * 本研ぎ（研ぎ師の台）。finish = 仕上がり(0〜100)、wear = 刃の減り(%)、even = 研ぎムラの無さ(0〜100)
     *  荒い砥石を使いすぎると刃が減り、攻撃力が下がる（段階5の続きで刀の性能に反映）
     */
    public static void togi(ItemStack out, ItemStack blade, int finish, int wear, int even) {
        SteelData.copy(blade, out);
        CompoundTag s = SteelData.getOrCreate(out);
        s.putInt("Finish", Mth.clamp(finish, 0, 100));
        s.putInt("Wear", Mth.clamp(wear, 0, 100));
        s.putInt("FinishEven", Mth.clamp(even, 0, 100));
        float q = 0.6F * ForgedPartItem.getQuality(blade) + 0.3F * finish + 0.1F * even - attackLoss(wear) * 0.8F;
        ForgedPartItem.setQuality(out, Mth.clamp(Math.round(q), 0, 100));
    }

    /** 荒研ぎ: polish = 研ぎの出来(0〜100)、over = 研ぎすぎた割合(%) */
    public static void aratogi(ItemStack out, ItemStack blade, int polish, int over) {
        SteelData.copy(blade, out);
        CompoundTag s = SteelData.getOrCreate(out);
        s.putInt("Polish", Mth.clamp(polish, 0, 100));
        s.putInt("OverGround", Mth.clamp(over, 0, 100));
        float q = 0.7F * ForgedPartItem.getQuality(blade) + 0.3F * polish - over * 0.2F;
        ForgedPartItem.setQuality(out, Mth.clamp(Math.round(q), 0, 100));
    }
}
