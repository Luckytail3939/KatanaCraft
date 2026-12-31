package luckytail.katanacraft.client;

import luckytail.katanacraft.network.S2CCombatStatePacket;

/** サーバーから受け取った自分の戦闘状態（HUD描画用） */
public final class ClientKatanaState {
    private ClientKatanaState() {}

    public static final int MAX_RUNES = 16;

    public static long clientTicks;

    public static float posture = 100F;
    public static float maxPosture = 100F;
    public static float displayPosture = 100F; // 表示用（なめらかに追従）
    public static long postureHitTime = -1000;  // 削られた瞬間（フラッシュ演出）
    public static boolean guarding;

    public static byte[] runes = new byte[0];
    public static final long[] runeTimes = new long[MAX_RUNES];
    public static int sequenceLength;
    public static int runeTimer;
    public static int artCooldown;
    public static int artCooldownMax = 1;

    public static int parryStacks;
    public static int parriesToEmpower = 3;
    public static int empoweredTicks;
    public static int empowerDuration = 1;
    public static long empowerStart = -1000;  // 強化された瞬間（演出用）
    public static long exhaustedTime = -1000; // 体幹不足で攻撃が出なかった瞬間

    // 奥義
    public static boolean ultEquipped;
    public static int ultStars;
    public static float ultGauge;          // 0〜1
    public static float displayUltGauge;   // 表示用
    public static boolean ultBusy;
    public static long ultFullTime = -1000;   // 満タンになった瞬間
    public static long starTime = -1000;      // 星が灯った瞬間
    public static int lastStar = -1;          // 最後に灯った星の番号

    /** 右クリック / 左クリックで放つ奥義（KatanaTechnique の番号、-1 で無し） */
    public static int ultUse = -1, ultAttack = -1;
    /** 迅雷降臨の最中 */
    public static boolean jinrai;

    /** 八芒星で選んでいる星（装備している技の並び順） */
    public static int selectedSlot;
    public static long selectTime = -1000;

    /** 手に持つ紫電に装備している、シフトで溜めて放つ技（並び順 = 八芒星の星） */
    /** 神格中か（神格剤を打った） */
    public static boolean divine() {
        net.minecraft.client.player.LocalPlayer p = net.minecraft.client.Minecraft.getInstance().player;
        return p != null && p.hasEffect(luckytail.katanacraft.registry.ModEffects.DIVINITY.get());
    }

    /** 神格中に、この刀で撃てる神格の技（継承の座で選んだ技。刀の種類か系譜が合うもの）。無ければ null */
    @javax.annotation.Nullable
    public static luckytail.katanacraft.soul.KatanaTechnique divineTech() {
        net.minecraft.client.player.LocalPlayer p = net.minecraft.client.Minecraft.getInstance().player;
        if (p == null || !divine()) return null;
        net.minecraft.world.item.ItemStack st = p.getMainHandItem();
        if (!(st.getItem() instanceof luckytail.katanacraft.item.KatanaItem)) return null;
        return luckytail.katanacraft.soul.KatanaSoul.selectedDivine(st);
    }

    /** 神格中に、この刀で神格の技を撃つ資格があるか */
    public static boolean divineCapable() {
        return divineTech() != null;
    }

    public static java.util.List<luckytail.katanacraft.soul.KatanaTechnique> ultSlots() {
        net.minecraft.client.player.LocalPlayer p = net.minecraft.client.Minecraft.getInstance().player;
        if (p == null || !(p.getMainHandItem().getItem() instanceof luckytail.katanacraft.item.KatanaItem)) return java.util.List.of();
        // 神格中: この技しか撃てない
        if (divineCapable()) return java.util.List.of(divineTech());
        if (divine()) return java.util.List.of();
        net.minecraft.world.item.ItemStack st = p.getMainHandItem();
        java.util.List<luckytail.katanacraft.soul.KatanaTechnique> out = new java.util.ArrayList<>();
        for (luckytail.katanacraft.soul.KatanaTechnique t : luckytail.katanacraft.soul.KatanaSoul.equipped(st)) {
            if (t.isUltimate() && luckytail.katanacraft.soul.KatanaSoul.learned(st, t)) out.add(t);
        }
        return out;
    }

    /** 選んでいる技（無ければ null） */
    @javax.annotation.Nullable
    public static luckytail.katanacraft.soul.KatanaTechnique selectedTech() {
        java.util.List<luckytail.katanacraft.soul.KatanaTechnique> l = ultSlots();
        if (l.isEmpty()) return null;
        selectedSlot = Math.floorMod(selectedSlot, l.size());
        return l.get(selectedSlot);
    }

    /** そのボタンで放つ奥義（無ければ null） */
    @javax.annotation.Nullable
    public static luckytail.katanacraft.soul.KatanaTechnique ultFor(int button) {
        int i = button == luckytail.katanacraft.soul.KatanaTechnique.BIND_USE ? ultUse : ultAttack;
        luckytail.katanacraft.soul.KatanaTechnique[] all = luckytail.katanacraft.soul.KatanaTechnique.values();
        return i >= 0 && i < all.length ? all[i] : null;
    }

    /** 奥義のクールタイムが終わる時刻（クライアントのワールド時刻、技ごと） */
    private static long[] ougiEnd = new long[0];

