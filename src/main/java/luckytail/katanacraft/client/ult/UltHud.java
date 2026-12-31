package luckytail.katanacraft.client.ult;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.item.ShidenItem;
import luckytail.katanacraft.soul.KatanaSoul;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import org.joml.Matrix4f;

/**
 * 奥義のゲージ（ホットバーの右）。
 *  丸いゲージの中に八芒星の魔法陣。強化光波を放つたびに頂点の星が1つずつ灯る。
 *  ゲージ（外周）は攻撃が敵に当たるとたまり、満タンになると円から紫のモヤ（オーラ）が湧く。
 *  シフトで溜めると円が光り、敵をロックオンする。溜め終えたら右クリックで発動。
 *
 * 今は手描き（図形）。正式な絵ができたら、textures/gui/ult_gauge.png に差し替える予定。
 */
public final class UltHud {
    private UltHud() {}

    private static final int PURPLE = 0x9B4DFF, VIOLET = 0xC9A2FF, WHITE = 0xFFFFFF, STAR = 0xFFE680, DIM = 0x3A2C4A;
    private static final int GOLD = 0xFFC44D, GOLD_PALE = 0xFFF1C2;

    public static final IGuiOverlay GAUGE = (gui, g, partialTick, width, height) -> {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        boolean divine = ClientKatanaState.divine();
        if (p == null || mc.options.hideGui || (!ClientKatanaState.ultEquipped && !divine)
                || !(p.getMainHandItem().getItem() instanceof luckytail.katanacraft.item.KatanaItem) || !gui.shouldDrawSurvivalElements()) return;
        float cx = width / 2F + 91 + 26, cy = height - 21;
        float R = 17;
        float t = ClientKatanaState.clientTicks + partialTick;
        float gauge = Mth.clamp(ClientKatanaState.displayUltGauge, 0F, 1F);
        boolean full = ClientKatanaState.ultGauge >= 0.999F;
        int stars = ClientKatanaState.ultStars;
        boolean ready = ClientKatanaState.ultReady();
        float charge = Mth.lerp(partialTick, UltClient.chargeO, UltClient.charge);

        if (full && !ClientKatanaState.jinrai) drawMist(g, cx, cy, R, t, charge);

        Matrix4f m = g.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().getBuilder();

        // 下地
        b.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        disk(b, m, cx, cy, R, 0x140C1C, 0.78F);
        ring(b, m, cx, cy, R - 3.5F, R, 0F, 1F, DIM, 0.9F);
        // ゲージ（上から時計回り）
        if (gauge > 0) ring(b, m, cx, cy, R - 3.5F, R, 0F, gauge, ClientKatanaState.jinrai ? 0x6CFF9A : full ? VIOLET : PURPLE, 1F);
        BufferUploader.drawWithShader(b.end());

        // 光（加算）
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        b.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        float rot = t * 0.004F;
        float r8 = R * 0.68F;
        // 魔法陣の円と八芒星
        float glow = (full ? 0.85F : 0.45F) + charge * 0.6F;
        ring(b, m, cx, cy, r8 - 0.5F, r8 + 0.3F, 0F, 1F, PURPLE, 0.55F * glow);
        for (int i = 0; i < 8; i++) {
            float[] a = point(cx, cy, r8, rot, i), c = point(cx, cy, r8, rot, i + 3);
            line(b, m, a[0], a[1], c[0], c[1], 0.7F, VIOLET, 0.45F * glow);
        }
        // 灯った星（頂点）
        for (int i = 0; i < 8; i++) {
            float[] a = point(cx, cy, r8, rot, i);
            boolean lit = i < stars;
            float pop = 0F;
            if (lit && i == ClientKatanaState.lastStar) {
                float since = ClientKatanaState.clientTicks - ClientKatanaState.starTime + partialTick;
                pop = Math.max(0F, 1F - since / 12F);
            }
            float s = lit ? 1.9F + pop * 3F : 1.1F;
            diamond(b, m, a[0], a[1], s, lit ? STAR : DIM, lit ? 1F : 0.8F);
            if (lit) disk(b, m, a[0], a[1], 3.2F + pop * 4F, STAR, 0.22F + pop * 0.4F);
        }
        // シフト中: 技の入った星に輪、選んでいる星は強く光る輪
        java.util.List<luckytail.katanacraft.soul.KatanaTechnique> slots = ClientKatanaState.ultSlots();
        boolean choosing = p.isShiftKeyDown() && !slots.isEmpty() && !ClientKatanaState.jinrai;
        luckytail.katanacraft.soul.KatanaTechnique sel = ClientKatanaState.selectedTech();
        if (choosing) {
            float pick = Math.max(0F, 1F - (ClientKatanaState.clientTicks - ClientKatanaState.selectTime + partialTick) / 6F);
            for (int i = 0; i < slots.size() && i < 8; i++) {
                float[] a = point(cx, cy, r8, rot, i);
                if (i == ClientKatanaState.selectedSlot) {
                    int col = ClientKatanaState.techReady(sel) ? STAR : VIOLET;
                    float rr = 3.4F + 0.4F * Mth.sin(t * 0.5F) + pick * 2.5F;
                    ring(b, m, a[0], a[1], rr, rr + 1.1F, 0F, 1F, col, 0.95F);
                    disk(b, m, a[0], a[1], rr, col, 0.18F + pick * 0.3F);
                } else {
                    ring(b, m, a[0], a[1], 2.6F, 3.2F, 0F, 1F, VIOLET, 0.4F);
                }
            }
        }
        // 満タン: 円の縁がうっすら光る（オーラ本体はモヤ。下の drawMist）
        if (full) {
            ring(b, m, cx, cy, R - 0.5F, R + 1.5F, 0F, 1F, PURPLE, 0.25F + 0.1F * Mth.sin(t * 0.3F));
        }
        // 神格: 金の時計の輪が幾重にも回る豪華な魔法陣
        if (divine) {
            float pulse = 0.75F + 0.25F * Mth.sin(t * 0.25F);
            ring(b, m, cx, cy, R + 2.0F, R + 3.2F, 0F, 1F, GOLD, 0.9F * pulse);
            ring(b, m, cx, cy, R + 5.5F, R + 6.0F, 0F, 1F, GOLD_PALE, 0.7F);
            ring(b, m, cx, cy, R + 9.0F, R + 9.6F, 0F, 1F, GOLD, 0.45F * pulse);
            // 時計の目盛り（外へ回る）
            for (int k = 0; k < 24; k++) {
                float a = k / 24F * Mth.TWO_PI + t * 0.02F;
                float r0 = R + 3.6F, r1 = R + (k % 2 == 0 ? 5.3F : 4.6F);
                line(b, m, cx + Mth.cos(a) * r0, cy + Mth.sin(a) * r0, cx + Mth.cos(a) * r1, cy + Mth.sin(a) * r1, 0.7F, GOLD_PALE, 0.9F);
            }
            // 刻印（内へ回る）
            for (int k = 0; k < 12; k++) {
                float a = k / 12F * Mth.TWO_PI - t * 0.035F;
                float rr = R + 7.6F;
                diamond(b, m, cx + Mth.cos(a) * rr, cy + Mth.sin(a) * rr, 1.1F, GOLD, 0.85F);
            }
            // 長針・短針
            float hand = t * 0.06F;
            line(b, m, cx, cy, cx + Mth.cos(hand) * (R + 8.5F), cy + Mth.sin(hand) * (R + 8.5F), 0.9F, GOLD_PALE, 0.55F);
            line(b, m, cx, cy, cx + Mth.cos(hand * 0.1F - 1.2F) * (R + 4.5F), cy + Mth.sin(hand * 0.1F - 1.2F) * (R + 4.5F), 1.2F, GOLD, 0.55F);
            ring(b, m, cx, cy, R - 3.5F, R, 0F, 1F, GOLD, 0.75F);
        }
        // 溜め: 円全体が光る
        if (charge > 0) {
            disk(b, m, cx, cy, R, WHITE, 0.18F * charge);
            ring(b, m, cx, cy, R - 1F, R + 1.5F, 0F, charge, WHITE, 0.9F);
            if (charge >= 1F) ring(b, m, cx, cy, R + 1F, R + 3F + Mth.sin(t * 0.6F), 0F, 1F, WHITE, 0.6F);
        }
        BufferUploader.drawWithShader(b.end());
        RenderSystem.defaultBlendFunc();

        // 魔法陣の真ん中: 選んでいる技のアイコン（半透明 → シフトで溜めるほど、はっきり）
        luckytail.katanacraft.soul.KatanaTechnique icon = ClientKatanaState.selectedTech();
        if (icon != null && !ClientKatanaState.jinrai) {
            boolean ok = ClientKatanaState.techReady(icon);
            float alpha = ok ? 0.35F + 0.65F * charge : 0.22F;
            float scale = 1F;
            if (charge >= 1F) {
                alpha = 1F;
                scale = 1.08F + 0.05F * Mth.sin(t * 0.6F);
            }
            float pick = Math.max(0F, 1F - (ClientKatanaState.clientTicks - ClientKatanaState.selectTime + partialTick) / 6F);
            scale += pick * 0.25F;
            float size = 20F * scale;
            float tint = ok ? 1F : 0.7F;
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(tint, tint, ok ? 1F : 0.85F, alpha);
            g.pose().pushPose();
            g.pose().translate(cx - size / 2F, cy - size / 2F, 0);
            g.pose().scale(size / 32F, size / 32F, 1F);
            g.blit(ResourceLocation.fromNamespaceAndPath(luckytail.katanacraft.Katanacraft.MODID, "textures/gui/technique/" + icon.id + ".png"),
                    0, 0, 0F, 0F, 32, 32, 32, 32);
            g.pose().popPose();
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        }

        // 奥義のクールタイムの残り（技のアイコンの上）
        if (icon != null && !ClientKatanaState.jinrai) {
            long cd = ClientKatanaState.ougiRemaining(icon);
            if (cd > 0) {
                String s = luckytail.katanacraft.combat.OugiCooldown.format(cd);
                g.pose().pushPose();
                g.pose().translate(cx, cy - 3, 0);
                g.pose().scale(0.6F, 0.6F, 1F);
                g.drawString(mc.font, s, -mc.font.width(s) / 2, 0, 0xFFFF9090, true);
                g.pose().popPose();
            }
        }

        // いま溜まっている八芒星の数（魔法陣の下。シフトで選んでいる間だけ。技の円の時は円の上に出す）
        if (choosing && !luckytail.katanacraft.ClientConfig.radial()) {
            TechniqueRadialScreen.drawStarCount(g, mc, cx, cy + R - 5F, 0.55F, 1F);
        }

        // 選んでいる技の名前（魔法陣の上）
        if (choosing && sel != null) {
            boolean ok = ClientKatanaState.techReady(sel);
            Component name = Component.translatable("technique.katanacraft." + sel.id);
            g.pose().pushPose();
            g.pose().translate(cx, cy - R - 17, 0);
            g.pose().scale(0.6F, 0.6F, 1F);
            g.drawString(mc.font, name, -mc.font.width(name) / 2, 0, ok ? 0xFFFFE680 : 0xFFB9A6CC, true);
            g.pose().popPose();
        }

        // 案内
        Component hint = null;
        if (ClientKatanaState.jinrai) hint = Component.translatable("gui.katanacraft.ult.jinrai_cancel");
        else if (divine && !ClientKatanaState.divineCapable()) hint = Component.translatable("gui.katanacraft.ult.divine_no_toki");
        else if (divine && luckytail.katanacraft.soul.KatanaSoul.points(p.getMainHandItem()) < luckytail.katanacraft.soul.KatanaTechnique.SHINKOKU_SOUL)
            hint = Component.translatable("gui.katanacraft.ult.divine_no_soul", luckytail.katanacraft.soul.KatanaTechnique.SHINKOKU_SOUL);
        else if (choosing && sel != null && ClientKatanaState.ougiRemaining(sel) > 0)
            hint = Component.translatable("gui.katanacraft.ult.ougi_cooldown", luckytail.katanacraft.combat.OugiCooldown.format(ClientKatanaState.ougiRemaining(sel)));
        else if (choosing && sel != null && ClientKatanaState.ougiSpendLeft(sel) > 0)
            hint = Component.translatable("gui.katanacraft.ult.ougi_spend", ClientKatanaState.ougiSpendLeft(sel));
        else if (charge >= 1F) hint = Component.translatable("gui.katanacraft.ult.release");
        else if (ready) hint = Component.translatable("gui.katanacraft.ult.charge");
        else if (choosing && slots.size() > 1) {
            // 技の選び方の設定に合わせる（技の円の時は、割り当てたキーの名前を出す）
            hint = luckytail.katanacraft.ClientConfig.radial()
                    ? Component.translatable("gui.katanacraft.ult.select_radial", luckytail.katanacraft.client.ClientKeys.TECH_WHEEL.getTranslatedKeyMessage())
                    : Component.translatable("gui.katanacraft.ult.select");
        }
        if (hint != null) {
            g.pose().pushPose();
            g.pose().translate(cx, cy - R - 8, 0);
            g.pose().scale(0.5F, 0.5F, 1F);
            g.drawString(mc.font, hint, -mc.font.width(hint) / 2, 0, charge >= 1F ? 0xFFFFFFFF : 0xFFD9BFFF, true);
            g.pose().popPose();
        }
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    };

