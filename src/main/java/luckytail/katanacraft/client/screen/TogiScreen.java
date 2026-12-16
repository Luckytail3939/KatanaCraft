package luckytail.katanacraft.client.screen;

import luckytail.katanacraft.forge.Smithing;
import luckytail.katanacraft.forge.TogiMenu;
import luckytail.katanacraft.item.ForgedPartItem;
import luckytail.katanacraft.item.SteelData;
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
import java.util.Random;

/**
 * 研ぎ師の台の画面。
 *
 *  中央に砥石。左上の枠に「荒研ぎした刀身」を入れると、砥石の上に刀身が現れる。
 *  刀身をドラッグしてこすると研げる。砥石は下の棚から選び、荒い順に替えていく。
 *
 *  砥石ごとに「ここまで細かくできる」線（level）がある。
 *   ・荒い砥石 … 速く研げるが、刃がたくさん減る（減りすぎると攻撃力が下がる）
 *   ・細かい砥石 … 刃はほとんど減らないが、荒い傷が残っているうちは進みがとても遅い
 *   ・細かくした後に荒い砥石へ戻すと、また荒い傷が付く
 *  研ぎ目が細かくなると、刀身が鏡のように明るくなり、刃文が浮かび上がる。
 */
public class TogiScreen extends AbstractContainerScreen<TogiMenu> {

    private static final int W = 256, H = 226;

    private static final int C_PANEL = 0xFF2B211B, C_INNER = 0xFF3B2E25, C_EDGE_HI = 0xFF6B5442, C_EDGE_LO = 0xFF15100C;
    private static final int C_TEXT = 0xFFE8D9C0, C_DIM = 0xFF9C8A72, C_OK = 0xFF8FD46A, C_NG = 0xFFE0563B, C_WARN = 0xFFF0A040;

    // 砥石の台
    private static final int STONE_X = 8, STONE_Y = 44, STONE_W = 240, STONE_H = 56;
    // 砥石の棚
    private static final int SHELF_X = 8, SHELF_Y = 104, SHELF_W = 40, SHELF_H = 22, SHELF_GAP = 2;

    /**
     * 砥石。level = この石で研げる細かさの限界（傷の深さ。0 が鏡面）、rate = 研げる速さ、wear = 刃の減り方
     *  備水砥 → 改正砥 → 中名倉砥 → 細名倉砥 → 内曇砥 の順に細かくなる
     */
    private record Stone(String key, int color, float level, float rate, float wear) {}

    private static final Stone[] STONES = {
            new Stone("binsui", 0xFF6E6656, 0.85F, 0.0045F, 0.0040F),
            new Stone("kaisei", 0xFF8A7E68, 0.65F, 0.0045F, 0.0020F),
            new Stone("chunagura", 0xFFB0A488, 0.45F, 0.0042F, 0.0010F),
            new Stone("komanagura", 0xFFC8BEA4, 0.28F, 0.0040F, 0.0005F),
            new Stone("uchigumori", 0xFFE2DCCB, 0.12F, 0.0038F, 0.00025F),
    };
    /** 傷が石の限界より大きく残っている時（細かすぎる石を使った時）の進みの倍率 */
    private static final float SLOW_ON_DEEP = 0.2F;
    private static final float DEEP_GAP = 0.3F;

    private static final float TANG = 0.12F;
    private static final int N = 30;                 // 研ぎの区画（元〜先）

    private final float[] surface = new float[N];    // 研ぎ目（傷）の深さ 1=荒い 0=鏡面
    private final float[] wear = new float[N];       // 刃の減り
    private int stone;
    private int bladeKey;
    private long lastSound;
    private double rubX = -1, rubY = -1;
    private long rubUntil;
    private Button doneButton, retryButton;
    /** 研ぎ始めたか（始めたらサーバーに知らせる。途中でやめると経験値を消費） */
    private boolean started;

