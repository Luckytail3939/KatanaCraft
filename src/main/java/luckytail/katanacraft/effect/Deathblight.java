package luckytail.katanacraft.effect;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.registry.ModEffects;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/**
 * 冥糸の「死の刃」の状態異常（魂蝕 + 冥毒）。
 *  - 初めて受けたとき: 最大体力を割合で減らす（魂蝕）。時間がたてば戻る
 *  - 魂蝕が残っている間にもう一度受けても、割合では減らない（冥毒のスリップだけが延びる）
 *  - 冥毒: 防御無視の真のダメージ（毒のような状態異常）
 *  - 牛乳などでは消えない。アンデッドには付かない
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class Deathblight {
    private Deathblight() {}

    public static final ResourceKey<DamageType> SOUL_POISON = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "soul_poison"));
    /** 子蜘蛛の糸: 防御を無視する（スリップではない） */
    public static final ResourceKey<DamageType> SPIRIT_WEB = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "spirit_web"));

    public static final int ROT_TICKS = 400;
    public static final int POISON_TICKS = 160;

    public static DamageSource poison(Level level) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(SOUL_POISON));
    }

    public static DamageSource web(Level level, @Nullable Entity direct, @Nullable Entity owner) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(SPIRIT_WEB), direct, owner);
    }

    /** 死の刃の傷を負わせる。true = 新しく最大体力を削った */
    public static boolean apply(LivingEntity target, int poisonAmp) {
        if (target.level().isClientSide || !target.isAlive() || target.getMobType() == MobType.UNDEAD) return false;
        boolean fresh = !target.hasEffect(ModEffects.SOUL_ROT.get());
        if (fresh) target.addEffect(new MobEffectInstance(ModEffects.SOUL_ROT.get(), ROT_TICKS, 0, false, true, true));
        MobEffectInstance cur = target.getEffect(ModEffects.SOUL_POISON.get());
        int amp = Math.max(poisonAmp, cur != null ? cur.getAmplifier() : 0);
        target.addEffect(new MobEffectInstance(ModEffects.SOUL_POISON.get(), POISON_TICKS, amp, false, true, true));
        return fresh;
    }

    /** アンデッドには魂蝕・冥毒が付かない */
    @SubscribeEvent
    public static void onApplicable(MobEffectEvent.Applicable event) {
        var eff = event.getEffectInstance().getEffect();
        if ((eff == ModEffects.SOUL_ROT.get() || eff == ModEffects.SOUL_POISON.get())
                && event.getEntity().getMobType() == MobType.UNDEAD) {
            event.setResult(Event.Result.DENY);
        }
    }
}
