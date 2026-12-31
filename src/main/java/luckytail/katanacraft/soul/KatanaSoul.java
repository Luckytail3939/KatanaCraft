package luckytail.katanacraft.soul;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 刀の魂（NBT "Soul"）。敵を斬り伏せるたびに魂を吸い、段階が上がると力が増し、技を会得する。
 *
 *  Points    吸った魂の量
 *  Equipped  装備している技の id（最大 SLOTS 個）
 *  Stars     奥義の八芒星の灯った数（強化光波を放つたびに1つ灯る。8つで奥義の条件の1つ）
 *  Spent     ほかの技で使った八芒星の数（奥義を放つ条件。奥義を放つと 0 に戻る）
 *  Inherit   再鍛造で引き継いだ割合（%）… 説明文の表示用
 *  Learned   これまでに会得した技の id。再鍛造しても消えず、系譜を継いだ刀ならどれでも使える
 *  Traits    再鍛造で受け継いだ特性（KatanaTrait）
 *  Lineage   元になった刀の種類（古い順）。例: ["katanacraft:shiden", "katanacraft:meishi"]
 *
 * 刀が折れると「折れた刀」に、再鍛造すると鋼（SteelData の "Soul"）に移り、
 * 工程を通って組み付けた新しい刀へ受け継がれる。
 */
public final class KatanaSoul {
    private KatanaSoul() {}

    public static final String TAG = "Soul";
    /** 装備できる技の数 */
    public static final int SLOTS = 8; // 八芒星の星1つに1つ
    /** 八芒星の頂点の数 */
    public static final int MAX_STARS = 8;
    /** 段階ごとに必要な魂の量（index = 段階）。Lv5 が最後 */
    public static final int[] THRESHOLDS = {0, 30, 100, 250, 500, 1000};
    public static final int MAX_LEVEL = THRESHOLDS.length - 1;
    /** 段階1つごとの攻撃力の上昇（3%） */
    public static final float ATTACK_PER_LEVEL = 0.03F;

    public static boolean has(ItemStack stack) {
        return stack.getTag() != null && stack.getTag().contains(TAG);
    }

    public static CompoundTag get(ItemStack stack) {
        return has(stack) ? stack.getTag().getCompound(TAG) : new CompoundTag();
    }

    public static CompoundTag getOrCreate(ItemStack stack) {
        CompoundTag root = stack.getOrCreateTag();
        if (!root.contains(TAG)) root.put(TAG, new CompoundTag());
        return root.getCompound(TAG);
    }

    public static int points(CompoundTag soul) {
        return soul.getInt("Points");
    }

    public static int points(ItemStack stack) {
        return points(get(stack));
    }

    public static int levelOf(int points) {
        int lv = 0;
        for (int i = 1; i < THRESHOLDS.length; i++) if (points >= THRESHOLDS[i]) lv = i;
        return lv;
    }

    public static int level(ItemStack stack) {
        return levelOf(points(stack));
    }

    /** 次の段階に必要な量（最後の段階なら -1） */
    public static int nextThreshold(int level) {
        return level >= MAX_LEVEL ? -1 : THRESHOLDS[level + 1];
    }

    /** 魂を吸う。上がった段階の数を返す */
    public static int addPoints(ItemStack stack, int amount) {
        if (amount <= 0) return 0;
        CompoundTag s = getOrCreate(stack);
        int before = levelOf(s.getInt("Points"));
        // 上限なし（int があふれない所で止める）
        long after = (long) s.getInt("Points") + amount;
        s.putInt("Points", (int) Math.min(after, Integer.MAX_VALUE - 1L));
        syncLearned(stack);
        return levelOf(s.getInt("Points")) - before;
    }

    public static float attackMultiplier(ItemStack stack) {
        return 1F + level(stack) * ATTACK_PER_LEVEL + overflowBonus(points(stack));
    }

    /**
     * 魂の力: 最大の段階を超えてためた魂で、攻撃力が少しずつ上がる（上がり幅はだんだん減る）。
     *  +4%（2000）・+9%（5000）・+17%（20000）・+27%（100000）…
     */
    public static float overflowBonus(int points) {
        int over = points - THRESHOLDS[MAX_LEVEL];
        if (over <= 0) return 0F;
        return (float) (0.04 * (Math.log(1.0 + over / 1000.0) / Math.log(2.0)));
    }

    // ------------------------------------------------------------------ 技

    /** この刀が会得している技（今の刀で会得したもの＋系譜で受け継いだもの） */
    public static boolean learned(ItemStack stack, KatanaTechnique t) {
        CompoundTag soul = get(stack);
        // 系譜の技は、受け継いだ後も系譜（元の刀の連なり）が残っている刀でだけ使える
        return (inherited(soul, t) && t.lineageOk(soul)) || learnable(stack, t);
    }

