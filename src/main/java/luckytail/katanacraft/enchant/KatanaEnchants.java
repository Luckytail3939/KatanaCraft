package luckytail.katanacraft.enchant;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.combat.AttackHelper;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.soul.KatanaSoul;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 刀のエンチャント。
 *  - 迅速の溜め（quick_charge, I〜III）: 奥義・技の溜め（シフト長押し）が短くなる
 *  - 矢返し（deflection, I・宝物）: ガード中に正面から来た飛び道具を、撃った相手へ必ず跳ね返す（ガストやブレイズの火の玉も）。宝箱と釣りでしか見つからない
 *  - 星還り（star_return, I〜III・宝物）: 技で八芒星を使った時、確率で星が戻る。レベルで戻る数が増える。宝箱でしか見つからない
 *  - 気満ち（gauge_focus, I〜III）: 奥義のゲージがたまりやすくなる
 */
public final class KatanaEnchants {
    private KatanaEnchants() {}

    public static final EnchantmentCategory KATANA = EnchantmentCategory.create("KATANACRAFT_KATANA", item -> item instanceof KatanaItem);

    public static final DeferredRegister<Enchantment> ENCHANTMENTS = DeferredRegister.create(ForgeRegistries.ENCHANTMENTS, Katanacraft.MODID);

    public static final RegistryObject<Enchantment> QUICK_CHARGE = ENCHANTMENTS.register("quick_charge",
            () -> new KatanaEnchantment(Enchantment.Rarity.UNCOMMON, 3, 10, 10, false));
    public static final RegistryObject<Enchantment> DEFLECTION = ENCHANTMENTS.register("deflection",
            () -> new KatanaEnchantment(Enchantment.Rarity.RARE, 1, 20, 0, true));
    public static final RegistryObject<Enchantment> STAR_RETURN = ENCHANTMENTS.register("star_return",
            () -> new KatanaEnchantment(Enchantment.Rarity.VERY_RARE, 3, 25, 10, true));
    public static final RegistryObject<Enchantment> GAUGE_FOCUS = ENCHANTMENTS.register("gauge_focus",
            () -> new KatanaEnchantment(Enchantment.Rarity.UNCOMMON, 3, 8, 10, false));

    public static int level(RegistryObject<Enchantment> e, ItemStack stack) {
        return stack.isEmpty() ? 0 : EnchantmentHelper.getItemEnchantmentLevel(e.get(), stack);
    }

    /** 溜めにかかる時間（迅速の溜め: 1レベルごとに 25% 短く） */
    public static int chargeTicks(Player p, int base) {
        int lv = level(QUICK_CHARGE, p.getMainHandItem());
        return Math.max(4, Math.round(base * (1F - 0.25F * Math.min(lv, 3))));
    }

    /** 奥義のゲージのたまり方（気満ち: 1レベルごとに +25%） */
    public static float gaugeMultiplier(Player p) {
        return 1F + 0.25F * level(GAUGE_FOCUS, p.getMainHandItem());
    }

    /** 星還り: 星を使った直後に呼ぶ。35% の確率で、レベルの数（使った数まで）の星が戻る */
    public static void refundStars(ServerPlayer p, ItemStack st, int spent) {
        // 使った星を数える（奥義を放つ条件。奥義の時は、放った後に C2SUltimatePacket が 0 に戻す）
        if (spent > 0) KatanaSoul.setSpent(st, KatanaSoul.spent(st) + spent);
        int lv = level(STAR_RETURN, st);
        if (lv <= 0 || spent <= 0 || p.getRandom().nextFloat() >= 0.35F) return;
        int back = Math.min(lv, spent);
        KatanaSoul.setStars(st, Math.min(KatanaSoul.MAX_STARS, KatanaSoul.stars(st) + back));
        AttackHelper.sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1F, 1.4F);
        AttackHelper.sound(p, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.6F, 0.8F);
        p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1.2, p.getZ(), 12 * back, 0.4, 0.5, 0.4, 0.05);
    }
}