    public static void setOugiCooldowns(int[] remaining) {
        net.minecraft.client.multiplayer.ClientLevel lv = net.minecraft.client.Minecraft.getInstance().level;
        long now = lv != null ? lv.getGameTime() : 0;
        ougiEnd = new long[remaining.length];
        for (int i = 0; i < remaining.length; i++) ougiEnd[i] = remaining[i] > 0 ? now + remaining[i] : 0;
    }

    /** 奥義のクールタイムの残り（tick） */
    public static long ougiRemaining(@javax.annotation.Nullable luckytail.katanacraft.soul.KatanaTechnique t) {
        net.minecraft.client.multiplayer.ClientLevel lv = net.minecraft.client.Minecraft.getInstance().level;
        if (t == null || lv == null || t.ordinal() >= ougiEnd.length || ougiEnd[t.ordinal()] == 0) return 0;
        return Math.max(0, ougiEnd[t.ordinal()] - lv.getGameTime());
    }

    /** その奥義を放つまでに、ほかの技で使う星の残り（0 = 満たしている） */
    public static int ougiSpendLeft(@javax.annotation.Nullable luckytail.katanacraft.soul.KatanaTechnique t) {
        net.minecraft.client.player.LocalPlayer p = net.minecraft.client.Minecraft.getInstance().player;
        if (t == null || p == null || !t.isOugi()) return 0;
        net.minecraft.world.item.ItemStack st = p.getMainHandItem();
        return Math.max(0, luckytail.katanacraft.soul.KatanaSoul.ougiNeed(st, t) - luckytail.katanacraft.soul.KatanaSoul.spent(st));
    }

    /** その奥義を今放てるか */
    public static boolean techReady(@javax.annotation.Nullable luckytail.katanacraft.soul.KatanaTechnique t) {
        if (t != null && t.isDivine()) {
            net.minecraft.client.player.LocalPlayer p = net.minecraft.client.Minecraft.getInstance().player;
            return p != null && divineTech() == t && !ultBusy && !jinrai && ultGauge >= 0.999F
                    && luckytail.katanacraft.soul.KatanaSoul.points(p.getMainHandItem()) >= luckytail.katanacraft.soul.KatanaTechnique.SHINKOKU_SOUL;
        }
        return t != null && ultEquipped && !ultBusy && !jinrai && ultStars >= t.starCost && ultGauge >= 0.999F && ougiRemaining(t) <= 0 && ougiSpendLeft(t) <= 0
                && (t != luckytail.katanacraft.soul.KatanaTechnique.CHIKURAI || ultStars < luckytail.katanacraft.soul.KatanaSoul.MAX_STARS);
    }

    public static boolean readyFor(int button) {
        return techReady(ultFor(button));
    }

    /** 選んでいる技を放てる */
    public static boolean ultReady() {
        return techReady(selectedTech());
    }

    public static boolean isEmpowered() {
        return empoweredTicks > 0;
    }

    public static byte[] flashRunes = new byte[0];
    public static long flashStart = -1000;

    public static void apply(S2CCombatStatePacket p) {
        if (p.posture < posture - 0.01F) postureHitTime = clientTicks;
        posture = p.posture;
        maxPosture = Math.max(1F, p.maxPosture);
        guarding = p.guarding;
        sequenceLength = Math.min(MAX_RUNES, p.sequenceLength);
        runeTimer = p.runeTimer;
        artCooldown = p.artCooldown;
        artCooldownMax = Math.max(1, p.artCooldownMax);
        if (p.empoweredTicks > 0 && empoweredTicks <= 0) empowerStart = clientTicks;
        parryStacks = p.parryStacks;
        parriesToEmpower = Math.max(1, p.parriesToEmpower);
        empoweredTicks = p.empoweredTicks;
        empowerDuration = Math.max(1, p.empowerDuration);
        if (p.ultStars > ultStars && p.ultEquipped) { starTime = clientTicks; lastStar = p.ultStars - 1; }
        if (p.ultGauge >= 0.999F && ultGauge < 0.999F) ultFullTime = clientTicks;
        ultEquipped = p.ultEquipped;
        ultStars = p.ultStars;
        ultGauge = p.ultGauge;
        ultBusy = p.ultBusy;
        ultUse = p.ultUse;
        ultAttack = p.ultAttack;
        jinrai = p.jinrai;

        byte[] incoming = p.runes.length > MAX_RUNES ? java.util.Arrays.copyOf(p.runes, MAX_RUNES) : p.runes;
        for (int i = 0; i < incoming.length; i++) {
            if (i >= runes.length || runes[i] != incoming[i]) runeTimes[i] = clientTicks;
        }
        if (p.artFired) {
            flashRunes = incoming.clone();
            flashStart = clientTicks;
            runes = new byte[0];
        } else {
            runes = incoming;
        }
    }

    public static void tick() {
        clientTicks++;
        if (artCooldown > 0) artCooldown--;
        if (runeTimer > 0) runeTimer--;
        if (empoweredTicks > 0) empoweredTicks--;
        displayPosture += (posture - displayPosture) * 0.35F;
        displayUltGauge += (ultGauge - displayUltGauge) * 0.25F;
    }
}
