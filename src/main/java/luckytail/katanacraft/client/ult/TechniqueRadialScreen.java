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
 * 円の上には、いま溜まっている八芒星の数を出す。発動はいつも通り、シフトで溜めて右クリック。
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
            if (cd <= 0) continue;
            float a = -Mth.HALF_PI + i * seg;
            float size = (i == hover ? 30F : 24F) * sc;
            float ix = cx + Mth.cos(a) * R_ICON * sc, iy = cy + Mth.sin(a) * R_ICON * sc;
            g.drawCenteredString(mc.font, luckytail.katanacraft.combat.OugiCooldown.format(cd), (int) ix, (int) iy + (int) (size / 2) - 2, 0xFFFF8080);
        }
        KatanaTechnique cur = slots.get(hover);
        g.drawCenteredString(mc.font, Component.translatable("technique.katanacraft." + cur.id), (int) cx, (int) cy - 9,
                ClientKatanaState.techReady(cur) ? 0xFFF0C8FF : 0xFF9A8AA8);
        if (cur.starCost > 0) {
            g.drawCenteredString(mc.font, Component.translatable("gui.katanacraft.technique_wheel.cost", cur.starCost), (int) cx, (int) cy + 3, 0xFFFFE080);
        }
        // 円の上: いま溜まっている八芒星の数
        drawStarCount(g, mc, cx, cy - R_OUT * sc - 18F, 1F, op);
        g.drawCenteredString(mc.font, Component.translatable("gui.katanacraft.technique_wheel.hint"), (int) cx, (int) (cy + R_OUT * sc + 14), 0xFFB0A0C0);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    /**
     * いま溜まっている八芒星の数（★ を 8 つ並べ、灯っている分を光らせて、横に「n / 8」）。
     * 魔法陣の下（シフトで選ぶ時）と、技の円の上で使う。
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
