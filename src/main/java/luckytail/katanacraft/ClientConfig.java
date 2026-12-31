package luckytail.katanacraft;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 操作・表示のコンフィグ（プレイヤーごと。config/katanacraft-client.toml）。
 * ゲームの「Mods」画面 → KatanaCraft → 「設定」からも変えられる。
 */
public class ClientConfig {
    /** 技の選び方 */
    public enum SelectMode {
        /** シフト + マウスホイールで順に選ぶ */
        WHEEL,
        /** キーを押すと画面の真ん中に円が出て、技の方へマウスを動かして選ぶ */
        RADIAL
    }

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final ForgeConfigSpec.EnumValue<SelectMode> SELECT_MODE;
    public static final ForgeConfigSpec.BooleanValue IMPACT_FRAME;

    static {
        BUILDER.push("controls");
        SELECT_MODE = BUILDER.comment("技の選び方。WHEEL = シフト + マウスホイール / RADIAL = 技の円のキー（初期値 V）を押して、技の方へマウスを動かす")
                .defineEnum("techniqueSelect", SelectMode.WHEEL);
        BUILDER.pop();
        BUILDER.push("effects");
        IMPACT_FRAME = BUILDER.comment("神格「海神穿ち」の、放つ瞬間の強い閃光と、白黒の反転。点滅や強い光が苦手な人は false に（閃光は弱く、反転は無しになる）")
                .define("impactFrame", true);
        BUILDER.pop();
    }

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    public static boolean impactFrame() {
        try {
            return IMPACT_FRAME.get();
        } catch (IllegalStateException e) {
            return false;   // まだ読み込まれていない
        }
    }

    public static boolean radial() {
        try {
            return SELECT_MODE.get() == SelectMode.RADIAL;
        } catch (IllegalStateException e) {
            return false;   // まだ読み込まれていない
        }
    }
}
