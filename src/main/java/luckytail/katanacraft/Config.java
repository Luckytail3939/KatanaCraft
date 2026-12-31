package luckytail.katanacraft;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 戦闘バランス調整用コンフィグ（config/katanacraft-common.toml に出力されます）。
 * 単位の "ticks" は 20ticks = 1秒。
 */
public class Config {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    // ---- 弾き（ジャストガード） ----
    public static final ForgeConfigSpec.IntValue PARRY_WINDOW_TICKS;
    public static final ForgeConfigSpec.IntValue PARRY_REPRESS_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.DoubleValue PARRY_POSTURE_RECOVER;
    public static final ForgeConfigSpec.IntValue PARRY_STAGGER_TICKS;

    // ---- ガード / 体幹 ----
    public static final ForgeConfigSpec.DoubleValue MAX_POSTURE;
    public static final ForgeConfigSpec.DoubleValue GUARD_POSTURE_BASE;
    public static final ForgeConfigSpec.DoubleValue GUARD_POSTURE_PER_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue GUARD_CHIP_RATIO;
    public static final ForgeConfigSpec.IntValue GUARD_BREAK_COUNT;
    public static final ForgeConfigSpec.IntValue GUARD_CHAIN_RESET_TICKS;
    public static final ForgeConfigSpec.IntValue GUARD_BREAK_TICKS;
    public static final ForgeConfigSpec.DoubleValue VULNERABLE_MULTIPLIER;
    public static final ForgeConfigSpec.IntValue POSTURE_REGEN_DELAY_TICKS;
    public static final ForgeConfigSpec.DoubleValue POSTURE_REGEN_PER_TICK;
    public static final ForgeConfigSpec.DoubleValue GUARD_MOVE_SLOW;

    // ---- 攻撃の体幹消費 ----
    public static final ForgeConfigSpec.DoubleValue COST_LIGHT;
    public static final ForgeConfigSpec.DoubleValue COST_LIGHT_FINISHER;
    public static final ForgeConfigSpec.DoubleValue COST_HEAVY;
    public static final ForgeConfigSpec.DoubleValue COST_FLURRY;
    public static final ForgeConfigSpec.DoubleValue COST_DASH_STORM;
    public static final ForgeConfigSpec.IntValue ATTACK_REGEN_DELAY_TICKS;

    // ---- 弾きによる強化 ----
    public static final ForgeConfigSpec.IntValue PARRIES_TO_EMPOWER;
    public static final ForgeConfigSpec.IntValue PARRY_STACK_RESET_TICKS;
    public static final ForgeConfigSpec.IntValue EMPOWER_DURATION_TICKS;

    // ---- ルーン / 固有技 ----
    public static final ForgeConfigSpec.IntValue RUNE_TIMEOUT_TICKS;
    public static final ForgeConfigSpec.IntValue ART_COOLDOWN_TICKS;

    // ---- 奥義 ----
    public static final ForgeConfigSpec.BooleanValue ULT_SHOW_TITLE;
    public static final ForgeConfigSpec.IntValue OUGI_COOLDOWN_SECONDS;
    /** 鎖蛇の毒: 鞭の形態で、満ちた毒が切れるまで・刀の形態で、空から満ちるまで（秒） */
    public static final ForgeConfigSpec.IntValue KUSARI_VENOM_DRAIN_SECONDS, KUSARI_VENOM_CHARGE_SECONDS;
    /** 奥義を放つまでに、ほかの技で使う八芒星の数（鎖蛇・冥糸・紫電） */
    public static final ForgeConfigSpec.IntValue OUGI_SPEND_KUSARIHEBI, OUGI_SPEND_MEISHI, OUGI_SPEND_SHIDEN;
    public static final ForgeConfigSpec.BooleanValue JINRAI_CRACKED_HEARTS;
    public static final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> GOKU_BLACKLIST;
    public static final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> SOUL_THREAD_PULLABLE;
    public static final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> SOUL_THREAD_ANCHORS;
    public static final ForgeConfigSpec.DoubleValue SOUL_THREAD_SMALL_SIZE;
    public static final ForgeConfigSpec.BooleanValue NETHER_PORTAL_LOCK;
    public static final ForgeConfigSpec.BooleanValue JINRAI_SLOW_TIME;
    public static final ForgeConfigSpec.IntValue JINRAI_MAX_HEARTS_LOST;
    public static final ForgeConfigSpec.IntValue JINRAI_MAX_PENALTY_SECONDS;