    /** 今の刀の特性・段階・系譜で会得できるか */
    public static boolean learnable(ItemStack stack, KatanaTechnique t) {
        if (!t.allowedOn(stack) || level(stack) < t.level) return false;
        CompoundTag soul = get(stack);
        if (!t.lineageOk(soul)) return false;
        for (KatanaTechnique p : t.prereq) if (!inherited(soul, p) && !learnable(stack, p)) return false;
        return true;
    }

    /** 魂に「会得済み」と書かれているか */
    public static boolean inherited(CompoundTag soul, KatanaTechnique t) {
        ListTag l = soul.getList("Learned", Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) if (l.getString(i).equals(t.id)) return true;
        return false;
    }

    /** 今会得できる技を、魂の「会得済み」に書き足す（新しく書いた技を返す） */
    public static List<KatanaTechnique> syncLearned(ItemStack stack) {
        List<KatanaTechnique> added = new ArrayList<>();
        if (!has(stack)) return added;
        CompoundTag soul = getOrCreate(stack);
        ListTag l = soul.getList("Learned", Tag.TAG_STRING);
        for (KatanaTechnique t : KatanaTechnique.values()) {
            if (!inherited(soul, t) && learnable(stack, t)) {
                l.add(StringTag.valueOf(t.id));
                added.add(t);
            }
        }
        if (!added.isEmpty()) soul.put("Learned", l);
        return added;
    }

    public static List<KatanaTechnique> equipped(ItemStack stack) {
        List<KatanaTechnique> out = new ArrayList<>();
        ListTag list = get(stack).getList("Equipped", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            KatanaTechnique t = KatanaTechnique.byId(list.getString(i));
            if (t != null && !out.contains(t)) out.add(t);
        }
        return out;
    }

    /** 会得していて、装備している（＝使える）か */
    public static boolean isActive(ItemStack stack, KatanaTechnique t) {
        return learned(stack, t) && equipped(stack).contains(t);
    }

    /** 装備の付け外し。成功したら true */
    public static boolean toggle(ItemStack stack, KatanaTechnique t) {
        List<KatanaTechnique> eq = equipped(stack);
        if (eq.contains(t)) {
            eq.remove(t);
        } else {
            if (!learned(stack, t)) return false;
            eq.removeIf(e -> !learned(stack, e)); // 段階が下がって使えなくなった技は外す
            if (eq.size() >= SLOTS) return false;
            eq.add(t);
        }
        ListTag list = new ListTag();
        for (KatanaTechnique e : eq) list.add(StringTag.valueOf(e.id));
        getOrCreate(stack).put("Equipped", list);
        return true;
    }

    // ------------------------------------------------------------------ 神格の技（神格剤を打った間だけ撃てる）

