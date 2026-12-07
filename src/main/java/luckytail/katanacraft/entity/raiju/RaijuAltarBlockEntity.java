package luckytail.katanacraft.entity.raiju;

import luckytail.katanacraft.registry.ModBlockEntities;
import luckytail.katanacraft.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/**
 * 雷獣の祭壇の中身。
 *  まだ呼んでいない: サバイバルのプレイヤーが TRIGGER_RANGE 以内に来たら、雷を落として雷獣を呼ぶ
 *  呼んだ後: 雷獣を覚えておき、倒されたら祭壇を SPENT にする（もう呼ばない）
 */
public class RaijuAltarBlockEntity extends BlockEntity {
    public static final double TRIGGER_RANGE = 24.0;
    private UUID raiju;
    private boolean spent;

    public RaijuAltarBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RAIJU_ALTAR.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RaijuAltarBlockEntity be) {
        if (be.spent || level.getGameTime() % 20 != 0 || !(level instanceof ServerLevel sl)) return;
        if (be.raiju != null) return; // 呼んだ雷獣が倒されると、雷獣の方から markSpent が呼ばれる
        if (level.getDifficulty() == Difficulty.PEACEFUL) return;
        Player p = level.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, TRIGGER_RANGE,
                pl -> pl instanceof Player pp && !pp.isCreative() && !pp.isSpectator());
        if (p == null) return;
        be.summon(sl, pos, p);
    }

    private void summon(ServerLevel sl, BlockPos pos, Player p) {
        RaijuEntity r = ModEntities.RAIJU.get().create(sl);
        if (r == null) return;
        double x = pos.getX() + 0.5, y = pos.getY() + 1.0, z = pos.getZ() + 0.5;
        r.moveTo(x, y + 2, z, (float) (Math.atan2(p.getZ() - z, p.getX() - x) * 180 / Math.PI) - 90F, 0);
        r.setPersistenceRequired();
        r.finalizeSpawn(sl, sl.getCurrentDifficultyAt(pos), MobSpawnType.STRUCTURE, null, null);
        r.setTarget(p);
        r.setAltar(pos);
        sl.addFreshEntity(r);
        // 見た目だけの雷（火も付かず、ダメージも無い）
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(sl);
        if (bolt != null) {
            bolt.moveTo(x, y, z);
            bolt.setVisualOnly(true);
            sl.addFreshEntity(bolt);
        }
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y + 2, z, 120, 2, 2, 2, 0.8);
        sl.playSound(null, x, y, z, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 5.0F, 0.6F);
        this.raiju = r.getUUID();
        this.setChanged();
    }

    /** 呼んだ雷獣が倒された */
    public void markSpent() {
        this.spent = true;
        if (level != null) level.setBlock(worldPosition, getBlockState().setValue(RaijuAltarBlock.SPENT, true), 3);
        this.setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (raiju != null) tag.putUUID("Raiju", raiju);
        tag.putBoolean("Spent", spent);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        raiju = tag.hasUUID("Raiju") ? tag.getUUID("Raiju") : null;
        spent = tag.getBoolean("Spent");
    }
}
