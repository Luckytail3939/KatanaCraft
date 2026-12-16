package luckytail.katanacraft.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 冥毒（めいどく）: 毎秒、防御・エンチャント・耐性を無視する魂のダメージ（毒のようなスリップ）。
 * 毒と違って体力1で止まらない。牛乳では消えない。アンデッドには効かない。
 */
public class SoulPoisonEffect extends MobEffect {
    public SoulPoisonEffect() {
        super(MobEffectCategory.HARMFUL, 0x4B1F5E);
    }

    @Override
    public void applyEffectTick(LivingEntity e, int amplifier) {
        if (e.level().isClientSide || e.getMobType() == MobType.UNDEAD) return;
        float dmg = 1.0F + 0.015F * e.getMaxHealth() * (amplifier + 1);
        e.invulnerableTime = 0;
        e.hurt(Deathblight.poison(e.level()), dmg);
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return duration % 20 == 0;
    }

    @Override
    public List<ItemStack> getCurativeItems() {
        return new ArrayList<>();
    }
}
