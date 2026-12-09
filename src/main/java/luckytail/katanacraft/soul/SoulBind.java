package luckytail.katanacraft.soul;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.KatanaItem;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 特性「魂縛り」（冥糸）。
 *  - 刀の攻撃が当たるたび、防御（防具・防具強度・エンチャント）を無視した追加ダメージを与える
 *  - 霊体（タグ katanacraft:spirit の敵）は、魂縛りの攻撃でしか傷つかない
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class SoulBind {
    private SoulBind() {}

    /** 霊体の敵。ここに入れた敵は、魂縛りを持たない攻撃を受けつけない */
    public static final TagKey<EntityType<?>> SPIRIT = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "spirit"));

    /** 追加ダメージ: 2 + 魂の段階 × 0.6 */
    public static float bonus(ItemStack stack) {
        return 2F + KatanaSoul.level(stack) * 0.6F;
    }

    public static boolean has(ItemStack stack) {
        return stack.getItem() instanceof KatanaItem && KatanaTrait.has(stack, KatanaTrait.SOUL_BIND);
    }

    public static boolean isSpirit(Entity e) {
        return e.getType().is(SPIRIT);
    }

    /** 霊体: 魂縛りの無い攻撃は届かない */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(LivingAttackEvent event) {
        if (!isSpirit(event.getEntity())) return;
        if (event.getSource().getEntity() instanceof ServerPlayer p && has(p.getMainHandItem())) return;
        if (event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        event.setCanceled(true);
    }

    /** 防御を計算した後に足すので、追加分は防御に減らされない */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDamage(LivingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || event.getEntity() == p) return;
        // 刀の攻撃（近接・技）だけ。飛ばした矢などには乗らない
        if (event.getSource().getDirectEntity() != p) return;
        ItemStack st = p.getMainHandItem();
        if (!has(st)) return;
        event.setAmount(event.getAmount() + bonus(st));
        fx(p, event.getEntity());
    }

    /** 技などから直接呼ぶ: 魂を縛る一撃の追加分（mult 倍）を、防御を無視して与える */
    public static void strike(ServerPlayer p, LivingEntity t, float mult) {
        ItemStack st = p.getMainHandItem();
        if (!has(st) || !t.isAlive()) return;
        int inv = t.invulnerableTime;
        t.invulnerableTime = 0;
        t.hurt(p.damageSources().indirectMagic(p, p), bonus(st) * mult);
        t.invulnerableTime = Math.max(inv, t.invulnerableTime);
        fx(p, t);
    }

    private static void fx(ServerPlayer p, LivingEntity t) {
        ServerLevel sl = p.serverLevel();
        sl.sendParticles(ParticleTypes.SOUL, t.getX(), t.getY(0.6), t.getZ(), 3, 0.25, 0.3, 0.25, 0.02);
        sl.sendParticles(ParticleTypes.SCULK_SOUL, t.getX(), t.getY(0.5), t.getZ(), 1, 0.2, 0.2, 0.2, 0.02);
        if (p.getRandom().nextInt(3) == 0)
            sl.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 0.6F, 1.3F);
    }
}
