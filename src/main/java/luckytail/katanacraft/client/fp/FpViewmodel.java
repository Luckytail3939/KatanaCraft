package luckytail.katanacraft.client.fp;

import com.mojang.brigadier.arguments.StringArgumentType;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.combat.KatanaAction;
import luckytail.katanacraft.item.KatanaItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.util.GeckoLibUtil;
import software.bernie.geckolib.util.RenderUtils;

import java.util.List;

/**
 * 一人称ビューモデル（TaCZ のような、一人称専用の腕＋刀のモデルとアニメーション）。
 *
 *  1段目（納刀から）  → 「iai」（抜き付け → 袈裟斬り → 左下の残心）→ 「idle_drawn」
 *  1段目（抜刀中）    → 「light_1_drawn」（振りかぶって袈裟斬り）→ 「idle_drawn」
 *  2段目              → 「light_2」（左下から右上へ斬り上げ）→ 「idle_2」（右上の残心）
 *  3段目              → 「light_3c」（両手で上段 → 唐竹割り）→ 「ready」で構えて待つ → 納刀の通知で「sheathe_r」
 *  納刀（1段目の後）   → 「sheathe」 / （2段目の後）→ 「sheathe_2」（刃を右へ → 血振り → 峰を鞘口に滑らせて納刀）
 *  それ以外の動き（溜め・技・奥義・ガードなど）が来たら、すぐ今までの表示に戻す。
 *
 * 一人称のときだけ使う。三人称やほかのプレイヤーの見た目は今まで通り（PlayerAnimator）。
 * /katanafp on|off|play <名前> で切り替え・試し再生（F3+T でモデルとアニメーションを読み直せる）。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class FpViewmodel implements GeoAnimatable {
    static final FpViewmodel INSTANCE = new FpViewmodel();
    private static FpRenderer renderer;

    public static boolean enabled = true;

    /** 一人称の大太刀の、握りから切っ先まで（ブロック。軌跡の長さ） */
    private static final float ODACHI_TIP = 3.08F;

    private static final List<String> CLIPS = List.of("iai", "light_1_drawn", "light_2", "light_3", "light_3c", "heavy", "heavy_drawn",
            "flurry", "flurry_drawn", "dash", "dash_drawn", "guard", "parry", "guard_hit", "guard_break",
            "idle_drawn", "idle_2", "idle_h", "rest_1", "rest_2", "rest_h", "rest_g", "low", "ready",
            "sheathe", "sheathe_2", "sheathe_h", "sheathe_low", "sheathe_r", "art_uchi", "art_uchi_drawn");
    /** 最後まで再生したら一人称ビューモデルを終える動き（納刀まで含む） */
    private static final List<String> ENDING = List.of("sheathe", "sheathe_2", "sheathe_h", "sheathe_low", "sheathe_r", "light_3",
            "flurry", "flurry_drawn", "dash", "dash_drawn", "art_uchi", "art_uchi_drawn");
    /** ガードの構え中の動き（ガードを押している間は、これ以外ならガードの構えに切り替える） */
    private static final List<String> GUARD_SET = List.of("guard", "parry", "guard_hit", "guard_break");
    /** 刀身の軌跡で斬撃を見せる動き */
    private static final java.util.Set<KatanaAction> SLASHES = java.util.EnumSet.of(KatanaAction.LIGHT_1, KatanaAction.LIGHT_2,
            KatanaAction.LIGHT_3, KatanaAction.HEAVY, KatanaAction.DASH_STORM, KatanaAction.PARRY,
            KatanaAction.SHEATHE);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    /** 今の動き（null = 使っていない） */
    private static String clip;
    /** 今の動きが終わる時刻（GeckoLib の tick。終わったら止める。-1 = ずっと） */
    private static double endAt = -1;
    /** 今の動きが始まった時刻（GeckoLib の tick） */
    private static double startAt;
    /** 鎖蛇の鞭を持って見せている（手には柄だけを描き、鞭は KusariClient が世界の中に描く） */
    static boolean whipView;
    /** 納刀で、血振りの後は軌跡を出さない（鞘口へ運ぶ動きは斬撃ではないので） */
    private static double trailEnd(String c) {
        return switch (c) {
            case "sheathe" -> 7.5;    // 血振りまで
            case "sheathe_2", "sheathe_h" -> 5.5;
            case "sheathe_low" -> 0.0;
            case "sheathe_r" -> 7.5;
            case "light_3" -> 14.5;   // 唐竹割り・血振りまで
            case "flurry", "flurry_drawn" -> 0.0;   // 燕返しは三方向の弧（ClientSlashFx）で見せる
            case "dash", "dash_drawn" -> 27.5;
            case "art_uchi", "art_uchi_drawn" -> 23.5;   // 抜き打ち・血振りまで
            default -> Double.MAX_VALUE;
        };
    }

    /** 納刀の動きの中で、切っ先が鞘口に入る時刻（これより前は刀身が外に出ている） */
    private static double tipInSaya(String c) {
        return switch (c) {
            case "sheathe" -> 20.0;
            case "sheathe_2" -> 18.0;
            case "light_3" -> 24.3;
            case "sheathe_h" -> 18.0;
            case "sheathe_low" -> 12.5;
            case "sheathe_r" -> 19.0;
            case "flurry", "flurry_drawn" -> 23.3;
            case "dash", "dash_drawn" -> 37.3;
            case "art_uchi", "art_uchi_drawn" -> 31.6;
            default -> -1;
        };
    }

    private FpViewmodel() {}

    // ------------------------------------------------------------------ GeckoLib

    /** アニメーションは FpPlayer が自前で再生する（GeckoLib のコントローラーは使わない） */
    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public double getTick(Object object) {
        return FpPlayer.now();
    }

    // ------------------------------------------------------------------ 状態

    public static boolean active() {
        return clip != null;
    }

    private static double length(String name) {
        return FpPlayer.length(name);
    }

    /** 動きの段の並び（一回だけ → … → 繰り返し／最後で止める） */
    private static List<FpPlayer.Stage> stagesFor(String name) {
        FpPlayer.Mode O = FpPlayer.Mode.ONCE, L = FpPlayer.Mode.LOOP, H = FpPlayer.Mode.HOLD;
        return switch (name) {
            // 攻撃の後: 少し残心 → 普段の剣の持ち方で構えて待つ（パリィの後と同じ）
            case "iai", "light_1_drawn", "guard_break" -> List.of(st(name, O), st("rest_1", O), st("ready", L));
            case "light_2" -> List.of(st(name, O), st("rest_2", O), st("ready", L));
            // 3段目: 唐竹割り → そのまま構えて待つ（少し後に血振りして納刀）
            case "light_3c" -> List.of(st(name, O), st("ready", L));
            case "heavy", "heavy_drawn" -> List.of(st(name, O), st("rest_h", O), st("ready", L));
            case "rest_1", "rest_2", "rest_h" -> List.of(st(name, O), st("ready", L));
            case "rest_g" -> List.of(st(name, O), st("ready", L));
            case "parry", "guard_hit" -> List.of(st(name, O), st("guard", L));
            case "guard", "low", "ready", "idle_drawn", "idle_2", "idle_h" -> List.of(st(name, L));
            default -> List.of(st(name, H));   // 納刀まで含む動き・納刀: 最後で止める（終わったら一人称ビューモデルを終える）
        };
    }

    private static FpPlayer.Stage st(String n, FpPlayer.Mode m) {
        return new FpPlayer.Stage(n, m);
    }

    static void start(String name) {
        FpTrail.clear();
        clip = name;
        FpPlayer.play(stagesFor(name));
        startAt = FpPlayer.now();
        endAt = ENDING.contains(name) ? startAt + length(name) : -1;
    }

    /** 何もしない時の流れ（動き → 残心 → 血振り → 下段）のうち、どの血振りに続くか */
    private static String restFor(String c) {
        return switch (c) {
            case "iai", "light_1_drawn", "guard_break" -> "rest_1";
            case "light_2" -> "rest_2";
            case "heavy", "heavy_drawn" -> "rest_h";
            default -> null;
        };
    }

    /** 攻撃の後、もう普段の持ち方で構えているか */
    private static boolean atReady() {
        if (clip == null) return false;
        double el = FpPlayer.now() - startAt;
        if (clip.startsWith("rest_")) return el >= length(clip);
        String r = restFor(clip);
        return r != null && el >= length(clip) + length(r);
    }

    /** 刀身の軌跡を記録してよいか */
    static boolean trailAllowed() {
        return !whipView && (clip == null || FpPlayer.now() - startAt <= trailEnd(clip));
    }

    /** 自分の一人称で、この動きの斬撃をビューモデルの軌跡で見せているか（固定の弧は出さない） */
    public static boolean ownsSlash(Player player, KatanaAction action) {
        Minecraft mc = Minecraft.getInstance();
        if (player != mc.player || !enabled || !mc.options.getCameraType().isFirstPerson()) return false;
        // 固有技: ビューモデルの動きがある刀なら、刀身の軌跡で見せる（この通知の後で動きが始まる）
        if (action == KatanaAction.ART) return player.getMainHandItem().getItem() instanceof KatanaItem k && k.fpArtClip(false) != null;
        return active() && SLASHES.contains(action);
    }

    public static void stop() {
        FpTrail.clear();
        FpPlayer.stop();
        clip = null;
        endAt = -1;
    }

    /**
     * 自分のモーション通知（KatanaAnimationHooks から、抜刀状態を更新する前に呼ぶ）。
     * @return true = この動きは一人称ビューモデルが見せる（PlayerAnimator は一人称で腕を描かない）
     */
    public static boolean onAction(Player player, KatanaAction action, boolean alreadyDrawn) {
        Minecraft mc = Minecraft.getInstance();
        if (player != mc.player || !enabled) return false;
        // 血振り・納刀の途中（刀身がまだ鞘の外）なら、抜刀中と同じ動きにする（鞘から抜かない）
        boolean drawn = alreadyDrawn || (active() && !ENDING.contains(clip))   // 残心・血振り・下段・ガード中
                || (active() && ENDING.contains(clip) && FpPlayer.now() - startAt < tipInSaya(clip));
        // 鎖蛇の鞭: 振り回し・突進は、PlayerAnimator の腕（whip_*_fp）で見せる
        if ((action == KatanaAction.FLURRY || action == KatanaAction.DASH_STORM) && luckytail.katanacraft.client.kusari.KusariClient.whip(player)) {
            stop();
            return false;
        }
        switch (action) {
            case LIGHT_1 -> {
                start(drawn ? "light_1_drawn" : "iai");
                return true;
            }
            case HEAVY -> {
                start(drawn ? "heavy_drawn" : "heavy");
                return true;
            }
            case FLURRY -> {
                start(drawn ? "flurry_drawn" : "flurry");
                return true;
            }
            case DASH_STORM -> {
                start(drawn ? "dash_drawn" : "dash");
                return true;
            }
            case ART -> {
                String c = player.getMainHandItem().getItem() instanceof KatanaItem k ? k.fpArtClip(drawn) : null;
                if (c == null) {
                    stop();
                    return false;
                }
                start(c);
                return true;
            }
            case PARRY -> {
                start("parry");
                return true;
            }
            case GUARD_IMPACT -> {
                start("guard_hit");
                return true;
            }
            case GUARD_BROKEN -> {
                start("guard_break");
                return true;
            }
            case LIGHT_2 -> {
                start("light_2");
                return true;
            }
            case LIGHT_3 -> {
                start("light_3c");
                return true;
            }
            case SHEATHE -> {
                if (!active()) return false;
                if (ENDING.contains(clip)) return true;              // もう納刀に向かっている
                // 構えて待っている（普段の持ち方）なら: 刃を右へ → 血振り → 納刀
                start("rest_g".equals(clip) || "ready".equals(clip) || GUARD_SET.contains(clip) || atReady() ? "sheathe_r"
                        : "low".equals(clip) ? "sheathe_low" : switch (clip) {
                    case "light_2", "idle_2" -> "sheathe_2";
                    case "light_3c" -> "sheathe_r";
                    case "heavy", "heavy_drawn", "idle_h" -> "sheathe_h";
                    default -> "sheathe";
                });
                return true;
            }
            // 体幹切れ・強化の合図は、今の動きのまま（腕を二重に描かない）
            case EXHAUSTED, EMPOWERED -> {
                return active();
            }
            default -> {
                stop();
                return false;
            }
        }
    }

    // ------------------------------------------------------------------ 描画

    private static boolean shouldRender(LocalPlayer p) {
        Minecraft mc = Minecraft.getInstance();
        if (!enabled || p == null || p.isSpectator()) return false;
        if (!(p.getMainHandItem().getItem() instanceof KatanaItem)) {
            if (active()) stop();
            return false;
        }
        // 鎖蛇の鞭: 何もしていない時も、手に持って構えている。刀に戻ったら（納刀の通知は来ないので）ここで終える
        boolean whip = luckytail.katanacraft.client.kusari.KusariClient.whip(p);
        if (whipView && !whip && active()) stop();
        whipView = whip;
        if (whip && clip == null && !luckytail.katanacraft.client.kusari.KusariClient.armsBusy(p)) start("ready");
        // ガード中: 刀を水平に構える（納刀状態からでも）
        if (ClientKatanaState.guarding && (clip == null || !GUARD_SET.contains(clip))) start("guard");
        // ガードを離して何もしなければ: 血振りをして下段へ
        // （ガード・パリィの後は、普段の持ち方で構えて待つ）
        if (!ClientKatanaState.guarding && clip != null && ("guard".equals(clip)
                || (("parry".equals(clip) || "guard_hit".equals(clip)) && FpPlayer.now() - startAt >= length(clip)))) {
            start("rest_g");
        }
        if (!active() || !mc.options.getCameraType().isFirstPerson()) return false;
        if (endAt >= 0 && FpPlayer.now() >= endAt) {
            stop();
            return false;
        }
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (!shouldRender(p)) return;
        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (renderer == null) renderer = new FpRenderer();
        ItemStack st = p.getMainHandItem();
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(st.getItem());
        if (id == null) return;
        renderer.stack = st;
        renderer.katanaModel = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "item/" + id.getPath() + "_drawn_3d");
        if (whipView) renderer.katanaModel = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "item/" + id.getPath() + "_hilt_3d");
        // 奥義「冥糸・黄泉還り」の間は大太刀（黄泉刃で赤黒く光る間は、その版）
        // 一人称では刀が奥を向いて長さが見えにくいので、刀身を引き延ばした専用のモデルを使う（tools/meishi_obj/odachi_fp.py）
        float od = luckytail.katanacraft.client.meishi.YomigaeriClient.odachiState(p);
        FpTrail.tip = FpTrail.TIP;
        if (od > 0) {
            // 冥糸から系譜を受け継いだ刀（紫電・打刀など）でも、宿るのは冥糸の大太刀。その刀の専用モデルがあれば、それを使う
            String kind = od >= 1F ? "_odachi_crimson_fp_3d" : "_odachi_fp_3d";
            ResourceLocation big = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "item/" + id.getPath() + kind);
            if (mc.getModelManager().getModel(big) == mc.getModelManager().getMissingModel())
                big = ResourceLocation.fromNamespaceAndPath(luckytail.katanacraft.Katanacraft.MODID, "item/meishi" + kind);
            if (mc.getModelManager().getModel(big) != mc.getModelManager().getMissingModel()) {
                renderer.katanaModel = big;
                FpTrail.tip = ODACHI_TIP;
            }
        }
        renderer.sayaModel = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "item/" + id.getPath() + "_sheath_3d");
        renderer.light = event.getPackedLight();
        renderer.render(event.getPoseStack(), INSTANCE, event.getMultiBufferSource(), null, null, event.getPackedLight());
        // 影 MOD が動いている間は、ここで描くと軌跡の色がつながらず欠けるので、画面が出来上がった後に描く
        if (luckytail.katanacraft.client.ShaderCompat.shaderPack()) FpTrail.defer((float) FpPlayer.now());
        else FpTrail.render(event.getMultiBufferSource(), (float) FpPlayer.now());
    }

    /** 影 MOD の時: 画面が出来上がった後に、刀身の軌跡を描く（ShaderCompat から） */
    public static void replayTrail(boolean depthOk) {
        FpTrail.replay(depthOk);
    }

    // ------------------------------------------------------------------ コマンド（クライアント）

    @SubscribeEvent
    public static void onClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("katanafp")
                .then(Commands.literal("on").executes(ctx -> {
                    enabled = true;
                    ctx.getSource().sendSuccess(() -> Component.translatable("command.katanacraft.fp.on"), false);
                    return 1;
                }))
                .then(Commands.literal("off").executes(ctx -> {
                    enabled = false;
                    stop();
                    ctx.getSource().sendSuccess(() -> Component.translatable("command.katanacraft.fp.off"), false);
                    return 1;
                }))
                .then(Commands.literal("play").then(Commands.argument("clip", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(CLIPS, b))
                        .executes(ctx -> {
                            String n = StringArgumentType.getString(ctx, "clip");
                            if (!CLIPS.contains(n)) return 0;
                            enabled = true;
                            start(n);
                            return 1;
                        }))));
    }
}
