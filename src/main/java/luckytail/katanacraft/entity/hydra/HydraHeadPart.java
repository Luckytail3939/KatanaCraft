package luckytail.katanacraft.entity.hydra;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.entity.PartEntity;

/**
 * ヒュドラの首1本の頭の当たり判定（エンダードラゴンの部位と同じしくみ）。
 * ここに当てた攻撃は、その首の体力を削る（HydraEntity.hurtHead）。死んだ首・まだ生えていない首には当たらない。
 */
public class HydraHeadPart extends PartEntity<HydraEntity> {
    public final int slot;
    private final EntityDimensions size = EntityDimensions.scalable(2.6F, 2.2F);

    public HydraHeadPart(HydraEntity parent, int slot) {
        super(parent);
        this.slot = slot;
        refreshDimensions();
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public boolean isPickable() {
        return getParent().headTargetable(slot);
    }

    @Override
    public boolean hurt(DamageSource src, float amount) {
        if (isInvulnerableTo(src) || !getParent().headTargetable(slot)) return false;
        return getParent().hurtHead(slot, src, amount);
    }

    @Override
    public boolean is(Entity e) {
        return this == e || getParent() == e;
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return size;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public ItemStack getPickResult() {
        return getParent().getPickResult();
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        throw new UnsupportedOperationException();
    }
}
