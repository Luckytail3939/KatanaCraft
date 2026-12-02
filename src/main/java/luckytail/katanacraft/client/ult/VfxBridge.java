package luckytail.katanacraft.client.ult;

import luckytail.katanacraft.Katanacraft;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * AAA Particles（Effekseer）でエフェクトを出す窓口。
 *
 * AAA Particles が入っていない、またはエフェクトのファイルが無いときは何もしないで false を返す。
 * その場合は UltRenderer の代わりの演出（手描きの光）が使われる。
 * AAA Particles を直接参照しないので、このmodは AAA Particles 無しでも起動できる。
 *
 * ■ エフェクトの置き場所
 *   src/main/resources/assets/katanacraft/effeks/<名前>.efkefc
 *   （Effekseer で .efkproj を作ったら「出力 → efkefc」で書き出し、テクスチャ等も同じフォルダの下に置く）
 *
 * ■ 向き
 *   エフェクトは Effekseer の +Z（前）を、技を放つ方向として作る。
 *   こちらでマイクラの向き（yaw）に合わせて回す。
 */
public final class VfxBridge {
    private VfxBridge() {}

    private static boolean tried;
    private static boolean available;
    private static Constructor<?> infoCtor;
    private static Method cloneM, positionM, rotationM, scaleM, addParticleM;
    private static final Map<String, Boolean> EXISTS = new HashMap<>();

    private static final String[] PACKAGES = {
            "mod.chloeprime.aaaparticles.api.common.",
            "cn.chloeprime.aaaparticles.api.common.",
    };

    private static void init() {
        if (tried) return;
        tried = true;
        for (String pkg : PACKAGES) {
            try {
                Class<?> info = Class.forName(pkg + "ParticleEmitterInfo");
                Class<?> level = Class.forName(pkg + "AAALevel");
                infoCtor = info.getConstructor(ResourceLocation.class);
                cloneM = info.getMethod("clone");
                positionM = find(info, "position", 3);
                rotationM = find(info, "rotation", 3);
                scaleM = find(info, "scale", 1);
                for (Method m : level.getMethods()) {
                    if (m.getName().equals("addParticle") && m.getParameterCount() == 3
                            && Level.class.isAssignableFrom(m.getParameterTypes()[0])) addParticleM = m;
                }
                available = positionM != null && addParticleM != null;
                if (available) {
                    Katanacraft.LOGGER.info("[KatanaCraft] AAA Particles found ({})", pkg);
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        Katanacraft.LOGGER.info("[KatanaCraft] AAA Particles not found: using built-in effects");
    }

    private static Method find(Class<?> c, String name, int params) {
        for (Method m : c.getMethods()) if (m.getName().equals(name) && m.getParameterCount() == params) return m;
        return null;
    }

    /** AAA Particles が入っていて、assets/katanacraft/effeks/<name>.efkefc があるか */
    public static boolean has(String name) {
        init();
        if (!available) return false;
        return EXISTS.computeIfAbsent(name, n -> Minecraft.getInstance().getResourceManager()
                .getResource(ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "effeks/" + n + ".efkefc")).isPresent());
    }

    /** リソースの再読み込みで、ファイルの有無を調べ直す */
    public static void clearCache() {
        EXISTS.clear();
    }

    public static boolean play(String name, Vec3 pos, float yawDeg, float scale) {
        return play(name, pos, yawDeg, 0F, scale);
    }

    /** エフェクトを出す。出せたら true */
    public static boolean play(String name, Vec3 pos, float yawDeg, float pitchDeg, float scale) {
        if (!has(name)) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        try {
            Object info = infoCtor.newInstance(ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, name));
            info = cloneM.invoke(info);
            info = call(positionM, info, pos.x, pos.y, pos.z);
            if (rotationM != null) info = call(rotationM, info, pitchDeg * Mth.DEG_TO_RAD, -yawDeg * Mth.DEG_TO_RAD, 0F);
            if (scaleM != null) info = call(scaleM, info, scale);
            addParticleM.invoke(null, mc.level, true, info);
            return true;
        } catch (Throwable t) {
            Katanacraft.LOGGER.warn("[KatanaCraft] failed to play effek {}: {}", name, t.toString());
            EXISTS.put(name, false);
            return false;
        }
    }

    /** 引数の型（float / double）に合わせて呼ぶ。戻り値が無ければ同じ info を返す */
    private static Object call(Method m, Object target, double... args) throws Exception {
        Class<?>[] types = m.getParameterTypes();
        Object[] a = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            a[i] = types[i] == float.class || types[i] == Float.class ? (Object) (float) args[i] : (Object) args[i];
        }
        Object r = m.invoke(target, a);
        return r != null && m.getReturnType().isInstance(r) && m.getReturnType() != void.class ? r : target;
    }
}
