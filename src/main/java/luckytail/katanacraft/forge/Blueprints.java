package luckytail.katanacraft.forge;

import luckytail.katanacraft.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 設計図の一覧。
 *
 * 設計図ごとに決めること
 *  kind      : FORGE … 熱して叩く（quench=true なら最後に焼き入れ）。hits=0 なら熱してすぐ焼き入れ（刀の焼き入れ）
 *              SMELT … 炉の中で温度を保ち続けて溶かす（玉鋼）。workTicks 分、理想の温度帯を保つと完成
 *              FOLD  … 折り返し鍛錬。3回叩くごとに1回折り返す。好きな回数で「仕上げる」
 *              CLAY  … 土置き。筆で刀身に焼刃土を塗る（熱は要らない）
 *              GRIND … 荒研ぎ。砥石と紙やすりで刀身をこする（熱は要らない）
 *  pattern   : 3×3のマスのどこに何を置くか（位置もぴったり合わせる）。key の1文字に複数の候補を書ける
 *  forgeMin  : 作業できる最低温度（鋼がこれより冷えると炉に戻して熱し直す）
 *  idealMin/Max : この温度の間だと出来が良い
 *  hits      : 叩く回数（FORGE）
 *  points    : 完成品の絵（16×16）の上で光る場所。順番に出てくる
 *  basic     : 最初から鍛冶台に入っている設計図か（false は宝箱から見つける）
 *
 * 並び順が番号（index）になり、通信やビットマスクで使うので、追加は末尾に。最大15個。
 */
public final class Blueprints {
    private Blueprints() {}

    public enum Kind { FORGE, SMELT, FOLD, CLAY, GRIND }

    public record Blueprint(String id, Kind kind, Supplier<Item> result, int count,
                            String[] pattern, Map<Character, List<Supplier<Item>>> key,
                            int forgeMin, int idealMin, int idealMax, int hits, int workTicks, boolean quench,
                            boolean basic, float[][] points) {

        public boolean smelt() { return kind == Kind.SMELT; }
        public boolean fold() { return kind == Kind.FOLD; }
        /** 熱が要らない作業（土置き・研ぎ） */
        public boolean cold() { return kind == Kind.CLAY || kind == Kind.GRIND; }

        public Component name() {
            return Component.translatable("blueprint.katanacraft." + id);
        }

        public ItemStack resultStack() {
            return new ItemStack(result.get(), count);
        }

        @Nullable
        private List<Supplier<Item>> options(int i) {
            return key.get(pattern[i / 3].charAt(i % 3));
        }

        /** マス i (0〜8) の見本（候補の1つ目）。不要なら EMPTY */
        public ItemStack cell(int i) {
            List<Supplier<Item>> o = options(i);
            return o == null ? ItemStack.EMPTY : new ItemStack(o.get(0).get());
        }

        /** マス i に stack を置いてよいか */
        public boolean accepts(int i, ItemStack stack) {
            List<Supplier<Item>> o = options(i);
            if (o == null) return stack.isEmpty();
            if (stack.isEmpty()) return false;
            for (Supplier<Item> s : o) if (stack.is(s.get())) return true;
            return false;
        }

        /** マス i に何か必要か */
        public boolean needs(int i) {
            return options(i) != null;
        }

        /** inv の [offset, offset+9) が型どおりに並んでいるか */
        public boolean matches(Container inv, int offset) {
            for (int i = 0; i < 9; i++) if (!accepts(i, inv.getItem(offset + i))) return false;
            return true;
        }

        /** 材料を1つずつ消費する */
        public void consume(Container inv, int offset) {
            for (int i = 0; i < 9; i++) if (needs(i)) inv.removeItem(offset + i, 1);
        }
    }

    @SafeVarargs
    private static List<Supplier<Item>> any(Supplier<Item>... items) {
        return List.of(items);
    }

    private static final List<Supplier<Item>> IRON = any(() -> Items.IRON_INGOT);
    private static final List<Supplier<Item>> TAMA = any(ModItems.TAMAHAGANE::get, ModItems.SHIDEN_TAMAHAGANE::get, ModItems.MEISHI_TAMAHAGANE::get, ModItems.KUSARI_TAMAHAGANE::get);

    // ---- 部品 ----
    public static final Blueprint IRON_ROD = new Blueprint("iron_rod", Kind.FORGE, ModItems.IRON_ROD, 1,
            new String[] {" I ", " I ", " I "}, Map.of('I', IRON),
            950, 1000, 1150, 8, 0, true, true, line(3, 13, 13, 3));

