package luckytail.katanacraft.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 神格（神格剤を打った状態）。命を燃やす: BURN_EVERY tick ごとに体力が 1 ずつ削れる（防御・無敵時間に関係なく）。
 * 体力が尽きれば死ぬ。牛乳では消えない。
 */
public class DivinityEffect extends MobEffect {
    public static final int BURN_EVERY = 50;

    public DivinityEffect() {
        super(MobEffectCategory.BENEFICIAL, 0xFFD36B);
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return duration % BURN_EVERY == 0;
    }

    @Override
    public void applyEffectTick(LivingEntity e, int amplifier) {
        if (e.level().isClientSide || !e.isAlive()) return;
        if (e instanceof net.minecraft.world.entity.player.Player p && p.getAbilities().invulnerable) return;
        if (e.getHealth() > 1.0F) {
            e.setHealth(e.getHealth() - 1.0F);
        } else {
            e.hurt(e.damageSources().magic(), Float.MAX_VALUE); // 命が尽きる
        }
    }

    @Override
    public List<ItemStack> getCurativeItems() {
        return new ArrayList<>();
    }
}