    public TogiScreen(TogiMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = W;
        imageHeight = H;
        inventoryLabelX = TogiMenu.INV_X;
        inventoryLabelY = TogiMenu.INV_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        int bx = leftPos + SHELF_X + STONES.length * (SHELF_W + SHELF_GAP);
        doneButton = addRenderableWidget(Button.builder(Component.translatable("gui.katanacraft.forge.done"), b -> finish())
                .bounds(bx, topPos + SHELF_Y, leftPos + W - 8 - bx, SHELF_H).build());
        retryButton = addRenderableWidget(Button.builder(Component.translatable("gui.katanacraft.togi.retry"), b -> retry())
                .bounds(leftPos + 52, topPos + 22, 46, 16).build());
    }

    /** やり直す: 研ぎの状態を最初に戻す（研ぎの途中なら経験値を消費） */
    private void retry() {
        if (!started) return;
        ModNetwork.CHANNEL.sendToServer(new C2SForgeActionPacket(menu.containerId, TogiMenu.A_CANCEL, 0, 0, 0));
        bladeKey = 0;
        syncBlade();
    }

    private boolean polishing() {
        return menu.blade().is(ModItems.BLADE_ARATOGI.get());
    }

    private boolean finished() {
        return menu.blade().is(ModItems.BLADE_TOGI.get());
    }

    private void finish() {
        if (!polishing()) return;
        ModNetwork.CHANNEL.sendToServer(new C2SForgeActionPacket(menu.containerId, TogiMenu.A_FINISH,
                Math.round(finishScore() * 100F), Math.round(avgWear() * 100F), Math.round(evenScore() * 100F)));
    }

    /** 刀身が入れ替わったら、研ぎの状態を作り直す（荒研ぎの出来が良いほど最初から細かい） */
    private void syncBlade() {
        ItemStack b = menu.blade();
        int key = b.isEmpty() ? 0 : b.getItem().hashCode() * 31 + (b.getTag() == null ? 0 : b.getTag().hashCode());
        if (key == bladeKey) return;
        bladeKey = key;
        Random r = new Random(menu.getPos().asLong() ^ key);
        float base = 1F - SteelData.getInt(b, "Polish", 50) / 100F * 0.15F;
        for (int i = 0; i < N; i++) {
            surface[i] = Mth.clamp(base + (r.nextFloat() - 0.5F) * 0.08F, 0.8F, 1F);
            wear[i] = 0F;
        }
        stone = 0;
        started = false;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        syncBlade();
        doneButton.active = polishing();
        retryButton.visible = polishing();
        retryButton.active = started;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        syncBlade();
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        // 砥石の棚の説明
        for (int i = 0; i < STONES.length; i++) {
            if (inShelf(mouseX, mouseY, i)) {
                g.renderTooltip(font, List.of(
                        Component.translatable("gui.katanacraft.togi.stone." + STONES[i].key()).getVisualOrderText(),
                        Component.translatable("gui.katanacraft.togi.stone_desc." + STONES[i].key()).withStyle(net.minecraft.ChatFormatting.GRAY).getVisualOrderText()),
                        mouseX, mouseY);
            }
        }
    }

    // ------------------------------------------------------------------ 描画

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        bevel(g, x, y, W, H, C_PANEL);
        g.drawString(font, title, x + 8, y + 7, C_TEXT, false);

        // 刀身の枠
        slotBg(g, x + TogiMenu.BLADE_X, y + TogiMenu.BLADE_Y);
        small(g, Component.translatable("gui.katanacraft.togi.blade_slot"), x + TogiMenu.BLADE_X + 21, y + TogiMenu.BLADE_Y + 5, C_DIM);

        drawStone(g, x, y);
        if (polishing() || finished()) drawBlade(g, mouseX, mouseY);
        else smallCentered(g, Component.translatable("gui.katanacraft.togi.empty"), x + STONE_X + STONE_W / 2, y + STONE_Y + STONE_H / 2 - 3, C_DIM);