    public static final Blueprint COPPER_WIRE = new Blueprint("copper_wire", Kind.FORGE, ModItems.COPPER_WIRE, 2,
            new String[] {"   ", " C ", "   "}, Map.of('C', any(() -> Items.COPPER_INGOT)),
            600, 650, 850, 6, 0, true, false, circle(8, 8, 4.5F, 5));

    // ---- 玉鋼（たたら） ----
    public static final Blueprint TAMAHAGANE = new Blueprint("tamahagane", Kind.SMELT, ModItems.TAMAHAGANE, 1,
            new String[] {"SSS", "CCC", "SSS"}, Map.of('S', any(ModItems.IRON_SAND::get), 'C', any(() -> Items.CHARCOAL)),
            1400, 1450, 1550, 0, 300, false, true, new float[0][]);

    public static final Blueprint SHIDEN_TAMAHAGANE = new Blueprint("shiden_tamahagane", Kind.SMELT, ModItems.SHIDEN_TAMAHAGANE, 1,
            new String[] {"SSS", "CRC", "SSS"}, Map.of('S', any(ModItems.IRON_SAND::get), 'C', any(() -> Items.CHARCOAL), 'R', any(ModItems.RAIJU_CORE::get)),
            1400, 1470, 1550, 0, 400, false, true, new float[0][]);

    /** 冥糸の玉鋼: 冥蜘蛛の糸を砂鉄に混ぜて溶かす。糸が焼け切れないよう、やや低めの温度を長く保つ */
    public static final Blueprint MEISHI_TAMAHAGANE = new Blueprint("meishi_tamahagane", Kind.SMELT, ModItems.MEISHI_TAMAHAGANE, 1,
            new String[] {"SMS", "CMC", "SMS"}, Map.of('S', any(ModItems.IRON_SAND::get), 'C', any(() -> Items.CHARCOAL), 'M', any(ModItems.MEISHI_SILK::get)),
            1350, 1400, 1480, 0, 400, false, true, new float[0][]);

    /** 蛇牙の玉鋼: ヒュドラの牙を砂鉄と溶かす。牙が硬いので、やや高めの温度 */
    public static final Blueprint KUSARI_TAMAHAGANE = new Blueprint("kusari_tamahagane", Kind.SMELT, ModItems.KUSARI_TAMAHAGANE, 1,
            new String[] {"SFS", "C C", "SFS"}, Map.of('S', any(ModItems.IRON_SAND::get), 'C', any(() -> Items.CHARCOAL), 'F', any(ModItems.HYDRA_FANG::get)),
            1400, 1480, 1560, 0, 400, false, true, new float[0][]);

    // ---- 刀の鍛錬 ----
    /** 皮鉄: 玉鋼2つを折り返す。高炭素なので鍛接は低め 1200〜1300℃。目安10〜15回で炭素0.6〜0.7% */
    public static final Blueprint KAWAGANE = new Blueprint("kawagane", Kind.FOLD, ModItems.KAWAGANE, 1,
            new String[] {" T ", " T ", "   "}, Map.of('T', TAMA),
            1150, 1200, 1300, 0, 0, false, true, circle(8, 8, 4F, 6));

    /** 心鉄: 玉鋼と鉄（軟鉄）を混ぜて折り返す。低炭素なので鍛接は高め 1300〜1400℃。目安3〜8回で炭素0.2〜0.35% */
    public static final Blueprint SHINGANE = new Blueprint("shingane", Kind.FOLD, ModItems.SHINGANE, 1,
            new String[] {"   ", "ITI", "   "}, Map.of('T', TAMA, 'I', IRON),
            1250, 1300, 1400, 0, 0, false, true, circle(8, 8, 4F, 6));

    /** 甲伏せ: 皮鉄で心鉄を包んで鍛接する */
    public static final Blueprint KOBUSE = new Blueprint("kobuse", Kind.FORGE, ModItems.KOBUSE_BILLET, 1,
            new String[] {" K ", " S ", "   "}, Map.of('K', any(ModItems.KAWAGANE::get), 'S', any(ModItems.SHINGANE::get)),
            1200, 1250, 1350, 6, 0, false, true, line(3, 12, 13, 4));

    /** 素延べ・火造り: 刀の形（長さ・幅・反り）に打ち出す */
    public static final Blueprint SUNOBE = new Blueprint("sunobe", Kind.FORGE, ModItems.BLADE_HIZUKURI, 1,
            new String[] {"   ", " B ", "   "}, Map.of('B', any(ModItems.KOBUSE_BILLET::get)),
            900, 950, 1100, 10, 0, false, true, line(2, 14, 14, 2));

