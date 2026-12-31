package luckytail.katanacraft.effect;

import luckytail.katanacraft.entity.hydra.HydraEntity;
import luckytail.katanacraft.registry.ModEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * 蛇毒（じゃどく）: 鎖蛇の毒。毎秒、段階の分だけ防御を無視したダメージ。当たるたびに段階が上がる（IV まで）。
 * ふつうの毒と違って、体力1で止まらない。ヒュドラには効かない。
 */
public class SnakeVenomEffect extends MobEffect {
    public static final int MAX = 4, TIME = 120;

    public SnakeVenomEffect() {
        super(MobEffectCategory.HARMFUL, 0x8B3FC4);
    }

    /** 毒を重ねる */
    public static void apply(Player by, LivingEntity e, int stages) {
        if (e instanceof HydraEntity || !e.isAlive()) return;
        MobEffectInstance now = e.getEffect(ModEffects.SNAKE_VENOM.get());
        int amp = Math.min(MAX, (now == null ? 0 : now.getAmplifier() + 1) + stages) - 1;
        e.addEffect(new MobEffectInstance(ModEffects.SNAKE_VENOM.get(), TIME, amp), by);
    }

    @Override
    public void applyEffectTick(LivingEntity e, int amplifier) {
        if (!(e.level() instanceof ServerLevel sl) || e instanceof HydraEntity) return;
        int keep = e.invulnerableTime;
        e.invulnerableTime = 0;     // ほかの攻撃の無敵時間に邪魔されず、こちらも邪魔しない
        e.hurt(e.damageSources().magic(), amplifier + 1F);
        e.invulnerableTime = keep;
        sl.sendParticles(ParticleTypes.WITCH, e.getX(), e.getY(0.6), e.getZ(), 3 + amplifier * 2, e.getBbWidth() * 0.3, e.getBbHeight() * 0.25, e.getBbWidth() * 0.3, 0);
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return duration % 20 == 0;
    }
}
