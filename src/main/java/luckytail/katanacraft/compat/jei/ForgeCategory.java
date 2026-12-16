package luckytail.katanacraft.compat.jei;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.forge.Blueprints;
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
import net.minecraft.world.item.crafting.Ingredient;

import java.util.ArrayList;
import java.util.List;

/** 鍛冶場の設計図: 3×3の並べ方 → 完成品。下に作業の種類と温度 */
public class ForgeCategory implements IRecipeCategory<Blueprints.Blueprint> {
    public static final RecipeType<Blueprints.Blueprint> TYPE = RecipeType.create(Katanacraft.MODID, "forge", Blueprints.Blueprint.class);
    static final int W = 160, H = 114;

    private final IDrawable background, icon, slot;

    public ForgeCategory(IGuiHelper gui) {
        background = gui.createBlankDrawable(W, H);
        icon = gui.createDrawableIngredient(VanillaTypes.ITEM_STACK, new ItemStack(ModItems.FORGE_HAMMER.get()));
        slot = gui.getSlotDrawable();
    }

    @Override
    public RecipeType<Blueprints.Blueprint> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.katanacraft.forge");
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
    public void setRecipe(IRecipeLayoutBuilder builder, Blueprints.Blueprint b, IFocusGroup focuses) {
        for (int i = 0; i < 9; i++) {
            var s = builder.addSlot(RecipeIngredientRole.INPUT, 1 + (i % 3) * 18, 1 + (i / 3) * 18).setBackground(slot, -1, -1);
            if (b.needs(i)) {
                List<ItemStack> opts = new ArrayList<>();
                char c = b.pattern()[i / 3].charAt(i % 3);
                for (var sup : b.key().get(c)) opts.add(new ItemStack(sup.get()));
                s.addIngredients(Ingredient.of(opts.stream()));
            }
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, 95, 19).setBackground(slot, -1, -1).addItemStack(b.resultStack());
    }

    @Override
    public void draw(Blueprints.Blueprint b, IRecipeSlotsView view, GuiGraphics g, double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;
        ProcessCategory.arrow(g, 64, 23);
        List<Component> lines = new ArrayList<>();
        lines.add(b.name().copy().withStyle(net.minecraft.ChatFormatting.DARK_PURPLE));
        lines.add(Component.translatable("jei.katanacraft.kind." + kindKey(b)));
        if (!b.cold()) lines.add(Component.translatable("jei.katanacraft.heat", b.forgeMin(), b.idealMin(), b.idealMax()));
        switch (b.kind()) {
            case FORGE -> { if (b.hits() > 0) lines.add(Component.translatable("jei.katanacraft.hits", b.hits())); }
            case SMELT -> lines.add(Component.translatable("jei.katanacraft.smelt_time", b.workTicks() / 20));
            case FOLD -> lines.add(Component.translatable("jei.katanacraft.fold_hint"));
            default -> { }
        }
        if (b.quench()) lines.add(Component.translatable("jei.katanacraft.quench_hint"));
        if (!b.basic()) lines.add(Component.translatable("jei.katanacraft.treasure"));
        int y = 58;
        for (Component c : lines) {
            for (var seq : font.split(c, W)) {
                if (y > H - 9) return;
                g.drawString(font, seq, 0, y, 0xFF404040, false);
                y += 10;
            }
        }
    }

    private static String kindKey(Blueprints.Blueprint b) {
        return switch (b.kind()) {
            case FORGE -> b.hits() == 0 ? "quench_only" : b.quench() ? "forge_quench" : "forge";
            case SMELT -> "smelt";
            case FOLD -> "fold";
            case CLAY -> "clay";
            case GRIND -> "grind";
        };
    }
}
