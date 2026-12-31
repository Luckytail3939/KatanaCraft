package luckytail.katanacraft.item;

import luckytail.katanacraft.combat.InputType;
import luckytail.katanacraft.soul.KatanaSoul;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;
import javax.annotation.Nullable;

import java.util.List;

/**
 * 刀の基底クラス。
 * 通常攻撃・ガード・弾きは全刀共通（combat パッケージ）で、
 * 刀ごとに違うのは「固有技のルーン列」と「固有技の中身」だけ、という設計。
 * 新しい刀は、このクラスを継承して getArtSequence / artTick を実装する。
 */
public abstract class KatanaItem extends SwordItem {

    public KatanaItem(Tier tier, int attackDamageModifier, float attackSpeedModifier, Properties properties) {
        super(tier, attackDamageModifier, attackSpeedModifier, properties);
    }

    /** 固有技を発動させるルーン（入力）の並び */
    public abstract List<InputType> getArtSequence();

    /** 固有技の長さ (ticks) */
    public int getArtDuration() {
        return 22;
    }

    /** 固有技で、抜刀する（腰→手）tick。アニメーションで柄を握って引き抜く瞬間に合わせる */
    public int getArtDrawTick() {
        return 5;
    }

    /** 抜刀した状態で固有技を始めたとき、先に納刀する（刀身が鞘に収まる）tick（-1 = 納刀しない） */
    public int getArtPreSheatheTick() {
        return -1;
    }

    /** 固有技の始めから、低く構える（視点が下がる）tick 数 */
    public int getArtCrouchTicks() {
        return 0;
    }

    /** 固有技のこの tick に、攻撃を受けないか */
    public boolean isArtInvulnerable(int tick) {
        return false;
    }

    /** 固有技の一人称ビューモデルの動き（null = ビューモデルを使わない） */
    @javax.annotation.Nullable
    public String fpArtClip(boolean drawn) {
        return null;
    }

    /** 固有技で、刀身が鞘に収まる（手→腰）tick */
    public int getArtSheatheTick() {
        return getArtDuration() - 4;
    }

    /** 刀の状態（鎖蛇の鞭など）で固有技が変わる刀は、下の 3 つを上書きする */
    public int getArtDuration(ItemStack stack) {
        return getArtDuration();
    }

    public int getArtDrawTick(ItemStack stack) {
        return getArtDrawTick();
    }

    public int getArtSheatheTick(ItemStack stack) {
        return getArtSheatheTick();
    }

    /** 固有技の後のクールダウン（full = 設定の値） */
    public int getArtCooldown(ItemStack stack, int full) {
        return full;
    }

    /**
     * 固有技の処理。tick は 0 から getArtDuration()-1 まで毎tick呼ばれる。
     * @param empowered 弾きで強化された状態で発動したか（刀ごとに強化内容を決める）
     */
    public abstract void artTick(ServerPlayer player, int tick, boolean empowered);

