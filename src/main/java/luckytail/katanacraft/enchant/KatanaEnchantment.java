package luckytail.katanacraft.enchant;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.enchantment.Enchantment;

/** 刀専用のエンチャント（費用・宝物扱い・取引の可否をまとめて決める） */
public class KatanaEnchantment extends Enchantment {
    private final int maxLevel, baseCost, costPerLevel;
    private final boolean treasure;

    public KatanaEnchantment(Rarity rarity, int maxLevel, int baseCost, int costPerLevel, boolean treasure) {
        super(rarity, KatanaEnchants.KATANA, new EquipmentSlot[] {EquipmentSlot.MAINHAND});
        this.maxLevel = maxLevel;
        this.baseCost = baseCost;
        this.costPerLevel = costPerLevel;
        this.treasure = treasure;
    }

    @Override
    public int getMaxLevel() {
        return maxLevel;
    }

    @Override
    public int getMinCost(int level) {
        return baseCost + (level - 1) * costPerLevel;
    }

    @Override
    public int getMaxCost(int level) {
        return getMinCost(level) + 30;
    }

    /** 宝物（宝箱でしか見つからない）。エンチャントテーブルには出ない */
    @Override
    public boolean isTreasureOnly() {
        return treasure;
    }

    /** 宝物は、釣りや村人の取引・ふつうの宝箱の抽選には出さない（宝箱には ChestLoot で別に入れる） */
    @Override
    public boolean isDiscoverable() {
        return !treasure;
    }

    /** 宝物は村人の取引にも出ない */
    @Override
    public boolean isTradeable() {
        return !treasure;
    }
}
