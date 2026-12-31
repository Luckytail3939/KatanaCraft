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
 * 継承の座の画面。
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
    /** 0 = 技（装備する）, 1 = 神格の技（神格剤を打った間だけ撃てる。1つ選ぶ） */
    private int page;
    private static final int TAB_Y = 6, TAB_H = 12, TAB_W = 84;

    private KatanaTechnique[] rows() {
        return page == 0 ? KatanaTechnique.listedValues() : KatanaTechnique.divineValues();
    }

    /** 頁のつまみの位置（無ければ -1） */
    private int tabAt(double mx, double my) {
        double rx = mx - leftPos - LIST_X, ry = my - topPos - TAB_Y;
        if (ry < 0 || ry >= TAB_H || rx < 0 || rx >= TAB_W * 2) return -1;
        return (int) (rx / TAB_W);
    }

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
        KatanaTechnique[] all = rows();
        if (tabAt(mouseX, mouseY) == 1) {
            g.renderTooltip(font, font.split(Component.translatable("gui.katanacraft.waza.divine_hint"), 200), mouseX, mouseY);
        } else if (bindAt(mouseX, mouseY) >= 0) {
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
        // 頁のつまみ
        for (int i = 0; i < 2; i++) {
            int tx = x + LIST_X + i * TAB_W, ty = y + TAB_Y;
            boolean sel = page == i, hov = tabAt(mouseX, mouseY) == i;
            g.fill(tx, ty, tx + TAB_W - 2, ty + TAB_H, sel ? (i == 1 ? C_GOLD : C_PURPLE) : 0xFF0E0A12);
            g.fill(tx + 1, ty + 1, tx + TAB_W - 3, ty + TAB_H - (sel ? 0 : 1), sel ? (i == 1 ? 0xFF4A3410 : 0xFF3A2650) : hov ? 0xFF30243C : 0xFF1E1826);
            Component label = Component.translatable(i == 0 ? "gui.katanacraft.waza.tab_tech" : "gui.katanacraft.waza.tab_divine");
            g.pose().pushPose();
            g.pose().translate(tx + (TAB_W - 2) / 2F - font.width(label) * 0.375F, ty + 3, 0);
            g.pose().scale(0.75F, 0.75F, 1F);
            g.drawString(font, label, 0, 0, sel ? (i == 1 ? C_GOLD : C_TEXT) : C_DIM, false);
            g.pose().popPose();
        }

        ItemStack k = menu.katana();
        boolean has = k.getItem() instanceof KatanaItem;

        // 刀の枠（大きめの台座）と、その上でゆっくり回る継承の魔法陣
        g.fill(x + 8, y + 22, x + 68, y + 124, 0xFF1A1320);
        g.fill(x + 9, y + 23, x + 67, y + 123, 0xFF2E2338);
        float time = (minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0) + partialTick;
        magicCircle(g, x + WazaMenu.KATANA_X + 8, y + WazaMenu.KATANA_Y + 8, time, has);
        slotBg(g, x + WazaMenu.KATANA_X, y + WazaMenu.KATANA_Y);
        // 持ち物の枠
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++) slotBg(g, x + WazaMenu.INV_X + col * 18, y + WazaMenu.INV_Y + row * 18);
        for (int col = 0; col < 9; col++) slotBg(g, x + WazaMenu.INV_X + col * 18, y + WazaMenu.INV_Y + 58);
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

        // 神格の技の頁
        if (page == 1) {
            drawDivine(g, x, y, k, has, mouseX, mouseY, time);
            return;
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
            // 技のアイコンと枠
            techIcon(g, t, rx + 2, ry + 1, on, learned, time);
            Component name = learned || !has ? t.displayName() : Component.literal("？？？");
            g.drawString(font, name, rx + 27, ry + 3, learned ? C_TEXT : C_LOCK, false);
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
            small(g, sub, rx + 27, ry + 14, subColor);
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

    /** 神格の技の一覧（1つだけ選べる。選んだ技を、神格剤を打った間に撃てる） */
    private void drawDivine(GuiGraphics g, int x, int y, ItemStack k, boolean has, int mouseX, int mouseY, float time) {
        KatanaTechnique[] all = KatanaTechnique.divineValues();
        int hover = rowAt(mouseX, mouseY);
        KatanaTechnique chosen = has ? KatanaSoul.selectedDivine(k) : null;
        for (int i = 0; i < Math.min(all.length, VISIBLE); i++) {
            KatanaTechnique t = all[i];
            int rx = x + LIST_X, ry = y + LIST_Y + i * (ROW_H + 2);
            boolean learned = has && KatanaSoul.learned(k, t);
            boolean homeOk = has && KatanaSoul.divineHomeOk(k, t);
            boolean on = chosen == t;
            boolean usable = learned && homeOk;
            int bg = on ? 0xFF4A3410 : usable ? (hover == i ? 0xFF3C2C4C : 0xFF30243C) : 0xFF1E1826;
            g.fill(rx, ry, rx + LIST_W, ry + ROW_H, on ? C_GOLD : 0xFF0E0A12);
            g.fill(rx + 1, ry + 1, rx + LIST_W - 1, ry + ROW_H - 1, bg);
            techIcon(g, t, rx + 2, ry + 1, on, learned, time);
            Component name = learned || !has ? t.displayName() : Component.literal("？？？");
            g.drawString(font, name, rx + 27, ry + 3, learned ? (on ? C_GOLD : C_TEXT) : C_LOCK, false);
            Component sub;
            int subColor = C_DIM;
            if (!has) sub = Component.translatable("gui.katanacraft.waza.divine_only", t.divineHomeName(), t.divineHomeName());
            else if (!homeOk) { sub = Component.translatable("gui.katanacraft.waza.divine_only", t.divineHomeName(), t.divineHomeName()); subColor = 0xFFE0563B; }
            else if (!learned) {
                sub = t.prereq.length > 0 ? Component.translatable("gui.katanacraft.waza.divine_need", t.prereq[0].displayName())
                        : Component.translatable("gui.katanacraft.waza.need", t.level);
                subColor = 0xFFE0563B;
            }
            else if (on) {
                sub = KatanaSoul.points(k) >= KatanaTechnique.SHINKOKU_SOUL ? Component.translatable("gui.katanacraft.waza.divine_on")
                        : Component.translatable("gui.katanacraft.waza.divine_soul", KatanaTechnique.SHINKOKU_SOUL);
                subColor = C_GOLD;
            }
            else sub = Component.translatable("gui.katanacraft.waza.divine_click");
            small(g, sub, rx + 27, ry + 14, subColor);
        }
        small(g, Component.translatable("gui.katanacraft.waza.divine_note"), x + LIST_X, y + LIST_Y + VISIBLE * (ROW_H + 2) + 1, C_DIM);
    }

    /** 継承の魔法陣（外の輪・回る刻印・八芒星・内の輪）。刀が置かれていると明るく速く回る */
    private static void magicCircle(GuiGraphics g, int cx, int cy, float t, boolean active) {
        float k = active ? 1F : 0.55F, spd = active ? 1F : 0.4F;
        float pulse = 0.85F + 0.15F * Mth.sin(t * 0.12F);
        int gold = argb(0.55F * k * pulse, 0xF2D45C), purple = argb(0.6F * k * pulse, 0xB98CFF), faint = argb(0.28F * k, 0xB98CFF);
        // 中心の淡い光
        for (int r = 14; r > 0; r -= 2) g.fill(cx - r, cy - r, cx + r, cy + r, argb(0.025F * k * pulse, 0x9B4DFF));
        ring(g, cx, cy, 21.5F, gold);
        ring(g, cx, cy, 19.5F, faint);
        // 回る刻印（外周）
        float a0 = t * 0.9F * spd;
        for (int i = 0; i < 24; i++) {
            double a = Math.toRadians(a0 + i * 15);
            int px = Math.round(cx + (float) Math.cos(a) * 20.5F), py = Math.round(cy + (float) Math.sin(a) * 20.5F);
            int len = i % 3 == 0 ? 2 : 1;
            g.fill(px, py, px + len, py + len, i % 3 == 0 ? gold : purple);
        }
        // 八芒星（逆回り）
        float a1 = -t * 0.6F * spd;
        float[][] pts = new float[8][];
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(a1 + i * 45);
            pts[i] = new float[] {cx + (float) Math.cos(a) * 17.5F, cy + (float) Math.sin(a) * 17.5F};
        }
        for (int i = 0; i < 8; i++) line(g, pts[i], pts[(i + 3) % 8], purple);
        // 内の輪と点
        ring(g, cx, cy, 11.5F, gold);
        float a2 = t * 1.6F * spd;
        for (int i = 0; i < 12; i++) {
            double a = Math.toRadians(a2 + i * 30);
            int px = Math.round(cx + (float) Math.cos(a) * 9.5F), py = Math.round(cy + (float) Math.sin(a) * 9.5F);
            g.fill(px, py, px + 1, py + 1, purple);
        }
    }

    private static int argb(float a, int rgb) {
        return (Math.round(Mth.clamp(a, 0F, 1F) * 255) << 24) | rgb;
    }

    private static void ring(GuiGraphics g, int cx, int cy, float r, int color) {
        int n = Math.max(24, Math.round(r * 6.3F));
        int lx = Integer.MIN_VALUE, ly = 0;
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            int px = Math.round(cx + (float) Math.cos(a) * r), py = Math.round(cy + (float) Math.sin(a) * r);
            if (px == lx && py == ly) continue;
            g.fill(px, py, px + 1, py + 1, color);
            lx = px;
            ly = py;
        }
    }

    private static void line(GuiGraphics g, float[] a, float[] b, int color) {
        int n = Math.round(Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1])));
        for (int i = 0; i <= n; i++) {
            float u = n == 0 ? 0 : i / (float) n;
            int px = Math.round(a[0] + (b[0] - a[0]) * u), py = Math.round(a[1] + (b[1] - a[1]) * u);
            g.fill(px, py, px + 1, py + 1, color);
        }
    }

    /** 技のアイコン（22×22 の枠つき）。装備中は金の枠が光り、奥義は紫、覚えた技は銀、まだの技は暗い */
    private static void techIcon(GuiGraphics g, KatanaTechnique t, int x, int y, boolean on, boolean learned, float time) {
        int outer = 0xFF0C0810;
        int frame = on ? 0xFFF2D45C : !learned ? 0xFF3A3046 : t.isUltimate() ? 0xFF9B6BE0 : 0xFFB8B4C4;
        int inner = on ? 0xFF8A6A20 : !learned ? 0xFF221A2A : t.isUltimate() ? 0xFF4A2F70 : 0xFF5A566A;
        g.fill(x, y, x + 22, y + 22, outer);
        g.fill(x + 1, y + 1, x + 21, y + 21, frame);
        g.fill(x + 2, y + 2, x + 20, y + 20, inner);
        g.fill(x + 3, y + 3, x + 19, y + 19, 0xFF120D18);
        // 四隅の飾り
        int deco = on ? 0xFFFFF0A0 : learned ? 0xFFE8E4F4 : 0xFF4A4056;
        g.fill(x, y, x + 3, y + 1, deco); g.fill(x, y, x + 1, y + 3, deco);
        g.fill(x + 19, y, x + 22, y + 1, deco); g.fill(x + 21, y, x + 22, y + 3, deco);
        g.fill(x, y + 21, x + 3, y + 22, deco); g.fill(x, y + 19, x + 1, y + 22, deco);
        g.fill(x + 19, y + 21, x + 22, y + 22, deco); g.fill(x + 21, y + 19, x + 22, y + 22, deco);
        float tint = learned ? 1F : 0.3F;
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(tint, tint, learned ? 1F : 0.38F, 1F);
        g.pose().pushPose();
        g.pose().translate(x + 3, y + 3, 0);
        g.pose().scale(16F / 32F, 16F / 32F, 1F);
        g.blit(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(luckytail.katanacraft.Katanacraft.MODID,
                "textures/gui/technique/" + t.id + ".png"), 0, 0, 0F, 0F, 32, 32, 32, 32);
        g.pose().popPose();
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        // 装備中は枠に光が走る
        if (on) {
            int p = Math.floorMod((int) (time * 1.2F), 80);
            int px, py;
            if (p < 20) { px = x + 1 + p; py = y + 1; }
            else if (p < 40) { px = x + 20; py = y + 1 + (p - 20); }
            else if (p < 60) { px = x + 20 - (p - 40); py = y + 20; }
            else { px = x + 1; py = y + 20 - (p - 60); }
            g.fill(px, py, px + 1, py + 1, 0xFFFFFFFF);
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
        if (page == 1) return i < KatanaTechnique.divineValues().length ? i : -1;
        i += scroll;
        return i < KatanaTechnique.listedValues().length ? i : -1;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        double rx = mx - leftPos - LIST_X, ry = my - topPos - LIST_Y;
        if (page == 0 && rx >= 0 && rx < LIST_W + 10 && ry >= 0 && ry < VISIBLE * (ROW_H + 2)) {
            scroll = Mth.clamp(scroll - (int) Math.signum(delta), 0, Math.max(0, KatanaTechnique.listedValues().length - VISIBLE));
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int tab = tabAt(mx, my);
        if (button == 0 && tab >= 0 && tab != page) {
            page = tab;
            if (minecraft != null) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN, 1F));
            return true;
        }
        if (button == 0 && page == 1) {
            int r = rowAt(mx, my);
            if (r >= 0 && menu.katana().getItem() instanceof KatanaItem) {
                ModNetwork.CHANNEL.sendToServer(new C2SForgeActionPacket(menu.containerId, WazaMenu.A_DIVINE, r, 0, 0));
                return true;
            }
        }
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
