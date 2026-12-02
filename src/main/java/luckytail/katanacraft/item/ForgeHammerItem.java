package luckytail.katanacraft.item;

import luckytail.katanacraft.forge.ForgeMenu;
import luckytail.katanacraft.forge.ForgeSavedData;
import luckytail.katanacraft.forge.ForgeStructure;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 鍛冶槌。
 * 鍛冶場（鞴・溶鉱炉・金床・鍛冶台・みずぶね）のどれかを右クリックすると、組まれていれば鍛冶の画面が開く。
 * バニラの金床・鍛冶台・溶鉱炉の画面は、槌を持っている時だけ開かない（ForgeEvents）。
 */
public class ForgeHammerItem extends Item {

    public ForgeHammerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        if (!ForgeStructure.isMember(level.getBlockState(pos))) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;

        if (!(ctx.getPlayer() instanceof ServerPlayer player) || !(level instanceof ServerLevel sl)) return InteractionResult.CONSUME;
        BlockPos furnace = ForgeStructure.findFurnaceFor(level, pos);
        if (furnace == null) {
            player.displayClientMessage(Component.translatable("message.katanacraft.forge.not_formed")
                    .withStyle(ChatFormatting.GOLD), true);
            return InteractionResult.CONSUME;
        }
        var data = ForgeSavedData.get(sl).getOrCreate(furnace);
        level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.25F, 1.4F);
        NetworkHooks.openScreen(player,
                new SimpleMenuProvider((id, inv, p) -> new ForgeMenu(id, inv, data, sl, furnace),
                        Component.translatable("gui.katanacraft.forge.title")),
                furnace);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.katanacraft.forge_hammer").withStyle(ChatFormatting.GRAY));
    }
}
