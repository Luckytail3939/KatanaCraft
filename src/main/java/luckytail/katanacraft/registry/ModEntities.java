package luckytail.katanacraft.registry;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.SlashWaveEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, Katanacraft.MODID);

    public static final RegistryObject<EntityType<SlashWaveEntity>> SLASH_WAVE = ENTITIES.register("slash_wave",
            () -> EntityType.Builder.<SlashWaveEntity>of(SlashWaveEntity::new, MobCategory.MISC)
                    .sized(3.0F, 1.2F)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .fireImmune()
                    .build("slash_wave"));

    /** エイ（海の底を泳ぐ。鮫皮を落とす） */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.stingray.StingrayEntity>> STINGRAY = ENTITIES.register("stingray",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.stingray.StingrayEntity>of(luckytail.katanacraft.entity.stingray.StingrayEntity::new, MobCategory.WATER_CREATURE)
                    .sized(1.4F, 0.35F)
                    .clientTrackingRange(8)
                    .build("stingray"));

    /** 雷獣（体長 5m ほど。浮いている） */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.raiju.RaijuEntity>> RAIJU = ENTITIES.register("raiju",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.raiju.RaijuEntity>of(luckytail.katanacraft.entity.raiju.RaijuEntity::new, MobCategory.MONSTER)
                    .sized(3.0F, 4.2F)
                    .clientTrackingRange(10)
                    .build("raiju"));

    /** 雷獣の紫の落雷 */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.raiju.RaijuBoltEntity>> RAIJU_BOLT = ENTITIES.register("raiju_bolt",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.raiju.RaijuBoltEntity>of(luckytail.katanacraft.entity.raiju.RaijuBoltEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .clientTrackingRange(16)
                    .updateInterval(20)
                    .fireImmune()
                    .build("raiju_bolt"));

    /** 雷獣が磁力で飛ばす磁鉄鉱の欠片 */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.raiju.RaijuShardEntity>> RAIJU_SHARD = ENTITIES.register("raiju_shard",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.raiju.RaijuShardEntity>of(luckytail.katanacraft.entity.raiju.RaijuShardEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("raiju_shard"));

    /** 雷でできた雷獣の幻影（実体が無い） */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.raiju.RaijuPhantomEntity>> RAIJU_PHANTOM = ENTITIES.register("raiju_phantom",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.raiju.RaijuPhantomEntity>of(luckytail.katanacraft.entity.raiju.RaijuPhantomEntity::new, MobCategory.MISC)
                    .sized(3.0F, 4.2F)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .fireImmune()
                    .build("raiju_phantom"));

    /** はがれ落ちた雷獣の鎧（見た目だけ） */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.raiju.RaijuArmorPieceEntity>> RAIJU_ARMOR_PIECE = ENTITIES.register("raiju_armor_piece",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.raiju.RaijuArmorPieceEntity>of(luckytail.katanacraft.entity.raiju.RaijuArmorPieceEntity::new, MobCategory.MISC)
                    .sized(0.9F, 0.5F)
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .fireImmune()
                    .build("raiju_armor_piece"));
}
