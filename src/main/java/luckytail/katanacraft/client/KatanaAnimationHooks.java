package luckytail.katanacraft.client;

import dev.kosmx.playerAnim.api.firstPerson.FirstPersonConfiguration;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer;
import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.api.layered.modifier.AbstractFadeModifier;
import dev.kosmx.playerAnim.core.data.KeyframeAnimation;
import dev.kosmx.playerAnim.core.util.Ease;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.combat.KatanaAction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Player Animation Library (PAL) でプレイヤーの体を動かす。
 *
 * サーバーがモーションを開始すると、本人と周囲のプレイヤー全員に通知が届き、ここでアニメーションを再生する。
 *
 * ■ アニメーションの置き場所と名前
 *   assets/katanacraft/player_animation/*.json
 *   アニメーション名（Blockbench のアニメーション名 / json の "name"）を下の名前にすると自動で使われる。
 *   ファイル名・アニメーション名は小文字のみ。
 *
 *     light_1, light_2, light_3   通常斬撃 1〜3段目（1段目は鞘からの居合）
 *     flurry                       抜刀連撃（左長押し）
 *     heavy                        横薙ぎ（右クリック。タメあり）
 *     dash_storm                   踏み込み乱舞（右長押し）
 *     art_<刀のID>                 固有技（紫電なら art_shiden）
 *     parry / parry_b              弾き（続けて弾いた時は交互）
 *     guard_draw / guard_hold      ガードを構える（納刀から / 抜いている時）。構えている間ずっと
 *     guard_impact                 通常ガードで受けた
 *     guard_broken                 ガードを崩された
 *     sheathe                      納刀（1・2段目、横薙ぎ、ガードの後）
 *     ult_tokitachi                奥義「刻断ち」（200tick: 抜刀45・斬撃86・納刀186）
 *
 *   すでに抜刀している状態から始まる場合、名前の後ろに "_drawn" を付けたアニメーション
 *   （例: heavy_drawn）があればそちらを優先する。なければ通常版を使う。
 *
 *   アニメーションが存在しない動きは何も再生しない（エラーにはならない）。
 *
 * ■ 肘・膝・腰の曲げ
 *   bendy-lib が入っていると、json の "bend" で曲がる（腕は - で前へ、脚は + で後ろへ、body は + で前かがみ）。
 *   通常斬撃と納刀は tools/player_anim/light_combo.py、横薙ぎ・連撃・突進は moves.py、固有技は arts.py、弾き・受け・崩しは guard.py、
 *   紫電の技・奥義は ougi_shiden.py、冥糸の技・奥義は ougi_meishi.py で作る。
 *
 * ■ 一人称視点
 *   PAL の一人称モード（THIRD_PERSON_MODEL）を使い、三人称と同じアニメーションで
 *   腕と刀を一人称視点にも表示する。
 *   一人称専用に動きを作りたい場合は、名前の後ろに "_fp" を付けたアニメーション
 *   （例: light_1_fp）を置くと、自分が一人称視点のときだけそちらが使われる。
 *   （他のプレイヤーからは常に通常版が見える）
 *   "_drawn" と組み合わせる場合は heavy_drawn_fp の順。
 *   （紫電・冥糸の固有技は、一人称では art_*_fp の腕を見せる）
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class KatanaAnimationHooks {
    private KatanaAnimationHooks() {}

    /** プレイヤーごとのアニメーション層のID */
    private static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "katana");
    /** 層の優先度（大きいほど他modのアニメーションより上に重なる） */
    private static final int LAYER_PRIORITY = 1000;
    /** アニメーションを切り替えるときの補間 (ticks) */
    private static final int FADE_TICKS = 2;

    /** 一人称で表示する部位: 右腕, 左腕, 右手の刀, 左手の持ち物 */
    private static final FirstPersonConfiguration FIRST_PERSON_PARTS =
            new FirstPersonConfiguration(true, true, true, false);

    /** 見つからなかったアニメーション名（ログを1回だけ出すため） */
    private static final Set<ResourceLocation> MISSING = new HashSet<>();

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        // プレイヤーが生成されるたびに、空のアニメーション層を1つ持たせる
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER_ID, LAYER_PRIORITY,
                KatanaAnimationHooks::createLayer);
    }

    private static IAnimation createLayer(AbstractClientPlayer player) {
        return new ModifierLayer<>();
    }

    @SuppressWarnings("unchecked")
    private static ModifierLayer<IAnimation> layerOf(AbstractClientPlayer player) {
        IAnimation anim = PlayerAnimationAccess.getPlayerAssociatedData(player).get(LAYER_ID);
        return anim instanceof ModifierLayer<?> layer ? (ModifierLayer<IAnimation>) layer : null;
    }

    /**
     * モーション通知を受けたときに呼ばれる。
     * ClientDrawState が状態を更新する「前」に呼ぶこと（抜刀中かどうかの判定に使うため）。
     */
    public static void onAction(Player player, KatanaAction action) {
        if (!(player instanceof AbstractClientPlayer clientPlayer)) return;
        if (action == KatanaAction.EXHAUSTED || action == KatanaAction.EMPOWERED) return;
        if (action == KatanaAction.GUARD_UP) {
            guardUp(clientPlayer);
            return;
        }
        if (action == KatanaAction.GUARD_DOWN) {
            guardDown(clientPlayer);
            return;
        }
        if (action == KatanaAction.GUARD_BROKEN) GUARDING.remove(player.getId());

        if (action == KatanaAction.PARRY) nextParry(player);
        String name = animationName(player, action);
        boolean alreadyDrawn = ClientDrawState.isDrawnOrDrawing(player);
        boolean firstPerson = isLocalFirstPerson(player);
        // 一人称ビューモデルが見せる動きなら、一人称では PlayerAnimator の腕を描かない（三人称は今まで通り）
        boolean fp = luckytail.katanacraft.client.fp.FpViewmodel.onAction(player, action, alreadyDrawn);

        // 優先順: (_drawn)(_fp) → (_fp) → (_drawn) → 通常版
        KeyframeAnimation anim = null;
        if (alreadyDrawn && firstPerson) anim = find(name + "_drawn_fp", false);
        if (anim == null && firstPerson) anim = find(name + "_fp", false);
        boolean fpOnly = anim != null;
        if (anim == null && alreadyDrawn) anim = find(name + "_drawn", false);
        if (anim == null) anim = find(name, true);
        if (anim == null) return;

        ModifierLayer<IAnimation> layer = layerOf(clientPlayer);
        if (layer == null) return;

        // 足さばきまで付いた動きは、歩いている間は上半身だけにする
        boolean body = switch (action) { case LIGHT_1, LIGHT_2, LIGHT_3, HEAVY, FLURRY, DASH_STORM, SHEATHE, ULTIMATE, PARRY, GUARD_IMPACT, GUARD_BROKEN -> true; case ART -> !fpOnly; default -> false; };
        // 体ごと飛び出す・跳ぶ間は、動いていても脚をアニメーションの通りにする {始まり, 終わり}
        int[] legs = switch (name) {
            case "dash_storm" -> new int[]{9, 23};
            case "whip_dash_storm" -> new int[]{9, 28};
            case "art_uchigatana" -> new int[]{5, 24};  // 低い構え → 駆け抜けて止まるまで
            case "art_shiden" -> new int[]{0, 13};      // 後ろへ跳ぶ → 着地して滑るまで
            case "art_meishi" -> new int[]{3, 16};      // 踏みこんで突く間
            case "art_kusarihebi" -> new int[]{24, 31}; // 踏みこんで叩きつける間
            case "ult_tokitachi" -> new int[]{0, 999};
            default -> new int[]{-1, -1};
        };
        BodyAnimationPlayer bodyAnim = body ? new BodyAnimationPlayer(anim, clientPlayer, legs[0], legs[1]) : null;
        if (bodyAnim != null && (action == KatanaAction.PARRY || action == KatanaAction.GUARD_IMPACT)) bodyAnim.followLook();   // 構えと同じく、見ている方を向いたまま
        KeyframeAnimationPlayer playerAnim = (bodyAnim != null ? bodyAnim : new KeyframeAnimationPlayer(anim))
                .setFirstPersonMode(fp ? FirstPersonMode.VANILLA : FirstPersonMode.THIRD_PERSON_MODEL)  // 一人称でも腕と刀を表示
                .setFirstPersonConfiguration(FIRST_PERSON_PARTS);
        layer.replaceAnimationWithFade(
                AbstractFadeModifier.standardFadeIn(FADE_TICKS, Ease.INOUTSINE),
                playerAnim);
    }

    /** playNamed で再生する、足さばきまで付いた動き（名前の始まり） */
    // （筋書きの間は、サーバーが毎 tick 速さを 0 にするので「宙にいる」と見なされる。ここに入れないと、脚と腰が動かず棒立ちになる）
    private static final Set<String> STAGED = Set.of("mizuchi_cast", "goku_", "raiei_", "jorogumo_cast", "shinkoku_cast", "ult_",
            "getsurin_cast", "yomigaeri_insert", "magatsu_raise", "watatsumi_cast", "mizuchi_cradle");
    private static final Set<String> FREE = Set.of("light_", "sheathe", "raikyo_flurry", "chikurai_", "jinrai_",
            "kumojin_", "yomigumo_", "yomiyaiba", "tamagui", "mizuchi_");

    /** 一人称で見ている自分以外に、動きを付ける（一人称の見た目は変えない）。付けたら true */
    public static boolean playThirdPerson(Player player, String name, int fadeTicks) {
        if (isLocalFirstPerson(player)) return false;
        playNamed(player, name, fadeTicks);
        return true;
    }

    /** 三人称と、自分の一人称で、別の動きを見せる */
    public static void playNamed(Player player, String name, String firstPersonName, int fadeTicks) {
        playNamed(player, isLocalFirstPerson(player) ? firstPersonName : name, fadeTicks);
    }

    /** 名前でアニメーションを再生する（技など、KatanaAction 以外の動き）。見つからなければ何もしない */
    public static void playNamed(Player player, String name, int fadeTicks) {
        if (!(player instanceof AbstractClientPlayer clientPlayer)) return;
        if (player == net.minecraft.client.Minecraft.getInstance().player) luckytail.katanacraft.client.fp.FpViewmodel.stop();
        // 自分の一人称: 名前の後ろに "_fp" を付けた動きがあれば、そちらを使う
        KeyframeAnimation anim = isLocalFirstPerson(player) ? find(name + "_fp", false) : null;
        boolean fpOnly = anim != null;
        if (anim == null) anim = find(name, true);
        ModifierLayer<IAnimation> layer = layerOf(clientPlayer);
        if (anim == null || layer == null) return;
        // 筋書きの通りに体を運ぶ奥義は、脚もずっとアニメーションの通り。戦いながら出る動きは、歩いている間だけ上半身にする
        boolean staged = STAGED.stream().anyMatch(name::startsWith);
        boolean body = !fpOnly && (staged || FREE.stream().anyMatch(name::startsWith));
        KeyframeAnimationPlayer playerAnim = (body ? new BodyAnimationPlayer(anim, clientPlayer, staged ? 0 : -1, Integer.MAX_VALUE) : new KeyframeAnimationPlayer(anim))
                .setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL)
                .setFirstPersonConfiguration(FIRST_PERSON_PARTS);
        layer.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(fadeTicks, Ease.INOUTSINE), playerAnim);
    }

    // ------------------------------------------------------------------ ガードの構え（三人称）
    // サーバーから「構えた・解いた」が届く（GUARD_UP / GUARD_DOWN）。構えている間は、弾き・受けの後も構えに戻る。
    // 自分の一人称は FpViewmodel が見せるので、三人称だけに効く（視点を切り替えても続く）。

    /** 構えているプレイヤー */
    private static final Set<Integer> GUARDING = new HashSet<>();
    /** 弾き・受けの動きから構えに戻り始める時刻 (tick) */
    private static final int PARRY_RETURN = 7, IMPACT_RETURN = 10;

    /** 構えているか（ほかのプレイヤーも含む） */
    public static boolean guardPose(net.minecraft.world.entity.Entity entity) {
        return GUARDING.contains(entity.getId());
    }

    static void clearGuard() {
        GUARDING.clear();
    }

    private static void guardUp(AbstractClientPlayer player) {
        // 納刀していれば、抜きながら構える
        boolean drawn = ClientDrawState.isDrawnOrDrawing(player);
        GUARDING.add(player.getId());
        if (current(player) instanceof BodyAnimationPlayer b && b.staged()) return;     // 奥義などの途中。終わったら tickGuard が構えさせる
        playGuard(player, drawn ? "guard_hold" : "guard_draw", drawn ? 3 : 1);
    }

    private static void guardDown(AbstractClientPlayer player) {
        GUARDING.remove(player.getId());
        // 攻撃などに移った後なら、その動きのまま
        if (plays(current(player), "guard_hold") || plays(current(player), "guard_draw")) stop(player, 6);
    }

    /** 毎tick: 弾き・受け・技が終わったら、構えに戻す */
    static void tickGuard(net.minecraft.world.level.Level level) {
        if (GUARDING.isEmpty() || level == null) return;
        for (Integer id : List.copyOf(GUARDING)) {
            if (!(level.getEntity(id) instanceof AbstractClientPlayer player) || !player.isAlive()
                    || !luckytail.katanacraft.item.KatanaItem.isHoldingKatana(player)) {
                GUARDING.remove(id);
                continue;
            }
            KeyframeAnimationPlayer now = current(player);
            if (now == null) playGuard(player, "guard_hold", 4);
            else if (now.getCurrentTick() >= PARRY_RETURN && (plays(now, "parry") || plays(now, "parry_b"))) playGuard(player, "guard_hold", 5);
            else if (now.getCurrentTick() >= IMPACT_RETURN && plays(now, "guard_impact")) playGuard(player, "guard_hold", 4);
        }
    }

    private static void playGuard(AbstractClientPlayer player, String name, int fadeTicks) {
        KeyframeAnimation anim = find(name, true);
        ModifierLayer<IAnimation> layer = layerOf(player);
        if (anim == null || layer == null) return;
        boolean fp = player == Minecraft.getInstance().player && luckytail.katanacraft.client.fp.FpViewmodel.enabled;
        KeyframeAnimationPlayer playerAnim = new BodyAnimationPlayer(anim, player, -1, -1).followLook()
                .setFirstPersonMode(fp ? FirstPersonMode.VANILLA : FirstPersonMode.THIRD_PERSON_MODEL)
                .setFirstPersonConfiguration(FIRST_PERSON_PARTS);
        layer.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(fadeTicks, Ease.INOUTSINE), playerAnim, true);
    }

    /** 今の動き（動いていなければ null） */
    private static KeyframeAnimationPlayer current(AbstractClientPlayer player) {
        ModifierLayer<IAnimation> layer = layerOf(player);
        return layer != null && layer.getAnimation() instanceof KeyframeAnimationPlayer k && k.isActive() ? k : null;
    }

    private static boolean plays(KeyframeAnimationPlayer now, String name) {
        return now != null && now.getData() == find(name, false);
    }

    /** 今のアニメーションを止める（なめらかに元の姿勢へ） */
    public static void stop(Player player, int fadeTicks) {
        if (!(player instanceof AbstractClientPlayer clientPlayer)) return;
        ModifierLayer<IAnimation> layer = layerOf(clientPlayer);
        if (layer != null) layer.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(fadeTicks, Ease.INOUTSINE), null);
    }

    /** 自分自身を一人称視点で見ているか */
    private static boolean isLocalFirstPerson(Player player) {
        Minecraft mc = Minecraft.getInstance();
        return player == mc.player && mc.options.getCameraType().isFirstPerson();
    }

    /** 続けて弾いた時は、左→右、右→左を交互に払う {最後に弾いた時刻, 返す刀なら 1} */
    private static final java.util.Map<Integer, long[]> PARRIES = new java.util.HashMap<>();
    /** これより間が空いたら、最初の払い（左→右）から */
    private static final int PARRY_CHAIN = 30;

    private static void nextParry(Player player) {
        long now = ClientKatanaState.clientTicks;
        long[] last = PARRIES.get(player.getId());
        boolean chain = last != null && now >= last[0] && now - last[0] <= PARRY_CHAIN;
        PARRIES.put(player.getId(), new long[] {now, chain ? 1 - last[1] : 0});
    }

    /** 今の弾きは、返す刀（右→左）か（弧の向きを合わせるため） */
    public static boolean parryBack(Player player) {
        long[] last = PARRIES.get(player.getId());
        return last != null && last[1] == 1;
    }

    private static String animationName(Player player, KatanaAction action) {
        if (action == KatanaAction.ULTIMATE) return "ult_tokitachi"; // 奥義「刻断ち」
        if (action == KatanaAction.ART) {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(player.getMainHandItem().getItem());
            if (luckytail.katanacraft.client.kusari.KusariClient.whip(player)) return "art_kusarihebi_close";   // 鎖蛇: 鞭 → 刀
            return "art_" + (id != null ? id.getPath() : "unknown");
        }
        // 鎖蛇の鞭: 専用の動きがあれば、そちら（tools/player_anim/kusari.py）
        if (luckytail.katanacraft.client.kusari.KusariClient.whip(player)) {
            String w = "whip_" + action.name().toLowerCase(Locale.ROOT);
            if (find(w, false) != null) return w;
        }
        if (action == KatanaAction.PARRY && parryBack(player)) return "parry_b";
        return action.name().toLowerCase(Locale.ROOT);
    }

    private static KeyframeAnimation find(String name, boolean logIfMissing) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, name);
        KeyframeAnimation anim = PlayerAnimationRegistry.getAnimation(id);
        if (anim == null && logIfMissing && MISSING.add(id)) {
            // まだ作っていないアニメーション。開発中の確認用に1回だけ出力
            System.out.println("[KatanaCraft] player animation not found (skipped): " + id);
        }
        return anim;
    }
}
