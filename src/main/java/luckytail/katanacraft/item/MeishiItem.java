package luckytail.katanacraft.item;

import luckytail.katanacraft.combat.AttackHelper;
import luckytail.katanacraft.combat.CombatManager;
import luckytail.katanacraft.combat.InputType;
import luckytail.katanacraft.combat.SoulThread;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.SoulBind;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import org.joml.Vector3f;

import java.util.List;

/**
 * 刀「冥糸」: 冥蜘蛛の糸を鋼に織り込んだ刀。生まれつき「魂縛り」の特性を持つ。
 * 固有技「魂縫い」: 刀を突き出し、切っ先から魂の糸を撃つ。糸は近くの敵へ曲がりながら飛び、
 *   小さい敵は引き寄せ、大きい敵・遠い敵には自分が引っ張られて斬りかかる（SoulThread）。
 * ルーン: 左 → 右 → 左長押し
 * 強化時: 縫い止めた敵をその場に縛りつける（奥義を装備していれば八芒星が1つ灯る）
 */
public class MeishiItem extends KatanaItem {

    private static final List<InputType> ART_SEQUENCE = List.of(
            InputType.LIGHT_TAP, InputType.HEAVY_TAP, InputType.LIGHT_HOLD);

    /** 刀を突き出して糸を撃つ tick */
    public static final int THRUST = 6;

    public MeishiItem(Tier tier, int attackDamageModifier, float attackSpeedModifier, Properties properties) {
        super(tier, attackDamageModifier, attackSpeedModifier, properties);
    }

    @Override
    public List<InputType> getArtSequence() {
        return ART_SEQUENCE;
    }

    @Override
    public int getArtDuration() {
        return 26;
    }

    @Override
    public int getArtDrawTick() {
        return 2;
    }

    @Override
    public int getArtSheatheTick() {
        return 23;
    }

    @Override
    public void artTick(ServerPlayer p, int tick, boolean empowered) {
        switch (tick) {
            case 0 -> {
                AttackHelper.sound(p, SoundEvents.ARMOR_EQUIP_IRON, 0.6F, 2.0F);
                AttackHelper.sound(p, SoundEvents.SPIDER_AMBIENT, 0.6F, 1.6F);
            }
            case 3 -> AttackHelper.particles(p, ParticleTypes.SOUL, 4, 0.3, 0.02);
            case THRUST -> {
                // 刀を突き出す: 少し踏み込み、切っ先から糸を撃つ
                AttackHelper.lunge(p, 0.35, 0.0);
                p.swing(InteractionHand.MAIN_HAND, true);
                SoulThread.shoot(p, empowered);
            }
            case 22 -> AttackHelper.sound(p, SoundEvents.ARMOR_EQUIP_IRON, 0.8F, 1.8F); // 納刀
            default -> {
            }
        }
    }

    @SuppressWarnings("unused")
    private static boolean alive(Entity e) {
        return e.isAlive();
    }
}
