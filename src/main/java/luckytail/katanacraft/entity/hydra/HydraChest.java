package luckytail.katanacraft.entity.hydra;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.meikai.MeikaiLake;
import luckytail.katanacraft.meikai.MeikaiTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;

import javax.annotation.Nullable;
import java.util.List;

/**
 * ヒュドラを倒すと、沈んだ所の近くの、固い地面の上に宝箱が残る（中身は loot_tables/chests/hydra.json）。
 * 湖の底に開く穴（水が渦を巻いて落ちる所）は避ける。水の中なら水没した宝箱になり、水が抜けるとそのまま残る。
 */
public final class HydraChest {
    private HydraChest() {}

    private static final ResourceLocation LOOT = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "chests/hydra");

    public static void place(ServerLevel sl, HydraEntity h) {
        BlockPos at = find(sl, h);
        if (at == null) {
            Katanacraft.LOGGER.warn("[KatanaCraft] No place for the hydra chest near {}", h.blockPosition());
            return;
        }
        boolean wet = sl.getFluidState(at).getType() == Fluids.WATER;
        Direction face = Direction.from2DDataValue(sl.random.nextInt(4));
        sl.setBlock(at, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, face).setValue(ChestBlock.WATERLOGGED, wet), 3);
        if (sl.getBlockEntity(at) instanceof RandomizableContainerBlockEntity c) c.setLootTable(LOOT, sl.random.nextLong());
        // 目印の、魂のランタン
        for (Direction d : new Direction[] {face.getClockWise(), face.getCounterClockWise()}) {
            BlockPos q = at.relative(d);
            if (open(sl, q) && sl.getBlockState(q.below()).isFaceSturdy(sl, q.below(), Direction.UP)) {
                sl.setBlock(q, Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.WATERLOGGED, sl.getFluidState(q).getType() == Fluids.WATER), 3);
            }
        }
        sl.playSound(null, at, SoundEvents.ENDER_CHEST_OPEN, SoundSource.BLOCKS, 3F, 0.6F);
        Component msg = Component.translatable("message.katanacraft.hydra_chest", at.getX(), at.getY(), at.getZ());
        for (ServerPlayer p : sl.players()) if (p.distanceToSqr(h) < 400 * 400) p.displayClientMessage(msg, false);
    }

    private static boolean open(ServerLevel sl, BlockPos p) {
        BlockState st = sl.getBlockState(p);
        return st.isAir() || st.is(Blocks.WATER) || st.canBeReplaced() && !st.is(Blocks.LAVA);
    }

    /** 近い所から外へ探す */
    @Nullable
    private static BlockPos find(ServerLevel sl, HydraEntity h) {
        List<MeikaiLake.Hole> holes = sl.dimension() == MeikaiTravel.MEIKAI ? MeikaiLake.holes(sl) : List.of();
        int top = (int) Math.ceil(h.surfaceY) + 6;
        for (int r = 5; r <= 40; r += 3) {
            int n = 8 + r;
            double a0 = sl.random.nextDouble() * Math.PI * 2;
            for (int i = 0; i < n; i++) {
                double a = a0 + Math.PI * 2 * i / n;
                int x = (int) Math.floor(h.getX() + Math.cos(a) * r), z = (int) Math.floor(h.getZ() + Math.sin(a) * r);
                boolean hole = false;
                for (MeikaiLake.Hole o : holes) if (Math.hypot(o.x() - x, o.z() - z) < o.r() + 5) hole = true;
                if (hole || !sl.isLoaded(new BlockPos(x, top, z))) continue;
                BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
                for (int y = top; y > Math.max(sl.getMinBuildHeight() + 1, top - 90); y--) {
                    m.set(x, y, z);
                    if (open(sl, m)) continue;
                    // 最初に当たった固い所。上に 2 マス空いていれば、そこに置く
                    if (sl.getBlockState(m).isFaceSturdy(sl, m, Direction.UP) && open(sl, m.above()) && open(sl, m.above(2))) return m.above().immutable();
                    break;
                }
            }
        }
        return null;
    }
}
