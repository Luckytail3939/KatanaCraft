package luckytail.katanacraft.entity.spirit;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.registry.ModEntities;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = Katanacraft.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SpiritEvents {
    private SpiritEvents() {}

    @SubscribeEvent
    public static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(ModEntities.SPIRIT_SPIDERLING.get(), SpiritSpiderling.createAttributes().build());
        event.put(ModEntities.ARACHNE.get(), luckytail.katanacraft.entity.arachne.ArachneEntity.createAttributes().build());
    }
}
