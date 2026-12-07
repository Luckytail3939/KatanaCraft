package luckytail.katanacraft.client.jinrai;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;

/**
 * 迅雷降臨で世界が遅くなっている間、周りの生き物の動きをなめらかに見せる。
 *
 * サーバーが遅くなると位置の知らせが届く間隔が長くなるが、手元では知らせを受けるたびに
 * 「3tick で次の位置へ移る」ので、動いては止まる、を繰り返してカクついて見える。
 * 新しい位置の知らせが来たら、移る時間を「次の知らせまでの見込みの時間」に延ばして、
 * 止まらずに動き続けるようにする（位置そのものはサーバーのまま）。
 */
public final class SmoothSlow {
    private SmoothSlow() {}

    // LivingEntity の補間の欄（名前で見つからなければ、並び順「int, double×6, int」で探す）
    private static Field lerpSteps, lerpX, lerpY, lerpZ, lyHeadRot, lerpHeadSteps;
    private static boolean tried, ok;

    private record Target(double x, double y, double z, double head) {}

    private static final Map<Integer, Target> LAST = new HashMap<>();

    private static void resolve() {
        if (tried) return;
        tried = true;
        try {
            lerpSteps = LivingEntity.class.getDeclaredField("lerpSteps");
            lerpX = LivingEntity.class.getDeclaredField("lerpX");
            lerpY = LivingEntity.class.getDeclaredField("lerpY");
            lerpZ = LivingEntity.class.getDeclaredField("lerpZ");
            lyHeadRot = LivingEntity.class.getDeclaredField("lyHeadRot");
            lerpHeadSteps = LivingEntity.class.getDeclaredField("lerpHeadSteps");
        } catch (Throwable notDev) {
            // 配布版（名前が変わっている）: 並び順で探す
            Field[] fs = LivingEntity.class.getDeclaredFields();
            for (int i = 0; i + 7 < fs.length; i++) {
                if (!isInst(fs[i], int.class)) continue;
                boolean run = true;
                for (int k = 1; k <= 6; k++) run &= isInst(fs[i + k], double.class);
                if (!run || !isInst(fs[i + 7], int.class)) continue;
                lerpSteps = fs[i];
                lerpX = fs[i + 1];
                lerpY = fs[i + 2];
                lerpZ = fs[i + 3];
                lyHeadRot = fs[i + 6];
                lerpHeadSteps = fs[i + 7];
                break;
            }
        }
        if (lerpSteps == null) return;
        for (Field f : new Field[] {lerpSteps, lerpX, lerpY, lerpZ, lyHeadRot, lerpHeadSteps}) f.setAccessible(true);
        ok = true;
    }

    private static boolean isInst(Field f, Class<?> type) {
        return f.getType() == type && !Modifier.isStatic(f.getModifiers());
    }

    /** 毎 tick の始め（生き物が動く前）に呼ぶ。slow = 周りの時間の遅さ（0 = 普通） */
    public static void tick(float slow) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || slow <= 0.01F) {
            LAST.clear();
            return;
        }
        resolve();
        if (!ok) return;
        // 生き物の位置の知らせは、だいたいサーバーの 3tick ごと → 手元では 3 / (1 - 遅さ) tick ごと
        int steps = Math.max(3, Math.round(3F / Math.max(0.05F, 1F - slow)));
        try {
            for (Entity e : level.entitiesForRendering()) {
                if (!(e instanceof LivingEntity le) || e instanceof Player || e.distanceToSqr(mc.player) > 96 * 96) continue;
                Target now = new Target(lerpX.getDouble(le), lerpY.getDouble(le), lerpZ.getDouble(le), lyHeadRot.getDouble(le));
                Target old = LAST.put(le.getId(), now);
                if (old != null && old.equals(now)) continue; // 新しい知らせは来ていない
                if (lerpSteps.getInt(le) > 0) lerpSteps.setInt(le, steps);
                if (old == null || old.head() != now.head()) {
                    if (lerpHeadSteps.getInt(le) > 0) lerpHeadSteps.setInt(le, steps);
                }
            }
        } catch (Throwable ignored) {
        }
        if (LAST.size() > 512) LAST.clear();
    }
}
