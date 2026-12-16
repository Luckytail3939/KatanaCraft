package luckytail.katanacraft.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import luckytail.katanacraft.forge.Blueprints;
import luckytail.katanacraft.forge.ForgeData;
import luckytail.katanacraft.forge.ForgeMenu;
import luckytail.katanacraft.forge.MizubuneBlockEntity;
import luckytail.katanacraft.forge.Smithing;
import luckytail.katanacraft.item.ForgedPartItem;
import luckytail.katanacraft.item.SteelData;
import luckytail.katanacraft.item.SteelItem;
import luckytail.katanacraft.network.C2SForgeActionPacket;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.registry.ModItems;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 鍛冶の画面（ウェポンマスターの手入れ画面を参考にした配置）。
 *
 *  左の枠 : 温度計・風量 / 3×3の材料（設計図どおりの場所に薄く見本が出る）/ 燃料 / 完成品
 *  右の枠 : 「鍛冶」タブ … 完成品が大きく半透明で表示され、その上で叩く・焼き入れのミニゲーム
 *           「設計図」タブ … 鍛冶台に収めた設計図の一覧と、新しい設計図を収める枠
 *
 * 画像を使わずにコードで描いている仮の見た目。座標は定数にまとめてある。
 */
public class ForgeScreen extends AbstractContainerScreen<ForgeMenu> {

    private static final int W = 256, H = 244;

    // 色
    private static final int C_PANEL = 0xFF2B211B, C_INNER = 0xFF3B2E25, C_EDGE_HI = 0xFF6B5442, C_EDGE_LO = 0xFF15100C;
    private static final int C_PREVIEW = 0xFF1A1512;
    private static final int C_TEXT = 0xFFE8D9C0, C_DIM = 0xFF9C8A72, C_OK = 0xFF8FD46A, C_NG = 0xFFE0563B, C_WARN = 0xFFF0A040;
    private static final int C_TAB_ON = 0xFF4A3A2E, C_TAB_OFF = 0xFF241B16;
    private static final int C_POINT = 0xFFFFD36A;

    // 左の枠
    private static final int LEFT_X = 4, LEFT_Y = 20, LEFT_W = 92, LEFT_H = 128;
    private static final int THERMO_X = 10, THERMO_Y = 28, THERMO_W = 7, THERMO_H = 72, THERMO_MAX = 1700;
    private static final int AIR_X = 20, AIR_W = 3;
    private static final int FLAME_X = 14, FLAME_Y = 111;
    // 右の枠
    private static final int RIGHT_X = 100, RIGHT_Y = 20, RIGHT_W = 152, RIGHT_H = 128;
    private static final int PREVIEW_SIZE = 80, PREVIEW_X = RIGHT_X + (RIGHT_W - PREVIEW_SIZE) / 2, PREVIEW_Y = 38;
    private static final int BAR_X = 104, BAR_Y = 122, BAR_W = 144, BAR_H = 6;
    private static final int BTN_Y = 131, BTN_H = 14;
    // タブ
    private static final int TAB_Y = 4, TAB_W = 52, TAB_H = 14, TAB_FORGE_X = 6, TAB_BLUEPRINT_X = 60;
    // 設計図の一覧
    private static final int LIST_X = 104, LIST_Y = 26, LIST_W = 136, ROW_H = 20, LIST_ROWS = 4;
    private int listScroll;

    // ミニゲーム
    private static final long RING_MS = 1300, RING_DELAY_MS = 250, QUENCH_PERIOD_MS = 1400;
    private static final int POINT_R = 6, RING_MAX_R = 20;

    private enum Tab { FORGE, BLUEPRINT }

    private Tab tab = Tab.FORGE;
    private Button pumpButton, quenchButton, cancelButton;

    // 叩きの状態（クライアントだけ）
    private int lastHits = -1;
    private long ringStart;
    private boolean waiting;
    private long waitUntil;
    private long quenchStart;

    // 焼き入れのアニメーション（クライアントだけ）
    private static final long QUENCH_ANIM_MS = 1600;
    private static final int[] GRADE_COLORS = {0xFFB0A090, 0xFFE8D9C0, 0xFF8FD46A, 0xFFFFD36A};
    private long animStart = -1;
    private int animGrade;
    private boolean animWater;
    private int animHeat;
    private ItemStack animStack = ItemStack.EMPTY;
    private ForgeData.Phase lastPhase = ForgeData.Phase.NONE;

    public ForgeScreen(ForgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = W;
        imageHeight = H;
        inventoryLabelX = ForgeMenu.INV_X;
        inventoryLabelY = ForgeMenu.INV_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        pumpButton = addRenderableWidget(Button.builder(Component.translatable("gui.katanacraft.forge.bellows"),
                b -> send(ForgeMenu.A_PUMP)).bounds(leftPos + 104, topPos + BTN_Y, 46, BTN_H).build());
        quenchButton = addRenderableWidget(Button.builder(Component.translatable("gui.katanacraft.forge.quench"),
                b -> onActionButton()).bounds(leftPos + 152, topPos + BTN_Y, 46, BTN_H).build());
        cancelButton = addRenderableWidget(Button.builder(Component.translatable("gui.katanacraft.forge.cancel"),
                b -> onCancel()).bounds(leftPos + 200, topPos + BTN_Y, 48, BTN_H).build());
        updateButtons();
    }

    /** 中止ボタン。土置き・荒研ぎは画面の状態も最初に戻す（荒研ぎの途中なら経験値を消費） */
    private void onCancel() {
        if (menu.phase() == ForgeData.Phase.PAINTING) resetClay();
        if (menu.phase() == ForgeData.Phase.GRINDING) resetGrind();
        send(ForgeMenu.A_CANCEL);
    }

    /** 真ん中のボタン: 焼き入れ / 折り返しを仕上げる / 土置き・研ぎの完了 */
    private void onActionButton() {
        switch (menu.phase()) {
            case QUENCH -> startQuench();
            case PAINTING -> send(ForgeMenu.A_CLAY, Math.round(clayCoverage() * 100F), Math.round(clayEdge() * 100F), Math.round(clayEven() * 100F));
            case GRINDING -> send(ForgeMenu.A_GRIND, Math.round(grindScore() * 100F), Math.round(grindOver() * 100F));
            default -> { if (canFinishFold()) send(ForgeMenu.A_FINISH_FOLD); }
        }
    }

    private boolean canFinishFold() {
        Blueprints.Blueprint bp = menu.blueprint();
        ForgeData.Phase p = menu.phase();
        return bp != null && bp.fold() && menu.folds() >= 1 && menu.hits() % Smithing.HITS_PER_FOLD == 0
                && (p == ForgeData.Phase.HAMMERING || p == ForgeData.Phase.HEATING);
    }

    /** 焼き入れボタン: 評価を決めて送り、アニメーションを始める */
    private void startQuench() {
        Blueprints.Blueprint bp = menu.blueprint();
        if (bp == null || animating()) return;
        int grade = quenchGrade();
        animStack = bp.resultStack();
        animStack.setCount(1);
        animGrade = grade;
        animWater = menu.tankFluid() == MizubuneBlockEntity.Fluid.WATER;
        animHeat = menu.workHeat();
        animStart = Util.getMillis();
        send(ForgeMenu.A_QUENCH, grade, 0);
    }

    private boolean animating() {
        return animStart >= 0 && Util.getMillis() - animStart < QUENCH_ANIM_MS;
    }

    private void send(int action) {
        send(action, 0, 0);
    }

    private void send(int action, int a, int b) {
        send(action, a, b, 0);
    }

    private void send(int action, int a, int b, int c) {
        ModNetwork.CHANNEL.sendToServer(new C2SForgeActionPacket(menu.containerId, action, a, b, c));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateButtons();
    }

