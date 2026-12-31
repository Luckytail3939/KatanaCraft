package luckytail.katanacraft.client.kusari;

import luckytail.katanacraft.item.KusarihebiItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.IItemDecorator;

/**
 * 鎖蛇の毒の残り: 持ち物の欄の、耐久値のバーのすぐ上に出る紫のゲージ（大きさは耐久値のバーと同じ 13 × 2）。
 * 刀の形態では溜まっていき、鞭の形態では減っていく。鞭の形態で残りが少ない時は、点滅する。
 */
public final class KusariVenomBar implements IItemDecorator {
    private static final int WIDTH = 13;

    @Override
    public boolean render(GuiGraphics g, Font font, ItemStack stack, int x, int y) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !KusarihebiItem.hasVenom(stack)) return false;
        long now = mc.level.getGameTime();
        float v = KusarihebiItem.venom(stack, now);
        boolean whip = KusarihebiItem.isWhip(stack);
        // 少しでも残っていれば 1 ドットは出す。満ちるまでは端まで届かせない
        int w = v <= 0 ? 0 : v >= 1 ? WIDTH : Mth.clamp(Math.round(v * WIDTH), 1, WIDTH - 1);
        // 鞭: 明るい紫（残りわずかなら点滅）、刀: 溜めている途中は少し暗く、満ちると明るい
        int color = whip ? v < 0.25F && now % 10 < 5 ? 0xFFF3C4FF : 0xFFC04CFF : v >= 1 ? 0xFFC04CFF : 0xFF8A3FD0;
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.fill(RenderType.guiOverlay(), x + 2, y + 11, x + 2 + WIDTH, y + 13, 0xFF000000);
        if (w > 0) g.fill(RenderType.guiOverlay(), x + 2, y + 11, x + 2 + w, y + 12, color);
        g.pose().popPose();
        return false;
    }
}
