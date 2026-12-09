package luckytail.katanacraft.item;

import luckytail.katanacraft.combat.AttackHelper;
import luckytail.katanacraft.combat.CombatManager;
import luckytail.katanacraft.combat.InputType;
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
 * 固有技「魂縫い」: 刀の先から魂の糸を放ち、当たった敵の魂を縫い止めて引き寄せる。
 * ルーン: 左 → 右 → 左
 * 強化時: 糸が太く長くなり、敵をその場に縛りつける（奥義を装備していれば八芒星が1つ灯る）
 */
public class MeishiItem extends KatanaItem {

    private static final List<InputType> ART_SEQUENCE = List.of(
            InputType.LIGHT_TAP, InputType.HEAVY_TAP, InputType.LIGHT_TAP);

    private static final DustParticleOptions THREAD = new DustParticleOptions(new Vector3f(0.86F, 0.8F, 1F), 0.7F);
    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.6F, 0.25F, 0.95F), 1.0F);

    public MeishiItem(Tier tier, int attackDamageModifier, float attackSpeedModifier, Properties properties) {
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
                AttackHelper.lunge(p, -0.6, 0.2);
                AttackHelper.sound(p, SoundEvents.SPIDER_AMBIENT, 0.6F, 1.6F);
            }
            case 5 -> throwThread(p, empowered);
            case 18 -> AttackHelper.sound(p, SoundEvents.ARMOR_EQUIP_IRON, 0.8F, 1.8F); // 納刀
            default -> {
            }
        }
    }

    private static void throwThread(ServerPlayer p, boolean empowered) {
        ServerLevel sl = p.serverLevel();
        double range = empowered ? 18 : 12;
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(range));
        AABB box = p.getBoundingBox().expandTowards(p.getLookAngle().scale(range)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, eye, end, box,
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e != p, range * range);
        Vec3 to = hit != null ? hit.getLocation() : end;
        p.swing(InteractionHand.MAIN_HAND, true);
        AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 1.5F);
        AttackHelper.sound(p, SoundEvents.WOOL_BREAK, 1.2F, 0.6F);
        // 糸
        Vec3 d = to.subtract(eye);
        int n = (int) (d.length() * 4);
        for (int i = 1; i <= n; i++) {
            Vec3 q = eye.add(d.scale(i / (double) n)).add(0, -0.25, 0);
            sl.sendParticles(i % 3 == 0 ? VIOLET : THREAD, q.x, q.y, q.z, 1, 0.02, 0.02, 0.02, 0);
        }
        if (hit == null || !(hit.getEntity() instanceof LivingEntity t)) return;
        float base = (float) p.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float dmg = base * (empowered ? 1.6F : 1.0F) * KatanaStats.sharpnessMultiplier(p.getMainHandItem());
        t.hurt(p.damageSources().playerAttack(p), dmg);
        SoulBind.strike(p, t, empowered ? 2F : 1F);
        // 引き寄せる・縛る
        Vec3 pull = p.position().subtract(t.position());
        if (empowered) {
            t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 6, false, true));
            t.setDeltaMovement(Vec3.ZERO);
        } else {
            Vec3 v = pull.normalize().scale(Math.min(1.1, pull.length() * 0.12));
            t.setDeltaMovement(v.x, 0.25, v.z);
            t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, false, true));
        }
        t.hurtMarked = true;
        sl.sendParticles(ParticleTypes.SOUL, t.getX(), t.getY(0.6), t.getZ(), 10, 0.3, 0.4, 0.3, 0.03);
        AttackHelper.sound(p, SoundEvents.SOUL_ESCAPE, 1.2F, 0.7F);
        if (empowered) {
            ItemStack stack = p.getMainHandItem();
            if (KatanaSoul.hasUlt(stack) && KatanaSoul.stars(stack) < KatanaSoul.MAX_STARS) {
                KatanaSoul.setStars(stack, KatanaSoul.stars(stack) + 1);
                CombatManager.get(p).dirty = true;
                AttackHelper.sound(p, SoundEvents.BELL_RESONATE, 0.8F, 1.6F + KatanaSoul.stars(stack) * 0.05F);
            }
        }
    }

    @SuppressWarnings("unused")
    private static boolean alive(Entity e) {
        return e.isAlive();
    }
}