    static {
        BUILDER.push("parry");
        PARRY_WINDOW_TICKS = BUILDER.comment("ガードキーを押してから弾きが成立する猶予 (ticks)。8 = 0.4秒")
                .defineInRange("parryWindowTicks", 8, 1, 40);
        PARRY_REPRESS_COOLDOWN_TICKS = BUILDER.comment("連打対策: 前回のガード入力からこのticks以内の再入力では弾き判定が発生しない")
                .defineInRange("parryRepressCooldownTicks", 6, 0, 40);
        PARRY_POSTURE_RECOVER = BUILDER.comment("弾き成功時に回復する体幹")
                .defineInRange("parryPostureRecover", 8.0, 0.0, 1000.0);
        PARRY_STAGGER_TICKS = BUILDER.comment("弾かれた攻撃者が怯む時間 (ticks)")
                .defineInRange("parryStaggerTicks", 12, 0, 200);
        BUILDER.pop();

        BUILDER.push("guard");
        MAX_POSTURE = BUILDER.comment("体幹の最大値")
                .defineInRange("maxPosture", 100.0, 1.0, 10000.0);
        GUARD_POSTURE_BASE = BUILDER.comment("通常ガード1回で削られる体幹（固定値）")
                .defineInRange("guardPostureBase", 14.0, 0.0, 1000.0);
        GUARD_POSTURE_PER_DAMAGE = BUILDER.comment("通常ガードで削られる体幹（被ダメージ1あたり）")
                .defineInRange("guardPosturePerDamage", 3.0, 0.0, 100.0);
        GUARD_CHIP_RATIO = BUILDER.comment("通常ガード時に貫通するダメージの割合")
                .defineInRange("guardChipRatio", 0.2, 0.0, 1.0);
        GUARD_BREAK_COUNT = BUILDER.comment("この回数連続で通常ガードするとガードが崩れる")
                .defineInRange("guardBreakCount", 4, 1, 100);
        GUARD_CHAIN_RESET_TICKS = BUILDER.comment("通常ガードの間隔がこれを超えたら連続カウントをリセット (ticks)")
                .defineInRange("guardChainResetTicks", 50, 1, 1200);
        GUARD_BREAK_TICKS = BUILDER.comment("ガード崩し時の行動不能・被ダメージ上昇の時間 (ticks)。10 = 0.5秒")
                .defineInRange("guardBreakTicks", 10, 1, 200);
        VULNERABLE_MULTIPLIER = BUILDER.comment("ガード崩し中の被ダメージ倍率")
                .defineInRange("vulnerableMultiplier", 1.5, 1.0, 10.0);
        POSTURE_REGEN_DELAY_TICKS = BUILDER.comment("最後に体幹を削られてから回復が始まるまで (ticks)")
                .defineInRange("postureRegenDelayTicks", 40, 0, 1200);
        POSTURE_REGEN_PER_TICK = BUILDER.comment("体幹の自然回復量 (1tickあたり。ガード中は1/3)")
                .defineInRange("postureRegenPerTick", 0.8, 0.0, 100.0);
        GUARD_MOVE_SLOW = BUILDER.comment("ガード中の移動速度低下率")
                .defineInRange("guardMoveSlow", 0.35, 0.0, 1.0);
        BUILDER.pop();

        BUILDER.push("attackCost");
        COST_LIGHT = BUILDER.comment("通常斬撃 1・2段目の体幹消費").defineInRange("light", 5.0, 0.0, 1000.0);
        COST_LIGHT_FINISHER = BUILDER.comment("通常斬撃 3段目の体幹消費").defineInRange("lightFinisher", 8.0, 0.0, 1000.0);
        COST_HEAVY = BUILDER.comment("横薙ぎ（右クリック）の体幹消費").defineInRange("heavy", 12.0, 0.0, 1000.0);
        COST_FLURRY = BUILDER.comment("抜刀連撃（左長押し）の体幹消費").defineInRange("flurry", 18.0, 0.0, 1000.0);
        COST_DASH_STORM = BUILDER.comment("踏み込み乱舞（右長押し）の体幹消費").defineInRange("dashStorm", 25.0, 0.0, 1000.0);
        ATTACK_REGEN_DELAY_TICKS = BUILDER.comment("攻撃で体幹を消費してから回復が始まるまで (ticks)。被ガード時の遅延より短めにしておく")
                .defineInRange("attackRegenDelayTicks", 25, 0, 1200);
        BUILDER.pop();

        BUILDER.push("empower");
        PARRIES_TO_EMPOWER = BUILDER.comment("この回数弾くと刀が強化状態になる").defineInRange("parriesToEmpower", 3, 1, 100);
        PARRY_STACK_RESET_TICKS = BUILDER.comment("弾きの間隔がこれを超えると弾き回数がリセットされる (ticks)")
                .defineInRange("parryStackResetTicks", 300, 1, 12000);
        EMPOWER_DURATION_TICKS = BUILDER.comment("強化状態の持続時間 (ticks)。次の固有技で消費される")
                .defineInRange("empowerDurationTicks", 600, 1, 72000);
        BUILDER.pop();

        BUILDER.push("art");
        RUNE_TIMEOUT_TICKS = BUILDER.comment("ルーンが消えるまでの入力猶予 (ticks)")
                .defineInRange("runeTimeoutTicks", 40, 5, 400);
        ART_COOLDOWN_TICKS = BUILDER.comment("固有技のクールダウン (ticks)")
                .defineInRange("artCooldownTicks", 100, 0, 12000);
        KUSARI_VENOM_DRAIN_SECONDS = BUILDER.comment("鎖蛇: 鎖（鞭）の形態で、満ちた毒がすべて切れるまでの秒数")
                .defineInRange("kusariVenomDrainSeconds", 25, 1, 3600);
        KUSARI_VENOM_CHARGE_SECONDS = BUILDER.comment("鎖蛇: 刀の形態で、毒が空から満ちるまでの秒数")
                .defineInRange("kusariVenomChargeSeconds", 40, 1, 3600);
        BUILDER.pop();

        BUILDER.push("ultimate");
        ULT_SHOW_TITLE = BUILDER.comment("奥義の技名（理外・刻断ち）を画面に出すか。false にすると、納刀の後すぐに時が動き出す")
                .define("showTitle", true);
        OUGI_COOLDOWN_SECONDS = BUILDER.comment("奥義（紫電・刻断ち、冥糸・黄泉還り、鎖蛇・水蛟ノ匣）を放った後、もう一度放てるまでの秒数。",
                        "奥義ゲージ・八芒星の条件とは別にかかる。0 でクールタイムなし")
                .defineInRange("ougiCooldownSeconds", 300, 0, 3600);
        OUGI_SPEND_KUSARIHEBI = BUILDER.comment("鎖蛇・水蛟ノ匣を放つまでに、ほかの技で使う八芒星の数。0 で条件なし。",
                        "刀ごとに数え、奥義を放つと 0 に戻る。星を使う技をまだ一つも会得していない刀には、この条件はかからない")
                .defineInRange("ougiSpendKusarihebi", 4, 0, 99);
        OUGI_SPEND_MEISHI = BUILDER.comment("冥糸・黄泉還りを放つまでに、ほかの技で使う八芒星の数。0 で条件なし")
                .defineInRange("ougiSpendMeishi", 8, 0, 99);
        OUGI_SPEND_SHIDEN = BUILDER.comment("紫電・刻断ちを放つまでに、ほかの技で使う八芒星の数。0 で条件なし")
                .defineInRange("ougiSpendShiden", 12, 0, 99);
        BUILDER.pop();

        BUILDER.push("gokujiraisou");
        GOKU_BLACKLIST = BUILDER.comment("紫電・極磁雷葬で串刺しにして運べない（斬るだけの）敵。エンティティID の一覧。",
                        "データパックのタグ katanacraft:gokujiraisou_uncarriable にも、同じように追加できる")
                .defineListAllowEmpty("uncarriable", java.util.List.of("minecraft:ender_dragon", "minecraft:wither", "minecraft:warden",
                        "minecraft:elder_guardian", "minecraft:ravager", "minecraft:ghast", "minecraft:iron_golem", "minecraft:giant",
                        "katanacraft:raiju"), o -> o instanceof String);
        BUILDER.pop();

        BUILDER.push("soulThread");
        SOUL_THREAD_PULLABLE = BUILDER.comment("冥糸の固有技「魂縫い」で、大きさに関係なく自分のもとへ引き寄せられる敵。",
                        "エンティティID（例: minecraft:iron_golem）か、#付きのタグ（例: #minecraft:raiders）")
                .defineListAllowEmpty("pullable", java.util.List.of(), o -> o instanceof String);
        SOUL_THREAD_ANCHORS = BUILDER.comment("魂縫いで、大きさに関係なく引き寄せられない重い敵（傷は負わせるが、糸が切れる。書き方は pullable と同じ）。",
                        "両方に書いた場合は、こちらが優先")
                .defineListAllowEmpty("anchors", java.util.List.of(), o -> o instanceof String);
        SOUL_THREAD_SMALL_SIZE = BUILDER.comment("上の一覧に無い敵は、体の大きさ（幅×幅×高さ）がこれ以下なら引き寄せ、これより大きければ重すぎて糸が切れる。",
                        "目安: ゾンビ 0.7 / クモ 1.8 / アイアンゴーレム 5.3")
                .defineInRange("smallSize", 1.3, 0.0, 1000.0);
        BUILDER.pop();

        BUILDER.push("meikai");
        NETHER_PORTAL_LOCK = BUILDER.comment("火打石などでネザーゲートを開けなくするか（冥界の最下層の「冥府の炎」でだけ開く）")
                .define("netherPortalLock", true);
        BUILDER.pop();

        BUILDER.push("jinrai");
        JINRAI_CRACKED_HEARTS = BUILDER.comment("紫電・迅雷降臨の反動で減った最大体力を、左からひび割れた灰色のハートで表示するか（false ならバニラどおりハートが減るだけ）")
                .define("crackedHearts", true);
        JINRAI_SLOW_TIME = BUILDER.comment("一人で遊んでいる時、刀の段階 Lv.3 以上で周りの時間を遅くするか（30% / 50% / 80%）")
                .define("slowTime", true);
        JINRAI_MAX_HEARTS_LOST = BUILDER.comment("最大まで（20秒）使った時に減る最大体力（ハートの数）。使った時間に比例する")
                .defineInRange("maxHeartsLost", 5, 0, 9);
        JINRAI_MAX_PENALTY_SECONDS = BUILDER.comment("最大まで（20秒）使った時に、最大体力が減っている時間（秒）。使った時間に比例する")
                .defineInRange("maxPenaltySeconds", 90, 1, 3600);
        BUILDER.pop();
    }

    public static final ForgeConfigSpec SPEC = BUILDER.build();
}
