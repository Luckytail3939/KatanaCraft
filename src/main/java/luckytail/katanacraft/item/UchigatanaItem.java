package luckytail.katanacraft.item;

import luckytail.katanacraft.combat.AttackHelper;
import luckytail.katanacraft.combat.InputType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Tier;

import java.util.List;

/**
 * 打刀（紫電の素材を使わずに鍛えた刀）。
 * 固有技「一閃」: 後ろへ跳び、踏み込みざまに前方を広く斬り払う。
 * ルーン: 右 → 左 → 左
 * 強化時: 範囲と威力が上がる
 */
public class UchigatanaItem extends KatanaItem {

    private static final List<InputType> ART_SEQUENCE = List.of(
            InputType.HEAVY_TAP, InputType.LIGHT_TAP, InputType.LIGHT_TAP);

    public UchigatanaItem(Tier tier, int attackDamageModifier, float attackSpeedModifier, Properties properties) {
        super(tier, attackDamageModifier, attackSpeedModifier, properties);
    }

    @Override
    public List<InputType> getArtSequence() {
        return ART_SEQUENCE;
    }

    @Override
    public void artTick(ServerPlayer p, int tick, boolean empowered) {
        switch (tick) {
            case 0 -> {
                AttackHelper.lunge(p, -1.0, 0.28);
                AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_NODAMAGE, 1.0F, 0.6F);
                AttackHelper.particles(p, ParticleTypes.CLOUD, 6, 0.3, 0.02);
            }
            case 5 -> AttackHelper.lunge(p, 1.6, 0.05); // 踏み込み
            case 7 -> {
                AttackHelper.slash(p, empowered ? 5.0 : 4.0, empowered ? 240 : 200, empowered ? 3.4F : 2.6F, 0.8F);
                p.swing(InteractionHand.MAIN_HAND, true);
                AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.6F);
                AttackHelper.sweepFx(p, empowered ? 2.0 : 1.6, empowered ? 5 : 3);
                if (empowered) AttackHelper.sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 0.6F);
            }
            case 18 -> AttackHelper.sound(p, SoundEvents.ARMOR_EQUIP_IRON, 0.8F, 1.8F); // 納刀
            default -> {
            }
        }
    }
}
