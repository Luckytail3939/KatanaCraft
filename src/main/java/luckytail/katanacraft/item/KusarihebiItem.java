package luckytail.katanacraft.item;

import luckytail.katanacraft.Config;
import luckytail.katanacraft.combat.AttackHelper;
import luckytail.katanacraft.combat.ChikuraiManager;
import luckytail.katanacraft.combat.CombatManager;
import luckytail.katanacraft.combat.GokuManager;
import luckytail.katanacraft.combat.InputType;
import luckytail.katanacraft.combat.JinraiManager;
import luckytail.katanacraft.combat.KusariMoves;
import luckytail.katanacraft.combat.KusariPlan;
import luckytail.katanacraft.combat.MagatsuManager;
import luckytail.katanacraft.combat.MeishiTechs;
import luckytail.katanacraft.combat.RaieiManager;
import luckytail.katanacraft.combat.RaikyoManager;
import luckytail.katanacraft.combat.ShinkokuManager;
import luckytail.katanacraft.combat.UltimateManager;
import luckytail.katanacraft.combat.YomigaeriManager;
import luckytail.katanacraft.effect.SnakeVenomEffect;
import luckytail.katanacraft.soul.KatanaSoul;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 刀「鎖蛇」（蛇腹刀）: ヒュドラの鱗・牙・毒袋で組んだ刀。9 枚の刃が中心の鎖でつながっている。
 * 固有技「大蛇薙ぎ」: 刀と鞭を切り替える。
 *   刀 → 鞭: 牙の掛け金を外し、斬りながら 5m の鞭に変形する。左から右へ薙ぎ、右から左へ返し、正面へ叩きつける。
 *            その後は抜いたまま鞭の形態になる。ふだんは刀の長さで、通常攻撃は振る瞬間だけ鞭に伸びる（KusariMoves）
 *   鞭 → 刀: 鞭で大きく薙ぎ、掛け金を閉じて納める
 *   毒は刀の形態で少しずつ溜まり、鞭の形態で時間とともに減る（venom）。残っている間は、刃が紫の毒の気をまとい、当たるたびに「蛇毒」が重なる。
 *   残りは、耐久値のバーの上の紫のゲージで分かる（client/kusari/KusariVenomBar）。
 * ルーン: 左 → 右 → 右長押し
 * 強化時: 毒が濃くなり（一度に2段階）、叩きつけで毒の気が弾けてまわりの敵も毒にする
 * 鞭かどうかは NBT（TAG）に入れるので、持ち替えても覚えている。刀の動きの奥義や技を出すと、刀に戻る（水蛟ノ匣は、そのまま）。
 */
public class KusarihebiItem extends KatanaItem {

    private static final List<InputType> ART_SEQUENCE = List.of(
            InputType.LIGHT_TAP, InputType.HEAVY_TAP, InputType.HEAVY_HOLD);

    public KusarihebiItem(Tier tier, int attackDamageModifier, float attackSpeedModifier, Properties properties) {
        super(tier, attackDamageModifier, attackSpeedModifier, properties);
    }

    @Override
    public List<InputType> getArtSequence() {
        return ART_SEQUENCE;
    }

    // ------------------------------------------------------------------ 鞭の形態

    private static final String TAG = "KusariWhip";
    /** 鞭にした後、刀に戻せるようになるまで（短い） */
    private static final int BACK_COOLDOWN = 30;
    /** 今の固有技が、鞭 → 刀の方か（始めた時の形態で決まる） */
    private static final Map<UUID, Boolean> CLOSING = new ConcurrentHashMap<>();

    /** 鞭の形態か */
    public static boolean isWhip(ItemStack stack) {
        return stack.getItem() instanceof KusarihebiItem && stack.getTag() != null && stack.getTag().getBoolean(TAG);
    }

    private static void setWhip(ItemStack stack, boolean whip, Level level) {
        // 毒は形態で増減の向きが変わるので、切り替える前の残りを書きとめる
        setVenom(stack, venom(stack, level.getGameTime()), level.getGameTime());
        if (whip) stack.getOrCreateTag().putBoolean(TAG, true);
        else stack.removeTagKey(TAG);
    }

    // ------------------------------------------------------------------ 毒の残り

    /** 書きとめた残り（0〜1）と、その時刻。今の残りは、そこからの時間で決まる（毎 tick 書き換えないので、同期も軽い） */
    private static final String VENOM = "Venom", VENOM_AT = "VenomAt";

    /** 今の毒の残り（0〜1）。刀の形態では少しずつ溜まり、鞭の形態では減っていく。持ち替えていても、しまっていても進む */
    public static float venom(ItemStack stack, long now) {
        if (!hasVenom(stack)) return 0F;
        float v = stack.getTag().getFloat(VENOM), t = Math.max(0, now - stack.getTag().getLong(VENOM_AT)) / 20F;
        v += isWhip(stack) ? -t / Config.KUSARI_VENOM_DRAIN_SECONDS.get() : t / Config.KUSARI_VENOM_CHARGE_SECONDS.get();
        return Mth.clamp(v, 0F, 1F);
    }

