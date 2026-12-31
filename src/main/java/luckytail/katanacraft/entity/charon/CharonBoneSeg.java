package luckytail.katanacraft.entity.charon;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * 大きな骨（CharonGiantBone）の当たり判定のひとかけら。見えない箱で、上に乗れる・ぶつかる。
 * 骨にそって並べて、斜めの骨を階段のような当たり判定にする。親がいなくなると消える。
 */
public class CharonBoneSeg extends Entity {
    private int parentId = -1;
    private int lonely;

    public CharonBoneSeg(EntityType<? extends CharonBoneSeg> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void setParent(CharonGiantBone p) {
        parentId = p.getId();
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(0, 0, 0);
        if (!level().isClientSide) {
            if (!(level().getEntity(parentId) instanceof CharonGiantBone)) {
                if (++lonely > 5) discard();
            } else lonely = 0;
        }
    }

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isNoGravity() {
        return true;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {
        discard();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {
    }
}