    /** 手に持つ刀の種類か系譜に、その神格の技の刀が入っているか */
    public static boolean divineHomeOk(ItemStack stack, KatanaTechnique t) {
        String home = t.divineHome();
        if (home == null) return false;
        net.minecraft.resources.ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id != null && id.toString().equals(home)) return true;
        ListTag l = get(stack).getList("Lineage", Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) if (l.getString(i).equals(home)) return true;
        return false;
    }

    /** その神格の技を選べるか（会得していて、刀の種類か系譜が合う） */
    public static boolean divineSelectable(ItemStack stack, KatanaTechnique t) {
        return t.isDivine() && learned(stack, t) && divineHomeOk(stack, t);
    }

    /** 選んでいる神格の技（選んでいなければ、選べる最初の技。無ければ null） */
    @javax.annotation.Nullable
    public static KatanaTechnique selectedDivine(ItemStack stack) {
        CompoundTag soul = get(stack);
        if (soul.contains("Divine")) {
            KatanaTechnique t = KatanaTechnique.byId(soul.getString("Divine"));
            if (t != null && divineSelectable(stack, t)) return t;
            if (soul.getString("Divine").isEmpty()) return null;   // わざと外している
        }
        for (KatanaTechnique t : KatanaTechnique.divineValues()) if (divineSelectable(stack, t)) return t;
        return null;
    }

    /** 神格の技を選ぶ／外す。成功したら true */
    public static boolean toggleDivine(ItemStack stack, KatanaTechnique t) {
        if (!divineSelectable(stack, t)) return false;
        CompoundTag soul = getOrCreate(stack);
        soul.putString("Divine", selectedDivine(stack) == t ? "" : t.id);
        return true;
    }

    /** 今、神格の技として撃てるか（神格中であることは見ない） */
    public static boolean divineReady(ItemStack stack, KatanaTechnique t) {
        return selectedDivine(stack) == t && points(stack) >= KatanaTechnique.SHINKOKU_SOUL;
    }

    // ------------------------------------------------------------------ 奥義のボタン

    /** 奥義を放つボタン（KatanaTechnique.BIND_USE / BIND_ATTACK） */
    public static int bind(ItemStack stack, KatanaTechnique t) {
        CompoundTag b = get(stack).getCompound("Binds");
        return b.contains(t.id) ? Mth.clamp(b.getInt(t.id), 0, 1) : t.defaultBind;
    }

    /** ボタンを決める。同じボタンを使っていた他の奥義は、もう片方のボタンに入れ替える */
    public static void setBind(ItemStack stack, KatanaTechnique t, int button) {
        if (!t.isUltimate()) return;
        CompoundTag soul = getOrCreate(stack);
        CompoundTag b = soul.getCompound("Binds");
        for (KatanaTechnique o : equipped(stack)) {
            if (o != t && o.isUltimate() && bind(stack, o) == button) b.putInt(o.id, 1 - button);
        }
        b.putInt(t.id, button);
        soul.put("Binds", b);
    }

    /** 装備した直後: 他の装備中の技と同じボタンなら、反対のボタンにする */
    public static void fixBind(ItemStack stack, KatanaTechnique t) {
        if (!t.isUltimate()) return;
        for (KatanaTechnique o : equipped(stack)) {
            if (o != t && o.isUltimate() && bind(stack, o) == bind(stack, t)) {
                CompoundTag soul = getOrCreate(stack);
                CompoundTag b = soul.getCompound("Binds");
                b.putInt(t.id, 1 - bind(stack, o));
                soul.put("Binds", b);
                return;
            }
        }
    }

    /** そのボタンで放つ、装備している奥義（無ければ null） */
    @javax.annotation.Nullable
    public static KatanaTechnique ultFor(ItemStack stack, int button) {
        for (KatanaTechnique t : equipped(stack)) {
            if (t.isUltimate() && learned(stack, t) && bind(stack, t) == button) return t;
        }
        return null;
    }

    /** 奥義を1つでも装備しているか（ゲージ・八芒星が貯まる） */
    public static boolean hasUlt(ItemStack stack) {
        for (KatanaTechnique t : equipped(stack)) if (t.isUltimate() && learned(stack, t)) return true;
        return false;
    }

    // ------------------------------------------------------------------ 奥義の八芒星

    public static int stars(ItemStack stack) {
        return Mth.clamp(get(stack).getInt("Stars"), 0, MAX_STARS);
    }

    public static void setStars(ItemStack stack, int stars) {
        getOrCreate(stack).putInt("Stars", Mth.clamp(stars, 0, MAX_STARS));
    }

    /** ほかの技で使った八芒星の数（奥義を放つと 0 に戻る） */
    public static int spent(ItemStack stack) {
        return Math.max(0, get(stack).getInt("Spent"));
    }

    public static void setSpent(ItemStack stack, int n) {
        getOrCreate(stack).putInt("Spent", Mth.clamp(n, 0, 99));
    }

    /**
     * この刀で奥義 t を放つまでに、ほかの技で使う八芒星の数（0 = 条件なし）。
     * 星を使うほかの技をまだ一つも会得していない刀は、条件を満たしようがないので 0
     */
    public static int ougiNeed(ItemStack stack, KatanaTechnique t) {
        int need = t.ougiSpend();
        if (need <= 0) return 0;
        for (KatanaTechnique o : KatanaTechnique.values())
            if (o.listed() && !o.isOugi() && o.starCost > 0 && learned(stack, o)) return need;
        return 0;
    }

    // ------------------------------------------------------------------ 再鍛造

    /** 再鍛造で魂を引き継ぐ割合。出来栄え 0→25%、100→100% */
    public static float inheritRatio(int quality) {
        return Mth.clamp(0.25F + 0.75F * quality / 100F, 0.25F, 1F);
    }

    /**
     * 再鍛造: 魂の一部を新しい魂として作る（八芒星は消える）。
     *  会得した技はすべて受け継ぐ。特性は出来栄えに応じた数だけ（KatanaTrait.inheritSlots）。
     * @param fromItem 元の刀の種類（折れた刀の "From"）。null なら不明
     * @param newOwn   新しい刀が生まれつき持つ特性（受け継ぐ枠を使わない）
     */
    public static CompoundTag reforged(CompoundTag old, int quality, @javax.annotation.Nullable net.minecraft.world.item.Item fromItem,
                                       @javax.annotation.Nullable KatanaTrait newOwn) {
        float ratio = inheritRatio(quality);
        CompoundTag s = new CompoundTag();
        s.putInt("Points", Math.round(points(old) * ratio));
        if (old.contains("Equipped")) s.put("Equipped", old.get("Equipped").copy());
        if (old.contains("Binds")) s.put("Binds", old.get("Binds").copy());
        if (old.contains("Learned")) s.put("Learned", old.get("Learned").copy());
        // 特性: 元の刀の生まれつき → 元の刀が受け継いでいたもの、の順に、枠の数だけ
        List<KatanaTrait> cand = new ArrayList<>();
        KatanaTrait own = fromItem != null ? KatanaTrait.intrinsic(fromItem) : null;
        if (own != null) cand.add(own);
        for (KatanaTrait t : KatanaTrait.inherited(old)) if (!cand.contains(t)) cand.add(t);
        cand.remove(newOwn);
        int slots = KatanaTrait.inheritSlots(quality);
        List<KatanaTrait> kept = new ArrayList<>(cand.subList(0, Math.min(slots, cand.size())));
        if (!kept.isEmpty()) s.put("Traits", KatanaTrait.write(kept));
        if (cand.size() > kept.size()) s.putInt("TraitsLost", cand.size() - kept.size());
        // 系譜
        ListTag lin = old.getList("Lineage", Tag.TAG_STRING).copy();
        if (fromItem != null) {
            net.minecraft.resources.ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(fromItem);
            if (id != null) lin.add(StringTag.valueOf(id.toString()));
        }
        while (lin.size() > 8) lin.remove(0);
        if (!lin.isEmpty()) s.put("Lineage", lin);
        s.putInt("Inherit", Math.round(ratio * 100F));
        s.putInt("Reforged", old.getInt("Reforged") + 1);
        return s;
    }

    /**
     * 今ある刀に、別の刀を「元にした」ことにして受け継がせる（コマンド用）。
     * 魂の量はそのまま。会得した技はすべて足し、特性は出来栄えの枠の数まで、系譜には元の刀を足す。
     * @param fromSoul 元の刀の魂（空でもよい: 種類だけ受け継ぐ）
     * @return 受け継げなかった特性の数
     */
    public static int inheritInto(ItemStack target, CompoundTag fromSoul, net.minecraft.world.item.Item fromItem, int quality) {
        CompoundTag s = getOrCreate(target);
        // 技
        ListTag learned = s.getList("Learned", Tag.TAG_STRING);
        ListTag from = fromSoul.getList("Learned", Tag.TAG_STRING);
        for (int i = 0; i < from.size(); i++) {
            KatanaTechnique t = KatanaTechnique.byId(from.getString(i));
            if (t != null && !inherited(s, t)) learned.add(StringTag.valueOf(t.id));
        }
        if (!learned.isEmpty()) s.put("Learned", learned);
        // 特性: 今受け継いでいるもの → 元の刀の生まれつき → 元の刀が受け継いでいたもの
        KatanaTrait own = KatanaTrait.intrinsic(target.getItem());
        List<KatanaTrait> cand = new ArrayList<>(KatanaTrait.inherited(s));
        KatanaTrait fromOwn = KatanaTrait.intrinsic(fromItem);
        if (fromOwn != null && !cand.contains(fromOwn)) cand.add(fromOwn);
        for (KatanaTrait t : KatanaTrait.inherited(fromSoul)) if (!cand.contains(t)) cand.add(t);
        cand.remove(own);
        int slots = KatanaTrait.inheritSlots(quality);
        List<KatanaTrait> kept = new ArrayList<>(cand.subList(0, Math.min(slots, cand.size())));
        if (kept.isEmpty()) s.remove("Traits");
        else s.put("Traits", KatanaTrait.write(kept));
        int lost = cand.size() - kept.size();
        if (lost > 0) s.putInt("TraitsLost", lost);
        // 系譜: 元の刀の系譜 → 元の刀 → 今の系譜（重なりは除く）
        ListTag lin = new ListTag();
        java.util.List<String> seen = new ArrayList<>();
        ListTag fl = fromSoul.getList("Lineage", Tag.TAG_STRING);
        for (int i = 0; i < fl.size(); i++) if (!seen.contains(fl.getString(i))) seen.add(fl.getString(i));
        net.minecraft.resources.ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(fromItem);
        if (id != null && !seen.contains(id.toString())) seen.add(id.toString());
        ListTag tl = s.getList("Lineage", Tag.TAG_STRING);
        for (int i = 0; i < tl.size(); i++) if (!seen.contains(tl.getString(i))) seen.add(tl.getString(i));
        while (seen.size() > 8) seen.remove(0);
        for (String v : seen) lin.add(StringTag.valueOf(v));
        s.put("Lineage", lin);
        s.putInt("Reforged", Math.max(1, s.getInt("Reforged")));
        if (!s.contains("Inherit")) s.putInt("Inherit", Math.round(inheritRatio(quality) * 100F));
        syncLearned(target);
        return lost;
    }

    // ------------------------------------------------------------------ 説明文

    public static void appendTooltip(CompoundTag soul, ItemStack forItem, List<Component> tooltip, boolean showTechniques) {
        if (soul.isEmpty()) return;
        int pts = points(soul);
        int lv = levelOf(pts);
        int next = nextThreshold(lv);
        Component progress = next < 0
                ? Component.translatable("soul.katanacraft.max_points", pts)
                : Component.literal(pts + " / " + next);
        tooltip.add(Component.translatable("soul.katanacraft.level", lv, progress).withStyle(ChatFormatting.LIGHT_PURPLE));
        if (lv > 0) {
            tooltip.add(Component.literal(" ").append(Component.translatable("soul.katanacraft.attack_bonus",
                    Math.round((lv * ATTACK_PER_LEVEL + overflowBonus(pts)) * 100))).withStyle(ChatFormatting.DARK_PURPLE));
        }
        if (overflowBonus(pts) > 0) {
            tooltip.add(Component.literal(" ").append(Component.translatable("soul.katanacraft.overflow",
                    String.format("%.1f", overflowBonus(pts) * 100))).withStyle(ChatFormatting.GOLD));
        }
        if (soul.getInt("Reforged") > 0) {
            tooltip.add(Component.literal(" ").append(Component.translatable("soul.katanacraft.reforged",
                    soul.getInt("Reforged"), soul.getInt("Inherit"))).withStyle(ChatFormatting.DARK_PURPLE));
        }
        // 特性
        List<KatanaTrait> traits = new ArrayList<>();
        KatanaTrait own = KatanaTrait.intrinsic(forItem.getItem());
        if (own != null) traits.add(own);
        for (KatanaTrait t : KatanaTrait.inherited(soul)) if (!traits.contains(t)) traits.add(t);
        for (KatanaTrait t : traits) {
            tooltip.add(Component.literal(" ").append(Component.translatable("soul.katanacraft.trait", t.displayName()))
                    .withStyle(t == own ? ChatFormatting.AQUA : ChatFormatting.DARK_AQUA));
        }
        if (soul.getInt("TraitsLost") > 0) {
            tooltip.add(Component.literal(" ").append(Component.translatable("soul.katanacraft.traits_lost", soul.getInt("TraitsLost")))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        ListTag lin = soul.getList("Lineage", Tag.TAG_STRING);
        if (!lin.isEmpty()) {
            net.minecraft.network.chat.MutableComponent line = Component.literal(" ").append(Component.translatable("soul.katanacraft.lineage"));
            for (int i = 0; i < lin.size(); i++) {
                net.minecraft.world.item.Item it = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                        net.minecraft.resources.ResourceLocation.tryParse(lin.getString(i)));
                if (i > 0) line.append(" → ");
                line.append(it != null ? Component.translatable(it.getDescriptionId()) : Component.literal("?"));
            }
            tooltip.add(line.withStyle(ChatFormatting.DARK_PURPLE));
        }
        if (!showTechniques) return;
        ListTag list = soul.getList("Equipped", Tag.TAG_STRING);
        for (KatanaTechnique t : KatanaTechnique.values()) {
            boolean native_ = (t.trait == null || traits.contains(t.trait)) && t.lineageOk(soul);
            if (!(inherited(soul, t) && t.lineageOk(soul)) && (!native_ || lv < t.level)) continue;
            boolean on = false;
            for (int i = 0; i < list.size(); i++) if (list.getString(i).equals(t.id)) on = true;
            tooltip.add(Component.literal(on ? " ◆ " : " ◇ ").append(t.displayName())
                    .withStyle(on ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        }
        if (soul.getInt("Stars") > 0) {
            tooltip.add(Component.literal(" ").append(Component.translatable("soul.katanacraft.stars",
                    Mth.clamp(soul.getInt("Stars"), 0, MAX_STARS), MAX_STARS)).withStyle(ChatFormatting.YELLOW));
        }
        if (soul.getInt("Spent") > 0) {
            tooltip.add(Component.literal(" ").append(Component.translatable("soul.katanacraft.spent", soul.getInt("Spent"))).withStyle(ChatFormatting.GOLD));
        }
    }
}
