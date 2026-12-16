package luckytail.katanacraft.compat.jei;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.registry.ModItems;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** 採取・加工: 作業台や鍛冶場の外で手に入る物（材料・道具 → できる物）と、やり方の説明 */
public class ProcessCategory implements IRecipeCategory<ProcessCategory.Process> {
    public static final RecipeType<Process> TYPE = RecipeType.create(Katanacraft.MODID, "process", Process.class);
    static final int W = 160, H = 76;

    /** id はやり方の説明の鍵（jei.katanacraft.p.<id>） */
    public record Process(String id, List<ItemStack> inputs, ItemStack output) {}

    private final IDrawable background, icon, slot;

    public ProcessCategory(IGuiHelper gui) {
        background = gui.createBlankDrawable(W, H);
        icon = gui.createDrawableIngredient(VanillaTypes.ITEM_STACK, new ItemStack(ModItems.STRONG_MAGNET.get()));
        slot = gui.getSlotDrawable();
    }

    @Override
    public RecipeType<Process> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.katanacraft.process");
    }

    @Override
    @SuppressWarnings("removal")
    public IDrawable getBackground() {
        return background;
    }

    // JEI 15.20 以降はこちらで大きさを決める（古い版では使われない）
    public int getWidth() {
        return W;
    }

    public int getHeight() {
        return H;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Process p, IFocusGroup focuses) {
        for (int i = 0; i < p.inputs().size(); i++) {
            builder.addSlot(i == 0 ? RecipeIngredientRole.INPUT : RecipeIngredientRole.CATALYST, 1 + i * 18, 1)
                    .setBackground(slot, -1, -1).addItemStack(p.inputs().get(i));
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, 95, 1).setBackground(slot, -1, -1).addItemStack(p.output());
    }

    @Override
    public void draw(Process p, IRecipeSlotsView view, GuiGraphics g, double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;
        arrow(g, 64, 5);
        int y = 24;
        for (var seq : font.split(Component.translatable("jei.katanacraft.p." + p.id()), W)) {
            if (y > H - 9) break;
            g.drawString(font, seq, 0, y, 0xFF404040, false);
            y += 10;
        }
    }

    /** 右向きの矢印 */
    static void arrow(GuiGraphics g, int x, int y) {
        int c = 0xFF8B8B8B;
        g.fill(x, y + 3, x + 16, y + 6, c);
        for (int i = 0; i < 5; i++) g.fill(x + 16 + i, y - 1 + i, x + 17 + i, y + 10 - i, c);
    }
}
