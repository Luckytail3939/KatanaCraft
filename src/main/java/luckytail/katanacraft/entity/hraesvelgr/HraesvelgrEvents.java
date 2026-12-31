package luckytail.katanacraft.entity.hraesvelgr;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.registry.ModEntities;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 冥界の生き物（フレースヴェルグ・ヒュドラ）の能力値の登録 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class HraesvelgrEvents {
    private HraesvelgrEvents() {}

    @SubscribeEvent
    public static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(ModEntities.HRAESVELGR.get(), HraesvelgrEntity.createAttributes().build());
        event.put(ModEntities.HYDRA.get(), luckytail.katanacraft.entity.hydra.HydraEntity.createAttributes().build());
        event.put(ModEntities.CHARON.get(), luckytail.katanacraft.entity.charon.CharonEntity.createAttributes().build());
        event.put(ModEntities.CHARON_TURRET.get(), luckytail.katanacraft.entity.charon.CharonTurret.createAttributes().build());
    }
}
