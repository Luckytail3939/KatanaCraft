package luckytail.katanacraft.soul;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * 刀が魂を吸って会得する技。
 * 技の台で、会得した技を「装備」すると使えるようになる（装備できるのは KatanaSoul.SLOTS 個まで）。
 *
 * 新しい技を足すときは、ここに1行足して、発動の処理を書く。
 *   id      : NBT・翻訳キーに使う名前（technique.katanacraft.<id>）
 *   level   : 会得に必要な魂の段階
 *   trait   : 会得に必要な特性（null = どの刀でも）。紫電の技は「雷」、冥糸の技は「魂縛り」
 *   lineage : 系譜に必要な刀（この刀の元＝再鍛造の材料にした刀の種類。null = 不要）。系譜で開く技に使う
 *   prereq  : 先に会得している必要がある技（元の刀＝系譜で会得していればよい）
 *   stars   : 発動に使う八芒星の数（0 = 使わない）
 *   bind    : シフトで溜めた後に押すボタンの初期値（0 = 右クリック / 1 = 左クリック / -1 = 溜めて放つ技ではない）。技の台で入れ替えられる
 */
public enum KatanaTechnique {
    /** 奥義「刻断ち」: 時の止まった領域を展開し、光波で空間ごと断つ */
    TOKITACHI("tokitachi", 5, KatanaTrait.RAIDEN, 8, 0),
    /** 奥義「紫電・迅雷降臨」: 刀に宿る雷獣の力を身に降ろし、雷の速さで駆ける */
    JINRAI("jinrai", 2, KatanaTrait.RAIDEN, 4, 1),
    /** 「紫電・蓄雷」: 周囲から電気を集めて八芒星を1つ灯す。集めた瞬間に攻撃を受けると、周囲へ雷を放つ */
    CHIKURAI("chikurai", 1, KatanaTrait.RAIDEN, 0, 0),
    /** 「紫電・雷鏡」: 展開している間、受けた攻撃に自動で反撃する（攻撃を無効にして返す） */
    RAIKYO("raikyo", 3, KatanaTrait.RAIDEN, 2, 0),
    /** 奥義「紫電・極磁雷葬」: 周りの敵を近い順に串刺しにして運び、打ち上げ、叩きつけ、雷を流し、磁力で刀を引き戻す */
    GOKUJIRAISOU("gokujiraisou", 4, KatanaTrait.RAIDEN, 6, 0),
    /** 奥義「紫電・雷影乱舞」: 空から雷の杭で敵を縛り、分身5体で斬り込み、最後に本体と一斉に斬りかかる */
    RAIEI("raiei", 4, KatanaTrait.RAIDEN, 6, 0),
    /**
     * 奥義「紫電・絡新婦」（系譜の技）: 冥糸を元に打った紫電だけが会得できる。
     * 空の門から雷を帯びた魂の糸を垂らして蜘蛛の巣を張る。触れた敵で爆ぜ、巣を伝って連鎖する
     */
    JOROGUMO("jorogumo", 3, KatanaTrait.RAIDEN, 3, 0, "katanacraft:meishi"),
    /** 「冥糸・蜘蛛陣」: 足もとに蜘蛛の巣の魔法陣を張る。巣が敵の振動を感じ取り、近づく敵・飛んでくる攻撃に反撃する（回数の制限なし・時間で消える） */
    KUMOJIN("kumojin", 1, KatanaTrait.SOUL_BIND, 2, 0),
    /** 「冥糸・黄泉刃」: 死の刃。黒い斬撃を飛ばし、当たった敵の最大体力を削り、冥毒（防御無視のスリップ）を与える */
    YOMIYAIBA("yomiyaiba", 2, KatanaTrait.SOUL_BIND, 2, 1),
    /** 「冥糸・黄泉蜘蛛」: 黄泉から子蜘蛛の霊を呼ぶ。段階が上がると数が増え、刀の魂の量で強くなる */
    YOMIGUMO("yomigumo", 2, KatanaTrait.SOUL_BIND, 2, 0),
    /** 奥義「冥糸・月輪八脚」: 背から冥蜘蛛の脚を生やし、月の輪のような斬撃を周りへ撒き散らす */
    GETSURIN("getsurin", 3, KatanaTrait.SOUL_BIND, 4, 1),
    /** 奥義「冥糸・絡新婦」（本家）: 黄泉の門から魂の糸を垂らして巣を張る。爆ぜない。触れた敵に死の刃の傷を負わせ続ける */
    JOROGUMO_MEISHI("jorogumo_meishi", 4, KatanaTrait.SOUL_BIND, 4, 0),
    /**
     * 奥義「神刻断ち」（刻断ちの上位）: 神格の間だけ撃てる。刻断ちを会得した刀・魂 SHINKOKU_SOUL 以上。
     * 技の台には出ない（装備しない）。神格の間は、この技だけが選ばれる。
     */
    SHINKOKU("shinkoku", 0, null, 0, 0, TOKITACHI);

