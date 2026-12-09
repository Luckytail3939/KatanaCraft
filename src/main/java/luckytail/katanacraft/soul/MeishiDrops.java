package luckytail.katanacraft.soul;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.registry.ModItems;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 冥蜘蛛の糸の入手（仮）: プレイヤーが倒した洞窟グモが、まれに落とす（5%、ドロップ増加1つにつき+2%）。
 * のちに追加する蜘蛛の主（ボス）から確実に手に入るようにする予定。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MeishiDrops {
    private MeishiDrops() {}

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        if (event.getEntity().getType() != EntityType.CAVE_SPIDER) return;
        if (!(event.getSource().getEntity() instanceof Player)) return;
        float chance = 0.05F + 0.02F * event.getLootingLevel();
        if (event.getEntity().getRandom().nextFloat() >= chance) return;
        var e = event.getEntity();
        event.getDrops().add(new ItemEntity(e.level(), e.getX(), e.getY(0.5), e.getZ(), new ItemStack(ModItems.MEISHI_SILK.get())));
    }
}
