package luckytail.katanacraft.entity.spirit;

import luckytail.katanacraft.effect.Deathblight;
import luckytail.katanacraft.registry.ModEntities;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/** 子蜘蛛の糸: 防御を無視するダメージ（スリップではない）と、少しの鈍足 */
public class SpiritWebShot extends ThrowableItemProjectile {
    private float damage = 1.0F;

    public SpiritWebShot(EntityType<? extends SpiritWebShot> type, Level level) {
        super(type, level);
    }

    public SpiritWebShot(Level level, SpiritSpiderling shooter) {
        super(ModEntities.SPIRIT_WEB.get(), shooter, level);
        this.damage = shooter.attack() * 0.9F;
        setPos(shooter.getX(), shooter.getY(0.5), shooter.getZ());
    }

    @Override
    protected Item getDefaultItem() {
        return Items.COBWEB;
    }

    @Override
    protected float getGravity() {
        return 0.02F;
    }

    @Override
    protected boolean canHitEntity(Entity e) {
        Entity o = getOwner();
        if (o != null && (o == e || o.isAlliedTo(e))) return false;
        return super.canHitEntity(e);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (!(hit.getEntity() instanceof LivingEntity t)) return;
        Entity o = getOwner();
        LivingEntity master = o instanceof SpiritSpiderling s ? s.getOwner() : null;
        t.invulnerableTime = 0;
        t.hurt(Deathblight.web(level(), this, master != null ? master : o), damage);
        t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1, false, true));
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.COBWEB)), getX(), getY(), getZ(), 8, 0.1, 0.1, 0.1, 0.05);
            sl.sendParticles(ParticleTypes.SOUL, getX(), getY(), getZ(), 2, 0.1, 0.1, 0.1, 0.02);
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.WOOL_BREAK, net.minecraft.sounds.SoundSource.NEUTRAL, 0.6F, 1.6F);
            discard();
        }
    }
}