    /** 神刻断ちに必要な魂 */
    public static final int SHINKOKU_SOUL = 5000;

    /** 技の台に出して装備できるか（神刻断ちは出さない） */
    public boolean listed() {
        return this != SHINKOKU;
    }

    /** 技の台に並ぶ技 */
    public static KatanaTechnique[] listedValues() {
        return java.util.Arrays.stream(values()).filter(KatanaTechnique::listed).toArray(KatanaTechnique[]::new);
    }

    public static final int BIND_USE = 0, BIND_ATTACK = 1;

    public final String id;
    public final int level;
    @Nullable
    public final KatanaTrait trait;
    public final int starCost;

    /**
     * 名前に「奥義」が付く技。放つとクールタイム（コンフィグ ultimate.ougiCooldownSeconds、初期値5分）がかかる。
     * 新しく「奥義・○○」を足した時は、ここにも足す。
     */
    public boolean isOugi() {
        return this == TOKITACHI;
    }
    public final int defaultBind;
    /** 系譜に必要な刀の id（null = 不要） */
    @Nullable
    public final String lineage;
    /** 系譜で先に会得している必要がある技 */
    public final KatanaTechnique[] prereq;

    KatanaTechnique(String id, int level, @Nullable KatanaTrait trait, int starCost, int defaultBind, KatanaTechnique... prereq) {
        this(id, level, trait, starCost, defaultBind, null, prereq);
    }

    KatanaTechnique(String id, int level, @Nullable KatanaTrait trait, int starCost, int defaultBind, @Nullable String lineage,
                    KatanaTechnique... prereq) {
        this.id = id;
        this.level = level;
        this.trait = trait;
        this.starCost = starCost;
        this.defaultBind = defaultBind;
        this.lineage = lineage;
        this.prereq = prereq;
    }

    /** 系譜の条件を満たしているか（魂の Lineage に必要な刀が入っている） */
    public boolean lineageOk(net.minecraft.nbt.CompoundTag soul) {
        if (lineage == null) return true;
        net.minecraft.nbt.ListTag l = soul.getList("Lineage", net.minecraft.nbt.Tag.TAG_STRING);
        for (int i = 0; i < l.size(); i++) if (l.getString(i).equals(lineage)) return true;
        return false;
    }

    /** 系譜に必要な刀の名前 */
    @Nullable
    public Component lineageName() {
        if (lineage == null) return null;
        net.minecraft.world.item.Item it = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                net.minecraft.resources.ResourceLocation.tryParse(lineage));
        return it != null ? Component.translatable(it.getDescriptionId()) : Component.literal(lineage);
    }

    /** シフトで溜めて、ボタンで放つ技か（奥義ゲージを使う） */
    public boolean isUltimate() {
        return defaultBind >= 0;
    }

    /** この刀の特性で会得できる種類の技か（段階は見ない） */
    public boolean allowedOn(ItemStack stack) {
        return trait == null || KatanaTrait.has(stack, trait);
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