    /**
     * 腰に差したとき描くモデル: assets/<namespace>/models/item/<刀のID>_sheathed_3d.json
     * （例: katanacraft:item/shiden_sheathed_3d）。新しい刀もこの名前でモデルを置けば帯刀される。
     */
    /** 一人称ビューモデル用: 抜いた刀の3Dモデル */
    public ResourceLocation getDrawnModelLocation() {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(this);
        return ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "item/" + id.getPath() + "_drawn_3d");
    }

    /** 一人称ビューモデル用: 鞘だけの3Dモデル */
    public ResourceLocation getSheathModelLocation() {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(this);
        return ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "item/" + id.getPath() + "_sheath_3d");
    }

    public ResourceLocation getHipModelLocation() {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(this);
        return ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "item/" + id.getPath() + "_sheathed_3d");
    }

    // ------------------------------------------------------------------ 鍛えた刀の性能（KatanaStats）

    /** 組み付けた刀は、刀ごとの攻撃力になる（コンボ・固有技のダメージもこの値が基準） */
    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        Multimap<Attribute, AttributeModifier> base = super.getAttributeModifiers(slot, stack);
        if (slot != EquipmentSlot.MAINHAND || !KatanaStats.has(stack)) return base;
        ImmutableMultimap.Builder<Attribute, AttributeModifier> b = ImmutableMultimap.builder();
        base.forEach((attr, mod) -> { if (attr != Attributes.ATTACK_DAMAGE) b.put(attr, mod); });
        b.put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier",
                KatanaStats.attack(stack) * KatanaSoul.attackMultiplier(stack) - 1.0, // 魂の段階で上がる。プレイヤーの素の攻撃力 1 を引く
                AttributeModifier.Operation.ADDITION));
        return b.build();
    }

    /** 組み付けた刀は、刀ごとの耐久になる */
    @Override
    public int getMaxDamage(ItemStack stack) {
        return KatanaStats.has(stack) ? KatanaStats.durability(stack) : super.getMaxDamage(stack);
    }

    /** 作業台から取り出した時、作った人の名前を「銘」として刻む */
    @Override
    public void onCraftedBy(ItemStack stack, Level level, Player player) {
        super.onCraftedBy(stack, level, player);
        if (KatanaStats.has(stack) && !KatanaStats.get(stack).contains("Smith")) {
            stack.getTag().getCompound(KatanaStats.TAG).putString("Smith", player.getGameProfile().getName());
        }
    }

    /** 魂・耐久・八芒星など NBT が変わっただけでは、持ち直しの動き（下から上がる）をさせない */
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem();
    }

    public static boolean isKatana(ItemStack stack) {
        return stack.getItem() instanceof KatanaItem;
    }

    public static boolean isHoldingKatana(Player player) {
        return isKatana(player.getMainHandItem());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        if (KatanaStats.has(stack)) {
            CompoundTag k = KatanaStats.get(stack);
            if (k.contains("Smith")) tooltip.add(Component.translatable("katana.katanacraft.smith", k.getString("Smith")).withStyle(ChatFormatting.GOLD));
            int q = k.getInt("Quality");
            tooltip.add(Component.translatable("tooltip.katanacraft.quality", Component.translatable(ForgedPartItem.qualityRankKey(q)), q)
                    .withStyle(ForgedPartItem.qualityColor(q)));
            tooltip.add(Component.translatable("katana.katanacraft.sharpness", k.getInt("Sharpness"),
                    Math.round(k.getInt("Sharpness") * 0.25F)).withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("katana.katanacraft.durability", stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage())
                    .withStyle(ChatFormatting.AQUA));
            if (k.getBoolean("Cracked")) tooltip.add(Component.translatable("katana.katanacraft.cracked").withStyle(ChatFormatting.RED));
            if (k.getInt("AttackLoss") > 0) tooltip.add(Component.translatable("steel.katanacraft.attack_loss", k.getInt("AttackLoss")).withStyle(ChatFormatting.RED));
            tooltip.add(Component.empty());
        }
        if (KatanaSoul.has(stack)) {
            KatanaSoul.appendTooltip(KatanaSoul.get(stack), stack, tooltip, true);
            tooltip.add(Component.empty());
        }
        tooltip.add(Component.translatable("tooltip.katanacraft.controls.light").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.katanacraft.controls.heavy").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.katanacraft.controls.guard").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.katanacraft.controls.sneak").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.katanacraft.empower").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable(getDescriptionId() + ".art").withStyle(ChatFormatting.LIGHT_PURPLE));
        MutableComponent seq = Component.empty();
        List<InputType> art = getArtSequence();
        for (int i = 0; i < art.size(); i++) {
            if (i > 0) seq.append(" → ");
            seq.append(Component.translatable("input.katanacraft." + art.get(i).name().toLowerCase(java.util.Locale.ROOT)));
        }
        tooltip.add(seq.withStyle(ChatFormatting.DARK_PURPLE));
        tooltip.add(Component.translatable(getDescriptionId() + ".art.empowered").withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
