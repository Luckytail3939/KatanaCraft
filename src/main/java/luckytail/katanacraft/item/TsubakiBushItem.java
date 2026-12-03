package luckytail.katanacraft.item;

import luckytail.katanacraft.block.TsubakiBushBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;

/**
 * 椿（花と実の付いた、育ち切った椿をそのまま置く）。主にクリエイティブ・建築用。
 * 普段は「椿の実」を植えて育てる。ブロックを中クリックした時に出るのは今までどおり「椿の実」。
 */
public class TsubakiBushItem extends BlockItem {
    public TsubakiBushItem(Block block, Item.Properties props) {
        super(block, props);
    }

    @Override
    protected BlockState getPlacementState(BlockPlaceContext ctx) {
        BlockState st = super.getPlacementState(ctx);
        return st == null ? null : st.setValue(TsubakiBushBlock.AGE, TsubakiBushBlock.MAX_AGE);
    }

    /** 「ブロック → アイテム」の対応は椿の実のままにする（このアイテムは登録しない） */
    @Override
    public void registerBlocks(Map<Block, Item> map, Item item) {
    }

    @Override
    public void removeFromBlockToItemMap(Map<Block, Item> map, Item item) {
    }
}