    private void updateButtons() {
        ForgeData.Phase phase = menu.phase();
        boolean forgeTab = tab == Tab.FORGE;
        boolean cold = phase == ForgeData.Phase.PAINTING || phase == ForgeData.Phase.GRINDING;
        pumpButton.visible = forgeTab && !cold;
        pumpButton.active = menu.formed();
        if (phase == ForgeData.Phase.QUENCH) {
            quenchButton.setMessage(Component.translatable("gui.katanacraft.forge.quench"));
            quenchButton.visible = forgeTab && !animating();
            quenchButton.active = menu.hasTank() && menu.tankFluid() != MizubuneBlockEntity.Fluid.NONE;
        } else if (cold) {
            quenchButton.setMessage(Component.translatable("gui.katanacraft.forge.done"));
            quenchButton.visible = forgeTab;
            quenchButton.active = true;
        } else {
            quenchButton.setMessage(Component.translatable("gui.katanacraft.forge.finish_fold"));
            quenchButton.visible = forgeTab && canFinishFold();
            quenchButton.active = true;
        }
        cancelButton.visible = forgeTab && !animating()
                && (phase == ForgeData.Phase.HEATING || phase == ForgeData.Phase.HAMMERING
                    || phase == ForgeData.Phase.QUENCH || phase == ForgeData.Phase.SMELTING
                    || phase == ForgeData.Phase.PAINTING || phase == ForgeData.Phase.GRINDING);
        menu.clientBlueprintTab = tab == Tab.BLUEPRINT;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        trackPhase();
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    /** フェーズが変わった時の初期化と、叩きの時間切れ */
    private void trackPhase() {
        long now = Util.getMillis();
        ForgeData.Phase phase = menu.phase();
        // 焼き入れを送ったのにサーバーに断られた（油が足りない等）→ アニメーションをやめる
        if (animStart >= 0 && now - animStart > 600 && now - animStart < QUENCH_ANIM_MS && phase == ForgeData.Phase.QUENCH) {
            animStart = -1;
        }
        if (phase != lastPhase) {
            if (phase == ForgeData.Phase.QUENCH) quenchStart = now;
            if (phase == ForgeData.Phase.HAMMERING) playUi(SoundEvents.FIRECHARGE_USE, 1.6F);
            if (phase == ForgeData.Phase.SMELTING) playUi(SoundEvents.LAVA_AMBIENT, 1.0F);
            if (phase == ForgeData.Phase.PAINTING) resetClay();
            if (phase == ForgeData.Phase.GRINDING) resetGrind();
            lastPhase = phase;
        }
        if (phase != ForgeData.Phase.HAMMERING) {
            lastHits = -1;
            waiting = false;
            return;
        }
        int hits = menu.hits();
        if (hits != lastHits) {
            lastHits = hits;
            ringStart = now + RING_DELAY_MS;
            waiting = false;
        }
        if (waiting && now > waitUntil) { // サーバーの返事が来ない（冷えて炉に戻った等）→ やり直し
            waiting = false;
            ringStart = now + RING_DELAY_MS;
        }
        if (!waiting && ringProgress(now) > 1.3F) { // 叩かずに時間切れ → 空振り
            send(ForgeMenu.A_HIT, 0, 0);
            waiting = true;
            waitUntil = now + 700;
        }
    }

    private float ringProgress(long now) {
        return (now - ringStart) / (float) RING_MS;
    }

    // ------------------------------------------------------------------ 背景

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        bevel(g, x, y, W, H, C_PANEL);
        bevelIn(g, x + LEFT_X, y + LEFT_Y, LEFT_W, LEFT_H, C_INNER);
        bevelIn(g, x + RIGHT_X, y + RIGHT_Y, RIGHT_W, RIGHT_H, C_INNER);

        drawTab(g, x + TAB_FORGE_X, Component.translatable("gui.katanacraft.forge.tab.forge"), tab == Tab.FORGE, true);
        drawTab(g, x + TAB_BLUEPRINT_X, Component.translatable("gui.katanacraft.forge.tab.blueprint"), tab == Tab.BLUEPRINT, menu.hasWorkbench());

        renderLeft(g, x, y);
        if (tab == Tab.FORGE) renderWork(g, x, y, mouseX, mouseY);
        else renderBlueprints(g, x, y, mouseX, mouseY);

        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++)
                slotBg(g, x + ForgeMenu.INV_X + col * 18, y + ForgeMenu.INV_Y + row * 18);
        for (int col = 0; col < 9; col++)
            slotBg(g, x + ForgeMenu.INV_X + col * 18, y + ForgeMenu.INV_Y + 58);
    }

    private void renderLeft(GuiGraphics g, int x, int y) {
        int temp = menu.temperature();

        // 温度計（下から 暗赤 → 赤 → 橙 → 黄 → 白熱）
        int tx = x + THERMO_X, ty = y + THERMO_Y;
        g.fill(tx - 1, ty - 1, tx + THERMO_W + 1, ty + THERMO_H + 1, C_EDGE_LO);
        g.fill(tx, ty, tx + THERMO_W, ty + THERMO_H, 0xFF120D0A);
        int filled = Mth.clamp(Math.round(THERMO_H * temp / (float) THERMO_MAX), 0, THERMO_H);
        for (int i = 0; i < filled; i++) {
            int t = Math.round(THERMO_MAX * (i + 0.5F) / THERMO_H);
            g.fill(tx + 1, ty + THERMO_H - 1 - i, tx + THERMO_W - 1, ty + THERMO_H - i, heatColor(t));
        }
        for (int mark : new int[] {800, 1000, 1500}) {
            int my = ty + THERMO_H - Math.round(THERMO_H * mark / (float) THERMO_MAX);
            g.fill(tx - 2, my, tx + THERMO_W + 2, my + 1, C_TEXT);
        }
        // 叩ける温度の目印（設計図を選んでいる時）
        Blueprints.Blueprint bp = menu.blueprint();
        if (bp != null) {
            int my = ty + THERMO_H - Math.round(THERMO_H * bp.forgeMin() / (float) THERMO_MAX);
            g.fill(tx - 3, my, tx, my + 1, C_OK);
        }
        // 風量
        int ax = x + AIR_X;
        g.fill(ax - 1, ty - 1, ax + AIR_W + 1, ty + THERMO_H + 1, C_EDGE_LO);
        int airH = Math.round(THERMO_H * Mth.clamp(menu.air() / 100F, 0F, 1F));
        g.fill(ax, ty + THERMO_H - airH, ax + AIR_W, ty + THERMO_H, 0xFF7FC8F0);
        small(g, Component.literal(temp + "℃"), x + 6, y + 103, heatColor(Math.max(temp, 600)));

        // 3×3 と見本
        for (int i = 0; i < 9; i++) {
            int sx = x + ForgeMenu.GRID_X + (i % 3) * 18, sy = y + ForgeMenu.GRID_Y + (i / 3) * 18;
            slotBg(g, sx, sy);
            if (bp != null && menu.getSlot(ForgeData.SLOT_GRID + i).getItem().isEmpty()) {
                ItemStack ghost = bp.cell(i);
                if (!ghost.isEmpty()) {
                    g.renderItem(ghost, sx, sy);
                    g.pose().pushPose();
                    g.pose().translate(0, 0, 300);
                    g.fill(sx, sy, sx + 16, sy + 16, 0xB01E1712);
                    g.pose().popPose();
                }
            }
        }
        if (menu.locked()) { // 作業中は材料を動かせない
            int gx = x + ForgeMenu.GRID_X - 1, gy = y + ForgeMenu.GRID_Y - 1;
            g.renderOutline(gx - 1, gy - 1, 18 * 3 + 2, 18 * 3 + 2, 0xFFF08030);
        }

        // 燃料と完成品
        small(g, Component.translatable("gui.katanacraft.forge.fuel"), x + ForgeMenu.FUEL_X, y + ForgeMenu.FUEL_Y - 8, C_DIM);
        small(g, Component.translatable("gui.katanacraft.forge.output"), x + ForgeMenu.OUT_X, y + ForgeMenu.OUT_Y - 8, C_DIM);
        slotBg(g, x + ForgeMenu.FUEL_X, y + ForgeMenu.FUEL_Y);
        slotBg(g, x + ForgeMenu.OUT_X, y + ForgeMenu.OUT_Y);
        g.renderOutline(x + ForgeMenu.OUT_X - 2, y + ForgeMenu.OUT_Y - 2, 20, 20, 0xFFB08850);
        drawFlame(g, x + FLAME_X, y + FLAME_Y, menu.burnProgress());

        // みずぶね
        Component tank;
        int color;
        if (!menu.formed()) {
            tank = Component.translatable("gui.katanacraft.forge.broken");
            color = C_NG;
        } else if (!menu.hasTank()) {
            tank = Component.translatable("gui.katanacraft.forge.tank_line", Component.translatable("gui.katanacraft.forge.missing"));
            color = C_DIM;
        } else {
            String amount = menu.tankAmount() + "mB";
            switch (menu.tankFluid()) {
                case OIL -> { tank = Component.translatable("gui.katanacraft.forge.tank_line", Component.translatable("gui.katanacraft.forge.tank.oil", amount)); color = C_OK; }
                case WATER -> { tank = Component.translatable("gui.katanacraft.forge.tank_line", Component.translatable("gui.katanacraft.forge.tank.water", amount)); color = C_WARN; }
                default -> { tank = Component.translatable("gui.katanacraft.forge.tank_line", Component.translatable("gui.katanacraft.forge.tank.empty")); color = C_DIM; }
            }
        }
        small(g, tank, x + 8, y + 133, color);
    }

    // ------------------------------------------------------------------ 右: 作業

    private void renderWork(GuiGraphics g, int x, int y, int mouseXf, int mouseYf) {
        Blueprints.Blueprint bp = menu.blueprint();
        ForgeData.Phase phase = menu.phase();
        long now = Util.getMillis();

        // 状況の説明
        boolean water = menu.tankFluid() == MizubuneBlockEntity.Fluid.WATER;
        Component status = switch (phase) {
            case NONE -> Component.translatable("gui.katanacraft.forge.status.none");
            case PLACING -> Component.translatable("gui.katanacraft.forge.status.placing");
            case HEATING -> bp != null && bp.quench() && bp.hits() > 0 && menu.hits() >= bp.hits()
                    ? Component.translatable("gui.katanacraft.forge.status.reheat_quench")
                    : bp != null && bp.smelt() && menu.started()
                    ? Component.translatable("gui.katanacraft.forge.status.resmelt", bp.forgeMin())
                    : menu.hits() > 0
                    ? Component.translatable("gui.katanacraft.forge.status.reheating", menu.hits(), bp != null ? bp.hits() : 0)
                    : Component.translatable("gui.katanacraft.forge.status.heating", bp != null ? bp.forgeMin() : 0);
            case SMELTING -> menu.smeltProgress() >= 1F
                    ? Component.translatable("message.katanacraft.forge.output_full")
                    : Component.translatable("gui.katanacraft.forge.status.smelting",
                        bp != null ? bp.idealMin() : 0, bp != null ? bp.idealMax() : 0, Math.round(menu.smeltProgress() * 100F));
            case HAMMERING -> bp != null && bp.fold()
                    ? Component.translatable("gui.katanacraft.forge.status.folding", bp.idealMin(), bp.idealMax())
                    : Component.translatable("gui.katanacraft.forge.status.hammering", menu.hits(), bp != null ? bp.hits() : 0);
            case QUENCH -> Component.translatable(water ? "gui.katanacraft.forge.status.quench_water" : "gui.katanacraft.forge.status.quench");
            case PAINTING -> Component.translatable("gui.katanacraft.forge.status.painting");
            case GRINDING -> Component.translatable("gui.katanacraft.forge.status.grinding");
        };
        if (phase == ForgeData.Phase.HEATING && bp == Blueprints.YAKIIRE) {
            status = Component.translatable("gui.katanacraft.forge.status.heating_yakiire", bp.idealMin(), bp.idealMax());
        }
        int statusColor = phase == ForgeData.Phase.QUENCH && water ? C_NG
                : phase == ForgeData.Phase.HAMMERING ? C_POINT : C_TEXT;
        if (animating()) {
            status = Component.translatable("gui.katanacraft.forge.status.quenching");
            statusColor = C_TEXT;
        }
        smallWrapped(g, status, x + RIGHT_X + 4, y + RIGHT_Y + 4, RIGHT_W - 8, statusColor);

        if (phase == ForgeData.Phase.PAINTING) { drawClayCanvas(g, x, y, mouseXf, mouseYf); return; }
        if (phase == ForgeData.Phase.GRINDING) { drawGrindCanvas(g, x, y, mouseXf, mouseYf); return; }

        if (animating()) {
            int px = x + PREVIEW_X, py = y + PREVIEW_Y;
            g.fill(px - 3, py - 3, px + PREVIEW_SIZE + 3, py + PREVIEW_SIZE + 3, C_EDGE_LO);
            g.fill(px - 2, py - 2, px + PREVIEW_SIZE + 2, py + PREVIEW_SIZE + 2, C_PREVIEW);
            drawQuenchAnim(g, px, py, now);
            return;
        }

        // 完成品（大きく・半透明）
        int px = x + PREVIEW_X, py = y + PREVIEW_Y;
        g.fill(px - 3, py - 3, px + PREVIEW_SIZE + 3, py + PREVIEW_SIZE + 3, C_EDGE_LO);
        g.fill(px - 2, py - 2, px + PREVIEW_SIZE + 2, py + PREVIEW_SIZE + 2, C_PREVIEW);
        if (bp != null) {
            ItemStack result = bp.resultStack();
            result.setCount(1);
            // 熱いほど赤く光る
            float heat = Mth.clamp((menu.workHeat() - 400F) / 900F, 0F, 1F);
            boolean hot = phase == ForgeData.Phase.HEATING || phase == ForgeData.Phase.HAMMERING
                    || phase == ForgeData.Phase.QUENCH || phase == ForgeData.Phase.SMELTING;
            if (hot) RenderSystem.setShaderColor(1F, 1F - 0.45F * heat, 1F - 0.75F * heat, 1F);
            g.pose().pushPose();
            g.pose().translate(px, py, 0);
            g.pose().scale(PREVIEW_SIZE / 16F, PREVIEW_SIZE / 16F, 1F);
            g.renderItem(result, 0, 0);
            g.pose().popPose();
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);

            // 半透明にする覆い（叩くほど実体化していく）
            int alpha = switch (phase) {
                case PLACING -> 0xD0;
                case HEATING -> 0xA0 - Math.round(0x80 * progress(bp));
                case HAMMERING -> 0x90 - Math.round(0x80 * progress(bp));
                case SMELTING -> 0xA0 - Math.round(0x98 * menu.smeltProgress());
                default -> 0x08;
            };
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            g.fill(px - 2, py - 2, px + PREVIEW_SIZE + 2, py + PREVIEW_SIZE + 2, (Mth.clamp(alpha, 0, 255) << 24) | (C_PREVIEW & 0xFFFFFF));
            // 叩く場所
            if (phase == ForgeData.Phase.HAMMERING && !waiting) drawHitPoint(g, bp, px, py, now);
            // 製錬: 火の粉と進み具合
            if (bp.smelt() && (phase == ForgeData.Phase.SMELTING || phase == ForgeData.Phase.HEATING)) {
                if (phase == ForgeData.Phase.SMELTING) drawEmbers(g, px, py, now);
                int barY = py + PREVIEW_SIZE - 5;
                g.fill(px + 4, barY, px + PREVIEW_SIZE - 4, barY + 3, 0xC0120D0A);
                g.fill(px + 4, barY, px + 4 + Math.round((PREVIEW_SIZE - 8) * menu.smeltProgress()), barY + 3, 0xFFF8C040);
            }
            g.pose().popPose();

            if (bp.fold()) drawFoldInfo(g, bp, px, py);
            // 砂鉄の純度（製錬の時）
            if (bp.smelt() && menu.purity() > 0) {
                int pu = menu.purity();
                small(g, Component.translatable("gui.katanacraft.forge.purity", pu), x + RIGHT_X + 4, y + PREVIEW_Y,
                        colorOf(ForgedPartItem.qualityColor(pu).getColor()));
            }
            if (menu.hits() > 0 || phase == ForgeData.Phase.QUENCH || (bp.smelt() && menu.started())) {
                int q = menu.quality();
                Component qt = Component.translatable("gui.katanacraft.forge.quality", q);
                small(g, qt, x + RIGHT_X + RIGHT_W - 4 - Math.round(font.width(qt) * 0.75F), y + PREVIEW_Y,
                        colorOf(ForgedPartItem.qualityColor(q).getColor()));
            }
        }

        // 下のバー: 鋼の温度 / 焼き入れゲージ
        if (phase == ForgeData.Phase.QUENCH) {
            drawQuenchGauge(g, x + BAR_X, y + BAR_Y, now);
            if (bp != null) {
                int heat = menu.workHeat(), min = Smithing.quenchMin(bp);
                int color = heat - min < 60 ? C_NG : heat - min < 150 ? C_WARN : C_DIM;
                small(g, Component.translatable("gui.katanacraft.forge.quench_heat", heat, min), x + BAR_X, y + BAR_Y - 8, color);
            }
        }
        else if (bp != null && (phase == ForgeData.Phase.HEATING || phase == ForgeData.Phase.HAMMERING || phase == ForgeData.Phase.SMELTING)) {
            drawWorkHeat(g, x + BAR_X, y + BAR_Y, bp);
        }
    }

    /**
     * 焼き入れのアニメーション（約1.6秒）
     *  0.0〜0.4秒 : 赤熱した鋼が油の中へ沈む（しぶき）
     *  0.4〜1.1秒 : じゅっと冷える。赤みが引き、湯気と泡が上がる
     *  1.1〜1.6秒 : 引き上げて評価を表示
     * 水の場合は沈んだ瞬間に爆発する。
     */
    private void drawQuenchAnim(GuiGraphics g, int px, int py, long now) {
        float t = now - animStart;
        int size = PREVIEW_SIZE;
        int surface = py + size * 58 / 100;
        int liquid = animWater ? 0x3A6AC8 : 0xD69A28;
        int cx = px + size / 2;

        float dip = ease(clamp01(t / 380F));
        float rise = ease(clamp01((t - 1100F) / 350F));
        float offset = (dip - rise * 0.85F) * 34F;
        float shake = 0F;
        if (t > 380 && t < 800) shake = Mth.sin(t * 0.15F) * (animWater ? 4F : 1.5F) * (1F - (t - 380F) / 420F);

        boolean exploded = animWater && t > 380;
        // 鋼（冷えるにつれて赤みが引く）
        if (!exploded) {
            float heat0 = Mth.clamp((animHeat - 400F) / 900F, 0F, 1F);
            float heat = heat0 * (1F - clamp01((t - 380F) / 700F));
            RenderSystem.setShaderColor(1F, 1F - 0.45F * heat, 1F - 0.75F * heat, 1F);
            g.pose().pushPose();
            g.pose().translate(px + shake, py + offset, 0);
            g.pose().scale(size / 16F, size / 16F, 1F);
            g.renderItem(animStack, 0, 0);
            g.pose().popPose();
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        }

        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        // 液面（波打つ）
        float fadeIn = clamp01(t / 150F);
        float waveAmp = t > 380 && t < 1000 ? 2.2F : 1.0F;
        for (int i = 0; i < size + 4; i++) {
            int lx = px - 2 + i;
            int top = surface + Math.round(Mth.sin(i * 0.35F + t * 0.012F) * waveAmp);
            g.fill(lx, top, lx + 1, py + size + 2, (Math.round(0xB0 * fadeIn) << 24) | liquid);
            g.fill(lx, top, lx + 1, top + 1, (Math.round(0xE0 * fadeIn) << 24) | 0xFFF0C0);
        }
        if (!exploded) {
            // しぶき
            if (t > 360 && t < 700) {
                float p = (t - 360F) / 340F;
                for (int i = 0; i < 8; i++) {
                    float dx = (i - 3.5F) * 4.5F * p * 2F;
                    float dy = -Mth.sin((float) Math.PI * p) * (10F + (i % 3) * 5F);
                    disc(g, cx + Math.round(dx), surface + Math.round(dy), 1, ((Math.round(0xE0 * (1F - p))) << 24) | 0xFFE8B0);
                }
            }
            // 泡
            for (int i = 0; i < 10; i++) {
                float st = 400F + i * 60F, p = (t - st) / 600F;
                if (p < 0 || p >= 1) continue;
                int bx = px + 8 + (i * 29) % (size - 16);
                int by = Math.round(py + size - p * (py + size - surface));
                ring(g, bx, by, 1.5F, 0xC0FFF0C0);
            }
            // 湯気
            for (int i = 0; i < 14; i++) {
                float st = 380F + i * 50F, p = (t - st) / 760F;
                if (p < 0 || p >= 1) continue;
                int sx = px + 6 + (i * 37) % (size - 12) + Math.round(Mth.sin(p * 6F + i) * 3F);
                int sy = Math.round(surface - p * 38F);
                disc(g, sx, sy, Math.round(2 + p * 6), (Math.round(0x90 * (1F - p)) << 24) | 0xE6E6E6);
            }
        } else {
            // 爆発: 白い閃光と広がる炎
            float p = clamp01((t - 380F) / 500F);
            disc(g, cx, surface, Math.round(6 + p * 40), (Math.round(0xD0 * (1F - p)) << 24) | 0xFF9030);
            g.fill(px - 2, py - 2, px + size + 2, py + size + 2, (Math.round(0xFF * (1F - p)) << 24) | 0xFFFFFF);
            for (int i = 0; i < 10; i++) {
                float q = clamp01((t - 420F - i * 40F) / 900F);
                if (q <= 0 || q >= 1) continue;
                int sx = px + 6 + (i * 41) % (size - 12);
                disc(g, sx, Math.round(surface - q * 50F), Math.round(3 + q * 8), (Math.round(0xB0 * (1F - q)) << 24) | 0x303030);
            }
        }
        // 評価
        if (t > 1150) {
            float a = clamp01((t - 1150F) / 150F);
            Component text = animWater ? Component.translatable("gui.katanacraft.forge.explode")
                    : Component.translatable("gui.katanacraft.forge.grade." + animGrade);
            int color = animWater ? C_NG : GRADE_COLORS[animGrade];
            float scale = 2F + (1F - a) * 1.2F;
            g.pose().pushPose();
            g.pose().translate(cx, py + 10, 100);
            g.pose().scale(scale, scale, 1F);
            g.drawString(font, text, -font.width(text) / 2, 0, (Math.max(4, Math.round(0xFF * a)) << 24) | (color & 0xFFFFFF), true);
            g.pose().popPose();
        }
        g.pose().popPose();
    }

    /** 製錬中の火の粉（時間から決まる疑似乱数で、下から上へ舞い上がる） */
    private void drawEmbers(GuiGraphics g, int px, int py, long now) {
        for (int i = 0; i < 16; i++) {
            long period = 900 + (i * 137) % 700;
            float p = ((now + i * 311L) % period) / (float) period;
            int ex = px + 6 + (i * 53) % (PREVIEW_SIZE - 12) + Math.round(Mth.sin(p * 5F + i) * 3F);
            int ey = py + PREVIEW_SIZE - 6 - Math.round(p * (PREVIEW_SIZE - 10));
            int a = Math.round(0xE0 * (1F - p));
            int c = i % 3 == 0 ? 0xFFF4D0 : i % 3 == 1 ? 0xF8C040 : 0xF07020;
            g.fill(ex, ey, ex + (i % 4 == 0 ? 2 : 1), ey + (i % 4 == 0 ? 2 : 1), (a << 24) | c);
        }
    }

    private static float clamp01(float v) {
        return Mth.clamp(v, 0F, 1F);
    }

    private static float ease(float v) {
        return v * v * (3F - 2F * v);
    }


    // ================================================================== 土置き・荒研ぎの画面（刀身を大きく描く）

    private static final int CANVAS_X = 104, CANVAS_Y = 40, CANVAS_W = 144, CANVAS_H = 72;
    private static final float TANG = 0.14F;                 // 茎（なかご）の長さ（塗らない・研がない）
    private static final int CLAY_NU = 36, CLAY_NV = 6;      // 土置きのマス（長さ方向×幅方向。v=0 が刃先）
    private static final int BRUSH_R = 7;
    private static final int TOOL_X = 104, TOOL_Y = 114;     // 泥の皿・道具の置き場
    private static final int GRIND_N = 24;                   // 研ぎの区画

    private final float[][] clay = new float[CLAY_NU][CLAY_NV];
    private float brushLoad;
    private int clayTool = 1;                                  // 1 = 盛る / 2 = ヘラ / 3 = 削る（0 は泥の皿）
    private double lastDabX = -999, lastDabY = -999;
    private long lastClaySound;
    private final float[] excess = new float[GRIND_N];       // 肉の残り（0 がちょうど。マイナスは研ぎすぎ）
    private final float[] scratch = new float[GRIND_N];      // 研ぎ傷
    private int grindTool;                                    // 0 = 砥石 / 1 = 紙やすり
    private long lastGrindSound;

    private void resetClay() {
        for (float[] col : clay) java.util.Arrays.fill(col, 0F);
        brushLoad = 0F;
        clayTool = 1;
    }

    /** 荒研ぎを始めたか（始めたらサーバーに知らせる。途中でやめると経験値を消費） */
    private boolean grindStarted;

    private void resetGrind() {
        java.util.Random r = new java.util.Random(menu.getPos().asLong() ^ Util.getMillis());
        float prev = 0.6F;
        for (int i = 0; i < GRIND_N; i++) {
            prev = Mth.clamp(prev + (r.nextFloat() - 0.5F) * 0.35F, 0.25F, 0.95F); // なだらかにばらつく
            excess[i] = prev;
            scratch[i] = 0.3F;
        }
        grindTool = 0;
        grindStarted = false;
    }

    // ---- 刀身の形（画面座標） ----
    private float bladeX(float u) { return leftPos + CANVAS_X + 4 + u * (CANVAS_W - 8); }
    private float bladeU(double mx) { return (float) ((mx - leftPos - CANVAS_X - 4) / (CANVAS_W - 8)); }
    private static final float B_ROOT = 12F, B_TIP = 8F, KISSAKI = 0.87F;
    private static float straightWidth(float u) { return B_ROOT - (B_ROOT - B_TIP) * (u - TANG) / (1F - TANG); }
    /** 刃先の線（ゆるやかな反りで先が少し上がる。切先では刃が棟へ向かって反り上がる） */
    private float edgeY(float u) {
        float e = topPos + CANVAS_Y + 52 - 3F * u - 7.5F * Mth.sin((float) Math.PI * u);
        if (u > KISSAKI) e -= straightWidth(u) - bladeWidth(u);
        return e;
    }
    /** 刀身の幅（元幅→先幅、切先で細くなる）。茎は細い */
    private float bladeWidth(float u) {
        if (u < TANG) return B_ROOT * 0.55F;
        if (u < KISSAKI) return straightWidth(u);
        return straightWidth(KISSAKI) * (float) Math.pow(Math.max(0F, 1F - (u - KISSAKI) / (1F - KISSAKI)), 0.75);
    }

    /** 刀身（アイコンと同じドット絵の描き方: 黒い縁・棟・鎬・地・刃文・白く光る刃先） */
    private void drawBlade(GuiGraphics g) {
        int x0 = Math.round(bladeX(0)), x1 = Math.round(bladeX(1));
        for (int px = x0; px < x1; px++) {
            float u = (px - bladeX(0)) / (CANVAS_W - 8);
            float edge = edgeY(u), w = bladeWidth(u);
            if (u < TANG) { // 茎（なかご）: 錆びた鉄、鑢目、目釘穴
                int bottom = Math.round(edge - 2), top = Math.round(edge - 2 - w);
                g.fill(px, top - 1, px + 1, bottom + 1, 0xFF141216);
                g.fill(px, top, px + 1, bottom, (px & 1) == 0 ? 0xFF4A3A30 : 0xFF3E3028);
                g.fill(px, top, px + 1, top + 1, 0xFF5E4A3C);
                continue;
            }
            int top = Math.round(edge - w), bottom = Math.round(edge);
            if (bottom - top < 1) bottom = top + 1;
            int shinogi = Math.round(edge - w * 0.6F);
            int hamon = Math.round(edge - w * (0.32F + 0.07F * Mth.sin(px * 0.5F) + 0.03F * Mth.sin(px * 0.17F + 1.2F)));
            g.fill(px, top - 1, px + 1, bottom + 1, 0xFF141216);              // 縁
            g.fill(px, top, px + 1, shinogi, 0xFF6E7480);                     // 鎬地（暗め）
            g.fill(px, shinogi, px + 1, bottom, 0xFFAEB4C0);                  // 地
            g.fill(px, Math.max(shinogi, hamon), px + 1, bottom, 0xFFD8DCE6); // 刃文から先（白い）
            g.fill(px, top, px + 1, top + 1, 0xFF484C56);                     // 棟
            if (shinogi > top && shinogi < bottom) g.fill(px, shinogi, px + 1, shinogi + 1, 0xFF8C929E); // 鎬筋
            g.fill(px, bottom - 1, px + 1, bottom, 0xFFF6F8FC);               // 刃先の光
        }
        // 目釘穴
        int mx = Math.round(bladeX(TANG * 0.45F));
        float me = edgeY(TANG * 0.45F);
        g.fill(mx - 1, Math.round(me - 2 - bladeWidth(0) / 2F) - 1, mx + 1, Math.round(me - 2 - bladeWidth(0) / 2F) + 1, 0xFF141216);
        // はばき（金。上に光）
        int hx = Math.round(bladeX(TANG));
        float e = edgeY(TANG);
        int ht = Math.round(e - bladeWidth(TANG + 0.001F) - 2), hb = Math.round(e + 1);
        g.fill(hx - 3, ht - 1, hx + 2, hb + 1, 0xFF141216);
        g.fill(hx - 2, ht, hx + 1, hb, 0xFFC89A3A);
        g.fill(hx - 2, ht, hx - 1, hb, 0xFFF0CC70);
    }

    private void canvasFrame(GuiGraphics g, int x, int y) {
        g.fill(x + CANVAS_X - 1, y + CANVAS_Y - 1, x + CANVAS_X + CANVAS_W + 1, y + CANVAS_Y + CANVAS_H + 1, C_EDGE_LO);
        g.fill(x + CANVAS_X, y + CANVAS_Y, x + CANVAS_X + CANVAS_W, y + CANVAS_Y + CANVAS_H, C_PREVIEW);
    }

    private boolean inCanvas(double mx, double my) {
        double lx = mx - leftPos, ly = my - topPos;
        return lx >= CANVAS_X && lx < CANVAS_X + CANVAS_W && ly >= CANVAS_Y && ly < CANVAS_Y + CANVAS_H;
    }

    private boolean inTool(double mx, double my, int slot) {
        double lx = mx - leftPos - TOOL_X - slot * 20, ly = my - topPos - TOOL_Y;
        return lx >= 0 && lx < 18 && ly >= 0 && ly < 14;
    }

    // ---- 土置き ----
    //  泥の皿 … クリックで鏝（こて）に土を取る
    //  盛る   … 土を小さく置く（あまり広がらない。厚くなる）
    //  ヘラ   … ドラッグで土をならし、動かした方向へ塗り広げる
    //  削る   … ドラッグで土を削り取る（刃先にはみ出した土を落とす）

    private static final int CLAY_SECTIONS = 6;                // 均一さを見る区画（元〜先）
    private static final String[] CLAY_TOOL_KEYS = {"dish", "dab", "spatula", "scrape"};

    private int clayRadius() {
        return switch (clayTool) { case 1 -> 3; case 2 -> 5; default -> 4; };
    }

    private void drawClayCanvas(GuiGraphics g, int x, int y, int mx, int my) {
        canvasFrame(g, x, y);
        drawBlade(g);
        // 置いた土（厚いほど濃く、盛りすぎは暗い茶色）
        int x0 = Math.round(bladeX(TANG)), x1 = Math.round(bladeX(1));
        for (int px = x0; px < x1; px++) {
            float u = (px - bladeX(0)) / (CANVAS_W - 8);
            int iu = Mth.clamp((int) ((u - TANG) / (1F - TANG) * CLAY_NU), 0, CLAY_NU - 1);
            float edge = edgeY(u), w = bladeWidth(u);
            for (int iv = 0; iv < CLAY_NV; iv++) {
                float c = clay[iu][iv];
                if (c <= 0.03F) continue;
                int yb = Math.round(edge - iv / (float) CLAY_NV * w), yt = Math.round(edge - (iv + 1) / (float) CLAY_NV * w);
                int color = c > 1.15F ? 0x4A3428 : 0x6B5040;
                g.fill(px, yt, px + 1, yb, (Math.round(0xE8 * Math.min(1F, c)) << 24) | color);
            }
        }
        // 道具: 泥の皿・盛る・ヘラ・削る
        for (int t = 0; t < 4; t++) {
            int tx = x + TOOL_X + t * 20, ty = y + TOOL_Y;
            boolean sel = t != 0 && clayTool == t;
            g.fill(tx, ty, tx + 18, ty + 14, sel ? 0xFF5A4636 : 0xFF2E241D);
            if (sel) g.renderOutline(tx, ty, 18, 14, 0xFFE0B060);
            drawClayToolIcon(g, t, tx, ty);
        }
        int lx = x + TOOL_X + 82;
        small(g, Component.translatable("gui.katanacraft.forge.clay.tool." + CLAY_TOOL_KEYS[clayTool]), lx, y + TOOL_Y, C_TEXT);
        g.fill(lx, y + TOOL_Y + 8, lx + 60, y + TOOL_Y + 12, C_EDGE_LO);
        g.fill(lx, y + TOOL_Y + 8, lx + Math.round(60 * Mth.clamp(brushLoad, 0F, 1F)), y + TOOL_Y + 12, 0xFF8A6A50);
        // 量・刃先・均一さ
        int c = Math.round(clayCoverage() * 100F), e = Math.round(clayEdge() * 100F), ev = Math.round(clayEven() * 100F);
        small(g, Component.translatable("gui.katanacraft.forge.clay.amount", c), x + CANVAS_X + 3, y + CANVAS_Y + 2,
                c >= 45 && c <= 65 ? C_OK : c > 65 ? C_WARN : C_TEXT);
        small(g, Component.translatable("gui.katanacraft.forge.clay.edge", e), x + CANVAS_X + 3, y + CANVAS_Y + 9, e <= 20 ? C_OK : C_WARN);
        small(g, Component.translatable("gui.katanacraft.forge.clay.even", ev), x + CANVAS_X + 3, y + CANVAS_Y + 16, ev >= 70 ? C_OK : C_WARN);
        // 道具の当たる範囲
        if (inCanvas(mx, my)) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 500);
            int ringColor = clayTool == 3 ? 0xFFE0E0E8 : clayTool == 2 ? 0xFFC8B090 : brushLoad > 0 ? 0xFFB08060 : 0x80FFFFFF;
            ring(g, mx, my, clayRadius(), ringColor);
            g.pose().popPose();
        }
    }

    private static void drawClayToolIcon(GuiGraphics g, int tool, int tx, int ty) {
        switch (tool) {
            case 0 -> { // 泥の皿
                g.fill(tx + 1, ty + 4, tx + 17, ty + 12, 0xFFB8B0A4);
                g.fill(tx + 3, ty + 5, tx + 15, ty + 10, 0xFF5A4232);
                g.fill(tx + 5, ty + 6, tx + 9, ty + 7, 0xFF7A5C48);
            }
            case 1 -> { // 盛る（鏝に乗った土の塊）
                g.fill(tx + 4, ty + 9, tx + 14, ty + 11, 0xFF9A9AA4);
                g.fill(tx + 6, ty + 5, tx + 12, ty + 9, 0xFF6B5040);
                g.fill(tx + 7, ty + 4, tx + 11, ty + 5, 0xFF7A5C48);
                g.fill(tx + 8, ty + 11, tx + 10, ty + 13, 0xFF8A6A40);
            }
            case 2 -> { // ヘラ
                g.fill(tx + 3, ty + 3, tx + 10, ty + 7, 0xFFB8BCC6);
                g.fill(tx + 9, ty + 6, tx + 15, ty + 9, 0xFF8A6A40);
                g.fill(tx + 13, ty + 8, tx + 16, ty + 11, 0xFF8A6A40);
            }
            default -> { // 削る（へら先の尖った刃）
                g.fill(tx + 3, ty + 9, tx + 11, ty + 11, 0xFFE0E0E8);
                g.fill(tx + 5, ty + 7, tx + 11, ty + 9, 0xFFC0C4CC);
                g.fill(tx + 10, ty + 4, tx + 13, ty + 8, 0xFF8A6A40);
            }
        }
    }

    /** マスの中心の画面座標 */
    private float cellX(int iu) { return bladeX(TANG + (iu + 0.5F) / CLAY_NU * (1F - TANG)); }
    private float cellY(int iu, int iv) {
        float u = TANG + (iu + 0.5F) / CLAY_NU * (1F - TANG);
        return edgeY(u) - (iv + 0.5F) / CLAY_NV * bladeWidth(u);
    }
    private boolean cellExists(int iu) {
        return bladeWidth(TANG + (iu + 0.5F) / CLAY_NU * (1F - TANG)) > 0.5F;
    }

    /** 盛る: 小さく厚く置く */
    private void dabAt(double mx, double my, boolean dragging) {
        if (brushLoad <= 0F) return;
        if (dragging && Math.hypot(mx - lastDabX, my - lastDabY) < 3) return;
        lastDabX = mx; lastDabY = my;
        int r = clayRadius();
        float used = 0F;
        for (int iu = 0; iu < CLAY_NU; iu++) {
            if (!cellExists(iu)) continue;
            for (int iv = 0; iv < CLAY_NV; iv++) {
                double d = Math.hypot(mx - cellX(iu), my - cellY(iu, iv));
                if (d >= r) continue;
                float add = 0.45F * (float) (1D - d / r);
                clay[iu][iv] = Math.min(1.6F, clay[iu][iv] + add);
                used += add;
            }
        }
        brushLoad = Math.max(0F, brushLoad - used * 0.06F);
        if (used > 0) claySound(SoundEvents.MUD_PLACE, 1.2F);
    }

    /** ヘラ: ならす（周りと平均）＋ 動かした方向へ押し広げる */
    private void spreadAt(double mx, double my, double dx, double dy) {
        int r = clayRadius();
        float[][] before = new float[CLAY_NU][];
        for (int i = 0; i < CLAY_NU; i++) before[i] = clay[i].clone();
        float move = (float) Math.min(6D, Math.hypot(dx, dy));
        // 押す方向（長さ方向か幅方向か、大きい方）
        int du = 0, dv = 0;
        if (Math.abs(dx) >= Math.abs(dy)) du = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        else dv = dy > 0 ? -1 : 1; // 画面の下＝刃先（v が小さい）
        for (int iu = 0; iu < CLAY_NU; iu++) {
            if (!cellExists(iu)) continue;
            for (int iv = 0; iv < CLAY_NV; iv++) {
                double d = Math.hypot(mx - cellX(iu), my - cellY(iu, iv));
                if (d >= r) continue;
                float w = (float) (1D - d / r);
                // ならす
                float sum = 0F; int n = 0;
                int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (int[] o : nb) {
                    int a = iu + o[0], b = iv + o[1];
                    if (a < 0 || a >= CLAY_NU || b < 0 || b >= CLAY_NV || !cellExists(a)) continue;
                    sum += before[a][b]; n++;
                }
                if (n > 0) clay[iu][iv] += (sum / n - before[iu][iv]) * 0.35F * w;
                // 押し広げる
                int tu = iu + du, tv = iv + dv;
                if ((du != 0 || dv != 0) && tu >= 0 && tu < CLAY_NU && tv >= 0 && tv < CLAY_NV && cellExists(tu)) {
                    float amount = Math.min(clay[iu][iv], 0.04F * move * w);
                    clay[iu][iv] -= amount;
                    clay[tu][tv] = Math.min(1.6F, clay[tu][tv] + amount);
                }
                clay[iu][iv] = Mth.clamp(clay[iu][iv], 0F, 1.6F);
            }
        }
        if (move > 0.5F) claySound(SoundEvents.MUD_STEP, 1.4F);
    }

    /** 削る: 土を取り除く */
    private void scrapeAt(double mx, double my) {
        int r = clayRadius();
        boolean any = false;
        for (int iu = 0; iu < CLAY_NU; iu++) {
            if (!cellExists(iu)) continue;
            for (int iv = 0; iv < CLAY_NV; iv++) {
                double d = Math.hypot(mx - cellX(iu), my - cellY(iu, iv));
                if (d >= r || clay[iu][iv] <= 0F) continue;
                clay[iu][iv] = Math.max(0F, clay[iu][iv] - 0.3F * (float) (1D - d / r));
                any = true;
            }
        }
        if (any) claySound(SoundEvents.SAND_STEP, 1.6F);
    }

    private void claySound(net.minecraft.sounds.SoundEvent sound, float pitch) {
        long now = Util.getMillis();
        if (now - lastClaySound < 120) return;
        lastClaySound = now;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, 0.25F));
    }

    /** 塗った土の量（刀身全体に対する割合 0〜1） */
    private float clayCoverage() {
        float sum = 0F; int n = 0;
        for (int iu = 0; iu < CLAY_NU; iu++) {
            if (!cellExists(iu)) continue;
            for (float v : clay[iu]) { sum += Math.min(1F, v); n++; }
        }
        return n == 0 ? 0F : sum / n;
    }

    /** 区画ごとの「棟側の土」「刃先の土」 */
    private float[][] claySections() {
        float[][] sec = new float[CLAY_SECTIONS][2]; // [0]=棟側(上4段) [1]=刃先(下2段)
        int[] count = new int[CLAY_SECTIONS];
        for (int iu = 0; iu < CLAY_NU; iu++) {
            if (!cellExists(iu)) continue;
            int k = Math.min(CLAY_SECTIONS - 1, iu * CLAY_SECTIONS / CLAY_NU);
            float spine = 0F, edge = 0F;
            for (int iv = 2; iv < CLAY_NV; iv++) spine += Math.min(1F, clay[iu][iv]);
            for (int iv = 0; iv < 2; iv++) edge += Math.min(1F, clay[iu][iv]);
            sec[k][0] += spine / (CLAY_NV - 2);
            sec[k][1] += edge / 2F;
            count[k]++;
        }
        for (int k = 0; k < CLAY_SECTIONS; k++) {
            if (count[k] > 0) { sec[k][0] /= count[k]; sec[k][1] /= count[k]; }
        }
        return sec;
    }

    /** 刃先の土（区画ごとに見て、いちばん多い所）。元だけ・先だけに乗っていても見逃さない */
    private float clayEdge() {
        float max = 0F;
        for (float[] s : claySections()) max = Math.max(max, s[1]);
        return max;
    }

    /**
     * 均一さ 0〜1
     *  元から先まで棟側の土が揃っているか（区画ごとのばらつき）… 6割
     *  土の厚さが揃っているか（薄くて斑・盛りすぎの塊が少ないか）… 4割
     */
    private float clayEven() {
        float[][] sec = claySections();
        float mean = 0F;
        for (float[] s : sec) mean += s[0];
        mean /= CLAY_SECTIONS;
        if (mean < 0.05F) return 0F;
        float var = 0F;
        for (float[] s : sec) var += (s[0] - mean) * (s[0] - mean);
        float lengthEven = 1F - Mth.clamp((float) Math.sqrt(var / CLAY_SECTIONS) / 0.25F, 0F, 1F);

        float dev = 0F; int n = 0;
        for (int iu = 0; iu < CLAY_NU; iu++) {
            if (!cellExists(iu)) continue;
            for (float v : clay[iu]) {
                if (v <= 0.15F) continue;
                dev += Math.abs(Math.min(1.6F, v) - 1F);
                n++;
            }
        }
        float thickEven = n == 0 ? 0F : 1F - Mth.clamp(dev / n / 0.6F, 0F, 1F);
        return 0.6F * lengthEven + 0.4F * thickEven;
    }

    // ---- 荒研ぎ ----

    private void drawGrindCanvas(GuiGraphics g, int x, int y, int mx, int my) {
        canvasFrame(g, x, y);
        drawBlade(g);
        int x0 = Math.round(bladeX(TANG)), x1 = Math.round(bladeX(1));
        for (int px = x0; px < x1; px++) {
            float u = (px - bladeX(0)) / (CANVAS_W - 8);
            int i = Mth.clamp((int) ((u - TANG) / (1F - TANG) * GRIND_N), 0, GRIND_N - 1);
            float edge = edgeY(u), w = bladeWidth(u);
            float ex = excess[i];
            if (ex > 0F) { // 残っている肉（棟側に暗い帯）
                int top = Math.round(edge - w);
                g.fill(px, top, px + 1, top + Math.max(1, Math.round(ex * w * 0.55F)), (Math.round(0xC8 * Math.min(1F, ex + 0.2F)) << 24) | 0x2E2A26);
            } else if (ex < -0.12F) { // 研ぎすぎ（刃が赤く薄い）
                g.fill(px, Math.round(edge - w * 0.38F), px + 1, Math.round(edge), (Math.round(0xA0 * Math.min(1F, -ex)) << 24) | 0xD04030);
            }
            if (scratch[i] > 0.05F && (px % 3 == 0)) { // 研ぎ傷
                int yy = Math.round(edge - w * (0.3F + 0.4F * ((px * 7) % 5) / 5F));
                g.fill(px, yy, px + 2, yy + 1, (Math.round(0xC0 * Math.min(1F, scratch[i])) << 24) | 0xE8E8F0);
            }
        }
        // 道具
        for (int t = 0; t < 2; t++) {
            int tx = x + TOOL_X + t * 20, ty = y + TOOL_Y;
            g.fill(tx, ty, tx + 18, ty + 14, grindTool == t ? 0xFF5A4636 : 0xFF2E241D);
            if (grindTool == t) g.renderOutline(tx, ty, 18, 14, 0xFFE0B060);
            g.pose().pushPose();
            g.pose().translate(tx + 2, ty + 0.5F, 0);
            g.pose().scale(0.8F, 0.8F, 1F);
            g.renderItem(new ItemStack(t == 0 ? ModItems.WHETSTONE.get() : ModItems.SANDPAPER.get()), 0, 0);
            g.pose().popPose();
        }
        small(g, Component.translatable(grindTool == 0 ? "gui.katanacraft.forge.grind.whetstone" : "gui.katanacraft.forge.grind.sandpaper"),
                x + TOOL_X + 44, y + TOOL_Y + 4, C_DIM);
        int score = Math.round(grindScore() * 100F), over = Math.round(grindOver() * 100F);
        small(g, Component.translatable("gui.katanacraft.forge.grind.score", score), x + CANVAS_X + 3, y + CANVAS_Y + 3,
                colorOf(ForgedPartItem.qualityColor(score).getColor()));
        small(g, Component.translatable("gui.katanacraft.forge.grind.over", over), x + CANVAS_X + 3, y + CANVAS_Y + 11, over > 0 ? C_WARN : C_DIM);
        small(g, Component.translatable("gui.katanacraft.abort_warning", Smithing.ABORT_XP_LEVELS), x + CANVAS_X + 3, y + CANVAS_Y + 19,
                grindStarted ? C_WARN : C_DIM);
    }

    private void grindAt(double mx, double my, double dx, double dy) {
        float u = bladeU(mx);
        if (u < TANG || u > 1F) return;
        float edge = edgeY(u), w = bladeWidth(u);
        if (my < edge - w - 6 || my > edge + 6) return;
        float move = (float) (Math.abs(dx) + Math.abs(dy) * 0.3);
        if (!grindStarted && move > 0F) {
            grindStarted = true;
            send(ForgeMenu.A_START_GRIND);
        }
        int center = Mth.clamp((int) ((u - TANG) / (1F - TANG) * GRIND_N), 0, GRIND_N - 1);
        for (int k = -1; k <= 1; k++) {
            int i = center + k;
            if (i < 0 || i >= GRIND_N) continue;
            float wgt = k == 0 ? 1F : 0.4F;
            if (grindTool == 0) { // 砥石: 肉を速く落とすが、傷が付く
                excess[i] = Math.max(-0.6F, excess[i] - 0.004F * move * wgt);
                scratch[i] = Math.min(1F, scratch[i] + 0.01F * move * wgt);
            } else {              // 紙やすり: 傷を消す。肉はほとんど落ちない
                scratch[i] = Math.max(0F, scratch[i] - 0.012F * move * wgt);
                excess[i] = Math.max(-0.6F, excess[i] - 0.001F * move * wgt);
            }
        }
        long now = Util.getMillis();
        if (now - lastGrindSound > 140 && move > 0.5F) {
            lastGrindSound = now;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                    grindTool == 0 ? SoundEvents.GRINDSTONE_USE : SoundEvents.SAND_STEP, grindTool == 0 ? 1.6F : 1.2F, 0.15F));
        }
    }

    /** 研ぎの出来 0〜1（肉がちょうど良く・傷が少ないほど高い） */
    private float grindScore() {
        float sum = 0F;
        for (int i = 0; i < GRIND_N; i++) {
            float ex = excess[i];
            float exScore = ex >= -0.1F && ex <= 0.1F ? 1F : ex > 0.1F ? Math.max(0F, 1F - (ex - 0.1F) * 1.4F) : Math.max(0F, 1F - (-0.1F - ex) * 3F);
            sum += 0.7F * exScore + 0.3F * (1F - Math.min(1F, scratch[i]));
        }
        return sum / GRIND_N;
    }

    /** 研ぎすぎた区画の割合 0〜1 */
    private float grindOver() {
        int n = 0;
        for (float ex : excess) if (ex < -0.15F) n++;
        return n / (float) GRIND_N;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dragX, double dragY) {
        if (tab == Tab.FORGE && button == 0 && inCanvas(mx, my)) {
            if (menu.phase() == ForgeData.Phase.PAINTING) {
                switch (clayTool) {
                    case 1 -> dabAt(mx, my, true);
                    case 2 -> spreadAt(mx, my, dragX, dragY);
                    default -> scrapeAt(mx, my);
                }
                return true;
            }
            if (menu.phase() == ForgeData.Phase.GRINDING) { grindAt(mx, my, dragX, dragY); return true; }
        }
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    /** 土置き・研ぎの画面でのクリック */
    private boolean clickCanvas(double mx, double my) {
        ForgeData.Phase p = menu.phase();
        if (p == ForgeData.Phase.PAINTING) {
            if (inTool(mx, my, 0)) {
                brushLoad = 1F;
                clayTool = 1;
                playUi(SoundEvents.MUD_STEP, 1F);
                return true;
            }
            for (int t = 1; t < 4; t++) {
                if (inTool(mx, my, t)) { clayTool = t; playUi(SoundEvents.UI_BUTTON_CLICK.value(), 1.4F); return true; }
            }
            if (inCanvas(mx, my)) {
                if (clayTool == 1) dabAt(mx, my, false);
                else if (clayTool == 3) scrapeAt(mx, my);
                return true;
            }
        } else if (p == ForgeData.Phase.GRINDING) {
            for (int t = 0; t < 2; t++) {
                if (inTool(mx, my, t)) { grindTool = t; playUi(SoundEvents.UI_BUTTON_CLICK.value(), 1.4F); return true; }
            }
            if (inCanvas(mx, my)) return true;
        }
        return false;
    }

    private float progress(Blueprints.Blueprint bp) {
        if (bp.fold()) return Mth.clamp(menu.folds() / (float) Smithing.foldTarget(bp).foldMax(), 0F, 1F);
        if (bp.hits() <= 0) return 1F;
        return Mth.clamp(menu.hits() / (float) bp.hits(), 0F, 1F);
    }

    /** 折り返しの状態（回数・層・炭素・不純物と目安）を完成品の絵の上に重ねて出す */
    private void drawFoldInfo(GuiGraphics g, Blueprints.Blueprint bp, int px, int py) {
        Smithing.FoldTarget t = Smithing.foldTarget(bp);
        int folds = menu.folds(), carbon = menu.carbon();
        boolean foldOk = folds >= t.foldMin() && folds <= t.foldMax();
        boolean carbonOk = carbon >= t.carbonMin() && carbon <= t.carbonMax();
        Component[] lines = {
                Component.translatable("gui.katanacraft.forge.fold.count", folds, SteelItem.layers(folds)),
                Component.translatable("gui.katanacraft.forge.fold.carbon", SteelData.carbonText(carbon)),
                Component.translatable("gui.katanacraft.forge.fold.impurity", menu.impurity()),
                Component.translatable("gui.katanacraft.forge.fold.target", t.foldMin(), t.foldMax(),
                        SteelData.carbonText(t.carbonMin()), SteelData.carbonText(t.carbonMax()))
        };
        int[] colors = {foldOk ? C_OK : folds > t.foldMax() ? C_NG : C_TEXT, carbonOk ? C_OK : C_TEXT, C_TEXT, C_DIM};
        g.pose().pushPose();
        g.pose().translate(0, 0, 450);
        g.fill(px - 2, py - 2, px + PREVIEW_SIZE + 2, py + 29, 0xA0120D0A);
        g.pose().popPose();
        for (int i = 0; i < lines.length; i++) {
            g.pose().pushPose();
            g.pose().translate(px + 1, py + i * 7.5F, 460);
            g.pose().scale(0.7F, 0.7F, 1F);
            g.drawString(font, lines[i], 0, 0, colors[i], false);
            g.pose().popPose();
        }
    }

    private void drawHitPoint(GuiGraphics g, Blueprints.Blueprint bp, int px, int py, long now) {
        float[] p = bp.points()[menu.hits() % bp.points().length];
        int cx = px + Math.round(p[0] * PREVIEW_SIZE), cy = py + Math.round(p[1] * PREVIEW_SIZE);
        float f = ringProgress(now);
        if (f < 0) return;
        // 中心の光
        float pulse = 0.6F + 0.4F * Mth.sin(now / 90F);
        disc(g, cx, cy, POINT_R, (Math.round(0xC0 * pulse) << 24) | (C_POINT & 0xFFFFFF));
        disc(g, cx, cy, POINT_R - 3, 0xFFFFF4D0);
        // 縮んでくる輪（ぴったり重なった時に叩くと「優」）
        float r = POINT_R + (RING_MAX_R - POINT_R) * Math.max(0F, 1F - f);
        int ringColor = Math.abs(1F - f) < 0.07F ? 0xFFFFFFFF : 0xFFFFB040;
        ring(g, cx, cy, r, ringColor);
    }

    private void drawWorkHeat(GuiGraphics g, int bx, int by, Blueprints.Blueprint bp) {
        int max = 1600;
        g.fill(bx - 1, by - 1, bx + BAR_W + 1, by + BAR_H + 1, C_EDGE_LO);
        g.fill(bx, by, bx + BAR_W, by + BAR_H, 0xFF120D0A);
        int i0 = bx + Math.round(BAR_W * bp.idealMin() / (float) max), i1 = bx + Math.round(BAR_W * bp.idealMax() / (float) max);
        g.fill(i0, by, i1, by + BAR_H, 0xFF2E4A26); // 理想の温度帯
        int heat = menu.workHeat();
        int w = Math.round(BAR_W * Mth.clamp(heat / (float) max, 0F, 1F));
        g.fill(bx, by + 1, bx + w, by + BAR_H - 1, heatColor(heat));
        int m = bx + Math.round(BAR_W * bp.forgeMin() / (float) max);
        g.fill(m, by - 2, m + 1, by + BAR_H + 2, C_OK);
        small(g, Component.translatable("gui.katanacraft.forge.work_heat", heat), bx, by - 8, C_DIM);
    }

    private void drawQuenchGauge(GuiGraphics g, int bx, int by, long now) {
        g.fill(bx - 1, by - 1, bx + BAR_W + 1, by + BAR_H + 1, C_EDGE_LO);
        g.fill(bx, by, bx + BAR_W, by + BAR_H, 0xFF120D0A);
        int c = bx + BAR_W / 2;
        int ok = Math.round(BAR_W * 0.18F), good = Math.round(BAR_W * 0.09F), perfect = Math.round(BAR_W * 0.04F);
        g.fill(c - ok, by, c + ok, by + BAR_H, 0xFF3A4A2A);
        g.fill(c - good, by, c + good, by + BAR_H, 0xFF5E8A3A);
        g.fill(c - perfect, by, c + perfect, by + BAR_H, 0xFFB8E07A);
        int mx = bx + Math.round(BAR_W * quenchMarker(now));
        g.fill(mx - 1, by - 2, mx + 1, by + BAR_H + 2, 0xFFFFFFFF);
    }

    /** 焼き入れゲージの針の位置 0〜1（往復） */
    private float quenchMarker(long now) {
        float t = ((now - quenchStart) % QUENCH_PERIOD_MS) / (float) QUENCH_PERIOD_MS;
        return t < 0.5F ? t * 2F : 2F - t * 2F;
    }

    private int quenchGrade() {
        float d = Math.abs(quenchMarker(Util.getMillis()) - 0.5F);
        return d < 0.04F ? 3 : d < 0.09F ? 2 : d < 0.18F ? 1 : 0;
    }

    // ------------------------------------------------------------------ 右: 設計図

    /** 鍛冶台に収められている設計図の番号（表示順） */
    private java.util.List<Integer> knownBlueprints() {
        java.util.List<Integer> list = new java.util.ArrayList<>();
        for (int i = 0; i < Blueprints.ALL.size(); i++) if (menu.knows(i)) list.add(i);
        return list;
    }

    private int maxListScroll() {
        return Math.max(0, knownBlueprints().size() - LIST_ROWS);
    }

    private void renderBlueprints(GuiGraphics g, int x, int y, int mouseX, int mouseY) {
        if (!menu.hasWorkbench()) {
            smallWrapped(g, Component.translatable("gui.katanacraft.forge.blueprint.locked"), x + LIST_X, y + LIST_Y, LIST_W + 8, C_NG);
            return;
        }
        java.util.List<Integer> known = knownBlueprints();
        listScroll = Mth.clamp(listScroll, 0, maxListScroll());
        for (int row = 0; row < LIST_ROWS && listScroll + row < known.size(); row++) {
            int i = known.get(listScroll + row);
            Blueprints.Blueprint bp = Blueprints.ALL.get(i);
            int rx = x + LIST_X, ry = y + LIST_Y + row * ROW_H;
            boolean selected = menu.blueprintIndex() == i;
            boolean hover = mouseX >= rx && mouseX < rx + LIST_W && mouseY >= ry && mouseY < ry + ROW_H - 2;
            g.fill(rx, ry, rx + LIST_W, ry + ROW_H - 2, selected ? 0xFF5A4636 : hover ? 0xFF46372B : 0xFF2E241D);
            if (selected) g.renderOutline(rx, ry, LIST_W, ROW_H - 2, 0xFFE0B060);
            g.renderItem(bp.resultStack(), rx + 1, ry + 1);
            g.drawString(font, bp.name(), rx + 21, ry + 5, selected ? 0xFFFFE6B0 : C_TEXT, false);
        }
        // スクロールバー
        int sbX = x + LIST_X + LIST_W + 3, sbY = y + LIST_Y, sbH = LIST_ROWS * ROW_H - 2;
        g.fill(sbX, sbY, sbX + 5, sbY + sbH, C_EDGE_LO);
        if (known.size() > LIST_ROWS) {
            int thumbH = Math.max(10, sbH * LIST_ROWS / known.size());
            int thumbY = sbY + Math.round((sbH - thumbH) * listScroll / (float) maxListScroll());
            g.fill(sbX, thumbY, sbX + 5, thumbY + thumbH, 0xFFB08850);
        } else {
            g.fill(sbX, sbY, sbX + 5, sbY + sbH, 0xFF4A3A2E);
        }
        // 設計図を収める枠
        int sx = x + ForgeMenu.BLUEPRINT_SLOT_X, sy = y + ForgeMenu.BLUEPRINT_SLOT_Y;
        Component label = Component.translatable("gui.katanacraft.forge.blueprint.store");
        small(g, label, sx - 4 - Math.round(font.width(label) * 0.75F), sy + 5, C_DIM);
        slotBg(g, sx, sy);
    }

    // ------------------------------------------------------------------ 入力

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, C_DIM, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (inTab(mouseX, mouseY, TAB_FORGE_X)) { switchTab(Tab.FORGE); return true; }
            if (inTab(mouseX, mouseY, TAB_BLUEPRINT_X)) { switchTab(Tab.BLUEPRINT); return true; }
            if (tab == Tab.BLUEPRINT && clickBlueprintRow(mouseX, mouseY)) return true;
            if (tab == Tab.FORGE && clickHitPoint(mouseX, mouseY)) return true;
            if (tab == Tab.FORGE && clickCanvas(mouseX, mouseY)) return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean clickBlueprintRow(double mx, double my) {
        if (!menu.hasWorkbench()) return false;
        java.util.List<Integer> known = knownBlueprints();
        for (int row = 0; row < LIST_ROWS && listScroll + row < known.size(); row++) {
            int i = known.get(listScroll + row);
            int rx = leftPos + LIST_X, ry = topPos + LIST_Y + row * ROW_H;
            if (mx >= rx && mx < rx + LIST_W && my >= ry && my < ry + ROW_H - 2) {
                if (menu.locked()) {
                    playUi(SoundEvents.VILLAGER_NO, 1F);
                } else {
                    send(ForgeMenu.A_SELECT, i, 0);
                    switchTab(Tab.FORGE);
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        double lx = mx - leftPos, ly = my - topPos;
        if (tab == Tab.BLUEPRINT && lx >= LIST_X && lx < LIST_X + LIST_W + 8 && ly >= LIST_Y && ly < LIST_Y + LIST_ROWS * ROW_H) {
            listScroll = Mth.clamp(listScroll - (int) Math.signum(delta), 0, maxListScroll());
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    private boolean clickHitPoint(double mx, double my) {
        Blueprints.Blueprint bp = menu.blueprint();
        if (bp == null || menu.phase() != ForgeData.Phase.HAMMERING || waiting) return false;
        long now = Util.getMillis();
        float f = ringProgress(now);
        if (f < 0) return false;
        float[] p = bp.points()[menu.hits() % bp.points().length];
        double cx = leftPos + PREVIEW_X + p[0] * PREVIEW_SIZE, cy = topPos + PREVIEW_Y + p[1] * PREVIEW_SIZE;
        if ((mx - cx) * (mx - cx) + (my - cy) * (my - cy) > (POINT_R + 3) * (POINT_R + 3)) return false;
        float d = Math.abs(1F - f);
        int grade = d < 0.07F ? 3 : d < 0.16F ? 2 : 1;
        send(ForgeMenu.A_HIT, grade, 0);
        waiting = true;
        waitUntil = now + 700;
        return true;
    }

    private void switchTab(Tab next) {
        if (tab == next) return;
        tab = next;
        playUi(SoundEvents.BOOK_PAGE_TURN, 1F);
        updateButtons();
    }

    private void playUi(SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
    }

    private boolean inTab(double mx, double my, int tabX) {
        double lx = mx - leftPos, ly = my - topPos;
        return lx >= tabX && lx < tabX + TAB_W && ly >= TAB_Y && ly < TAB_Y + TAB_H;
    }

    // ------------------------------------------------------------------ 描画ヘルパー

    private static int colorOf(Integer rgb) {
        return 0xFF000000 | (rgb == null ? 0xFFFFFF : rgb);
    }

    private void small(GuiGraphics g, Component text, int x, int y, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    private void smallWrapped(GuiGraphics g, Component text, int x, int y, int width, int color) {
        List<FormattedCharSequence> lines = font.split(text, Math.round(width / 0.75F));
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        for (int i = 0; i < lines.size() && i < 3; i++) g.drawString(font, lines.get(i), 0, i * 10, color, false);
        g.pose().popPose();
    }

    private static void disc(GuiGraphics g, int cx, int cy, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int dx = (int) Math.floor(Math.sqrt(r * r - dy * dy));
            g.fill(cx - dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
        }
    }

    private static void ring(GuiGraphics g, int cx, int cy, float r, int color) {
        int n = Math.max(16, Math.round(r * 5));
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(x, y, x + 1, y + 1, color);
        }
    }

    /** 温度 → 色（暗赤 → 赤 → 橙 → 黄 → 白熱） */
    private static int heatColor(int t) {
        int[][] stops = { {0, 0x3A1A12}, {500, 0x7A1F10}, {800, 0xC8301A}, {1000, 0xF07020}, {1300, 0xF8C040}, {1600, 0xFFF4D0} };
        if (t <= stops[0][0]) return 0xFF000000 | stops[0][1];
        for (int i = 1; i < stops.length; i++) {
            if (t <= stops[i][0]) {
                float f = (t - stops[i - 1][0]) / (float) (stops[i][0] - stops[i - 1][0]);
                return 0xFF000000 | lerpColor(stops[i - 1][1], stops[i][1], f);
            }
        }
        return 0xFF000000 | stops[stops.length - 1][1];
    }

    private static int lerpColor(int a, int b, float f) {
        int r = Math.round(Mth.lerp(f, (a >> 16) & 0xFF, (b >> 16) & 0xFF));
        int gg = Math.round(Mth.lerp(f, (a >> 8) & 0xFF, (b >> 8) & 0xFF));
        int bb = Math.round(Mth.lerp(f, a & 0xFF, b & 0xFF));
        return (r << 16) | (gg << 8) | bb;
    }

    private void drawTab(GuiGraphics g, int x, Component label, boolean selected, boolean enabled) {
        int y = topPos + TAB_Y;
        g.fill(x, y, x + TAB_W, y + TAB_H, selected ? C_TAB_ON : C_TAB_OFF);
        g.fill(x, y, x + TAB_W, y + 1, selected ? C_EDGE_HI : 0xFF3A2C22);
        int color = !enabled ? 0xFF5E5045 : selected ? C_TEXT : C_DIM;
        g.drawString(font, label, x + (TAB_W - font.width(label)) / 2, y + 3, color, false);
    }

    private void drawFlame(GuiGraphics g, int x, int y, float progress) {
        g.fill(x - 1, y - 1, x + 15, y + 15, C_EDGE_LO);
        g.fill(x, y, x + 14, y + 14, 0xFF1A1410);
        int h = Math.round(14 * Mth.clamp(progress, 0F, 1F));
        for (int i = 0; i < h; i++) {
            int yy = y + 13 - i;
            float f = i / 13F;
            int w = Math.round(12 - f * 8);
            g.fill(x + 7 - w / 2, yy, x + 7 + (w + 1) / 2, yy + 1, 0xFF000000 | lerpColor(0xF06020, 0xFFE080, f));
        }
    }

    private static void slotBg(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, C_EDGE_LO);
        g.fill(x, y, x + 17, y + 17, C_EDGE_HI);
        g.fill(x, y, x + 16, y + 16, 0xFF1E1712);
    }

    private static void bevel(GuiGraphics g, int x, int y, int w, int h, int fill) {
        g.fill(x, y, x + w, y + h, C_EDGE_LO);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, C_EDGE_HI);
        g.fill(x + 2, y + 2, x + w - 1, y + h - 1, 0xFF1F1813);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, fill);
    }

    private static void bevelIn(GuiGraphics g, int x, int y, int w, int h, int fill) {
        g.fill(x, y, x + w, y + h, C_EDGE_HI);
        g.fill(x, y, x + w - 1, y + h - 1, C_EDGE_LO);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }
}
