package luckytail.katanacraft.combat;

import luckytail.katanacraft.item.KusarihebiItem;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/**
 * 鎖蛇の、鞭の形態の通常攻撃（サーバー側）。KatanaMoves の代わりに呼ばれる。
 * ふだんは刀の長さに縮んでいて、振る瞬間に伸び、振り終わると縮んで噛み合う（伸び縮みの時間は KusariPlan の Clip。
 * 縮む時の噛み合う音は、刃の動きに合わせて KusariClient が鳴らす）。
 * 刀の時より遠く（5m）まで届き、毒が残っていれば、当たるたびに「蛇毒」が 1 段階重なる。壁の向こうには届かない。
 * 当たりの tick は、KusariPlan の振りで、鞭の中ほどが正面を通る時に合わせてある。
 */
public final class KusariMoves {
    private KusariMoves() {}

    private static final double REACH = KusariPlan.REACH + 0.3;

    public static void tick(ServerPlayer p, KatanaAction action, int t) {
        switch (action) {
            // 右上から左下へ
            case LIGHT_1 -> {
                if (t == 1) rattle(p, 1.3F);
                if (t == 5) whoosh(p, 1.0F, 1.15F);
                if (t == 7) hit(p, 150, 0.9F, 0.2F);
            }
            // 左下から右上へ
            case LIGHT_2 -> {
                if (t == 2) whoosh(p, 1.0F, 1.3F);
                if (t == 4) hit(p, 150, 0.9F, 0.2F);
            }
            // 頭上から正面へ叩きつける
            case LIGHT_3 -> {
                if (t == 2) rattle(p, 0.9F);
                if (t == 6) whoosh(p, 1.1F, 0.85F);
                if (t == 9) slam(p, 1.5F, 0.4F);
            }
            // 溜めて、横一文字
            case HEAVY -> {
                if (t == 1) rattle(p, 0.8F);
                if (t == 7) rattle(p, 0.6F);
                if (t == 13) whoosh(p, 1.2F, 0.7F);
                if (t == 16) {
                    hit(p, 250, 1.8F, 0.9F);
                    AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.9F, 0.8F);
                }
            }
            // 頭の上で振り回す（全周・3 回）
            case FLURRY -> {
                if (t == 1) rattle(p, 1.1F);
                if (t == 4 || t == 7 || t == 10) whoosh(p, 1.0F, 1.0F + t * 0.03F);
                if (t == 6 || t == 9 || t == 12) hit(p, 360, 0.7F, t == 12 ? 0.5F : 0.05F);
            }
            // 突っ込みながら薙ぎ、返し、叩きつける
            case DASH_STORM -> {
                if (t == 1) rattle(p, 0.8F);
                if (t == 10) {
                    AttackHelper.lunge(p, 2.1, 0.05);
                    AttackHelper.particles(p, ParticleTypes.CLOUD, 10, 0.3, 0.05);
                    AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_NODAMAGE, 1.0F, 0.5F);
                }
                if (t == 11) whoosh(p, 1.1F, 0.85F);
                if (t == 13) hit(p, 220, 1.0F, 0.1F);
                if (t == 16) whoosh(p, 1.1F, 0.95F);
                if (t == 18) hit(p, 220, 1.0F, 0.1F);
                if (t == 21) rattle(p, 0.7F);
                if (t == 24) whoosh(p, 1.2F, 0.65F);
                if (t == 27) slam(p, 1.6F, 0.9F);
            }
            default -> {
            }
        }
    }

    private static int hit(ServerPlayer p, double arc, float mult, float kb) {
        return AttackHelper.whip(p, REACH, arc, mult, kb, e -> KusarihebiItem.bite(p, e, 1));
    }

    private static void slam(ServerPlayer p, float mult, float kb) {
        hit(p, 34, mult, kb);
        AttackHelper.sound(p, SoundEvents.CHAIN_BREAK, 1.1F, 0.6F);
        AttackHelper.sound(p, SoundEvents.GENERIC_EXPLODE, 0.25F, 1.8F);
        Vec3 c = p.position().add(AttackHelper.flatLook(p).scale(REACH * 0.75));
        p.serverLevel().sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.1, c.z, 6, 0.5, 0.05, 0.5, 0.03);
    }

    /** 振る音 */
    public static void whoosh(ServerPlayer p, float volume, float pitch) {
        AttackHelper.sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, volume, pitch);
        AttackHelper.sound(p, SoundEvents.CHAIN_FALL, volume * 0.8F, pitch + 0.3F);
    }

    /** 掛け金と鎖の鳴る音 */
    private static void rattle(ServerPlayer p, float pitch) {
        AttackHelper.sound(p, SoundEvents.CHAIN_STEP, 0.9F, pitch);
    }
}
