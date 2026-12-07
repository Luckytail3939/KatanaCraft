package luckytail.katanacraft.registry;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.block.MagnetCoreBlockEntity;
import luckytail.katanacraft.block.UsuBlockEntity;
import luckytail.katanacraft.forge.MizubuneBlockEntity;
import luckytail.katanacraft.forge.TogiDaiBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, Katanacraft.MODID);

    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<MizubuneBlockEntity>> MIZUBUNE = BLOCK_ENTITIES.register("mizubune",
            () -> BlockEntityType.Builder.of(MizubuneBlockEntity::new, ModBlocks.MIZUBUNE.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<MagnetCoreBlockEntity>> MAGNET_CORE = BLOCK_ENTITIES.register("magnet_core",
            () -> BlockEntityType.Builder.of(MagnetCoreBlockEntity::new, ModBlocks.MAGNET_CORE.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<TogiDaiBlockEntity>> TOGISHI_DAI = BLOCK_ENTITIES.register("togishi_dai",
            () -> BlockEntityType.Builder.of(TogiDaiBlockEntity::new, ModBlocks.TOGISHI_DAI.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<UsuBlockEntity>> USU = BLOCK_ENTITIES.register("usu",
            () -> BlockEntityType.Builder.of(UsuBlockEntity::new, ModBlocks.USU.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<luckytail.katanacraft.soul.WazaDaiBlockEntity>> WAZA_DAI = BLOCK_ENTITIES.register("waza_dai",
            () -> BlockEntityType.Builder.of(luckytail.katanacraft.soul.WazaDaiBlockEntity::new, ModBlocks.WAZA_DAI.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<luckytail.katanacraft.entity.raiju.RaijuAltarBlockEntity>> RAIJU_ALTAR = BLOCK_ENTITIES.register("raiju_altar",
            () -> BlockEntityType.Builder.of(luckytail.katanacraft.entity.raiju.RaijuAltarBlockEntity::new, ModBlocks.RAIJU_ALTAR.get()).build(null));
}
