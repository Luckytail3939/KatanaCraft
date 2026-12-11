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

    /** 技名が1文字ずつ刻まれる「ダッ」（墨が飛び散る音から作った短い一撃） */
    public static final RegistryObject<SoundEvent> TITLE_HIT = register("ult.title_hit");

    /** 技名が斬り口で斬られる音（一番鋭いところが鳴り始めから約0.45秒後） */
    public static final RegistryObject<SoundEvent> TITLE_CUT = register("ult.title_cut");

    /** 神刻断ち: 天から大地まで断ち割る一太刀（刃鳴り・巨大な風切り・空間が裂ける音） */
    public static final RegistryObject<SoundEvent> GIANT_SLASH = register("ult.giant_slash");
    public static final RegistryObject<SoundEvent> SLOWMO_END = register("ult.slowmo_end");
    public static final RegistryObject<SoundEvent> TIME_REWIND = register("ult.time_rewind");
    public static final RegistryObject<SoundEvent> HEARTBEAT = register("divinity.heartbeat");
    /** 神刻断ち: 光の門が開く音（きらめき）・門から撃ち出す音 */
    public static final RegistryObject<SoundEvent> GATE_OPEN = register("ult.gate_open");
    public static final RegistryObject<SoundEvent> GATE_FIRE = register("ult.gate_fire");
    /** 神刻断ちの分身の一太刀（風切り＋刃の鳴り） */
    public static final RegistryObject<SoundEvent> CLONE_SLASH = register("ult.clone_slash");
    /** 神刻断ちの大爆発の後の耳鳴り（キーン） */
    public static final RegistryObject<SoundEvent> STUN_RING = register("ult.stun_ring");

    /** 紫電・迅雷降臨の発動（パンチ寸止め） */
    public static final RegistryObject<SoundEvent> JINRAI_START = register("jinrai.start");
    /** 紫電・迅雷降臨の終わり（スローモーション終了） */
    public static final RegistryObject<SoundEvent> JINRAI_END = register("jinrai.end");

    private static RegistryObject<SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, name)));
    }
}
