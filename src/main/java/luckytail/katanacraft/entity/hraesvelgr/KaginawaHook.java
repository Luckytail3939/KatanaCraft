package luckytail.katanacraft.entity.hraesvelgr;

import luckytail.katanacraft.registry.ModEntities;
import luckytail.katanacraft.registry.ModItems;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;

/** 投げた鍵縄の鉤。フレースヴェルグに当たると掛かる（運べる鳥なら、投げた人がぶら下がる） */
public class KaginawaHook extends ThrowableItemProjectile {
    private static final int LIFE = 32;

    public KaginawaHook(EntityType<? extends KaginawaHook> type, Level level) {
        super(type, level);
    }

    public KaginawaHook(Level level, LivingEntity owner) {
        super(ModEntities.KAGINAWA_HOOK.get(), owner, level);
    }

    @Override
    protected Item getDefaultItem() {
        return ModItems.KAGINAWA.get();
    }

    @Override
    protected float getGravity() {
        return 0.03F;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && (tickCount > LIFE || getOwner() == null || !getOwner().isAlive())) discard();
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (level().isClientSide) return;
        if (hit.getEntity() instanceof HraesvelgrEntity bird && getOwner() instanceof Player p) {
            playSound(SoundEvents.CHAIN_HIT, 1.2F, 0.8F);
            bird.grab(p);
        }
        discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        if (!level().isClientSide) {
            playSound(SoundEvents.CHAIN_HIT, 0.8F, 1.2F);
            discard();
        }
    }
}
