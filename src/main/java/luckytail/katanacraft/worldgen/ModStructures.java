package luckytail.katanacraft.worldgen;

import luckytail.katanacraft.Katanacraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/** 構造物の種類と部品の種類（中身は data/katanacraft/worldgen/structure, structure_set） */
public final class ModStructures {
    private ModStructures() {}

    public static final DeferredRegister<StructureType<?>> STRUCTURE_TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, Katanacraft.MODID);
    public static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, Katanacraft.MODID);

    public static final RegistryObject<StructureType<RaijuShrineStructure>> RAIJU_SHRINE = STRUCTURE_TYPES.register("raiju_shrine",
            () -> () -> RaijuShrineStructure.CODEC);

    public static final RegistryObject<StructurePieceType> RAIJU_SHRINE_PIECE = PIECES.register("raiju_shrine",
            () -> (StructurePieceType.StructureTemplateType) RaijuShrinePiece::new);

    public static final RegistryObject<StructureType<MeikumoNestStructure>> MEIKUMO_NEST = STRUCTURE_TYPES.register("meikumo_nest",
            () -> () -> MeikumoNestStructure.CODEC);

    public static final RegistryObject<StructurePieceType> MEIKUMO_NEST_PIECE = PIECES.register("meikumo_nest",
            () -> (StructurePieceType.ContextlessType) (tag) -> new MeikumoNestPiece(null, tag));

    public static void register(IEventBus bus) {
        STRUCTURE_TYPES.register(bus);
        PIECES.register(bus);
    }
}
