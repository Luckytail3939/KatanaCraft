package luckytail.katanacraft.registry;

import luckytail.katanacraft.Katanacraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** 効果音（assets/katanacraft/sounds.json と sounds/ の .ogg） */
public final class ModSounds {
    private ModSounds() {}

    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, Katanacraft.MODID);

    /** 空間が裂ける（ガラスが割れる音） */
    public static final RegistryObject<SoundEvent> RIFT_SHATTER = register("ult.rift_shatter");
    /** 時が動き出す（大爆発） */
    public static final RegistryObject<SoundEvent> TIME_RESUME_EXPLOSION = register("ult.time_resume_explosion");
    /** 時が動き出す（スローモーションの終わり。最後に向かって盛り上がる音なので、少し前から鳴らす） */
    public static final RegistryObject<SoundEvent> TIME_RESUME_SLOWMO = register("ult.time_resume_slowmo");

    private static RegistryObject<SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, name)));
    }
}
