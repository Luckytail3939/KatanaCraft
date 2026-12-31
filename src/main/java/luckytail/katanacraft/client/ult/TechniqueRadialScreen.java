package luckytail.katanacraft.client.ult;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import luckytail.katanacraft.ClientConfig;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.ClientKeys;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.List;

/**
 * 技の円（コンフィグ techniqueSelect = RADIAL の時）。
 * 技の円のキーを押している間、画面が少し暗くなり、真ん中に円が出る。装備している技が円の周りに並び、
 * マウスをその技の方へ動かすと選ばれる（その間、視点は動かない）。キーを離すと決まる。クリックでも決まる。
 * 画面（Screen）を開かずに HUD に重ねて描くので、円が出ている間も歩く・走る・跳ぶはそのまま効く。
 * 円の上には、奥義を放つまでに使う星のゲージ（ほかの技で使った星の数）を出す。いま溜まっている星は、円の真ん中に「持っている数 / 使う数」で出す。発動はいつも通り、シフトで溜めて右クリック。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class TechniqueRadialScreen {
    private TechniqueRadialScreen() {}

    private static final float R_IN = 34F, R_OUT = 92F, R_ICON = 64F;
    /** 視点の動き（度）をカーソルに変える倍率と、選ぶのに要る最小の動き */
    private static final float CURSOR_GAIN = 4F, DEAD = 14F, CURSOR_MAX = 80F;

    private static boolean open;
    private static List<KatanaTechnique> slots = List.of();
    private static int hover;
    private static long opened;
    private static float lockYaw, lockPitch;
    private static float curX, curY;

    public static boolean isOpen() {
        return open;
    }

    // ------------------------------------------------------------------ 開く・閉じる

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        boolean held = ClientKeys.TECH_WHEEL.isDown();
        if (!open) {
            if (held && ClientConfig.radial() && mc.screen == null && p != null && !ClientKatanaState.jinrai) {
                List<KatanaTechnique> s = ClientKatanaState.ultSlots();
                if (!s.isEmpty()) {
                    slots = s;
                    hover = Math.floorMod(ClientKatanaState.selectedSlot, s.size());
                    opened = ClientKatanaState.clientTicks;
                    lockYaw = p.getYRot();
                    lockPitch = p.getXRot();
                    curX = curY = 0F;
                    open = true;
                }
            }
            return;
        }
        if (p == null || mc.screen != null || slots.isEmpty()) {
            open = false;
            return;
        }
        if (!held) confirm();
    }

    private static void confirm() {
        Minecraft mc = Minecraft.getInstance();
        if (open && !slots.isEmpty() && mc.player != null) {
            if (hover != ClientKatanaState.selectedSlot) {
                ClientKatanaState.selectedSlot = hover;
                ClientKatanaState.selectTime = ClientKatanaState.clientTicks;
                UltClient.lockedId = -1;
            }
            UltClient.playSelectSound(mc.player, slots.get(hover));
        }
        open = false;
    }

    /** クリックしたら決める（攻撃・使用はしない） */
    @SubscribeEvent
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered e) {
        if (!open) return;
        e.setCanceled(true);
        e.setSwingHand(false);
        confirm();
    }

    // ------------------------------------------------------------------ マウスで選ぶ（視点は止める）

    /** マウスで動いた視点の分をカーソルへ移し、視点は元に戻す（毎フレーム、マウスが視点を回した後） */
    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START || !open) return;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        float dYaw = Mth.wrapDegrees(p.getYRot() - lockYaw), dPitch = p.getXRot() - lockPitch;
        if (dYaw != 0F || dPitch != 0F) {
            curX += dYaw * CURSOR_GAIN;
            curY += dPitch * CURSOR_GAIN;
            float len = Mth.sqrt(curX * curX + curY * curY);
            if (len > CURSOR_MAX) {
                curX *= CURSOR_MAX / len;
                curY *= CURSOR_MAX / len;
            }
            p.setYRot(lockYaw);
            p.yRotO = lockYaw;
            p.setXRot(lockPitch);
            p.xRotO = lockPitch;
            updateHover();
        }
    }

    private static void updateHover() {
        int n = slots.size();
        if (n == 0 || curX * curX + curY * curY < DEAD * DEAD) return;
        double a = Math.atan2(curY, curX) + Math.PI / 2;    // 上が 0、時計回り
        a = ((a % (Math.PI * 2)) + Math.PI * 2) % (Math.PI * 2);
        int i = (int) Math.floor(a / (Math.PI * 2 / n) + 0.5) % n;
        if (i != hover) {
            hover = i;
            LocalPlayer p = Minecraft.getInstance().player;
            if (p != null) p.playSound(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 0.15F, 1.8F);
        }
    }

    // ------------------------------------------------------------------ 描く

    public static final IGuiOverlay OVERLAY = (gui, g, pt, width, height) -> {
        if (!open || slots.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        render(g, mc, width, height, pt);
    };

    private static void render(GuiGraphics g, Minecraft mc, int width, int height, float pt) {
        int n = slots.size();
        float cx = width / 2F, cy = height / 2F;
        float t = ClientKatanaState.clientTicks + pt;
        float op = Math.min(1F, (ClientKatanaState.clientTicks - opened + pt) / 4F);
        float sc = 0.85F + 0.15F * op;
        float seg = Mth.TWO_PI / n;

        g.fill(0, 0, width, height, ((int) (0x60 * op) << 24));   // 少し暗く

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        Matrix4f m = g.pose().last().pose();
        for (int i = 0; i < n; i++) {
            float a0 = -Mth.HALF_PI + (i - 0.5F) * seg + 0.02F, a1 = -Mth.HALF_PI + (i + 0.5F) * seg - 0.02F;
            boolean h = i == hover;
            boolean ready = ClientKatanaState.techReady(slots.get(i));
            int col = h ? (ready ? 0xFFB040F0 : 0xFF8A5AA8) : 0xFF2A1636;
            float al = (h ? 0.72F : 0.55F) * op;
            float ro = (R_OUT + (h ? 6F : 0F)) * sc, ri = R_IN * sc;
            sector(b, m, cx, cy, ri, ro, a0, a1, col, al);
            sector(b, m, cx, cy, ro - 2F, ro, a0, a1, h ? 0xFFFFC8FF : 0xFF9060C0, (h ? 0.95F : 0.5F) * op);
        }
        sector(b, m, cx, cy, R_IN * sc - 2F, R_IN * sc, 0F, Mth.TWO_PI, 0xFFC080FF, 0.7F * op);
        float ha = -Mth.HALF_PI + hover * seg;
        float pr = R_IN * sc - 6F;
        tri(b, m, cx + Mth.cos(ha) * pr, cy + Mth.sin(ha) * pr,
                cx + Mth.cos(ha + 0.25F) * (pr - 8F), cy + Mth.sin(ha + 0.25F) * (pr - 8F),
                cx + Mth.cos(ha - 0.25F) * (pr - 8F), cy + Mth.sin(ha - 0.25F) * (pr - 8F), 0xFFFFD0FF, 0.9F * op);
        BufferUploader.drawWithShader(b.end());

        for (int i = 0; i < n; i++) {
            KatanaTechnique tech = slots.get(i);
            float a = -Mth.HALF_PI + i * seg;
            boolean h = i == hover;
            float size = (h ? 30F + Mth.sin(t * 0.4F) * 1.5F : 24F) * sc;
            float ix = cx + Mth.cos(a) * R_ICON * sc, iy = cy + Mth.sin(a) * R_ICON * sc;
            boolean ready = ClientKatanaState.techReady(tech);
            float tint = ready ? 1F : 0.5F;
            // 文字を描くと混ぜ合わせ（半透明）が切れるので、アイコンごとに入れ直す（切れたままだと透明な所がにじむ）
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(tint, tint, tint, op * (h ? 1F : 0.85F));
            g.pose().pushPose();
            g.pose().translate(ix - size / 2F, iy - size / 2F, 0);
            g.pose().scale(size / 32F, size / 32F, 1F);
            g.blit(ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/technique/" + tech.id + ".png"), 0, 0, 0F, 0F, 32, 32, 32, 32);
            g.pose().popPose();
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        }
        // クールタイムの残り（アイコンを全部描いてから）
        for (int i = 0; i < n; i++) {
            long cd = ClientKatanaState.ougiRemaining(slots.get(i));
            int left = ClientKatanaState.ougiSpendLeft(slots.get(i));
            if (cd <= 0 && left <= 0) continue;
            float a = -Mth.HALF_PI + i * seg;
            float size = (i == hover ? 30F : 24F) * sc;
            float ix = cx + Mth.cos(a) * R_ICON * sc, iy = cy + Mth.sin(a) * R_ICON * sc;
            // 奥義がまだ放てない: クールタイム（赤）、それが済んでいれば、あと使う星の数（金）
            if (cd > 0) g.drawCenteredString(mc.font, luckytail.katanacraft.combat.OugiCooldown.format(cd), (int) ix, (int) iy + (int) (size / 2) - 2, 0xFFFF8080);
            else g.drawCenteredString(mc.font, "★" + left, (int) ix, (int) iy + (int) (size / 2) - 2, 0xFFFFD060);
        }
        KatanaTechnique cur = slots.get(hover);
        g.drawCenteredString(mc.font, Component.translatable("technique.katanacraft." + cur.id), (int) cx, (int) cy - 9,
                ClientKatanaState.techReady(cur) ? 0xFFF0C8FF : 0xFF9A8AA8);
        if (cur.starCost > 0) {
            g.drawCenteredString(mc.font, Component.literal("★ " + ClientKatanaState.ultStars + " / " + cur.starCost), (int) cx, (int) cy + 3,
                    ClientKatanaState.ultStars >= cur.starCost ? 0xFFFFE080 : 0xFFFF8080);
        }
        // 円の上: 奥義を放つまでに使う星のゲージ（条件のある奥義が無ければ、いま溜まっている八芒星の数）
        KatanaTechnique ougi = gaugeOugi(mc, cur);
        if (ougi != null) drawSpentGauge(g, mc, ougi, cur, cx, cy - R_OUT * sc - 27F, t, op);
        else drawStarCount(g, mc, cx, cy - R_OUT * sc - 18F, 1F, op);
        g.drawCenteredString(mc.font, Component.translatable("gui.katanacraft.technique_wheel.hint"), (int) cx, (int) (cy + R_OUT * sc + 14), 0xFFB0A0C0);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    /** ゲージに出す奥義: 選んでいる技が奥義ならそれ、違えば装備している最初の奥義。使う星の条件が無ければ null */
    @javax.annotation.Nullable
    private static KatanaTechnique gaugeOugi(Minecraft mc, KatanaTechnique cur) {
        net.minecraft.world.item.ItemStack st = mc.player.getMainHandItem();
        if (cur.isOugi()) return KatanaSoul.ougiNeed(st, cur) > 0 ? cur : null;
        for (KatanaTechnique t : slots) if (t.isOugi() && KatanaSoul.ougiNeed(st, t) > 0) return t;
        return null;
    }

    /**
     * 奥義のゲージ: ほかの技で使った星の数だけ、左から 1 目盛りずつ灯る。
     * 星を使う技を選んでいる時は、その技を放つと増える分がゆっくり点滅する。全部灯ると、奥義を放てる。
     */
    private static void drawSpentGauge(GuiGraphics g, Minecraft mc, KatanaTechnique ougi, KatanaTechnique cur, float cx, float y, float t, float alpha) {
        net.minecraft.world.item.ItemStack st = mc.player.getMainHandItem();
        int need = KatanaSoul.ougiNeed(st, ougi), used = Math.min(need, KatanaSoul.spent(st));
        int more = cur.isOugi() ? 0 : Math.min(need - used, cur.starCost);
        boolean full = used >= need;
        float al = Mth.clamp(alpha, 0F, 1F);
        int a = Math.max(4, (int) (al * 255)) << 24;
        // 目盛りの幅は、全体がおよそ 144 になるように
        int gap = need <= 36 ? 1 : 0, cell = Math.max(1, Math.min(18, (144 - gap * (need - 1)) / need)), w = need * cell + (need - 1) * gap;
        Component left = Component.translatable("gui.katanacraft.ougi_spend"), right = full ? Component.translatable("gui.katanacraft.ougi_spend.full")
                : Component.literal(used + " / " + need);
        int box = Math.max(w, mc.font.width(left) + mc.font.width(right) + 8);
        g.pose().pushPose();
        g.pose().translate(Math.round(cx), Math.round(y), 0);
        int x = -box / 2;
        g.fill(x - 4, -3, x + box + 4, 19, (int) (al * 0x90) << 24);
        g.drawString(mc.font, left, x, 0, a | 0xE8D8FF, true);
        g.drawString(mc.font, right, x + box - mc.font.width(right), 0, a | (full ? 0xFFE680 : 0xFFFFFF), true);
        int bx = -w / 2;
        g.fill(bx - 1, 10, bx + w + 1, 17, a | 0x140C1C);
        float pulse = 0.5F + 0.5F * Mth.sin(t * 0.3F);
        for (int i = 0; i < need; i++) {
            int x0 = bx + i * (cell + gap);
            int base = 0x3A2E48, top = 0x4A3E58;
            if (i < used) {
                base = full ? mix(0xF2B830, 0xFFE680, pulse) : 0xE0A828;
                top = full ? 0xFFFFFF : 0xFFE680;
            } else if (i < used + more) {
                base = mix(0x4A3E58, 0xB98CFF, pulse * 0.8F);
                top = mix(0x5A4E68, 0xD9BFFF, pulse * 0.8F);
            }
            g.fill(x0, 11, x0 + cell, 16, a | base);
            g.fill(x0, 11, x0 + cell, 12, a | top);
        }
        g.pose().popPose();
    }

    private static int mix(int c0, int c1, float f) {
        int r = (int) Mth.lerp(f, c0 >> 16 & 255, c1 >> 16 & 255), gr = (int) Mth.lerp(f, c0 >> 8 & 255, c1 >> 8 & 255), b = (int) Mth.lerp(f, c0 & 255, c1 & 255);
        return r << 16 | gr << 8 | b;
    }

    /**
     * いま溜まっている八芒星の数（★ を 8 つ並べ、灯っている分を光らせて、横に「n / 8」）。
     * 魔法陣の下（シフトで選ぶ時）と、技の円の上（ゲージを出す奥義が無い時）で使う。
     */
    public static void drawStarCount(GuiGraphics g, Minecraft mc, float cx, float y, float scale, float alpha) {
        int stars = ClientKatanaState.ultStars, max = KatanaSoul.MAX_STARS;
        String lit = "★".repeat(Math.max(0, Math.min(stars, max))), dim = "★".repeat(Math.max(0, max - stars));
        String num = " " + stars + " / " + max;
        float al = Mth.clamp(alpha, 0F, 1F);
        int a = Math.max(4, (int) (al * 255)) << 24;
        int w = mc.font.width(lit) + mc.font.width(dim) + mc.font.width(num);
        g.pose().pushPose();
        g.pose().translate(cx, y, 0);
        g.pose().scale(scale, scale, 1F);
        int x = -w / 2;
        g.fill(x - 3, -2, x + w + 3, 10, (int) (al * 0x90) << 24);
        g.drawString(mc.font, lit, x, 0, a | 0xFFE680, true);
        x += mc.font.width(lit);
        g.drawString(mc.font, dim, x, 0, a | 0x4A3E58, true);
        x += mc.font.width(dim);
        g.drawString(mc.font, num, x, 0, a | 0xE8D8FF, true);
        g.pose().popPose();
    }

    private static void v(BufferBuilder b, Matrix4f m, float x, float y, int col, float a) {
        b.vertex(m, x, y, 0).color(((col >> 16) & 255) / 255F, ((col >> 8) & 255) / 255F, (col & 255) / 255F, a).endVertex();
    }

    private static void tri(BufferBuilder b, Matrix4f m, float x0, float y0, float x1, float y1, float x2, float y2, int col, float a) {
        v(b, m, x0, y0, col, a);
        v(b, m, x1, y1, col, a);
        v(b, m, x2, y2, col, a);
    }

    /** 扇形の帯（ri..ro、角度 a0..a1） */
    private static void sector(BufferBuilder b, Matrix4f m, float cx, float cy, float ri, float ro, float a0, float a1, int col, float a) {
        int steps = Math.max(2, (int) ((a1 - a0) / 0.08F));
        for (int k = 0; k < steps; k++) {
            float u0 = a0 + (a1 - a0) * k / steps, u1 = a0 + (a1 - a0) * (k + 1) / steps;
            float x0 = cx + Mth.cos(u0) * ri, y0 = cy + Mth.sin(u0) * ri;
            float x1 = cx + Mth.cos(u0) * ro, y1 = cy + Mth.sin(u0) * ro;
            float x2 = cx + Mth.cos(u1) * ro, y2 = cy + Mth.sin(u1) * ro;
            float x3 = cx + Mth.cos(u1) * ri, y3 = cy + Mth.sin(u1) * ri;
            tri(b, m, x0, y0, x1, y1, x2, y2, col, a);
            tri(b, m, x0, y0, x2, y2, x3, y3, col, a);
        }
    }
}
