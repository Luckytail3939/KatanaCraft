package luckytail.katanacraft.soul;

import luckytail.katanacraft.item.MeishiItem;
import luckytail.katanacraft.item.ShidenItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 刀の特性。刀そのものが生まれつき持つもの（紫電 = 雷、冥糸 = 魂縛り、鎖蛇 = 水蛇）と、
 * 再鍛造で元の刀から受け継いだもの（魂の "Traits"）がある。
 *
 *  受け継げる数は再鍛造の出来栄えで決まる: 50以上で1つ、70以上で2つ、85以上で3つ。
 *  足りない分は、優先順（元の刀の生まれつきの特性 → 元の刀が受け継いでいた特性の順）の低いものから落ちる。
 *
 *  特性があると、その特性の技（KatanaTechnique.trait）を魂の段階で会得できる。
 */
public enum KatanaTrait {
    /** 雷: 紫電の力。紫電の技を会得できる */
    RAIDEN("raiden"),
    /** 魂縛り: 相手の魂を縛り、防御を無視した追加ダメージを与える。霊体にも届く */
    SOUL_BIND("soul_bind"),
    /** 水蛇: ヒュドラの水と毒を操る。鎖蛇の技を会得できる */
    SERPENT("serpent");

    public final String id;

    KatanaTrait(String id) {
        this.id = id;
    }

    public Component displayName() {
        return Component.translatable("trait.katanacraft." + id);
    }

    public Component description() {
        return Component.translatable("trait.katanacraft." + id + ".desc");
    }

    @Nullable
    public static KatanaTrait byId(String id) {
        for (KatanaTrait t : values()) if (t.id.equals(id)) return t;
        return null;
    }

    /** 刀の種類が生まれつき持つ特性 */
    @Nullable
    public static KatanaTrait intrinsic(Item item) {
        if (item instanceof ShidenItem) return RAIDEN;
        if (item instanceof MeishiItem) return SOUL_BIND;
        if (item instanceof luckytail.katanacraft.item.KusarihebiItem) return SERPENT;
        return null;
    }

    /** 受け継げる特性の数（出来栄え 0〜100） */
    public static int inheritSlots(int quality) {
        if (quality >= 85) return 3;
        if (quality >= 70) return 2;
        if (quality >= 50) return 1;
        return 0;
    }

    /** 魂に書かれた、受け継いだ特性 */
    public static List<KatanaTrait> inherited(CompoundTag soul) {
        List<KatanaTrait> out = new ArrayList<>();
        ListTag l = soul.getList("Traits", Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) {
            KatanaTrait t = byId(l.getString(i));
            if (t != null && !out.contains(t)) out.add(t);
        }
        return out;
    }

    public static ListTag write(List<KatanaTrait> traits) {
        ListTag l = new ListTag();
        for (KatanaTrait t : traits) l.add(StringTag.valueOf(t.id));
        return l;
    }

    /** この刀が持っている特性（生まれつき＋受け継いだもの） */
    public static List<KatanaTrait> of(ItemStack stack) {
        List<KatanaTrait> out = new ArrayList<>();
        KatanaTrait own = intrinsic(stack.getItem());
        if (own != null) out.add(own);
        for (KatanaTrait t : inherited(KatanaSoul.get(stack))) if (!out.contains(t)) out.add(t);
        return out;
    }

    public static boolean has(ItemStack stack, KatanaTrait t) {
        return intrinsic(stack.getItem()) == t || inherited(KatanaSoul.get(stack)).contains(t);
    }
}
