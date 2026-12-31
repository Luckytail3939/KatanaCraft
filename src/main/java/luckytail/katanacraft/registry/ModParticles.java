package luckytail.katanacraft.registry;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.particle.FxParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** 奥義の演出に使う粒子 */
public final class ModParticles {
    private ModParticles() {}

    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, Katanacraft.MODID);

    /** 光の粒 */
    public static final RegistryObject<ParticleType<FxParticleOptions>> GLOW = PARTICLES.register("glow", FxParticleOptions::newType);
    /** 光るモヤ */
    public static final RegistryObject<ParticleType<FxParticleOptions>> MIST = PARTICLES.register("mist", FxParticleOptions::newType);
    /** 黒い煤・焦げた煙 */
    public static final RegistryObject<ParticleType<FxParticleOptions>> ASH = PARTICLES.register("ash", FxParticleOptions::newType);
    /** 冥界の大穴の縁: 滝のしぶきが霧になって漂う（淡い・大きい） */
    public static final RegistryObject<net.minecraft.core.particles.SimpleParticleType> FALLS_MIST = PARTICLES.register("falls_mist",
            () -> new net.minecraft.core.particles.SimpleParticleType(false));
    /** 水蛟ノ息吹: 体から噴き出す白い蒸気 */
    public static final RegistryObject<net.minecraft.core.particles.SimpleParticleType> STEAM = PARTICLES.register("steam",
            () -> new net.minecraft.core.particles.SimpleParticleType(false));
    /** ヒュドラの首の切り口から噴き出す、毒の血のしずく（飛ぶ勢いを保って、落ちる） */
    public static final RegistryObject<net.minecraft.core.particles.SimpleParticleType> VENOM_DROP = PARTICLES.register("venom_drop",
            () -> new net.minecraft.core.particles.SimpleParticleType(false));
}
