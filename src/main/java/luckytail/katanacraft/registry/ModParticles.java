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
}
