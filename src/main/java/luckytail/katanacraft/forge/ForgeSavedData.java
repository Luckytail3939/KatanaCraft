package luckytail.katanacraft.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * ワールド（ディメンション）ごとの鍛冶場データ。溶鉱炉の座標 → ForgeData。
 * バニラの溶鉱炉には温度などを持たせられないので、ここに別に記録する。
 */
public class ForgeSavedData extends SavedData {
    private static final String NAME = "katanacraft_forges";

    private final Map<BlockPos, ForgeData> forges = new HashMap<>();

    public static ForgeSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(ForgeSavedData::load, ForgeSavedData::new, NAME);
    }

    /** 溶鉱炉の座標のデータ。無ければ作る */
    public ForgeData getOrCreate(BlockPos furnace) {
        ForgeData d = forges.computeIfAbsent(furnace.immutable(), p -> new ForgeData());
        setDirty();
        return d;
    }

    void tickAll(ServerLevel level) {
        if (forges.isEmpty()) return;
        for (BlockPos pos : new ArrayList<>(forges.keySet())) {
            if (!level.isLoaded(pos)) continue;
            ForgeData data = forges.get(pos);
            BlockState state = level.getBlockState(pos);
            if (!ForgeStructure.isFurnace(state)) {
                // 溶鉱炉が無くなった → 中身を落として消す
                Containers.dropContents(level, pos, data.dropsOnBreak());
                forges.remove(pos);
                setDirty();
                continue;
            }
            data.tick(level, pos, state);
        }
        if (level.getGameTime() % 20 == 0) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        forges.forEach((pos, data) -> {
            CompoundTag t = data.save();
            t.put("Pos", NbtUtils.writeBlockPos(pos));
            list.add(t);
        });
        tag.put("Forges", list);
        return tag;
    }

    public static ForgeSavedData load(CompoundTag tag) {
        ForgeSavedData sd = new ForgeSavedData();
        for (Tag t : tag.getList("Forges", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            sd.forges.put(NbtUtils.readBlockPos(c.getCompound("Pos")), ForgeData.load(c));
        }
        return sd;
    }
}
