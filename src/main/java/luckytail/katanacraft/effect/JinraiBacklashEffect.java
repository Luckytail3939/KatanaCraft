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
 * 雷の反動（紫電・迅雷降臨の後）。
 * 最大体力が (強さ+1) ハートぶん減る。牛乳では消えない。
 */
public class JinraiBacklashEffect extends MobEffect {
    public static final String MODIFIER_ID = "4c0f2e7b-7d55-4b8e-a0b1-6a3d9e2f5c18";

    public JinraiBacklashEffect() {
        super(MobEffectCategory.HARMFUL, 0x6F7F72);
        addAttributeModifier(Attributes.MAX_HEALTH, MODIFIER_ID, -2.0D, AttributeModifier.Operation.ADDITION);
    }

    @Override
    public void addAttributeModifiers(LivingEntity entity, AttributeMap map, int amplifier) {
        super.addAttributeModifiers(entity, map, amplifier);
        if (entity.getHealth() > entity.getMaxHealth()) entity.setHealth(entity.getMaxHealth());
    }

    /** 牛乳などでは治らない */
    @Override
    public List<ItemStack> getCurativeItems() {
        return new ArrayList<>();
    }
}
