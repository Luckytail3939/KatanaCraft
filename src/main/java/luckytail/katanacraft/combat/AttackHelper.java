package luckytail.katanacraft.combat;

import luckytail.katanacraft.item.KatanaStats;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 斬撃判定・演出の共通処理 */
public final class AttackHelper {
    private AttackHelper() {}

    /** 水平方向の視線ベクトル（正規化済み） */
    public static Vec3 flatLook(ServerPlayer p) {
        float yaw = p.getYRot() * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
    }

    /**
     * 扇形の斬撃判定。
     * @param range    届く距離（ブロック）
     * @param arcDeg   扇の角度（360で全周）
     * @param mult     攻撃力倍率（プレイヤーの攻撃力属性に掛ける）
     * @param kb       ノックバック強度
     * @return 命中数
     */
    public static int slash(ServerPlayer p, double range, double arcDeg, float mult, float kb) {
        int hits = strike(p, range, arcDeg, mult, kb, false, null);
        p.swing(InteractionHand.MAIN_HAND, true);
        return hits;
    }

    /**
     * 鞭の判定（鎖蛇）: 扇形の斬撃と同じ。ただし壁の向こうには届かず、高低差に少し強い。腕を振る動きは出さない。
     * @param onHit 当たった敵ごとに呼ぶ
     */
    public static int whip(ServerPlayer p, double range, double arcDeg, float mult, float kb, java.util.function.Consumer<LivingEntity> onHit) {
        return strike(p, range, arcDeg, mult, kb, true, onHit);
    }

    private static int strike(ServerPlayer p, double range, double arcDeg, float mult, float kb, boolean whip,
                              @javax.annotation.Nullable java.util.function.Consumer<LivingEntity> onHit) {
        ServerLevel level = p.serverLevel();
        range += YomigaeriManager.reachBonus(p);   // 奥義「冥糸・黄泉還り」の大太刀
        Vec3 look = flatLook(p);
        ItemStack stack = p.getMainHandItem();
        float base = (float) p.getAttributeValue(Attributes.ATTACK_DAMAGE);
        double cosHalf = Math.cos(Math.toRadians(arcDeg / 2.0));
        int fire = EnchantmentHelper.getFireAspect(p);
        AABB box = p.getBoundingBox().inflate(range, whip ? 1.6 : 1.0, range);
        // 頭上を飛ぶ大きな鳥（フレースヴェルグ）は、少し高い所まで届く
        AABB tall = p.getBoundingBox().inflate(range, 3.5, range);

        int hits = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, tall,
                t -> t != p && t.isAlive() && !p.isAlliedTo(t) && !t.isSpectator()
                        && (t instanceof luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity || t.getBoundingBox().intersects(box))
                        && !(t instanceof TamableAnimal ta && ta.isOwnedBy(p)))) {
            Vec3 to = e.position().subtract(p.position());
            Vec3 flat = new Vec3(to.x, 0, to.z);
            double dist = flat.length();
            if (dist - e.getBbWidth() / 2.0 > range) continue;
            if (whip ? !inWhip(flat, dist, e.getBbWidth() / 2.0, look, cosHalf, arcDeg) : arcDeg < 360 && dist > 0.6 && flat.normalize().dot(look) < cosHalf) continue;
            if (whip && !p.hasLineOfSight(e)) continue;

            float dmg = base * mult * KatanaStats.sharpnessMultiplier(stack) // 切れ味
                    + EnchantmentHelper.getDamageBonus(stack, e.getMobType()) * Math.min(1F, mult);
            e.invulnerableTime = 0; // 連撃を通すため無敵時間を解除
            if (e.hurt(p.damageSources().playerAttack(p), dmg)) {
                hits++;
                if (kb > 0) {
                    e.knockback(kb, Mth.sin(p.getYRot() * Mth.DEG_TO_RAD), -Mth.cos(p.getYRot() * Mth.DEG_TO_RAD));
                }
                if (fire > 0) e.setSecondsOnFire(fire * 4);
                EnchantmentHelper.doPostDamageEffects(p, e);
                if (onHit != null) onHit.accept(e);
                level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY(0.6), e.getZ(), 8, 0.2, 0.2, 0.2, 0.3);
            }
        }
        // ヒュドラの首（部位の当たり判定）
        for (luckytail.katanacraft.entity.hydra.HydraHeadPart part : level.getEntitiesOfClass(luckytail.katanacraft.entity.hydra.HydraHeadPart.class, tall,
                t -> t.isPickable())) {
            Vec3 to = part.position().subtract(p.position());
            Vec3 flat = new Vec3(to.x, 0, to.z);
            double dist = flat.length();
            if (dist - part.getBbWidth() / 2.0 > range) continue;
            if (arcDeg < 360 && dist > 0.6 && flat.normalize().dot(look) < cosHalf) continue;
            float dmg = base * mult * KatanaStats.sharpnessMultiplier(stack);
            if (part.hurt(p.damageSources().playerAttack(p), dmg)) {
                hits++;
                level.sendParticles(ParticleTypes.CRIT, part.getX(), part.getY() + 1, part.getZ(), 8, 0.3, 0.3, 0.3, 0.3);
            }
        }
        if (hits > 0) {
            CombatManager.addUltGauge(p, hits * CombatManager.ULT_PER_HIT);
            luckytail.katanacraft.soul.SoulEvents.damageKatana(p, stack, 1); // 耐久が尽きると「折れた刀」になる
        }
        return hits;
    }

    /** 鞭の届く範囲か。狭い扇（叩きつけ）は、近くでも鞭の幅の分は当たる */
    private static boolean inWhip(Vec3 flat, double dist, double half, Vec3 look, double cosHalf, double arcDeg) {
        double along = flat.dot(look);
        if (arcDeg < 90) {
            double side = Math.sqrt(Math.max(0, dist * dist - along * along));
            return along > -half && side <= 0.8 + half;
        }
        return dist < 0.6 + half || along / dist >= cosHalf;
    }

    /** 正面に剣閃パーティクル */
    public static void sweepFx(ServerPlayer p, double forward, int count) {
        Vec3 look = flatLook(p);
        p.serverLevel().sendParticles(ParticleTypes.SWEEP_ATTACK,
                p.getX() + look.x * forward, p.getY(0.55), p.getZ() + look.z * forward,
                count, 0.3, 0.1, 0.3, 0.0);
    }

    /** 周囲に剣閃パーティクル（全周攻撃用） */
    public static void ringFx(ServerPlayer p, double radius, int points) {
        ServerLevel level = p.serverLevel();
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            level.sendParticles(ParticleTypes.SWEEP_ATTACK,
                    p.getX() + Math.cos(a) * radius, p.getY(0.5), p.getZ() + Math.sin(a) * radius,
                    1, 0, 0, 0, 0);
        }
    }

    public static void particles(ServerPlayer p, ParticleOptions type, int count, double spread, double speed) {
        p.serverLevel().sendParticles(type, p.getX(), p.getY(0.6), p.getZ(), count, spread, spread * 0.6, spread, speed);
    }

    public static void sound(ServerPlayer p, SoundEvent sound, float volume, float pitch) {
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    /** 視線方向（水平）へ移動させる。負の値で後退。サーバーから速度を同期する */
    public static void lunge(ServerPlayer p, double horizontal, double vertical) {
        Vec3 look = flatLook(p);
        p.setDeltaMovement(look.x * horizontal, vertical, look.z * horizontal);
        p.hurtMarked = true; // プレイヤーへ速度パケットを送らせる
    }
}