    /** 毒の残りを数え始めているか（一覧に並ぶだけの品などは false） */
    public static boolean hasVenom(ItemStack stack) {
        return stack.getTag() != null && stack.getTag().contains(VENOM_AT);
    }

    public static void setVenom(ItemStack stack, float v, long now) {
        stack.getOrCreateTag().putFloat(VENOM, Mth.clamp(v, 0F, 1F));
        stack.getOrCreateTag().putLong(VENOM_AT, now);
    }

    /** 毒が残っていれば、当てた相手に蛇毒を重ねる */
    public static void bite(ServerPlayer p, LivingEntity e, int stages) {
        if (venom(p.getMainHandItem(), p.level().getGameTime()) > 0F) SnakeVenomEffect.apply(p, e, stages);
    }

    /** 見た目の濃さ（まとう気）: 残りが 1/3 を切るまでは濃く、そこから薄れて、空になると消える */
    public static float venomHeat(ItemStack stack, long now) {
        float v = venom(stack, now);
        return v <= 0F ? 0F : 0.3F + 0.7F * Math.min(1F, v * 3F);
    }

    @Override
    public void appendHoverText(ItemStack stack, @javax.annotation.Nullable Level level, List<Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
        if (level != null && hasVenom(stack)) tooltip.add(Component.translatable("tooltip.katanacraft.kusari_venom",
                Math.round(venom(stack, level.getGameTime()) * 100)).withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
        super.appendHoverText(stack, level, tooltip, flag);
    }

    /** 奥義・技を出した時: すぐ刀に戻す（奥義は刀の動きなので） */
    public static void retract(ServerPlayer p) {
        ItemStack st = p.getMainHandItem();
        if (!isWhip(st)) return;
        setWhip(st, false, p.level());
        AttackHelper.sound(p, SoundEvents.CHAIN_PLACE, 1.0F, 1.2F);
    }

    /** 奥義・技の最中か（これが始まったら、鞭を刀に戻す） */
    public static boolean casting(ServerPlayer p) {
        return UltimateManager.isBusy(p) || GokuManager.isActive(p) || RaieiManager.isActive(p) || JinraiManager.isActive(p)
                || ChikuraiManager.isActive(p) || RaikyoManager.isActive(p) || ShinkokuManager.isActive(p) || MagatsuManager.isActive(p)
                || MeishiTechs.busy(p) || YomigaeriManager.busy(p);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, level, entity, slot, selected);
        if (level.isClientSide) return;
        // 毒を数え始める。別の世界から持ちこんだ（時刻が先の）刀は、今の時刻に合わせ直す
        long now = level.getGameTime();
        if (!hasVenom(stack)) setVenom(stack, 0F, now);
        else if (stack.getTag().getLong(VENOM_AT) > now) setVenom(stack, stack.getTag().getFloat(VENOM), now);
        if (!isWhip(stack) || !(entity instanceof ServerPlayer p)) return;
        // 別の物に持ち替えても、形態は覚えておく。奥義「黄泉還り」の間は大太刀になるので、刀に戻す
        if (p.getMainHandItem() == stack && (YomigaeriManager.busy(p) || YomigaeriManager.buffed(p))) setWhip(stack, false, level);
    }

    @Override
    public int getArtDuration() {
        return KusariPlan.OPEN_END;
    }

    @Override
    public int getArtDrawTick() {
        return KusariPlan.DRAW;
    }

    @Override
    public int getArtDuration(ItemStack stack) {
        return isWhip(stack) ? KusariPlan.CLOSE_END : KusariPlan.OPEN_END;
    }

    @Override
    public int getArtDrawTick(ItemStack stack) {
        return isWhip(stack) ? 0 : KusariPlan.DRAW;
    }

    /** 鞭にする時は納刀しない（形態が届くまでの保険の分だけ、抜いたままにしておく） */
    @Override
    public int getArtSheatheTick(ItemStack stack) {
        return isWhip(stack) ? KusariPlan.CLOSE_SHEATHE : KusariPlan.OPEN_END + 20;
    }

    @Override
    public int getArtCooldown(ItemStack stack, int full) {
        return isWhip(stack) ? full : Math.min(full, KusariPlan.OPEN_END + BACK_COOLDOWN);
    }

    @Override
    public void artTick(ServerPlayer p, int tick, boolean empowered) {
        if (tick == 0) CLOSING.put(p.getUUID(), isWhip(p.getMainHandItem()));
        if (CLOSING.getOrDefault(p.getUUID(), false)) close(p, tick, empowered);
        else open(p, tick, empowered);
    }

    private static final double REACH = KusariPlan.REACH + 0.3;

