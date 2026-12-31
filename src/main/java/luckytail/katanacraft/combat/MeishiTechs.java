package luckytail.katanacraft.combat;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.SlashWaveEntity;
import luckytail.katanacraft.entity.spirit.SpiritSpiderling;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.item.KatanaStats;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CMeishiPacket;
import luckytail.katanacraft.registry.ModEffects;
import luckytail.katanacraft.registry.ModEntities;
import luckytail.katanacraft.soul.KatanaSoul;
import luckytail.katanacraft.soul.KatanaTechnique;
import luckytail.katanacraft.soul.SoulBind;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 冥糸（魂縛り）の技（サーバー側）。
 *  - 蜘蛛陣   : 足もとに蜘蛛の巣の魔法陣。巣が敵の振動を感じて反撃する。飛んでくる攻撃も斬り落とす。回数の制限なし・時間で消える
 *  - 黄泉刃   : 死の刃。溜め斬りから黒い斬撃を飛ばし、魂蝕（最大体力を削る）と冥毒（防御無視のスリップ）を与える
 *  - 黄泉蜘蛛 : 黄泉から子蜘蛛の霊を呼ぶ
 *  - 月輪八脚 : 背から冥蜘蛛の脚を生やし、月の輪の斬撃を周りへ撒き散らす
 *  （冥糸・絡新婦は JorogumoManager の本家版）
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MeishiTechs {
    private MeishiTechs() {}

    private static final DustParticleOptions BLACK = new DustParticleOptions(new Vector3f(0.04F, 0.0F, 0.06F), 1.4F);
    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.55F, 0.2F, 0.85F), 1.0F);
    private static final DustParticleOptions THREAD = new DustParticleOptions(new Vector3f(0.86F, 0.8F, 1F), 0.7F);

    // ------------------------------------------------------------------ 共通

    public static boolean canStart(ServerPlayer p, KatanaTechnique t) {
        ItemStack st = p.getMainHandItem();
        CombatState s = CombatManager.get(p);
        return p.isAlive() && !p.isSpectator() && !UltimateManager.isBusy(p) && !busy(p) && !YomigaeriManager.busy(p)
                && !JinraiManager.isActive(p) && !ChikuraiManager.isActive(p) && !RaikyoManager.isActive(p)
                && st.getItem() instanceof KatanaItem && KatanaSoul.isActive(st, t)
                && KatanaSoul.stars(st) >= t.starCost
                && s.ultGauge >= CombatManager.ULT_GAUGE_MAX
                && !p.hasEffect(ModEffects.GUARD_BREAK.get());
    }

    public static void consume(ServerPlayer p, KatanaTechnique t) {
        ItemStack st = p.getMainHandItem();
        KatanaSoul.setStars(st, KatanaSoul.stars(st) - t.starCost);
        luckytail.katanacraft.enchant.KatanaEnchants.refundStars(p, st, t.starCost);
        CombatState s = CombatManager.get(p);
        s.ultGauge = 0F;
        s.dirty = true;
    }

    /** 月輪八脚の最中（動けない） */
    public static boolean busy(ServerPlayer p) {
        return GETSURIN.containsKey(p.getUUID());
    }

    public static float baseDamage(ServerPlayer p) {
        return (float) p.getAttributeValue(Attributes.ATTACK_DAMAGE) * KatanaStats.sharpnessMultiplier(p.getMainHandItem());
    }

    static boolean isFoe(ServerPlayer p, LivingEntity e) {
        if (!e.isAlive() || e.isSpectator() || e == p) return false;
        if (e instanceof net.minecraft.world.entity.player.Player) return false;
        if (e instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwnerUUID() != null) return false;
        if (e.isAlliedTo(p)) return false;
        return e instanceof net.minecraft.world.entity.monster.Enemy || (e instanceof net.minecraft.world.entity.Mob m && m.getTarget() == p);
    }

    public static void send(ServerPlayer p, S2CMeishiPacket pk) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), pk);
    }

    private static void sound(ServerPlayer p, net.minecraft.sounds.SoundEvent s, float v, float pitch) {
        p.serverLevel().playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, v, pitch);
    }

    /** 少し後に行う処理 */
    private record Pending(int at, UUID who, java.util.function.Consumer<ServerPlayer> run) {}

    private static final List<Pending> PENDING = new ArrayList<>();

    public static void later(ServerPlayer p, int ticks, java.util.function.Consumer<ServerPlayer> run) {
        PENDING.add(new Pending(p.getServer().getTickCount() + ticks, p.getUUID(), run));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;
        int now = event.getServer().getTickCount();
        List<Pending> due = new ArrayList<>();
        PENDING.removeIf(pd -> {
            if (pd.at > now) return false;
            due.add(pd);
            return true;
        });
        for (Pending pd : due) {
            ServerPlayer p = event.getServer().getPlayerList().getPlayer(pd.who);
            if (p != null && p.isAlive()) pd.run.accept(p);
        }
    }

    // ================================================================== 黄泉刃（死の刃）

    /** 三人称の体の動きを付ける（performMove の後に呼ぶと、そちらの動きの代わりになる） */
    static void motion(ServerPlayer p, int which) {
        send(p, new S2CMeishiPacket(S2CMeishiPacket.MOTION, p.getId(), which, p.getX(), p.getY(), p.getZ(), 0, 0));
    }

    public static void tryYomiyaiba(ServerPlayer p) {
        if (!canStart(p, KatanaTechnique.YOMIYAIBA)) return;
        if (YomigaeriManager.buffed(p)) {
            YomigaeriManager.yomiyaibaEmpowered(p);
            return;
        }
        consume(p, KatanaTechnique.YOMIYAIBA);
        int level = KatanaSoul.level(p.getMainHandItem());
        // 居合の構え（溜め）→ 抜き打ちの瞬間に黒い斬撃が飛ぶ
        CombatManager.performMove(p, KatanaAction.HEAVY);
        motion(p, S2CMeishiPacket.MOTION_YOMIYAIBA);
        sound(p, SoundEvents.SOUL_ESCAPE, 1.2F, 0.5F);
        sound(p, SoundEvents.WITHER_AMBIENT, 0.4F, 1.6F);
        for (int k = 1; k < 13; k += 3) later(p, k, pl -> pl.serverLevel().sendParticles(BLACK, pl.getX(), pl.getY(0.5), pl.getZ(), 6, 0.5, 0.6, 0.5, 0));
        later(p, 14, pl -> {
            if (!(pl.getMainHandItem().getItem() instanceof KatanaItem)) return;
            Vec3 look = pl.getLookAngle();
            float dmg = baseDamage(pl) * 1.8F + level;
            SlashWaveEntity w = new SlashWaveEntity(ModEntities.SLASH_WAVE.get(), pl.level());
            w.setOwner(pl);
            w.setDamage(dmg);
            w.setWaveScale(1.7F);
            w.setDeathBlade(level >= 4 ? 1 : 0);
            w.setPos(pl.getX() + look.x * 0.8, pl.getY() + 0.25, pl.getZ() + look.z * 0.8);
            w.setDeltaMovement(look.scale(SlashWaveEntity.SPEED * 0.8));
            pl.level().addFreshEntity(w);
            sound(pl, SoundEvents.PLAYER_ATTACK_SWEEP, 1.3F, 0.4F);
            sound(pl, SoundEvents.WITHER_SHOOT, 0.5F, 1.4F);
            sound(pl, SoundEvents.SOUL_ESCAPE, 1.4F, 0.6F);
        });
    }

    // ================================================================== 黄泉蜘蛛（召喚）

    public static final int SPIDER_LIFE = 600;

    public static void tryYomigumo(ServerPlayer p) {
        if (!canStart(p, KatanaTechnique.YOMIGUMO)) return;
        consume(p, KatanaTechnique.YOMIGUMO);
        ItemStack st = p.getMainHandItem();
        int level = KatanaSoul.level(st);
        int pts = KatanaSoul.points(st);
        ServerLevel sl = p.serverLevel();
        // 前に呼んだ子蜘蛛は帰す
        for (SpiritSpiderling old : sl.getEntitiesOfClass(SpiritSpiderling.class, p.getBoundingBox().inflate(64),
                s -> p.getUUID().equals(s.getOwnerUUID()))) old.vanish();
        int count = Math.min(6, 1 + level);
        // 魂の量で強くなる（はじめは弱い）
        float hp = 6F + Math.min(54F, pts / 50F);
        float atk = 1.0F + Math.min(9F, pts / 250F);
        RandomSource r = p.getRandom();
        for (int i = 0; i < count; i++) {
            double a = i * Mth.TWO_PI / count + r.nextDouble() * 0.5;
            double x = p.getX() + Math.cos(a) * 1.6, z = p.getZ() + Math.sin(a) * 1.6;
            SpiritSpiderling s = new SpiritSpiderling(ModEntities.SPIRIT_SPIDERLING.get(), sl);
            s.moveTo(x, p.getY() + 0.1, z, (float) Math.toDegrees(a) - 90F, 0);
            if (!sl.noCollision(s)) {
                // 壁の中なら主の足もとへ
                x = p.getX();
                z = p.getZ();
                s.moveTo(x, p.getY() + 0.1, z, (float) Math.toDegrees(a) - 90F, 0);
            }
            s.setup(p, hp, atk, SPIDER_LIFE + r.nextInt(40));
            sl.addFreshEntity(s);
            // 地面の黄泉の裂け目から這い出る
            sl.sendParticles(ParticleTypes.SCULK_SOUL, x, p.getY() + 0.1, z, 4, 0.2, 0.05, 0.2, 0.02);
            sl.sendParticles(ParticleTypes.SOUL, x, p.getY() + 0.2, z, 6, 0.25, 0.1, 0.25, 0.03);
            sl.sendParticles(BLACK, x, p.getY() + 0.1, z, 8, 0.35, 0.02, 0.35, 0);
        }
        p.swing(InteractionHand.MAIN_HAND, true);
        motion(p, S2CMeishiPacket.MOTION_YOMIGUMO);
        sound(p, SoundEvents.SOUL_ESCAPE, 1.4F, 0.4F);
        sound(p, SoundEvents.SPIDER_AMBIENT, 1.0F, 1.8F);
        sound(p, SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.4F, 1.6F);
    }

    // ================================================================== 蜘蛛陣（反撃）

    public static final int KUMOJIN_TICKS = 240;
    public static final double KUMOJIN_R = 6.0;
    /** 同じ敵に反撃する間 */
    private static final int KUMOJIN_COOLDOWN = 14;

    /** 反撃の連撃: 間隔と回数 */
    private static final int FLURRY_HITS = 4, FLURRY_GAP = 2;

    private static final class Kumojin {
        final int level;
        int ticks;
        /** 刀を持っていない間は、陣を引っ込める（反撃しない） */
        boolean hidden;
        /** 反撃の連撃 {相手, 済んだ回数, 次の tick} と1撃の威力 */
        final List<int[]> flurries = new ArrayList<>();
        final List<Float> flurryDmg = new ArrayList<>();
        final Map<Integer, Vec3> last = new HashMap<>();
        final Map<Integer, Integer> cool = new HashMap<>();
        Kumojin(int level) { this.level = level; }
    }

    private static final Map<UUID, Kumojin> KUMOJIN = new ConcurrentHashMap<>();
    private static boolean countering;

    public static boolean kumojinActive(Entity e) {
        return !e.level().isClientSide && KUMOJIN.containsKey(e.getUUID());
    }

    public static void tryKumojin(ServerPlayer p) {
        if (!canStart(p, KatanaTechnique.KUMOJIN) || KUMOJIN.containsKey(p.getUUID())) return;
        consume(p, KatanaTechnique.KUMOJIN);
        KUMOJIN.put(p.getUUID(), new Kumojin(KatanaSoul.level(p.getMainHandItem())));
        send(p, new S2CMeishiPacket(S2CMeishiPacket.KUMOJIN_OPEN, p.getId(), KUMOJIN_TICKS, p.getX(), p.getY(), p.getZ(), 0, 0));
        p.swing(InteractionHand.MAIN_HAND, true);
        sound(p, SoundEvents.SPIDER_AMBIENT, 1.2F, 0.6F);
        sound(p, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2F, 0.5F);
        sound(p, SoundEvents.WOOL_PLACE, 1.4F, 0.5F);
        p.serverLevel().sendParticles(THREAD, p.getX(), p.getY() + 0.1, p.getZ(), 40, KUMOJIN_R * 0.5, 0.02, KUMOJIN_R * 0.5, 0);
    }

    private static void endKumojin(ServerPlayer p) {
        if (KUMOJIN.remove(p.getUUID()) == null) return;
        send(p, new S2CMeishiPacket(S2CMeishiPacket.KUMOJIN_CLOSE, p.getId(), 0, p.getX(), p.getY(), p.getZ(), 0, 0));
        sound(p, SoundEvents.WOOL_BREAK, 1.0F, 0.6F);
    }

    private static void tickKumojin(ServerPlayer p, Kumojin k) {
        if (!p.isAlive() || ++k.ticks >= KUMOJIN_TICKS) {
            endKumojin(p);
            return;
        }
        ServerLevel sl = p.serverLevel();
        tickFlurries(p, k);
        // 刀を持っていない間は陣が引っ込む
        boolean holding = p.getMainHandItem().getItem() instanceof KatanaItem;
        if (holding == k.hidden) {
            k.hidden = !holding;
            send(p, new S2CMeishiPacket(S2CMeishiPacket.KUMOJIN_HIDE, p.getId(), k.hidden ? 1 : 0, p.getX(), p.getY(), p.getZ(), 0, 0));
            sound(p, k.hidden ? SoundEvents.WOOL_BREAK : SoundEvents.WOOL_PLACE, 0.9F, k.hidden ? 0.8F : 0.6F);
        }
        if (k.hidden) {
            k.last.clear();
            return;
        }
        double r = KUMOJIN_R;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (Entity e : sl.getEntities(p, p.getBoundingBox().inflate(r + 1, 3, r + 1), e -> e.isAlive() && !e.isSpectator())) {
            double dx = e.getX() - p.getX(), dz = e.getZ() - p.getZ();
            if (e instanceof Projectile pr) {
                // 飛んでくる攻撃: 巣の糸が絡めとって斬り落とす
                if (dx * dx + dz * dz > (r + 1) * (r + 1)) continue;
                Entity owner = pr.getOwner();
                if (owner == p || (owner != null && owner.isAlliedTo(p)) || pr.onGround()) continue;
                if (owner instanceof net.minecraft.world.entity.player.Player) continue;
                Vec3 to = p.position().add(0, 1, 0).subtract(pr.position());
                if (pr.getDeltaMovement().dot(to) <= 0) continue;
                cutProjectile(p, pr);
                continue;
            }
            if (!(e instanceof LivingEntity le) || !isFoe(p, le) || dx * dx + dz * dz > r * r) continue;
            seen.add(e.getId());
            Vec3 pos = e.position();
            Vec3 prev = k.last.put(e.getId(), pos);
            int cd = k.cool.getOrDefault(e.getId(), 0);
            // 振動: 巣の上で動いた（入ってきた）
            boolean moved = prev == null || pos.distanceToSqr(prev) > 0.0016 || le.swinging;
            if (moved && cd <= k.ticks) {
                counterStrike(p, k, le, 1F);
            }
        }
        k.last.keySet().retainAll(seen);
        if (k.ticks % 4 == 0) sl.sendParticles(THREAD, p.getX(), p.getY() + 0.05, p.getZ(), 2, r * 0.45, 0.01, r * 0.45, 0);
    }

    /** 振動の主へ、刀で斬りかかる（連撃）。巣が受け止めた攻撃の返しも同じ */
    private static void counterStrike(ServerPlayer p, Kumojin k, LivingEntity t, float mult) {
        k.cool.put(t.getId(), k.ticks + KUMOJIN_COOLDOWN);
        float total = (baseDamage(p) * 0.9F + 1.5F * k.level) * mult * 1.4F;
        k.flurries.add(new int[] {t.getId(), 0, k.ticks});
        k.flurryDmg.add(total / FLURRY_HITS);
        t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 25, 2, false, true));
        Vec3 c = t.position().add(0, t.getBbHeight() * 0.5, 0);
        send(p, new S2CMeishiPacket(S2CMeishiPacket.KUMOJIN_COUNTER, p.getId(), 0, c.x, c.y, c.z, t.getId(), 0));
        p.swing(InteractionHand.MAIN_HAND, true);
        sound(p, SoundEvents.ARMOR_EQUIP_IRON, 0.6F, 2.0F);
        tickFlurries(p, k); // 1撃目はすぐ
    }

    private static void tickFlurries(ServerPlayer p, Kumojin k) {
        ServerLevel sl = p.serverLevel();
        for (int i = k.flurries.size() - 1; i >= 0; i--) {
            int[] f = k.flurries.get(i);
            if (f[2] > k.ticks) continue;
            Entity e = sl.getEntity(f[0]);
            if (!(e instanceof LivingEntity t) || !t.isAlive() || t.distanceToSqr(p) > 196) {
                k.flurries.remove(i);
                k.flurryDmg.remove(i);
                continue;
            }
            int n = f[1]++;
            boolean last = f[1] >= FLURRY_HITS;
            f[2] = k.ticks + FLURRY_GAP;
            t.invulnerableTime = 0;
            countering = true;
            try {
                if (t.hurt(p.damageSources().playerAttack(p), k.flurryDmg.get(i) * (last ? 1.5F : 1F))) {
                    SoulBind.strike(p, t, last ? 0.6F : 0.25F);
                    CombatManager.addUltGauge(p, CombatManager.ULT_PER_HIT * 0.3F);
                }
            } finally {
                countering = false;
            }
            t.invulnerableTime = 0;
            t.setDeltaMovement(0, Math.min(0, t.getDeltaMovement().y), 0);
            t.hurtMarked = true;
            Vec3 c = t.position().add(0, t.getBbHeight() * 0.5, 0);
            sl.sendParticles(BLACK, c.x, c.y, c.z, 6, 0.3, 0.35, 0.3, 0);
            if (n % 2 == 0) sl.sendParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 1, 0.2, 0.2, 0.2, 0);
            sl.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 1.3F + n * 0.12F);
            p.swing(InteractionHand.MAIN_HAND, true);
            if (last) {
                sl.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.9F, 1.1F);
                sl.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.SPIDER_HURT, SoundSource.PLAYERS, 0.6F, 1.5F);
                sl.sendParticles(ParticleTypes.SOUL, c.x, c.y, c.z, 6, 0.3, 0.4, 0.3, 0.03);
                Vec3 push = t.position().subtract(p.position()).multiply(1, 0, 1);
                if (push.lengthSqr() > 1e-4) t.knockback(0.6, -push.x, -push.z);
                k.flurries.remove(i);
                k.flurryDmg.remove(i);
            }
        }
    }

    private static void cutProjectile(ServerPlayer p, Projectile pr) {
        ServerLevel sl = p.serverLevel();
        sl.sendParticles(THREAD, pr.getX(), pr.getY(), pr.getZ(), 10, 0.2, 0.2, 0.2, 0);
        sl.sendParticles(ParticleTypes.SMOKE, pr.getX(), pr.getY(), pr.getZ(), 6, 0.1, 0.1, 0.1, 0.02);
        sl.playSound(null, pr.getX(), pr.getY(), pr.getZ(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 1.0F, 1.4F);
        sl.playSound(null, pr.getX(), pr.getY(), pr.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F, 1.8F);
        send(p, new S2CMeishiPacket(S2CMeishiPacket.KUMOJIN_COUNTER, p.getId(), 1, pr.getX(), pr.getY(), pr.getZ(), -1, 0));
        p.swing(InteractionHand.MAIN_HAND, true);
        pr.discard();
    }

    /** 蜘蛛陣の間に受けた攻撃は、巣が受け止めて返す（回数の制限なし） */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttacked(LivingAttackEvent event) {
        if (countering || !(event.getEntity() instanceof ServerPlayer p)) return;
        Kumojin k = KUMOJIN.get(p.getUUID());
        if (k == null || k.hidden) return;
        Entity direct = event.getSource().getDirectEntity();
        Entity attacker = event.getSource().getEntity();
        if (direct == null && attacker == null) return; // 落下・炎などは返せない
        if (attacker instanceof net.minecraft.world.entity.player.Player) return;
        event.setCanceled(true);
        if (direct instanceof Projectile pr && direct != attacker) cutProjectile(p, pr);
        if (attacker instanceof LivingEntity le && le != p && le.distanceToSqr(p) < 144) counterStrike(p, k, le, 1.3F);
    }

    // ================================================================== 月輪八脚

    public static final int GETSURIN_TICKS = 46;
    public static final double GETSURIN_R = 8.0;

    private static final class Getsurin {
        final int level;
        /** 奥義「冥糸・黄泉還り」の強化中: 脚が12本、月の輪が光波になって飛ぶ */
        final boolean empowered;
        int ticks;
        Getsurin(int level, boolean empowered) {
            this.level = level;
            this.empowered = empowered;
        }
    }

    /** 強化した月輪八脚の脚の数 */
    public static final int GETSURIN_LEGS_EMPOWERED = 12;

    private static final Map<UUID, Getsurin> GETSURIN = new ConcurrentHashMap<>();

    public static void tryGetsurin(ServerPlayer p) {
        if (!canStart(p, KatanaTechnique.GETSURIN)) return;
        consume(p, KatanaTechnique.GETSURIN);
        boolean emp = YomigaeriManager.buffed(p);
        GETSURIN.put(p.getUUID(), new Getsurin(KatanaSoul.level(p.getMainHandItem()), emp));
        send(p, new S2CMeishiPacket(S2CMeishiPacket.GETSURIN_START, p.getId(), GETSURIN_TICKS, p.getX(), p.getY(), p.getZ(), emp ? 1 : 0, p.getYRot()));
        if (emp) {
            sound(p, SoundEvents.WARDEN_ROAR, 0.6F, 1.6F);
            sound(p, SoundEvents.SPIDER_AMBIENT, 1.5F, 0.3F);
        }
        sound(p, SoundEvents.SPIDER_AMBIENT, 1.5F, 0.4F);
        sound(p, SoundEvents.SOUL_ESCAPE, 1.4F, 0.5F);
        sound(p, SoundEvents.WARDEN_HEARTBEAT, 1.0F, 1.4F);
    }

    private static void tickGetsurin(ServerPlayer p, Getsurin g) {
        g.ticks++;
        if (!p.isAlive() || g.ticks > GETSURIN_TICKS) {
            GETSURIN.remove(p.getUUID());
            return;
        }
        // 脚を広げている間は動かない
        p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
        p.hurtMarked = true;
        ServerLevel sl = p.serverLevel();
        RandomSource r = p.getRandom();
        int t = g.ticks;
        if (t == 6) {
            sound(p, SoundEvents.SPIDER_STEP, 1.5F, 0.4F);
            sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.4F);
        }
        if (g.empowered) {
            tickGetsurinEmpowered(p, g, t);
            return;
        }
        if (t >= 8 && t <= 38) {
            int n = t >= 20 ? 2 : 1;
            List<LivingEntity> foes = sl.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(GETSURIN_R, 3, GETSURIN_R),
                    e -> isFoe(p, e) && e.distanceToSqr(p) < GETSURIN_R * GETSURIN_R * 1.2);
            for (int i = 0; i < n; i++) {
                Vec3 c;
                if (!foes.isEmpty() && r.nextFloat() < 0.6F) {
                    LivingEntity f = foes.get(r.nextInt(foes.size()));
                    c = f.position().add((r.nextDouble() - 0.5) * 1.2, f.getBbHeight() * (0.3 + r.nextDouble() * 0.5), (r.nextDouble() - 0.5) * 1.2);
                } else {
                    double a = r.nextDouble() * Mth.TWO_PI, d = 1.5 + r.nextDouble() * (GETSURIN_R - 1.5);
                    c = p.position().add(Math.cos(a) * d, 0.3 + r.nextDouble() * 2.4, Math.sin(a) * d);
                }
                float size = 1.1F + r.nextFloat() * 1.9F;
                moonSlash(p, g, c, (float) (r.nextDouble() * 360), size, (t * 2 + i) % 8, 1F);
            }
        }
        if (t == 40) {
            // 締め: 大きな月の輪が八方へ
            for (int i = 0; i < 8; i++) {
                double a = i * Mth.TWO_PI / 8 + r.nextDouble() * 0.3;
                Vec3 c = p.position().add(Math.cos(a) * 4.0, 1.1, Math.sin(a) * 4.0);
                moonSlash(p, g, c, (float) Math.toDegrees(a) + 90F, 3.6F, i, 1.6F);
            }
            sound(p, SoundEvents.PLAYER_ATTACK_STRONG, 1.4F, 0.5F);
            sound(p, SoundEvents.WITHER_SHOOT, 0.5F, 1.8F);
            sound(p, SoundEvents.ARMOR_EQUIP_IRON, 1.0F, 1.7F);
        }
    }

    /** 強化した月輪八脚: 12本の脚が月の輪を光波として撃ち出す（数も多い）。締めは全方位へ大きな月の輪 */
    private static void tickGetsurinEmpowered(ServerPlayer p, Getsurin g, int t) {
        ServerLevel sl = p.serverLevel();
        RandomSource r = p.getRandom();
        int legs = GETSURIN_LEGS_EMPOWERED;
        if (t == 6) {
            sound(p, SoundEvents.SPIDER_STEP, 1.5F, 0.3F);
            sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.3F);
        }
        if (t >= 8 && t <= 38) {
            int n = t >= 20 ? 3 : 2;
            List<LivingEntity> foes = sl.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(28, 8, 28),
                    e -> isFoe(p, e) && e.distanceToSqr(p) < 28 * 28);
            for (int i = 0; i < n; i++) {
                int leg = (t * 3 + i) % legs;
                // 脚の先（背中の上）から撃ち出す
                double la = Math.toRadians(p.getYRot()) + (leg < legs / 2 ? -1 : 1) * (0.35 + (leg % (legs / 2)) * 0.42);
                Vec3 from = p.position().add(-Math.sin(la) * 1.6, 2.4 + r.nextDouble() * 0.8, Math.cos(la) * 1.6);
                Vec3 dir;
                if (!foes.isEmpty() && r.nextFloat() < 0.7F) {
                    LivingEntity f = foes.get(r.nextInt(foes.size()));
                    dir = f.position().add(0, f.getBbHeight() * 0.5, 0).subtract(from).normalize();
                } else {
                    double a = r.nextDouble() * Mth.TWO_PI;
                    dir = new Vec3(Math.cos(a), -0.08 - r.nextDouble() * 0.12, Math.sin(a)).normalize();
                }
                float size = 1.1F + r.nextFloat() * 0.9F;
                // 脚が振り抜く所（見た目）
                Vec3 c = from.add(dir.scale(1.4));
                send(p, new S2CMeishiPacket(S2CMeishiPacket.GETSURIN_SLASH, p.getId(), leg, c.x, c.y, c.z, (float) (r.nextDouble() * 360), size * 0.8F));
                moonWave(p, g, from, dir, (float) (r.nextDouble() * 160 - 80), size, 1F);
            }
            if (t % 3 == 0) sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.9F + r.nextFloat() * 0.5F);
        }
        if (t == 40) {
            // 締め: 大きな月の輪が全方位へ
            for (int i = 0; i < legs; i++) {
                double a = i * Mth.TWO_PI / legs;
                Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
                moonWave(p, g, p.position().add(dir.scale(1.2)).add(0, 0.6, 0), dir, i % 2 == 0 ? 0F : 35F, 2.8F, 1.7F);
            }
            sound(p, SoundEvents.PLAYER_ATTACK_STRONG, 1.5F, 0.4F);
            sound(p, SoundEvents.WITHER_SHOOT, 0.6F, 1.5F);
            sound(p, SoundEvents.WARDEN_SONIC_BOOM, 0.5F, 1.6F);
        }
    }

    /** 飛ぶ月の輪（光波） */
    private static void moonWave(ServerPlayer p, Getsurin g, Vec3 from, Vec3 dir, float roll, float size, float mult) {
        SlashWaveEntity w = new SlashWaveEntity(ModEntities.SLASH_WAVE.get(), p.level());
        w.setOwner(p);
        w.setDamage((baseDamage(p) * 0.5F + 0.7F * g.level) * mult);
        w.setWaveScale(size);
        w.setStyle(SlashWaveEntity.STYLE_MOON);
        w.setRoll(roll);
        w.setPos(from.x, from.y - 0.6 * size, from.z);
        w.setDeltaMovement(dir.scale(SlashWaveEntity.SPEED * 0.7));
        p.level().addFreshEntity(w);
    }

    /** 月の輪の斬撃 1つ */
    private static void moonSlash(ServerPlayer p, Getsurin g, Vec3 c, float roll, float size, int leg, float mult) {
        ServerLevel sl = p.serverLevel();
        send(p, new S2CMeishiPacket(S2CMeishiPacket.GETSURIN_SLASH, p.getId(), leg, c.x, c.y, c.z, roll, size));
        float dmg = (baseDamage(p) * 0.45F + 0.6F * g.level) * mult;
        double reach = size * 0.95;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(reach + 1), e -> isFoe(p, e))) {
            Vec3 ec = e.position().add(0, e.getBbHeight() * 0.5, 0);
            if (ec.distanceTo(c) > reach + e.getBbWidth() * 0.5) continue;
            e.invulnerableTime = 0;
            if (e.hurt(p.damageSources().playerAttack(p), dmg)) {
                SoulBind.strike(p, e, 0.25F * mult);
                CombatManager.addUltGauge(p, CombatManager.ULT_PER_HIT * 0.2F);
            }
            e.invulnerableTime = 0;
        }
        sl.sendParticles(BLACK, c.x, c.y, c.z, 4, size * 0.3, size * 0.3, size * 0.3, 0);
        if (sl.random.nextInt(3) == 0) sl.sendParticles(VIOLET, c.x, c.y, c.z, 2, size * 0.3, size * 0.3, size * 0.3, 0);
        sl.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F, 1.2F + sl.random.nextFloat() * 0.6F);
    }

    // ------------------------------------------------------------------ 毎tick

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Kumojin k = KUMOJIN.get(p.getUUID());
        if (k != null) tickKumojin(p, k);
        Getsurin g = GETSURIN.get(p.getUUID());
        if (g != null) tickGetsurin(p, g);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        KUMOJIN.remove(event.getEntity().getUUID());
        GETSURIN.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangeDim(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            endKumojin(p);
            GETSURIN.remove(p.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        KUMOJIN.clear();
        GETSURIN.clear();
        PENDING.clear();
    }

}