    /** 土置き: 焼刃土（泥）を刀身に塗る */
    public static final Blueprint TSUCHIOKI = new Blueprint("tsuchioki", Kind.CLAY, ModItems.BLADE_TSUCHIOKI, 1,
            new String[] {" M ", " B ", "   "}, Map.of('M', any(() -> Items.MUD), 'B', any(ModItems.BLADE_HIZUKURI::get)),
            0, 0, 0, 0, 0, false, true, new float[0][]);

    /** 焼き入れ: 約800℃に熱して、みずぶねの油で急冷する */
    public static final Blueprint YAKIIRE = new Blueprint("yakiire", Kind.FORGE, ModItems.BLADE_YAKIIRE, 1,
            new String[] {"   ", " B ", "   "}, Map.of('B', any(ModItems.BLADE_TSUCHIOKI::get)),
            760, 780, 830, 0, 0, true, true, new float[0][]);

    /** 荒研ぎ: 砥石と紙やすりで肉置きと反りを整える */
    public static final Blueprint ARATOGI = new Blueprint("aratogi", Kind.GRIND, ModItems.BLADE_ARATOGI, 1,
            new String[] {" W ", " B ", " P "},
            Map.of('W', any(ModItems.WHETSTONE::get), 'B', any(ModItems.BLADE_YAKIIRE::get), 'P', any(ModItems.SANDPAPER::get)),
            0, 0, 0, 0, 0, false, true, new float[0][]);

    // ---- 拵え ----
    /** 鍔: 鉄インゴット4つを輪に並べて打ち、焼き入れする */
    public static final Blueprint TSUBA = new Blueprint("tsuba", Kind.FORGE, ModItems.TSUBA, 1,
            new String[] {" I ", "I I", " I "}, Map.of('I', IRON),
            900, 950, 1100, 8, 0, true, true, circle(8, 8, 4.5F, 6));

    // ---- 再鍛造 ----
    /**
     * 再鍛造: 折れた刀を玉鋼と一緒に折り返し、魂を宿した皮鉄にする。
     * すでに鍛えられた鋼なので、折り返しの目安は 5〜10回・炭素0.60〜0.70%。
     * 仕上げた時の出来栄えで、受け継ぐ魂の量が決まる（KatanaSoul.inheritRatio）
     */
    public static final Blueprint REFORGE = new Blueprint("reforge", Kind.FOLD, ModItems.KAWAGANE, 1,
            new String[] {" B ", " T ", "   "}, Map.of('B', any(ModItems.BROKEN_KATANA::get), 'T', TAMA),
            1150, 1200, 1300, 0, 0, false, true, circle(8, 8, 4F, 6));

    public static final List<Blueprint> ALL = List.of(IRON_ROD, COPPER_WIRE, TAMAHAGANE, SHIDEN_TAMAHAGANE,
            KAWAGANE, SHINGANE, KOBUSE, SUNOBE, TSUCHIOKI, YAKIIRE, ARATOGI, TSUBA, REFORGE, MEISHI_TAMAHAGANE, KUSARI_TAMAHAGANE);

    @Nullable
    public static Blueprint get(int index) {
        return index >= 0 && index < ALL.size() ? ALL.get(index) : null;
    }

    @Nullable
    public static Blueprint byId(String id) {
        for (Blueprint b : ALL) if (b.id().equals(id)) return b;
        return null;
    }

    public static int indexOf(Blueprint b) {
        return ALL.indexOf(b);
    }

    /** 最初から鍛冶台に入っている設計図のビット */
    public static int basicMask() {
        int m = 0;
        for (int i = 0; i < ALL.size(); i++) if (ALL.get(i).basic()) m |= 1 << i;
        return m;
    }

    // ---- 光る場所の作り方（16×16 の絵の座標 → 0〜1） ----
    /** 線上の5点を、端→中→端… と散らした順で */
    private static float[][] line(float x0, float y0, float x1, float y1) {
        int n = 5;
        float[][] p = new float[n][];
        for (int i = 0; i < n; i++) {
            float t = (i + 0.5F) / n;
            p[i] = new float[] {(x0 + (x1 - x0) * t) / 16F, (y0 + (y1 - y0) * t) / 16F};
        }
        return new float[][] {p[2], p[0], p[4], p[1], p[3]};
    }

    private static float[][] circle(float cx, float cy, float r, int n) {
        float[][] p = new float[n][];
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n - Math.PI / 2;
            p[i] = new float[] {(float) (cx + Math.cos(a) * r) / 16F, (float) (cy + Math.sin(a) * r) / 16F};
        }
        return p;
    }
}
