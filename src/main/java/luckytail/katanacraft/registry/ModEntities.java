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

    /** 黄泉の子蜘蛛（冥糸・黄泉蜘蛛で呼ぶ霊） */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.spirit.SpiritSpiderling>> SPIRIT_SPIDERLING = ENTITIES.register("spirit_spiderling",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.spirit.SpiritSpiderling>of(luckytail.katanacraft.entity.spirit.SpiritSpiderling::new, MobCategory.MISC)
                    .sized(0.6F, 0.35F)
                    .clientTrackingRange(8)
                    .fireImmune()
                    .build("spirit_spiderling"));

    /** 子蜘蛛の糸 */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.spirit.SpiritWebShot>> SPIRIT_WEB = ENTITIES.register("spirit_web",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.spirit.SpiritWebShot>of(luckytail.katanacraft.entity.spirit.SpiritWebShot::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F)
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build("spirit_web"));

    /** アラクネ（冥界の門の門番） */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.arachne.ArachneEntity>> ARACHNE = ENTITIES.register("arachne",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.arachne.ArachneEntity>of(luckytail.katanacraft.entity.arachne.ArachneEntity::new, MobCategory.MONSTER)
                    .sized(2.6F, 3.4F)
                    .fireImmune()
                    .clientTrackingRange(12)
                    .updateInterval(1)
                    .build("arachne"));

    /** アラクネの糸 */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.arachne.ArachneStrand>> ARACHNE_STRAND = ENTITIES.register("arachne_strand",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.arachne.ArachneStrand>of(luckytail.katanacraft.entity.arachne.ArachneStrand::new, MobCategory.MISC)
                    .sized(0.2F, 0.2F)
                    .clientTrackingRange(10)
                    .updateInterval(40)
                    .noSummon()
                    .build("arachne_strand"));

    /** アラクネの毒液 */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.arachne.ArachneVenom>> ARACHNE_VENOM = ENTITIES.register("arachne_venom",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.arachne.ArachneVenom>of(luckytail.katanacraft.entity.arachne.ArachneVenom::new, MobCategory.MISC)
                    .sized(0.4F, 0.4F)
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build("arachne_venom"));
    /** フレースヴェルグ（冥界第一層の大穴の巣穴に棲む、屍を喰らう巨鳥。翼を広げると6ブロックほど） */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity>> HRAESVELGR = ENTITIES.register("hraesvelgr",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity>of(luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity::new, MobCategory.MONSTER)
                    .sized(2.6F, 2.4F)
                    .clientTrackingRange(12)
                    .updateInterval(1)
                    .build("hraesvelgr"));

    /** 投げた鍵縄の鉤 */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.hraesvelgr.KaginawaHook>> KAGINAWA_HOOK = ENTITIES.register("kaginawa_hook",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.hraesvelgr.KaginawaHook>of(luckytail.katanacraft.entity.hraesvelgr.KaginawaHook::new, MobCategory.MISC)
                    .sized(0.4F, 0.4F)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("kaginawa_hook"));

    /** ヒュドラ（冥界第一層の湖の門番） */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.hydra.HydraEntity>> HYDRA = ENTITIES.register("hydra",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.hydra.HydraEntity>of(luckytail.katanacraft.entity.hydra.HydraEntity::new, MobCategory.MONSTER)
                    .sized(10.5F, 5.0F)
                    .clientTrackingRange(16)
                    .updateInterval(1)
                    .fireImmune()
                    .build("hydra"));

    /** ヒュドラが吐く毒の塊 */
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.hydra.HydraVenomBall>> HYDRA_VENOM = ENTITIES.register("hydra_venom",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.hydra.HydraVenomBall>of(luckytail.katanacraft.entity.hydra.HydraVenomBall::new, MobCategory.MISC)
                    .sized(0.9F, 0.9F)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("hydra_venom"));

    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.hydra.HydraGeyser>> HYDRA_GEYSER = ENTITIES.register("hydra_geyser",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.hydra.HydraGeyser>of(luckytail.katanacraft.entity.hydra.HydraGeyser::new, MobCategory.MISC)
                    .sized(4.5F, 2.4F)
                    .clientTrackingRange(10)
                    .updateInterval(10)
                    .build("hydra_geyser"));

    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.hydra.HydraWave>> HYDRA_WAVE = ENTITIES.register("hydra_wave",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.hydra.HydraWave>of(luckytail.katanacraft.entity.hydra.HydraWave::new, MobCategory.MISC)
                    .sized(4.0F, 7.0F)
                    .clientTrackingRange(12)
                    .updateInterval(2)
                    .build("hydra_wave"));

    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.hydra.HydraTornado>> HYDRA_TORNADO = ENTITIES.register("hydra_tornado",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.hydra.HydraTornado>of(luckytail.katanacraft.entity.hydra.HydraTornado::new, MobCategory.MISC)
                    .sized(3.0F, 8.0F)
                    .clientTrackingRange(12)
                    .updateInterval(2)
                    .build("hydra_tornado"));

    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.hydra.HydraMortar>> HYDRA_MORTAR = ENTITIES.register("hydra_mortar",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.hydra.HydraMortar>of(luckytail.katanacraft.entity.hydra.HydraMortar::new, MobCategory.MISC)
                    .sized(0.8F, 0.8F)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("hydra_mortar"));

    // ---- 冥界第二層: カロン ----
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.charon.CharonEntity>> CHARON = ENTITIES.register("charon",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.charon.CharonEntity>of(luckytail.katanacraft.entity.charon.CharonEntity::new, MobCategory.MONSTER)
                    .sized(1.4F, 3.2F).clientTrackingRange(16).updateInterval(1).fireImmune().build("charon"));
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.charon.CharonSkull>> CHARON_SKULL = ENTITIES.register("charon_skull",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.charon.CharonSkull>of(luckytail.katanacraft.entity.charon.CharonSkull::new, MobCategory.MISC)
                    .sized(0.6F, 0.6F).clientTrackingRange(8).updateInterval(1).fireImmune().build("charon_skull"));
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.charon.CharonPrison>> CHARON_PRISON = ENTITIES.register("charon_prison",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.charon.CharonPrison>of(luckytail.katanacraft.entity.charon.CharonPrison::new, MobCategory.MISC)
                    .sized(2.2F, 3.0F).clientTrackingRange(8).updateInterval(1).fireImmune().build("charon_prison"));
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.charon.CharonSpike>> CHARON_SPIKE = ENTITIES.register("charon_spike",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.charon.CharonSpike>of(luckytail.katanacraft.entity.charon.CharonSpike::new, MobCategory.MISC)
                    .sized(1.0F, 2.4F).clientTrackingRange(8).updateInterval(2).fireImmune().build("charon_spike"));
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.charon.CharonTurret>> CHARON_TURRET = ENTITIES.register("charon_turret",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.charon.CharonTurret>of(luckytail.katanacraft.entity.charon.CharonTurret::new, MobCategory.MONSTER)
                    .sized(2.4F, 3.2F).clientTrackingRange(12).updateInterval(1).fireImmune().build("charon_turret"));
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.charon.CharonPalm>> CHARON_PALM = ENTITIES.register("charon_palm",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.charon.CharonPalm>of(luckytail.katanacraft.entity.charon.CharonPalm::new, MobCategory.MISC)
                    .sized(1.2F, 1.2F).clientTrackingRange(10).updateInterval(1).fireImmune().build("charon_palm"));
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.charon.CharonGiantBone>> CHARON_GIANT_BONE = ENTITIES.register("charon_giant_bone",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.charon.CharonGiantBone>of(luckytail.katanacraft.entity.charon.CharonGiantBone::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F).clientTrackingRange(10).updateInterval(1).fireImmune().build("charon_giant_bone"));
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.charon.CharonBoneSeg>> CHARON_BONE_SEG = ENTITIES.register("charon_bone_seg",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.charon.CharonBoneSeg>of(luckytail.katanacraft.entity.charon.CharonBoneSeg::new, MobCategory.MISC)
                    .sized(1.6F, 1.6F).clientTrackingRange(10).updateInterval(1).fireImmune().noSave().build("charon_bone_seg"));
    public static final RegistryObject<EntityType<luckytail.katanacraft.entity.charon.CharonOar>> CHARON_OAR = ENTITIES.register("charon_oar",
            () -> EntityType.Builder.<luckytail.katanacraft.entity.charon.CharonOar>of(luckytail.katanacraft.entity.charon.CharonOar::new, MobCategory.MISC)
                    .sized(0.8F, 0.8F).clientTrackingRange(10).updateInterval(1).fireImmune().build("charon_oar"));
}
