package luckytail.katanacraft.soul;

import luckytail.katanacraft.item.ShidenItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;

/**
 * 刀が魂を吸って会得する技。
 * 技の台で、会得した技を「装備」すると使えるようになる（装備できるのは KatanaSoul.SLOTS 個まで）。
 *
 * 新しい技を足すときは、ここに1行足して、発動の処理を書く。
 *   id      : NBT・翻訳キーに使う名前（technique.katanacraft.<id>）
 *   level   : 会得に必要な魂の段階
 *   shiden  : 紫電専用か
 */
public enum KatanaTechnique {
    /** 奥義「刻断ち」（仮）: 時の止まった領域を展開し、光波で空間ごと断つ */
    TOKITACHI("tokitachi", 5, true);

    public final String id;
    public final int level;
    public final boolean shidenOnly;

    KatanaTechnique(String id, int level, boolean shidenOnly) {
        this.id = id;
        this.level = level;
        this.shidenOnly = shidenOnly;
    }

    public boolean allowedOn(Item item) {
        return !shidenOnly || item instanceof ShidenItem;
    }

    public Component displayName() {
        return Component.translatable("technique.katanacraft." + id);
    }

    public Component description() {
        return Component.translatable("technique.katanacraft." + id + ".desc");
    }

    @Nullable
    public static KatanaTechnique byId(String id) {
        for (KatanaTechnique t : values()) if (t.id.equals(id)) return t;
        return null;
    }
}
