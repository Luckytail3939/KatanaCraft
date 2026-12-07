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
 *   stars   : 発動に使う八芒星の数（0 = 使わない）
 *   bind    : シフトで溜めた後に押すボタンの初期値（0 = 右クリック / 1 = 左クリック / -1 = 溜めて放つ技ではない）。技の台で入れ替えられる
 */
public enum KatanaTechnique {
    /** 奥義「刻断ち」: 時の止まった領域を展開し、光波で空間ごと断つ */
    TOKITACHI("tokitachi", 5, true, 8, 0),
    /** 奥義「紫電・迅雷降臨」: 刀に宿る雷獣の力を身に降ろし、雷の速さで駆ける */
    JINRAI("jinrai", 2, true, 4, 1),
    /** 「紫電・蓄雷」: 周囲から電気を集めて八芒星を1つ灯す。集めた瞬間に攻撃を受けると、周囲へ雷を放つ */
    CHIKURAI("chikurai", 1, true, 0, 0),
    /** 「紫電・雷鏡」: 展開している間、受けた攻撃に自動で反撃する（攻撃を無効にして返す） */
    RAIKYO("raikyo", 3, true, 2, 0),
    /** 奥義「紫電・極磁雷葬」: 周りの敵を近い順に串刺しにして運び、打ち上げ、叩きつけ、雷を流し、磁力で刀を引き戻す */
    GOKUJIRAISOU("gokujiraisou", 4, true, 6, 0),
    /** 奥義「紫電・雷影乱舞」: 空から雷の杭で敵を縛り、分身5体で斬り込み、最後に本体と一斉に斬りかかる */
    RAIEI("raiei", 4, true, 6, 0);

    public static final int BIND_USE = 0, BIND_ATTACK = 1;

    public final String id;
    public final int level;
    public final boolean shidenOnly;
    public final int starCost;
    public final int defaultBind;

    KatanaTechnique(String id, int level, boolean shidenOnly, int starCost, int defaultBind) {
        this.id = id;
        this.level = level;
        this.shidenOnly = shidenOnly;
        this.starCost = starCost;
        this.defaultBind = defaultBind;
    }

    /** シフトで溜めて、ボタンで放つ技か（奥義ゲージを使う） */
    public boolean isUltimate() {
        return defaultBind >= 0;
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