    /** 刀 → 鞭 */
    private static void open(ServerPlayer p, int tick, boolean empowered) {
        int venom = empowered ? 2 : 1;
        switch (tick) {
            case 0 -> AttackHelper.sound(p, SoundEvents.ARMOR_EQUIP_CHAIN, 0.9F, 1.5F);
            // 掛け金が、鍔元から順に外れる
            case 2, 3, 4 -> AttackHelper.sound(p, SoundEvents.IRON_TRAPDOOR_OPEN, 0.45F, 1.7F + tick * 0.08F);
            case 5 -> {
                AttackHelper.sound(p, SoundEvents.CHAIN_BREAK, 1.1F, 0.8F);
                AttackHelper.sound(p, SoundEvents.CHAIN_FALL, 1.2F, 0.7F);
                if (venom(p.getMainHandItem(), p.level().getGameTime()) > 0F) AttackHelper.sound(p, SoundEvents.SOUL_ESCAPE, 1.0F, 0.7F);     // 毒の気が立つ
            }
            case 8 -> KusariMoves.whoosh(p, 1.1F, 0.75F);
            case KusariPlan.OPEN_HIT_1 -> AttackHelper.whip(p, REACH, 210, 0.9F, 0.25F, e -> bite(p, e, venom));
            case 15 -> KusariMoves.whoosh(p, 1.1F, 0.85F);
            case KusariPlan.OPEN_HIT_2 -> AttackHelper.whip(p, REACH, 210, 1.0F, 0.25F, e -> bite(p, e, venom));
            case 22 -> AttackHelper.sound(p, SoundEvents.CHAIN_STEP, 1.2F, 0.7F);
            case KusariPlan.OPEN_SET -> setWhip(p.getMainHandItem(), true, p.level());
            case 26 -> KusariMoves.whoosh(p, 1.1F, 0.6F);
            case KusariPlan.OPEN_HIT_3 -> slam(p, empowered, venom);
            default -> {
            }
        }
    }

    /** 鞭 → 刀 */
    private static void close(ServerPlayer p, int tick, boolean empowered) {
        int venom = empowered ? 2 : 1;
        switch (tick) {
            case 1 -> AttackHelper.sound(p, SoundEvents.CHAIN_STEP, 1.0F, 0.8F);
            case 6 -> KusariMoves.whoosh(p, 1.1F, 0.8F);
            case KusariPlan.CLOSE_HIT -> {
                AttackHelper.whip(p, REACH, 210, 1.3F, 0.3F, e -> bite(p, e, venom));
                if (empowered) star(p);
            }
            case KusariPlan.CLOSE_SET -> setWhip(p.getMainHandItem(), false, p.level());     // 噛み合う音は KusariClient
            case KusariPlan.CLOSE_SHEATHE -> AttackHelper.sound(p, SoundEvents.ARMOR_EQUIP_IRON, 0.9F, 1.7F); // 納刀
            default -> {
            }
        }
    }

    private static final DustParticleOptions MIST = new DustParticleOptions(new Vector3f(0.55F, 0.16F, 0.85F), 1.6F);

    /** 正面への叩きつけ: 鞭の幅の細長い範囲 */
    private static void slam(ServerPlayer p, boolean empowered, int venom) {
        AttackHelper.whip(p, REACH, 34, 1.7F, 0.5F, e -> bite(p, e, venom));
        AttackHelper.sound(p, SoundEvents.CHAIN_BREAK, 1.3F, 0.55F);
        AttackHelper.sound(p, SoundEvents.GENERIC_EXPLODE, 0.35F, 1.7F);
        ServerLevel sl = p.serverLevel();
        Vec3 look = AttackHelper.flatLook(p), c = p.position().add(look.scale(REACH * 0.75));
        sl.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.1, c.z, 8, 0.6, 0.05, 0.6, 0.03);
        if (!empowered) return;
        star(p);
        if (venom(p.getMainHandItem(), p.level().getGameTime()) <= 0F) return;
        // 強化: 毒の気が弾ける
        AttackHelper.sound(p, SoundEvents.SOUL_ESCAPE, 1.4F, 0.5F);
        sl.sendParticles(MIST, c.x, c.y + 0.6, c.z, 70, 1.4, 0.4, 1.4, 0.05);
        sl.sendParticles(ParticleTypes.WITCH, c.x, c.y + 0.5, c.z, 40, 1.3, 0.3, 1.3, 0.1);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(c, c).inflate(3.0, 2.0, 3.0),
                t -> t != p && t.isAlive() && !t.isSpectator() && !p.isAlliedTo(t) && !(t instanceof TamableAnimal ta && ta.isOwnedBy(p)))) {
            bite(p, e, venom);
        }
    }

    /** 強化した固有技: 奥義を装備していれば、八芒星が1つ灯る */
    private static void star(ServerPlayer p) {
        ItemStack stack = p.getMainHandItem();
        if (KatanaSoul.hasUlt(stack) && KatanaSoul.stars(stack) < KatanaSoul.MAX_STARS) {
            KatanaSoul.setStars(stack, KatanaSoul.stars(stack) + 1);
            CombatManager.get(p).dirty = true;
            AttackHelper.sound(p, SoundEvents.BELL_RESONATE, 0.8F, 1.6F + KatanaSoul.stars(stack) * 0.05F);
        }
    }

    /** 変形中は、刃と鎖を専用に描く */
    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return luckytail.katanacraft.client.kusari.KusariRenderer.get();
            }
        });
    }
}
