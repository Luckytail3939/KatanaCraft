package luckytail.katanacraft.soul;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.combat.CombatManager;
import luckytail.katanacraft.item.BrokenKatanaItem;
import luckytail.katanacraft.item.KatanaItem;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 魂を吸う・刀が折れる・テスト用コマンド */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class SoulEvents {
    private SoulEvents() {}

    /** 倒した相手から吸う魂の量。敵（モンスター）は最大体力の1/4、プレイヤーは10。動物などは0 */
    public static int soulOf(LivingEntity e) {
        if (e instanceof Player) return 10;
        if (e instanceof Enemy) return Math.max(1, Math.round(e.getMaxHealth() / 4F));
        return 0;
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer sp)) return;
        ItemStack stack = sp.getMainHandItem();
        if (!(stack.getItem() instanceof KatanaItem)) return;
        grant(sp, stack, soulOf(event.getEntity()));
        sp.serverLevel().sendParticles(ParticleTypes.SOUL, event.getEntity().getX(), event.getEntity().getY(0.6),
                event.getEntity().getZ(), 6, 0.2, 0.3, 0.2, 0.02);
    }

    /** 魂を与え、段階が上がったら知らせる */
    public static void grant(ServerPlayer sp, ItemStack stack, int amount) {
        int before = KatanaSoul.level(stack);
        java.util.List<KatanaTechnique> had = new java.util.ArrayList<>();
        for (KatanaTechnique t : KatanaTechnique.values()) if (KatanaSoul.learned(stack, t)) had.add(t);
        int up = KatanaSoul.addPoints(stack, amount);
        if (up <= 0) return;
        int after = before + up;
        sp.displayClientMessage(Component.translatable("message.katanacraft.soul_level", stack.getHoverName(), after)
                .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        sp.level().playSound(null, sp.blockPosition(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.2F, 0.7F);
        sp.level().playSound(null, sp.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1F, 0.8F);
        for (KatanaTechnique t : KatanaTechnique.listedValues()) {
            if (!had.contains(t) && KatanaSoul.learned(stack, t)) {
                sp.displayClientMessage(Component.translatable("message.katanacraft.technique_learned", t.displayName())
                        .withStyle(ChatFormatting.GOLD), false);
                sp.level().playSound(null, sp.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8F, 1.2F);
            }
        }
    }

    /**
     * 刀を傷める。耐久が尽きたら「折れた刀」に置き換える（魂と来歴は残る）。
     * AttackHelper の斬撃から呼ぶ。
     */
    public static void damageKatana(ServerPlayer p, ItemStack stack, int amount) {
        if (p.getAbilities().instabuild || !stack.isDamageableItem()) return;
        if (!stack.hurt(amount, p.getRandom(), p)) return;
        ItemStack broken = BrokenKatanaItem.from(stack);
        p.broadcastBreakEvent(EquipmentSlot.MAINHAND);
        p.setItemInHand(InteractionHand.MAIN_HAND, broken);
        p.level().playSound(null, p.blockPosition(), SoundEvents.ANVIL_DESTROY, SoundSource.PLAYERS, 0.7F, 1.4F);
        p.displayClientMessage(Component.translatable("message.katanacraft.katana_broken").withStyle(ChatFormatting.RED), false);
    }

    // ------------------------------------------------------------------ テスト用コマンド（OPのみ）

    /** 刀の種類の名前（katanacraft の刀だけ。名前空間は省く） */
    private static java.util.List<String> katanaNames() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (net.minecraft.world.item.Item it : net.minecraftforge.registries.ForgeRegistries.ITEMS.getValues()) {
            if (!(it instanceof KatanaItem)) continue;
            net.minecraft.resources.ResourceLocation id = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(it);
            if (id != null) out.add(id.getNamespace().equals(Katanacraft.MODID) ? id.getPath() : id.toString());
        }
        return out;
    }

    private static int inherit(net.minecraft.commands.CommandSourceStack src, @javax.annotation.Nullable String name, int quality)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer sp = src.getPlayerOrException();
        ItemStack target = sp.getMainHandItem();
        if (!(target.getItem() instanceof KatanaItem)) {
            src.sendFailure(Component.translatable("command.katanacraft.inherit.no_katana"));
            return 0;
        }
        net.minecraft.world.item.Item fromItem;
        net.minecraft.nbt.CompoundTag fromSoul;
        if (name == null) {
            ItemStack off = sp.getOffhandItem();
            if (!(off.getItem() instanceof KatanaItem)) {
                src.sendFailure(Component.translatable("command.katanacraft.inherit.no_offhand"));
                return 0;
            }
            KatanaSoul.syncLearned(off);
            fromItem = off.getItem();
            fromSoul = KatanaSoul.get(off).copy();
        } else {
            net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(
                    name.contains(":") ? name : Katanacraft.MODID + ":" + name);
            fromItem = id != null ? net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(id) : null;
            if (!(fromItem instanceof KatanaItem)) {
                src.sendFailure(Component.translatable("command.katanacraft.inherit.unknown", name));
                return 0;
            }
            fromSoul = new net.minecraft.nbt.CompoundTag();
        }
        int lost = KatanaSoul.inheritInto(target, fromSoul, fromItem, quality);
        CombatManager.get(sp).dirty = true;
        net.minecraft.world.item.Item fi = fromItem;
        src.sendSuccess(() -> Component.translatable("command.katanacraft.inherit.done", target.getHoverName(),
                Component.translatable(fi.getDescriptionId()), quality, lost), false);
        return 1;
    }

    /** コマンド用: 奥義の条件をすべて満たす */
    private static void readyOugi(ServerPlayer sp, ItemStack stack) {
        luckytail.katanacraft.combat.OugiCooldown.reset(sp);
        int need = KatanaSoul.spent(stack);
        for (KatanaTechnique t : KatanaTechnique.values()) need = Math.max(need, t.ougiSpend());
        KatanaSoul.setSpent(stack, need);
        KatanaSoul.setStars(stack, KatanaSoul.MAX_STARS);
        CombatManager.get(sp).ultGauge = CombatManager.ULT_GAUGE_MAX;
        CombatManager.get(sp).dirty = true;
    }

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("katanacraft").requires(s -> s.hasPermission(2))
                .then(Commands.literal("soul").then(Commands.argument("amount", IntegerArgumentType.integer(1, 10000000))
                        .executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            ItemStack stack = sp.getMainHandItem();
                            if (!(stack.getItem() instanceof KatanaItem)) return 0;
                            grant(sp, stack, IntegerArgumentType.getInteger(ctx, "amount"));
                            ctx.getSource().sendSuccess(() -> Component.literal("Soul: " + KatanaSoul.points(stack)
                                    + " (Lv." + KatanaSoul.level(stack) + ")"), false);
                            return 1;
                        })))
                // 右手の刀に別の刀を受け継がせる（再鍛造の元にしたことにする）
                //   /katanacraft inherit offhand [出来栄え]   … 左手に持った刀（技・特性・系譜ごと）
                //   /katanacraft inherit <刀の名前> [出来栄え] … その種類の刀（shiden / meishi / uchigatana）
                .then(Commands.literal("inherit")
                        .then(Commands.literal("offhand")
                                .executes(ctx -> inherit(ctx.getSource(), null, 100))
                                .then(Commands.argument("quality", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> inherit(ctx.getSource(), null, IntegerArgumentType.getInteger(ctx, "quality")))))
                        .then(Commands.argument("katana", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(katanaNames(), b))
                                .executes(ctx -> inherit(ctx.getSource(),
                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "katana"), 100))
                                .then(Commands.argument("quality", IntegerArgumentType.integer(0, 100))
                                        .executes(ctx -> inherit(ctx.getSource(),
                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "katana"),
                                                IntegerArgumentType.getInteger(ctx, "quality"))))))
                // 右手の刀の奥義ゲージを設定（0〜100）: /katanacraft gauge 100
                .then(Commands.literal("gauge").then(Commands.argument("value", IntegerArgumentType.integer(0, 100))
                        .executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            if (!(sp.getMainHandItem().getItem() instanceof KatanaItem)) return 0;
                            int v = IntegerArgumentType.getInteger(ctx, "value");
                            CombatManager.get(sp).ultGauge = v * CombatManager.ULT_GAUGE_MAX / 100F;
                            CombatManager.get(sp).dirty = true;
                            ctx.getSource().sendSuccess(() -> Component.literal("Ultimate gauge: " + v + "%"), false);
                            return 1;
                        })))
                // 右手の刀の八芒星（強化光波の回数）を設定（0〜8）: /katanacraft stars 8
                .then(Commands.literal("stars").then(Commands.argument("count", IntegerArgumentType.integer(0, KatanaSoul.MAX_STARS))
                        .executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            ItemStack stack = sp.getMainHandItem();
                            if (!(stack.getItem() instanceof KatanaItem)) return 0;
                            int n = IntegerArgumentType.getInteger(ctx, "count");
                            KatanaSoul.setStars(stack, n);
                            CombatManager.get(sp).dirty = true;
                            ctx.getSource().sendSuccess(() -> Component.literal("Stars: " + n + " / " + KatanaSoul.MAX_STARS), false);
                            return 1;
                        })))
                // 奥義のクールタイムをすべて消す: /katanacraft cooldown
                .then(Commands.literal("cooldown").executes(ctx -> {
                    luckytail.katanacraft.combat.OugiCooldown.reset(ctx.getSource().getPlayerOrException());
                    ctx.getSource().sendSuccess(() -> Component.translatable("command.katanacraft.cooldown"), false);
                    return 1;
                }))
                // 右手の刀の「使った星」の数を決める: /katanacraft spent 12
                .then(Commands.literal("spent").then(Commands.argument("count", IntegerArgumentType.integer(0, 99))
                        .executes(ctx -> {
                            ItemStack stack = ctx.getSource().getPlayerOrException().getMainHandItem();
                            if (!(stack.getItem() instanceof KatanaItem)) return 0;
                            int n = IntegerArgumentType.getInteger(ctx, "count");
                            KatanaSoul.setSpent(stack, n);
                            ctx.getSource().sendSuccess(() -> Component.translatable("command.katanacraft.spent", n), false);
                            return 1;
                        })))
                // 右手の鎖蛇の毒の残り（%）を決める: /katanacraft venom 100
                .then(Commands.literal("venom").then(Commands.argument("percent", IntegerArgumentType.integer(0, 100))
                        .executes(ctx -> {
                            ServerPlayer sp = ctx.getSource().getPlayerOrException();
                            ItemStack stack = sp.getMainHandItem();
                            if (!(stack.getItem() instanceof luckytail.katanacraft.item.KusarihebiItem)) return 0;
                            int n = IntegerArgumentType.getInteger(ctx, "percent");
                            luckytail.katanacraft.item.KusarihebiItem.setVenom(stack, n / 100F, sp.level().getGameTime());
                            ctx.getSource().sendSuccess(() -> Component.translatable("command.katanacraft.venom", n), false);
                            return 1;
                        })))
                // 奥義をすぐ放てるようにする（クールタイム・使った星・八芒星・ゲージ。魂や装備はそのまま）: /katanacraft ougi
                .then(Commands.literal("ougi").executes(ctx -> {
                    ServerPlayer sp = ctx.getSource().getPlayerOrException();
                    ItemStack stack = sp.getMainHandItem();
                    if (!(stack.getItem() instanceof KatanaItem)) return 0;
                    readyOugi(sp, stack);
                    ctx.getSource().sendSuccess(() -> Component.translatable("command.katanacraft.ougi"), false);
                    return 1;
                }))
                // 右手の刀のゲージ満タン・八芒星8つ（魂や装備はそのまま）: /katanacraft charge
                .then(Commands.literal("charge").executes(ctx -> {
                    ServerPlayer sp = ctx.getSource().getPlayerOrException();
                    ItemStack stack = sp.getMainHandItem();
                    if (!(stack.getItem() instanceof KatanaItem)) return 0;
                    KatanaSoul.setStars(stack, KatanaSoul.MAX_STARS);
                    CombatManager.get(sp).ultGauge = CombatManager.ULT_GAUGE_MAX;
                    CombatManager.get(sp).dirty = true;
                    ctx.getSource().sendSuccess(() -> Component.literal("Gauge 100% / Stars 8"), false);
                    return 1;
                }))
                // 奥義をすぐ試せる状態にする: 魂を最大・奥義を装備・八芒星8つ・ゲージ満タン
                .then(Commands.literal("ultready").executes(ctx -> {
                    ServerPlayer sp = ctx.getSource().getPlayerOrException();
                    ItemStack stack = sp.getMainHandItem();
                    if (!(stack.getItem() instanceof KatanaItem)) return 0;
                    int need = KatanaSoul.THRESHOLDS[KatanaSoul.MAX_LEVEL] - KatanaSoul.points(stack);
                    if (need > 0) grant(sp, stack, need);
                    if (!KatanaSoul.isActive(stack, KatanaTechnique.TOKITACHI)) KatanaSoul.toggle(stack, KatanaTechnique.TOKITACHI);
                    if (!KatanaSoul.isActive(stack, KatanaTechnique.JINRAI)) KatanaSoul.toggle(stack, KatanaTechnique.JINRAI);
                    readyOugi(sp, stack);
                    ctx.getSource().sendSuccess(() -> Component.literal("Ultimate ready"), false);
                    return 1;
                })));
    }
}
