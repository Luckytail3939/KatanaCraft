package luckytail.katanacraft.client.screen;

import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.network.C2SForgeActionPacket;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import luckytail.katanacraft.soul.WazaMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 技の台の画面。
 *  左: 刀を置く枠と、刀の魂の段階
 *  右: 技の一覧。会得した技を押すと装備／取り外し（装備できるのは2つまで）
 */
public class WazaScreen extends AbstractContainerScreen<WazaMenu> {

    private static final int W = 256, H = 226;
    private static final int C_PANEL = 0xFF231B2B, C_EDGE_HI = 0xFF5E4A72, C_EDGE_LO = 0xFF100B15;
    private static final int C_TEXT = 0xFFEADFF5, C_DIM = 0xFF9A8AAA, C_GOLD = 0xFFF2D45C, C_LOCK = 0xFF5C5066, C_PURPLE = 0xFFB98CFF;

    private static final int LIST_X = 76, LIST_Y = 22, LIST_W = 172, ROW_H = 24;
    /** 一度に見える技の数（多い時はホイールで送る） */
    private static final int VISIBLE = 4;
    private int scroll;

    public WazaScreen(WazaMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = W;
        imageHeight = H;
        inventoryLabelX = WazaMenu.INV_X;
        inventoryLabelY = WazaMenu.INV_Y - 11;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        int row = rowAt(mouseX, mouseY);
        KatanaTechnique[] all = KatanaTechnique.listedValues();
        if (bindAt(mouseX, mouseY) >= 0) {
            g.renderTooltip(font, font.split(Component.translatable("gui.katanacraft.waza.bind_hint"), 200), mouseX, mouseY);
        } else if (row >= 0 && row < all.length) {
            g.renderTooltip(font, font.split(all[row].description(), 200), mouseX, mouseY);
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        bevel(g, x, y, W, H, C_PANEL);
        g.drawString(font, title, x + 8, y + 7, C_TEXT, false);

        ItemStack k = menu.katana();
        boolean has = k.getItem() instanceof KatanaItem;

        // 刀の枠（大きめの台座）
        g.fill(x + 8, y + 22, x + 68, y + 124, 0xFF1A1320);
        g.fill(x + 9, y + 23, x + 67, y + 123, 0xFF2E2338);
        slotBg(g, x + WazaMenu.KATANA_X, y + WazaMenu.KATANA_Y);
        if (!has) {
            smallCentered(g, Component.translatable("gui.katanacraft.waza.place"), x + 38, y + 70, C_DIM);
        } else {
            int pts = KatanaSoul.points(k);
            int lv = KatanaSoul.levelOf(pts);
            int next = KatanaSoul.nextThreshold(lv);
            int prev = KatanaSoul.THRESHOLDS[lv];
            smallCentered(g, Component.translatable("gui.katanacraft.waza.level", lv), x + 38, y + 68, C_PURPLE);
            // 魂のゲージ
            int bx = x + 14, by = y + 78, bw = 48;
            g.fill(bx - 1, by - 1, bx + bw + 1, by + 5, 0xFF0C0810);
            float f = next < 0 ? 1F : Mth.clamp((pts - prev) / (float) (next - prev), 0F, 1F);
            g.fill(bx, by, bx + Math.round(bw * f), by + 4, 0xFF9B4DFF);
            smallCentered(g, next < 0 ? Component.translatable("soul.katanacraft.max") : Component.literal(pts + "/" + next),
                    x + 38, y + 86, C_DIM);
            smallCentered(g, Component.translatable("gui.katanacraft.waza.attack", Math.round(lv * KatanaSoul.ATTACK_PER_LEVEL * 100)),
                    x + 38, y + 96, C_DIM);
            int eq = KatanaSoul.equipped(k).size();
            smallCentered(g, Component.translatable("gui.katanacraft.waza.slots", eq, KatanaSoul.SLOTS), x + 38, y + 108, C_GOLD);
        }

        // 技の一覧
        KatanaTechnique[] all = KatanaTechnique.listedValues();
        int hover = rowAt(mouseX, mouseY);
        scroll = Mth.clamp(scroll, 0, Math.max(0, all.length - VISIBLE));
        if (all.length > VISIBLE) {
            // 送れる向きの印
            if (scroll > 0) g.drawString(font, "▲", x + LIST_X + LIST_W + 1, y + LIST_Y, C_DIM, false);
            if (scroll < all.length - VISIBLE) g.drawString(font, "▼", x + LIST_X + LIST_W + 1, y + LIST_Y + VISIBLE * (ROW_H + 2) - 10, C_DIM, false);
        }
        for (int i = scroll; i < Math.min(all.length, scroll + VISIBLE); i++) {
            KatanaTechnique t = all[i];
            int rx = x + LIST_X, ry = y + LIST_Y + (i - scroll) * (ROW_H + 2);
            boolean learned = has && KatanaSoul.learned(k, t);
            boolean allowed = has && (learned || (t.allowedOn(k) && t.lineageOk(KatanaSoul.get(k))));
            boolean on = learned && KatanaSoul.equipped(k).contains(t);
            int bg = on ? 0xFF4A2F66 : learned ? (hover == i ? 0xFF3C2C4C : 0xFF30243C) : 0xFF1E1826;
            g.fill(rx, ry, rx + LIST_W, ry + ROW_H, on ? C_GOLD : 0xFF0E0A12);
            g.fill(rx + 1, ry + 1, rx + LIST_W - 1, ry + ROW_H - 1, bg);
            // 印
            g.drawString(font, on ? "◆" : "◇", rx + 5, ry + 8, on ? C_GOLD : learned ? C_TEXT : C_LOCK, false);
            Component name = learned || !has ? t.displayName() : Component.literal("？？？");
            g.drawString(font, name, rx + 16, ry + 3, learned ? C_TEXT : C_LOCK, false);
            Component sub;
            int subColor = C_DIM;
            if (!has) sub = Component.translatable("gui.katanacraft.waza.need", t.level);
            else if (!allowed) {
                sub = t.trait != null && !t.allowedOn(k) ? Component.translatable("gui.katanacraft.waza.need_trait", t.trait.displayName())
                        : t.lineage != null ? Component.translatable("gui.katanacraft.waza.need_lineage", t.lineageName())
                        : Component.translatable("gui.katanacraft.waza.shiden_only");
                subColor = 0xFFE0563B;
            }
            else if (!learned) sub = Component.translatable("gui.katanacraft.waza.need", t.level);
            else if (on) { sub = Component.translatable("gui.katanacraft.waza.equipped"); subColor = C_GOLD; }
            else sub = Component.translatable("gui.katanacraft.waza.click");
            small(g, sub, rx + 16, ry + 14, subColor);
            if (t.isUltimate() && learned) {
                // 必要な八芒星（灯っている数）
                drawStars(g, rx + LIST_W - 4 - t.starCost * 5, ry + 3, Math.min(KatanaSoul.stars(k), t.starCost), t.starCost);
                // 八芒星のどの星に入っているか（装備した順）
                if (on) {
                    int slot = 0;
                    for (KatanaTechnique e : KatanaSoul.equipped(k)) {
                        if (e == t) break;
                        if (e.isUltimate()) slot++;
                    }
                    Component bt = Component.translatable("gui.katanacraft.waza.star_slot", slot + 1);
                    g.pose().pushPose();
                    g.pose().translate(rx + LIST_W - 4 - font.width(bt) * 0.6F, ry + 14, 0);
                    g.pose().scale(0.6F, 0.6F, 1F);
                    g.drawString(font, bt, 0, 0, C_GOLD, false);
                    g.pose().popPose();
                }
            }
        }
    }

    /** 八芒星の灯り（必要な数だけの点） */
    private static void drawStars(GuiGraphics g, int x, int y, int lit, int count) {
        for (int i = 0; i < count; i++) {
            int px = x + i * 5;
            g.fill(px, y, px + 4, y + 4, i < lit ? 0xFFFFE680 : 0xFF3A3046);
        }
    }

    private static final int BIND_W = 50;

    /** （旧）奥義のボタン切り替え。八芒星で選ぶ方式になったので使わない */
    private int bindAt(double mx, double my) {
        return -1;
    }

    private int rowAt(double mx, double my) {
        double rx = mx - leftPos - LIST_X, ry = my - topPos - LIST_Y;
        if (rx < 0 || rx >= LIST_W || ry < 0) return -1;
        int i = (int) (ry / (ROW_H + 2));
        if (i >= VISIBLE || ry - i * (ROW_H + 2) >= ROW_H) return -1;
        i += scroll;
        return i < KatanaTechnique.listedValues().length ? i : -1;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        double rx = mx - leftPos - LIST_X, ry = my - topPos - LIST_Y;
        if (rx >= 0 && rx < LIST_W + 10 && ry >= 0 && ry < VISIBLE * (ROW_H + 2)) {
            scroll = Mth.clamp(scroll - (int) Math.signum(delta), 0, Math.max(0, KatanaTechnique.listedValues().length - VISIBLE));
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int bindRow = bindAt(mx, my);
        if (button == 0 && bindRow >= 0) {
            ModNetwork.CHANNEL.sendToServer(new C2SForgeActionPacket(menu.containerId, WazaMenu.A_BIND, bindRow, 0, 0));
            return true;
        }
        int row = rowAt(mx, my);
        if (button == 0 && row >= 0 && menu.katana().getItem() instanceof KatanaItem) {
            ModNetwork.CHANNEL.sendToServer(new C2SForgeActionPacket(menu.containerId, WazaMenu.A_TOGGLE, row, 0, 0));
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, C_DIM, false);
    }

    private void small(GuiGraphics g, Component text, int x, int y, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    private void smallCentered(GuiGraphics g, Component text, int cx, int y, int color) {
        List<FormattedCharSequence> lines = font.split(text, 300);
        if (lines.isEmpty()) return;
        g.pose().pushPose();
        g.pose().translate(cx, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, lines.get(0), -font.width(lines.get(0)) / 2, 0, color, false);
        g.pose().popPose();
    }

    private static void slotBg(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, C_EDGE_LO);
        g.fill(x, y, x + 17, y + 17, C_EDGE_HI);
        g.fill(x, y, x + 16, y + 16, 0xFF15101A);
    }

    private static void bevel(GuiGraphics g, int x, int y, int w, int h, int fill) {
        g.fill(x, y, x + w, y + h, C_EDGE_LO);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, C_EDGE_HI);
        g.fill(x + 2, y + 2, x + w - 1, y + h - 1, 0xFF140F19);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, fill);
    }
}