    private static final ResourceLocation MIST = ResourceLocation.fromNamespaceAndPath(luckytail.katanacraft.Katanacraft.MODID, "textures/gui/ult_mist.png");
    private static final int PUFFS = 16;
    private static final float PUFF_LIFE = 44F;

    /**
     * 満タンのオーラ: 円の縁から紫のモヤが湧き、ふくらみながら外へ漂って消える。
     * 1つ1つのモヤは寿命ごとに生まれ変わり、向き・速さ・大きさは毎回変わる。
     */
    private static void drawMist(GuiGraphics g, float cx, float cy, float R, float t, float charge) {
        float since = ClientKatanaState.clientTicks - ClientKatanaState.ultFullTime;
        float burst = Math.max(0F, 1F - since / 20F);     // 満タンになった瞬間は濃く大きく
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        for (int i = 0; i < PUFFS; i++) {
            float phase = t + i * PUFF_LIFE / PUFFS;
            int cycle = (int) Math.floor(phase / PUFF_LIFE);
            float age = phase - cycle * PUFF_LIFE;
            float f = age / PUFF_LIFE;
            long seed = (i * 7919L + cycle * 104729L) * 2654435761L;
            float rA = ((seed >>> 8) & 0xFFFF) / 65535F, rB = ((seed >>> 24) & 0xFFFF) / 65535F, rC = ((seed >>> 40) & 0xFFFF) / 65535F;
            double ang = rA * Math.PI * 2;
            float dist = R - 2F + f * (5F + rB * 5F + burst * 6F);
            float x = cx + (float) Math.cos(ang) * dist;
            float y = cy + (float) Math.sin(ang) * dist - f * 3F;   // 少し立ちのぼる
            float size = 10F + f * 14F + rC * 6F + burst * 8F;
            float a = (float) Math.sin(Math.PI * f) * (0.35F + 0.25F * burst + 0.2F * charge);
            float red = 0.62F + 0.2F * rC, green = 0.32F + 0.15F * rB, blue = 1F;
            RenderSystem.setShaderColor(red, green, blue, a);
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotation(rB * 6.28F + f * (rC - 0.5F) * 2F));
            int s = Math.round(size);
            g.blit(MIST, -s / 2, -s / 2, s, s, 0, 0, 32, 32, 32, 32);
            g.pose().popPose();
        }
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        RenderSystem.defaultBlendFunc();
    }

    private static float[] point(float cx, float cy, float r, float rot, int i) {
        double a = -Math.PI / 2 + rot + Math.PI * 2 * i / KatanaSoul.MAX_STARS;
        return new float[] {cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r};
    }

    private static void vert(BufferBuilder b, Matrix4f m, float x, float y, int rgb, float a) {
        b.vertex(m, x, y, 0).color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, Mth.clamp((int) (a * 255), 0, 255)).endVertex();
    }

    private static void disk(BufferBuilder b, Matrix4f m, float cx, float cy, float r, int rgb, float a) {
        int n = 32;
        for (int i = 0; i < n; i++) {
            double a0 = Math.PI * 2 * i / n, a1 = Math.PI * 2 * (i + 1) / n;
            vert(b, m, cx, cy, rgb, a);
            vert(b, m, cx + (float) Math.cos(a1) * r, cy + (float) Math.sin(a1) * r, rgb, a);
            vert(b, m, cx + (float) Math.cos(a0) * r, cy + (float) Math.sin(a0) * r, rgb, a);
        }
    }

    /** 輪（from〜to は 0〜1。上から時計回り） */
    private static void ring(BufferBuilder b, Matrix4f m, float cx, float cy, float r0, float r1, float from, float to, int rgb, float a) {
        int n = Math.max(2, Math.round(48 * (to - from)));
        for (int i = 0; i < n; i++) {
            double a0 = -Math.PI / 2 + Math.PI * 2 * (from + (to - from) * i / n);
            double a1 = -Math.PI / 2 + Math.PI * 2 * (from + (to - from) * (i + 1) / n);
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            vert(b, m, cx + c0 * r0, cy + s0 * r0, rgb, a);
            vert(b, m, cx + c1 * r1, cy + s1 * r1, rgb, a);
            vert(b, m, cx + c0 * r1, cy + s0 * r1, rgb, a);
            vert(b, m, cx + c0 * r0, cy + s0 * r0, rgb, a);
            vert(b, m, cx + c1 * r0, cy + s1 * r0, rgb, a);
            vert(b, m, cx + c1 * r1, cy + s1 * r1, rgb, a);
        }
    }

    private static void line(BufferBuilder b, Matrix4f m, float x0, float y0, float x1, float y1, float w, int rgb, float a) {
        float dx = x1 - x0, dy = y1 - y0;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 1e-4F) return;
        float nx = -dy / len * w / 2, ny = dx / len * w / 2;
        vert(b, m, x0 + nx, y0 + ny, rgb, a);
        vert(b, m, x1 + nx, y1 + ny, rgb, a);
        vert(b, m, x1 - nx, y1 - ny, rgb, a);
        vert(b, m, x0 + nx, y0 + ny, rgb, a);
        vert(b, m, x1 - nx, y1 - ny, rgb, a);
        vert(b, m, x0 - nx, y0 - ny, rgb, a);
    }

    private static void diamond(BufferBuilder b, Matrix4f m, float x, float y, float s, int rgb, float a) {
        vert(b, m, x, y - s, rgb, a);
        vert(b, m, x - s, y, rgb, a);
        vert(b, m, x + s, y, rgb, a);
        vert(b, m, x - s, y, rgb, a);
        vert(b, m, x, y + s, rgb, a);
        vert(b, m, x + s, y, rgb, a);
    }
}
