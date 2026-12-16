package luckytail.katanacraft.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 魂蝕（こんしょく）: 冥糸の「死の刃」の傷。最大体力が (強さ+1)×20% 減る。時間がたてば戻る。
 * 牛乳では消えない。アンデッドには効かない（Deathblight で付かないようにしている）。
 */
public class SoulRotEffect extends MobEffect {
    public static final String MODIFIER_ID = "9b7c2f41-3e8d-4a6b-8f15-2d0c6a7e3b52";

    public SoulRotEffect() {
        super(MobEffectCategory.HARMFUL, 0x2A0F35);
        addAttributeModifier(Attributes.MAX_HEALTH, MODIFIER_ID, -0.2D, AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    @Override
    public void addAttributeModifiers(LivingEntity entity, AttributeMap map, int amplifier) {
        super.addAttributeModifiers(entity, map, amplifier);
        if (entity.getHealth() > entity.getMaxHealth()) entity.setHealth(entity.getMaxHealth());
    }

    @Override
    public List<ItemStack> getCurativeItems() {
        return new ArrayList<>();
    }
}
