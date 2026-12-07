package luckytail.katanacraft.client.ult;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.combat.UltimateManager;
import luckytail.katanacraft.registry.ModSounds;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 奥義の技名「理外・刻断ち」（縦書き・玉ねぎ楷書激）。
 *
 *  1. 納刀して鍔が「チン」と鳴り、一拍（TITLE_DELAY）おいてから1文字ずつ「ダダ、ダダダ」と刻まれる（理・外 … 刻・断・ち）
 *     文字が出るたびに、後ろに墨がはじけ、しずくが飛び散って画面に跡が残る
 *  2. 最後の文字が出て一呼吸（TITLE_BREATH）おき、斬り口（ほぼ縦の斜めの線）に光が走って、斬る音とともに
 *     文字が斬り口で左右に割れる（右は上へ・左は下へずれる）。墨も一緒に消えていく
 *  3. 割れ切ったところで時が動き出し、大爆発（CUT_TO_RESUME 後）
 *
 * 絵: textures/gui/ult_title/ult_title_<番号>_a.png（斬り口の右側）/ _b.png（左側）、墨は ink_burst_*.png / ink_drop_*.png
 * 文字やフォントを変える時は texture_templates/make_title.py で作り直し、出力された表を GLYPHS に貼る。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class UltTitle {
    private UltTitle() {}

    /** 元の絵（全体）の大きさと、斬り口の線（下 → 上） */
    private static final int TW = 640, TH = 1280;
    private static final float CUT_X0 = 200, CUT_Y0 = 1240, CUT_X1 = 330, CUT_Y1 = 40;
    /** 画面の高さに対する技名の高さ / 画面の中での中心（横・縦の割合） */
    private static final float HEIGHT_RATIO = 1.05F, CENTER_X = 0.27F, CENTER_Y = 0.5F;

    /** 各文字の切り抜き位置 {x, y, 幅, 高さ}（make_title.py の出力） */
    private static final int[][] GLYPHS = {
            {406, 16, 234, 237}, // 理
            {414, 172, 226, 245}, // 外
            {33, 96, 428, 437}, // 刻
            {18, 442, 464, 445}, // 断
            {53, 809, 390, 412}, // ち
    };
    /** 1文字目からの、各文字が出るまで (ticks): ダダ、ダダダ（最後の値は UltimateManager.TITLE_LENGTH と同じにする） */
    private static final int[] REVEAL = {0, 4, 13, 17, 22};
    /** 各文字の「ダッ」の高さ（最後の「ち」は低く重く） */
    private static final float[] PITCH = {1.08F, 1.18F, 1.0F, 1.1F, 0.82F};

    private static final ResourceLocation[] PART_A = new ResourceLocation[GLYPHS.length];
    private static final ResourceLocation[] PART_B = new ResourceLocation[GLYPHS.length];
    private static final ResourceLocation[] BURST = {tex("ink_burst_0"), tex("ink_burst_1")};
    private static final ResourceLocation[] DROP = {tex("ink_drop_0"), tex("ink_drop_1"), tex("ink_drop_2")};

    static {
        for (int i = 0; i < GLYPHS.length; i++) {
            PART_A[i] = tex("ult_title_" + i + "_a");
            PART_B[i] = tex("ult_title_" + i + "_b");
        }
    }

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/ult_title/" + name + ".png");
    }

    // ------------------------------------------------------------------ 墨（座標は元の絵のピクセル）

    private static final class Burst {
        final float x, y, size, rot;
        final int sprite;
        final boolean red;
        final float born;

        Burst(float x, float y, float size, float rot, int sprite, boolean red, float born) {
            this.x = x; this.y = y; this.size = size; this.rot = rot; this.sprite = sprite; this.red = red; this.born = born;
        }
    }

    private static final class Drop {
        float x, y, vx, vy, xo, yo;
        final float size, rot;
        final int sprite;
        final boolean red;
        int age;
        final int fly;     // 飛んでいる時間。過ぎるとその場に跡として残る

        Drop(float x, float y, float vx, float vy, float size, float rot, int sprite, boolean red, int fly) {
            this.x = this.xo = x; this.y = this.yo = y; this.vx = vx; this.vy = vy;
            this.size = size; this.rot = rot; this.sprite = sprite; this.red = red; this.fly = fly;
        }
    }

    private static final List<Burst> BURSTS = new ArrayList<>();
    private static final List<Drop> DROPS = new ArrayList<>();
    private static long current = Long.MIN_VALUE;
    private static int revealed;
    private static float lastHit = -100;

    private static UltClient.ClientDomain active(float partial) {
        for (UltClient.ClientDomain d : UltClient.DOMAINS) {
            if (d.title && UltSounds.inside(d) && d.time(partial) >= UltimateManager.SHEATHE) return d;
        }
        return null;
    }

    /** 毎tick: 文字を出す（音・墨）、しずくを動かす */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        UltClient.ClientDomain d = active(0F);
        if (d == null) {
            if (current != Long.MIN_VALUE) { BURSTS.clear(); DROPS.clear(); current = Long.MIN_VALUE; }
            return;
        }
        long key = d.start * 31 + d.casterId;
        if (key != current) { BURSTS.clear(); DROPS.clear(); current = key; revealed = 0; lastHit = -100; }
        float t = d.time(0F) - UltimateManager.SHEATHE - UltimateManager.TITLE_DELAY;
        Random r = new Random(key * 7 + revealed);
        while (revealed < GLYPHS.length && t >= REVEAL[revealed] && d.resumeAt < 0) {
            reveal(d, revealed, REVEAL[revealed], r);
            revealed++;
        }
        for (Drop p : DROPS) {
            p.xo = p.x; p.yo = p.y;
            if (p.age < p.fly) {
                p.x += p.vx; p.y += p.vy;
                p.vx *= 0.8F; p.vy = p.vy * 0.8F + 2.5F; // 少し垂れる
            }
            p.age++;
        }
    }

    private static void reveal(UltClient.ClientDomain d, int i, float when, Random r) {
        lastHit = when;
        Vec3 at = d.center.add(0, 1.5, 0);
        UltSounds.play(d, ModSounds.TITLE_HIT.get(), 1F, PITCH[i], at);
        UltSounds.play(d, ModSounds.TITLE_HIT.get(), 1F, PITCH[i] * 0.5F, at); // 1オクターブ下を重ねて厚みと音量を出す
        int[] g = GLYPHS[i];
        float cx = g[0] + g[2] / 2F, cy = g[1] + g[3] / 2F;
        float size = Math.max(g[2], g[3]);
        boolean heavy = i == GLYPHS.length - 1;
        // 文字の後ろではじける墨（黒）と、少しずらした紅
        BURSTS.add(new Burst(cx + (r.nextFloat() - 0.5F) * 30, cy + (r.nextFloat() - 0.5F) * 30, size * (heavy ? 1.9F : 1.5F),
                r.nextFloat() * 6.28F, r.nextInt(2), false, when));
        BURSTS.add(new Burst(cx + (r.nextFloat() - 0.5F) * 60, cy + (r.nextFloat() - 0.5F) * 60, size * (heavy ? 1.3F : 1.0F),
                r.nextFloat() * 6.28F, r.nextInt(2), true, when + 0.5F));
        // 飛び散るしずく
        int n = heavy ? 34 : 20;
        for (int k = 0; k < n; k++) {
            float a = r.nextFloat() * Mth.TWO_PI;
            float sp = (heavy ? 70 : 50) * (0.4F + r.nextFloat());
            float sz = 10 + r.nextFloat() * (heavy ? 34 : 24);
            DROPS.add(new Drop(cx + Mth.cos(a) * size * 0.2F, cy + Mth.sin(a) * size * 0.2F,
                    Mth.cos(a) * sp, Mth.sin(a) * sp - 10, sz, r.nextFloat() * 6.28F, r.nextInt(3), r.nextInt(4) == 0, 3 + r.nextInt(4)));
        }
    }

    // ------------------------------------------------------------------ 描画

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onGui(RenderGuiEvent.Post event) {
        float partial = event.getPartialTick();
        UltClient.ClientDomain dom = active(partial);
        if (dom == null) return;
        float t = dom.time(partial) - UltimateManager.SHEATHE - UltimateManager.TITLE_DELAY; // 1文字目が出てからの時間
        float sr = dom.sinceResume(partial);
        if (sr > 8) return;
        float ct = dom.time(partial) - UltimateManager.TITLE_CUT;        // 斬られてからの時間

        GuiGraphics g = event.getGuiGraphics();
        int sw = event.getWindow().getGuiScaledWidth(), sh = event.getWindow().getGuiScaledHeight();
        float scale = sh * HEIGHT_RATIO / TH;
        float cx = sw * CENTER_X, cy = sh * CENTER_Y;

        // 文字が刻まれるたび・斬られた瞬間の揺れ
        float since = t - lastHit;
        float shake = since >= 0 && since < 4 ? (1F - since / 4F) * 3F : 0F;
        if (ct >= 0 && ct < 5) shake = Math.max(shake, (1F - ct / 5F) * 5F);
        float jx = shake * Mth.sin(t * 9.1F), jy = shake * Mth.cos(t * 7.3F);

        // 割れる: 斬られた瞬間に一気にずれ、そのあとゆっくり離れていく。時が動き出すと消える
        float split = 0F, fade = 1F;
        if (ct >= 0) {
            float u = Mth.clamp(ct / 3F, 0F, 1F);
            split = (1F - (1F - u) * (1F - u)) * 55F + Math.max(0F, ct - 3F) * 9F;
        }
        if (sr >= 0) fade = Math.max(0F, 1F - sr / 6F);
        float dx = CUT_X1 - CUT_X0, dy = CUT_Y1 - CUT_Y0;
        float len = Mth.sqrt(dx * dx + dy * dy);
        float ux = dx / len, uy = dy / len;          // 斬り口の向き（上向き）
        float nx = -uy, ny = ux;                     // 斬り口に垂直（右向き）

        g.pose().pushPose();
        g.pose().translate(cx + jx, cy + jy, 0);
        g.pose().scale(scale, scale, 1F);
        g.pose().translate(-TW / 2F, -TH / 2F, 0);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        // 文字の後ろの墨
        float inkFade = ct >= 0 ? Math.max(0F, 1F - ct / (UltimateManager.CUT_TO_RESUME + 4F)) : 1F;
        for (Burst b : BURSTS) {
            float age = t - b.born;
            if (age < 0) continue;
            float grow = 0.55F + 0.45F * (1F - (float) Math.pow(1F - Mth.clamp(age / 2F, 0F, 1F), 3));
            float a = (b.red ? 0.55F : 0.82F) * inkFade;
            sprite(g, BURST[b.sprite], b.x, b.y, b.size * grow, b.rot, b.red, a);
        }

        // 文字（右側 a・左側 b）。出た瞬間は大きく、ぴたりと止まる
        for (int i = 0; i < GLYPHS.length; i++) {
            float age = t - REVEAL[i];
            if (age < 0) continue;
            int[] gl = GLYPHS[i];
            float slam = 1F + 0.5F * (float) Math.pow(1F - Mth.clamp(age / 2F, 0F, 1F), 2);
            float a = Mth.clamp(age / 1F, 0F, 1F) * fade;
            glyph(g, PART_A[i], gl, slam, ux * split + nx * split * 0.15F, uy * split + ny * split * 0.15F, a);
            glyph(g, PART_B[i], gl, slam, -ux * split - nx * split * 0.15F, -uy * split - ny * split * 0.15F, a);
        }

        // 飛び散ったしずく（飛んだ後はその場に跡として残る）
        for (Drop p : DROPS) {
            float x = Mth.lerp(partial, p.xo, p.x), y = Mth.lerp(partial, p.yo, p.y);
            float stretch = p.age < p.fly ? 1.4F : 1F;
            sprite(g, DROP[p.sprite], x, y, p.size * stretch, p.rot, p.red, (p.red ? 0.75F : 0.9F) * inkFade);
        }

        // 斬り口に走る光（斬られる3tick前から、斬られて4tick後まで）
        float lineT = ct + 3F;
        if (lineT >= 0 && ct < 4) {
            float grow = Mth.clamp(lineT / 3F, 0F, 1F);
            float la = ct < 0 ? 1F : 1F - ct / 4F;
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            g.pose().pushPose();
            g.pose().translate(CUT_X0, CUT_Y0, 0);
            g.pose().mulPose(Axis.ZP.rotation((float) Math.atan2(dy, dx)));
            int a1 = (int) (255 * la), a2 = (int) (110 * la);
            int l = Math.round(len * grow);
            g.fill(0, -14, l, 14, (a2 << 24) | 0xFF4060);
            g.fill(0, -4, l, 4, (a1 << 24) | 0xFFFFFF);
            g.pose().popPose();
            RenderSystem.defaultBlendFunc();
        }
        g.pose().popPose();
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        RenderSystem.disableBlend();
    }

    /** 1文字（の片側）を、元の絵の位置に描く。slam = 文字の中心を基準にした倍率、(ox, oy) = ずらす量 */
    private static void glyph(GuiGraphics g, ResourceLocation tex, int[] gl, float slam, float ox, float oy, float alpha) {
        if (alpha <= 0.01F) return;
        RenderSystem.setShaderColor(1F, 1F, 1F, alpha);
        g.pose().pushPose();
        g.pose().translate(gl[0] + gl[2] / 2F + ox, gl[1] + gl[3] / 2F + oy, 0);
        g.pose().scale(slam, slam, 1F);
        g.blit(tex, -gl[2] / 2, -gl[3] / 2, 0, 0, gl[2], gl[3], gl[2], gl[3]);
        g.pose().popPose();
    }

    /** 墨の絵（白で描いてあるので、色を掛けて使う） */
    private static void sprite(GuiGraphics g, ResourceLocation tex, float x, float y, float size, float rot, boolean red, float alpha) {
        if (alpha <= 0.01F) return;
        if (red) RenderSystem.setShaderColor(0.55F, 0.02F, 0.05F, alpha);
        else RenderSystem.setShaderColor(0.04F, 0.0F, 0.01F, alpha);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().mulPose(Axis.ZP.rotation(rot));
        int s = Math.max(1, Math.round(size));
        int texSize = tex == BURST[0] || tex == BURST[1] ? 256 : 32;
        g.blit(tex, -s / 2, -s / 2, s, s, 0, 0, texSize, texSize, texSize, texSize);
        g.pose().popPose();
    }
}
