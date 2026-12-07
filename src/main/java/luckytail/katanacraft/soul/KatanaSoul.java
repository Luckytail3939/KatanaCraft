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
 *  Inherit   再鍛造で引き継いだ割合（%）… 説明文の表示用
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
        int after = s.getInt("Points") + amount;
        s.putInt("Points", Math.min(after, 99999));
        return levelOf(s.getInt("Points")) - before;
    }

    public static float attackMultiplier(ItemStack stack) {
        return 1F + level(stack) * ATTACK_PER_LEVEL;
    }

    // ------------------------------------------------------------------ 技

    /** この刀が会得している技 */
    public static boolean learned(ItemStack stack, KatanaTechnique t) {
        return t.allowedOn(stack.getItem()) && level(stack) >= t.level;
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

    // ------------------------------------------------------------------ 再鍛造

    /** 再鍛造で魂を引き継ぐ割合。出来栄え 0→25%、100→100% */
    public static float inheritRatio(int quality) {
        return Mth.clamp(0.25F + 0.75F * quality / 100F, 0.25F, 1F);
    }

    /** 再鍛造: 魂の一部を新しい魂として作る（八芒星は消える） */
    public static CompoundTag reforged(CompoundTag old, int quality) {
        float ratio = inheritRatio(quality);
        CompoundTag s = new CompoundTag();
        s.putInt("Points", Math.round(points(old) * ratio));
        if (old.contains("Equipped")) s.put("Equipped", old.get("Equipped").copy());
        if (old.contains("Binds")) s.put("Binds", old.get("Binds").copy());
        s.putInt("Inherit", Math.round(ratio * 100F));
        s.putInt("Reforged", old.getInt("Reforged") + 1);
        return s;
    }

    // ------------------------------------------------------------------ 説明文

    public static void appendTooltip(CompoundTag soul, ItemStack forItem, List<Component> tooltip, boolean showTechniques) {
        if (soul.isEmpty()) return;
        int pts = points(soul);
        int lv = levelOf(pts);
        int next = nextThreshold(lv);
        Component progress = next < 0
                ? Component.translatable("soul.katanacraft.max")
                : Component.literal(pts + " / " + next);
        tooltip.add(Component.translatable("soul.katanacraft.level", lv, progress).withStyle(ChatFormatting.LIGHT_PURPLE));
        if (lv > 0) {
            tooltip.add(Component.literal(" ").append(Component.translatable("soul.katanacraft.attack_bonus",
                    Math.round(lv * ATTACK_PER_LEVEL * 100))).withStyle(ChatFormatting.DARK_PURPLE));
        }
        if (soul.getInt("Reforged") > 0) {
            tooltip.add(Component.literal(" ").append(Component.translatable("soul.katanacraft.reforged",
                    soul.getInt("Reforged"), soul.getInt("Inherit"))).withStyle(ChatFormatting.DARK_PURPLE));
        }
        if (!showTechniques) return;
        ListTag list = soul.getList("Equipped", Tag.TAG_STRING);
        for (KatanaTechnique t : KatanaTechnique.values()) {
            if (!t.allowedOn(forItem.getItem()) || lv < t.level) continue;
            boolean on = false;
            for (int i = 0; i < list.size(); i++) if (list.getString(i).equals(t.id)) on = true;
            tooltip.add(Component.literal(on ? " ◆ " : " ◇ ").append(t.displayName())
                    .withStyle(on ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        }
        if (soul.getInt("Stars") > 0) {
            tooltip.add(Component.literal(" ").append(Component.translatable("soul.katanacraft.stars",
                    Mth.clamp(soul.getInt("Stars"), 0, MAX_STARS), MAX_STARS)).withStyle(ChatFormatting.YELLOW));
        }
    }
}
