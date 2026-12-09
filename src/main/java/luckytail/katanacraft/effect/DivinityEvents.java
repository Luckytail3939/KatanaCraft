package luckytail.katanacraft.effect;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.combat.CombatManager;
import luckytail.katanacraft.combat.CombatState;
import luckytail.katanacraft.registry.ModEffects;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

/** 神格の間はゲージを満タンに保ち、切れたら反動を与える */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class DivinityEvents {
    private DivinityEvents() {}

    public static final int BACKLASH = 20 * 30;
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1F, 0.82F, 0.4F), 0.9F);

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        if (!p.hasEffect(ModEffects.DIVINITY.get())) return;
        CombatState s = CombatManager.get(p);
        if (s.ultGauge < CombatManager.ULT_GAUGE_MAX) {
            s.ultGauge = CombatManager.ULT_GAUGE_MAX;
            s.dirty = true;
        }
        if (p.tickCount % 3 == 0) {
            double a = p.tickCount * 0.35;
            p.serverLevel().sendParticles(GOLD, p.getX() + Math.cos(a) * 0.7, p.getY() + 0.2 + (p.tickCount % 20) * 0.09,
                    p.getZ() + Math.sin(a) * 0.7, 1, 0, 0, 0, 0);
        }
    }

    /** 神格が切れた（時間切れ・奥義を撃った）: 反動 */
    public static void backlash(LivingEntity e) {
        if (e.level().isClientSide) return;
        e.addEffect(new MobEffectInstance(ModEffects.DIVINITY_BACKLASH.get(), BACKLASH, 0, false, true, true));
        e.level().playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.2F, 0.6F);
        if (e instanceof ServerPlayer sp) {
            sp.displayClientMessage(Component.translatable("message.katanacraft.divinity.end").withStyle(ChatFormatting.DARK_PURPLE), true);
        }
    }

    @SubscribeEvent
    public static void onExpired(MobEffectEvent.Expired event) {
        if (event.getEffectInstance() != null && event.getEffectInstance().getEffect() == ModEffects.DIVINITY.get()) backlash(event.getEntity());
    }

    @SubscribeEvent
    public static void onRemoved(MobEffectEvent.Remove event) {
        if (event.getEffect() == ModEffects.DIVINITY.get()) backlash(event.getEntity());
    }
}
