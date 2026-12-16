package luckytail.katanacraft.enchant;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.combat.AttackHelper;
import luckytail.katanacraft.combat.CombatManager;
import luckytail.katanacraft.combat.CombatState;
import luckytail.katanacraft.item.KatanaItem;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 矢返し: ガード中（または弾きの瞬間）に正面から飛び道具が当たると、撃った相手へ向けて跳ね返す。
 * 矢・トライデント・雪玉なども、ガストの火の玉・ブレイズの火の玉・ウィザーの頭蓋骨のような「進み続ける弾」も返す。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class DeflectionEvents {
    private DeflectionEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onImpact(ProjectileImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit) || !(hit.getEntity() instanceof ServerPlayer p)) return;
        if (tryDeflect(p, event.getProjectile())) event.setCanceled(true);
    }

    /**
     * 跳ね返せるなら跳ね返して true。ProjectileImpactEvent を通らない弾（光波・斬撃波のように、自分で当たりを調べる物）は、
     * 当てる前にこれを呼ぶ。
     */
    public static boolean tryDeflect(ServerPlayer p, Projectile proj) {
        if (proj.level().isClientSide || proj.getOwner() == p) return false;
        if (!KatanaItem.isHoldingKatana(p) || KatanaEnchants.level(KatanaEnchants.DEFLECTION, p.getMainHandItem()) <= 0) return false;
        CombatState s = CombatManager.get(p);
        if (!s.isGuarding() && s.parryTicks <= 0) return false;
        // 正面（前方180度）から来た物だけ
        Vec3 look = AttackHelper.flatLook(p);
        Vec3 v = proj.getDeltaMovement();
        Vec3 from = new Vec3(-v.x, 0, -v.z);
        if (from.lengthSqr() > 1.0E-6 && from.normalize().dot(look) <= 0.0) return false;

        // 弾きの瞬間に受けたなら、ふつうの弾きとしても数える（弾きの積み上げ・奥義ゲージ・体幹の回復）。
        // 跳ね返すと弾は当たらないので、ここで数えないと弾きが成立しない
        if (s.parryTicks > 0) {
            net.minecraft.world.entity.LivingEntity owner = proj.getOwner() instanceof net.minecraft.world.entity.LivingEntity le ? le : null;
            CombatManager.tryParry(p, p.damageSources().mobProjectile(proj, owner));
        }
        deflect(p, proj);
        if (proj instanceof luckytail.katanacraft.entity.SlashWaveEntity w) w.onDeflected();
        return true;
    }

    private static void deflect(ServerPlayer p, Projectile proj) {
        Entity shooter = proj.getOwner();
        Vec3 here = proj.position();
        double speed = Math.max(0.8, proj.getDeltaMovement().length()) * 1.25;
        Vec3 dir;
        if (shooter != null && shooter.isAlive() && shooter.level() == p.level()) {
            Vec3 aim = shooter.position().add(0, shooter.getBbHeight() * 0.55, 0);
            dir = aim.subtract(here).normalize();
        } else {
            dir = p.getLookAngle();
        }
        proj.setOwner(p);
        // 少し前へ出して、自分に当たり直さないように
        proj.setPos(here.x + dir.x * 0.6, here.y + dir.y * 0.6, here.z + dir.z * 0.6);
        if (proj instanceof AbstractHurtingProjectile f) {
            // 火の玉は「進む力」で加速し続けるので、そちらも向け直す
            f.xPower = dir.x * 0.1;
            f.yPower = dir.y * 0.1;
            f.zPower = dir.z * 0.1;
            proj.setDeltaMovement(dir.scale(Math.max(speed, 0.6)));
        } else {
            proj.setDeltaMovement(dir.scale(speed));
            if (proj instanceof AbstractArrow a) a.setCritArrow(true);
        }
        double h = dir.horizontalDistance();
        proj.setYRot((float) (Math.atan2(dir.x, dir.z) * (180F / Math.PI)));
        proj.setXRot((float) (Math.atan2(dir.y, h) * (180F / Math.PI)));
        proj.yRotO = proj.getYRot();
        proj.xRotO = proj.getXRot();
        proj.hurtMarked = true;

        AttackHelper.sound(p, SoundEvents.ANVIL_LAND, 0.4F, 2.0F);
        AttackHelper.sound(p, SoundEvents.TRIDENT_RETURN, 0.8F, 1.6F);
        Vec3 look = AttackHelper.flatLook(p);
        p.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK,
                p.getX() + look.x * 0.9, p.getEyeY() - 0.3, p.getZ() + look.z * 0.9, 14, 0.15, 0.15, 0.15, 0.4);
        p.serverLevel().sendParticles(ParticleTypes.FLASH, here.x, here.y, here.z, 1, 0, 0, 0, 0);
    }
}