        drawInfo(g, x, y);
        drawShelf(g, x, y, mouseX, mouseY);

        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++)
                slotBg(g, x + TogiMenu.INV_X + col * 18, y + TogiMenu.INV_Y + row * 18);
        for (int col = 0; col < 9; col++)
            slotBg(g, x + TogiMenu.INV_X + col * 18, y + TogiMenu.INV_Y + 58);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, C_DIM, false);
    }

    /** 木の台と、選んでいる砥石 */
    private void drawStone(GuiGraphics g, int x, int y) {
        int sx = x + STONE_X, sy = y + STONE_Y;
        g.fill(sx - 2, sy - 2, sx + STONE_W + 2, sy + STONE_H + 2, 0xFF4A3424);
        g.fill(sx - 1, sy - 1, sx + STONE_W + 1, sy + STONE_H + 1, 0xFF6A4C34);
        int c = STONES[stone].color();
        g.fill(sx + 2, sy + 4, sx + STONE_W - 2, sy + STONE_H - 4, c);
        // 石目（固定の模様）
        Random r = new Random(1234 + stone);
        for (int i = 0; i < 160; i++) {
            int px = sx + 3 + r.nextInt(STONE_W - 6), py = sy + 5 + r.nextInt(STONE_H - 10);
            g.fill(px, py, px + 1 + r.nextInt(2), py + 1, shade(c, r.nextBoolean() ? 14 : -14));
        }
        // 水で濡れた光
        g.fill(sx + 2, sy + 4, sx + STONE_W - 2, sy + 6, 0x30FFFFFF);
    }

    // ---- 刀身の形（画面座標） ----
    private float bladeX(float u) { return leftPos + STONE_X + 6 + u * (STONE_W - 12); }
    private float bladeU(double mx) { return (float) ((mx - leftPos - STONE_X - 6) / (STONE_W - 12)); }
    private static final float B_ROOT = 14F, B_TIP = 10F, KISSAKI = 0.89F;
    private static float straightWidth(float u) { return B_ROOT - (B_ROOT - B_TIP) * (u - TANG) / (1F - TANG); }
    /** 刃先の線（ゆるやかな反りで先が少し上がる。切先では刃が棟へ向かって反り上がる） */
    private float edgeY(float u) {
        float e = topPos + STONE_Y + STONE_H - 10 - 3F * u - 7F * Mth.sin((float) Math.PI * u);
        if (u > KISSAKI) e -= straightWidth(u) - bladeWidth(u);
        return e;
    }
    private float bladeWidth(float u) {
        if (u < TANG) return B_ROOT * 0.55F;
        if (u < KISSAKI) return straightWidth(u);
        return straightWidth(KISSAKI) * (float) Math.pow(Math.max(0F, 1F - (u - KISSAKI) / (1F - KISSAKI)), 0.75);
    }
    private int segment(float u) {
        return Mth.clamp((int) ((u - TANG) / (1F - TANG) * N), 0, N - 1);
    }

    private void drawBlade(GuiGraphics g, int mouseX, int mouseY) {
        ItemStack b = menu.blade();
        boolean done = finished();
        int even = SteelData.getInt(b, "ClayEven", 70);
        boolean cracked = SteelData.get(b).getBoolean("Cracked");
        boolean shiden = SteelData.isShiden(b);
        int x0 = Math.round(bladeX(0)), x1 = Math.round(bladeX(1));
        for (int px = x0; px < x1; px++) {
            float u = (px - bladeX(0)) / (STONE_W - 12);
            float edge = edgeY(u), w = bladeWidth(u);
            if (u < TANG) { // 茎（なかご）: 錆びた鉄、鑢目
                int tt = Math.round(edge - 3 - w), tb = Math.round(edge - 3);
                g.fill(px, tt - 1, px + 1, tb + 1, 0xFF141216);
                g.fill(px, tt, px + 1, tb, (px & 1) == 0 ? 0xFF4A3A30 : 0xFF3E3028);
                g.fill(px, tt, px + 1, tt + 1, 0xFF5E4A3C);
                continue;
            }
            int i = segment(u);
            float s = done ? 0.08F : surface[i];
            int top = Math.round(edge - w), bottom = Math.round(edge), shinogi = Math.round(edge - w * 0.62F);
            if (bottom - top < 1) bottom = top + 1;
            g.fill(px, top - 1, px + 1, bottom + 1, 0xFF141216); // 縁（アイコンと同じドット絵の黒い縁）
            // 研ぎ目が細かいほど明るい（鏡面）
            float shine = 1F - Mth.clamp(s, 0F, 1F);
            int ji = lerpColor(0x6E727A, 0xC8CED8, shine);      // 地
            int ha = lerpColor(0x8A8E96, 0xEEF2F8, shine);      // 刃側
            int shino = lerpColor(0x5A5E66, 0x9AA0AA, shine);   // 鎬地
            g.fill(px, top, px + 1, shinogi, 0xFF000000 | shino);
            g.fill(px, shinogi, px + 1, bottom, 0xFF000000 | ji);
            g.fill(px, Math.round(edge - w * 0.3F), px + 1, bottom, 0xFF000000 | ha);
            g.fill(px, top, px + 1, top + 1, 0xFF3E4148);
            // 研ぎ傷（荒いほど多い）
            int h = (px * 73856093) ^ (i * 19349663);
            if (s > 0.15F && ((h >>> 3) & 15) < Math.round(s * 9F)) {
                int yy = Math.round(edge - w * (0.15F + ((h >>> 8) & 7) / 9F));
                g.fill(px, yy, px + 1, yy + 1, s > 0.5F ? 0x90303338 : 0x60FFFFFF);
            }
            // 刃文（細かくなるほど浮かぶ。土置きにムラがあると乱れる）
            float hamon = Mth.clamp((0.5F - s) / 0.35F, 0F, 1F);
            if (hamon > 0.02F) {
                float wobble = 1F + (100 - even) / 40F;
                float hy = edge - w * (0.28F + 0.07F * Mth.sin(px * 0.33F) * wobble + 0.03F * Mth.sin(px * 0.11F + 1.3F) * wobble);
                int hamonColor = shiden ? 0xE0C8FF : 0xFFFFFF;
                g.fill(px, Math.round(hy), px + 1, Math.round(hy) + 2, (Math.round(0xD0 * hamon) << 24) | hamonColor);
                g.fill(px, Math.round(hy) + 2, px + 1, bottom, (Math.round(0x50 * hamon) << 24) | hamonColor);
            }
            // 刃の減り（減りすぎは赤く）
            float over = (done ? SteelData.getInt(b, "Wear", 0) / 100F : wear[i]) - Smithing.WEAR_LIMIT / 100F;
            if (over > 0F) g.fill(px, bottom - 2, px + 1, bottom, (Math.round(0xE0 * Mth.clamp(over * 4F, 0.2F, 1F)) << 24) | 0xD04030);
            else g.fill(px, bottom - 1, px + 1, bottom, (Math.round(0x40 + 0xA0 * shine) << 24) | 0xFFFFFF); // 刃先の光（研ぐほど強く）
        }
        // 目釘穴
        int mx = Math.round(bladeX(TANG * 0.45F));
        float me = edgeY(TANG * 0.45F) - 3 - bladeWidth(0) / 2F;
        g.fill(mx - 1, Math.round(me) - 1, mx + 1, Math.round(me) + 1, 0xFF141216);
        // はばき（金。上に光）
        int hx = Math.round(bladeX(TANG));
        float e = edgeY(TANG);
        int ht = Math.round(e - bladeWidth(TANG + 0.001F) - 2), hb = Math.round(e + 1);
        g.fill(hx - 4, ht - 1, hx + 2, hb + 1, 0xFF141216);
        g.fill(hx - 3, ht, hx + 1, hb, 0xFFC89A3A);
        g.fill(hx - 3, ht, hx - 2, hb, 0xFFF0CC70);
        // 刃切れ
        if (cracked) {
            int cx = Math.round(bladeX(0.62F));
            float ce = edgeY(0.62F);
            g.fill(cx, Math.round(ce - 5), cx + 1, Math.round(ce), 0xFF101010);
            g.fill(cx + 1, Math.round(ce - 7), cx + 2, Math.round(ce - 4), 0xFF101010);
        }
        // こすっている所に研ぎ汁
        if (!done && Util.getMillis() < rubUntil) {
            g.fill((int) rubX - 6, (int) rubY - 2, (int) rubX + 6, (int) rubY + 2, 0x50B0A890);
        }
    }

    private void drawInfo(GuiGraphics g, int x, int y) {
        int ix = x + 104, iy = y + 6;
        if (polishing()) {
            int fin = Math.round(finishScore() * 100F), ev = Math.round(evenScore() * 100F), wr = Math.round(avgWear() * 100F);
            int loss = Smithing.attackLoss(wr);
            small(g, Component.translatable("gui.katanacraft.togi.finish", fin), ix, iy, colorOf(ForgedPartItem.qualityColor(fin).getColor()));
            small(g, Component.translatable("gui.katanacraft.togi.even", ev), ix + 76, iy, ev >= 70 ? C_OK : C_WARN);
            Component wearText = loss > 0 ? Component.translatable("gui.katanacraft.togi.wear_loss", wr, loss)
                    : Component.translatable("gui.katanacraft.togi.wear", wr, Smithing.WEAR_LIMIT);
            small(g, wearText, ix, iy + 9, loss > 0 ? C_NG : wr > Smithing.WEAR_LIMIT - 8 ? C_WARN : C_DIM);
            Stone st = STONES[stone];
            small(g, Component.translatable("gui.katanacraft.togi.stone_work",
                    Component.translatable("gui.katanacraft.togi.stone." + st.key()), Math.round(stoneDone() * 100F)), ix, iy + 18, C_TEXT);
            if (started) small(g, Component.translatable("gui.katanacraft.abort_warning", Smithing.ABORT_XP_LEVELS), ix, iy + 27, C_WARN);
            else small(g, Component.translatable("gui.katanacraft.togi.hint"), ix, iy + 27, C_DIM);
        } else if (finished()) {
            ItemStack b = menu.blade();
            int q = ForgedPartItem.getQuality(b);
            small(g, Component.translatable("gui.katanacraft.togi.done", q), ix, iy, colorOf(ForgedPartItem.qualityColor(q).getColor()));
            int loss = Smithing.attackLoss(SteelData.getInt(b, "Wear", 0));
            if (loss > 0) small(g, Component.translatable("steel.katanacraft.attack_loss", loss), ix, iy + 9, C_NG);
        }
    }

    private void drawShelf(GuiGraphics g, int x, int y, int mouseX, int mouseY) {
        for (int i = 0; i < STONES.length; i++) {
            int bx = x + SHELF_X + i * (SHELF_W + SHELF_GAP), by = y + SHELF_Y;
            boolean sel = stone == i, hover = inShelf(mouseX, mouseY, i);
            g.fill(bx, by, bx + SHELF_W, by + SHELF_H, sel ? 0xFF5A4636 : hover ? 0xFF46372B : 0xFF2E241D);
            if (sel) g.renderOutline(bx, by, SHELF_W, SHELF_H, 0xFFE0B060);
            g.fill(bx + 3, by + 3, bx + SHELF_W - 3, by + 9, STONES[i].color());
            g.fill(bx + 3, by + 3, bx + SHELF_W - 3, by + 4, 0x40FFFFFF);
            smallCentered(g, Component.translatable("gui.katanacraft.togi.stone." + STONES[i].key()), bx + SHELF_W / 2, by + 12,
                    sel ? 0xFFFFE6B0 : C_TEXT);
        }
    }

    // ------------------------------------------------------------------ 研ぐ

    private void rub(double mx, double my, double dx, double dy) {
        if (!polishing()) return;
        float u = bladeU(mx);
        if (u < TANG || u > 1F) return;
        float edge = edgeY(u), w = bladeWidth(u);
        if (my < edge - w - 6 || my > edge + 6) return;
        float move = (float) Math.min(8D, Math.abs(dx) + Math.abs(dy) * 0.3);
        if (move <= 0F) return;
        if (!started) {
            started = true;
            ModNetwork.CHANNEL.sendToServer(new C2SForgeActionPacket(menu.containerId, TogiMenu.A_START, 0, 0, 0));
        }
        Stone st = STONES[stone];
        int center = segment(u);
        for (int k = -1; k <= 1; k++) {
            int i = center + k;
            if (i < 0 || i >= N) continue;
            float wgt = k == 0 ? 1F : 0.4F;
            float s = surface[i];
            if (s > st.level()) {
                float eff = s - st.level() > DEEP_GAP ? SLOW_ON_DEEP : 1F; // 細かすぎる石は荒い傷になかなか効かない
                surface[i] = Math.max(st.level(), s - st.rate() * eff * move * wgt);
            } else if (s < st.level()) {
                surface[i] = Math.min(st.level(), s + 0.02F * move * wgt);  // 荒い石に戻すと、また荒い傷が付く
            }
            wear[i] = Math.min(1F, wear[i] + st.wear() * move * wgt);
        }
        rubX = mx; rubY = my;
        rubUntil = Util.getMillis() + 120;
        long now = Util.getMillis();
        if (now - lastSound > 110) {
            lastSound = now;
            SoundEvent sound = stone <= 1 ? SoundEvents.GRINDSTONE_USE : SoundEvents.SAND_STEP;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 0.8F + stone * 0.2F, 0.15F));
        }
    }

    /** 仕上がり 0〜1（研ぎ目が内曇砥の細かさまで揃うと満点） */
    private float finishScore() {
        float sum = 0F;
        for (float s : surface) sum += Smithing.bandScore(s, 0F, 0.13F, 0.75F);
        return sum / N;
    }

    /** ムラの無さ 0〜1（元から先まで同じ細かさか） */
    private float evenScore() {
        float mean = 0F;
        for (float s : surface) mean += s;
        mean /= N;
        float var = 0F;
        for (float s : surface) var += (s - mean) * (s - mean);
        return 1F - Mth.clamp((float) Math.sqrt(var / N) / 0.15F, 0F, 1F);
    }

    private float avgWear() {
        float sum = 0F;
        for (float v : wear) sum += v;
        return sum / N;
    }

    /** 今の砥石でできる所まで研げた割合 */
    private float stoneDone() {
        int n = 0;
        for (float s : surface) if (s <= STONES[stone].level() + 0.02F) n++;
        return n / (float) N;
    }

    // ------------------------------------------------------------------ 入力

    private boolean inShelf(double mx, double my, int i) {
        double lx = mx - leftPos - SHELF_X - i * (SHELF_W + SHELF_GAP), ly = my - topPos - SHELF_Y;
        return lx >= 0 && lx < SHELF_W && ly >= 0 && ly < SHELF_H;
    }

    private boolean inStone(double mx, double my) {
        double lx = mx - leftPos - STONE_X, ly = my - topPos - STONE_Y;
        return lx >= 0 && lx < STONE_W && ly >= 0 && ly < STONE_H;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (int i = 0; i < STONES.length; i++) {
                if (inShelf(mx, my, i)) {
                    if (stone != i) {
                        stone = i;
                        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.STONE_PLACE, 1.2F, 0.5F));
                    }
                    return true;
                }
            }
            if (inStone(mx, my) && polishing()) return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dragX, double dragY) {
        if (button == 0 && inStone(mx, my) && polishing()) {
            rub(mx, my, dragX, dragY);
            return true;
        }
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    // ------------------------------------------------------------------ 描画ヘルパー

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

    private static int colorOf(Integer rgb) {
        return 0xFF000000 | (rgb == null ? 0xFFFFFF : rgb);
    }

    private static int shade(int argb, int d) {
        int r = Mth.clamp(((argb >> 16) & 0xFF) + d, 0, 255);
        int g = Mth.clamp(((argb >> 8) & 0xFF) + d, 0, 255);
        int b = Mth.clamp((argb & 0xFF) + d, 0, 255);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int lerpColor(int a, int b, float f) {
        int r = Math.round(Mth.lerp(f, (a >> 16) & 0xFF, (b >> 16) & 0xFF));
        int gg = Math.round(Mth.lerp(f, (a >> 8) & 0xFF, (b >> 8) & 0xFF));
        int bb = Math.round(Mth.lerp(f, a & 0xFF, b & 0xFF));
        return (r << 16) | (gg << 8) | bb;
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
}
