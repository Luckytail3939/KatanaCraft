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

    /** 禍津大蜘蛛の終わり: 時が止まるような低い「ブーン」（約 0.5 秒で一番大きくなり、3 秒かけて消える） */
    public static final RegistryObject<SoundEvent> MAGATSU_TIME_STOP = register("magatsu.time_stop");
    /** 禍津大蜘蛛の終わり: カメラが呑まれる前の、途切れ途切れの雑音 / 噛み砕かれて通信が途切れる音（tools/magatsu/camera_sound.py で作る） */
    public static final RegistryObject<SoundEvent> MAGATSU_SIGNAL_NOISE = register("magatsu.signal_noise");
    public static final RegistryObject<SoundEvent> MAGATSU_CAMERA_BREAK = register("magatsu.camera_break");

    /** 紫電・迅雷降臨の発動（パンチ寸止め） */
    public static final RegistryObject<SoundEvent> JINRAI_START = register("jinrai.start");
    /** 紫電・迅雷降臨の終わり（スローモーション終了） */
    public static final RegistryObject<SoundEvent> JINRAI_END = register("jinrai.end");

    /** ヒュドラのダウン: 首が地面に落ちる重い音 */
    public static final RegistryObject<SoundEvent> HYDRA_HEAD_FALL = register("hydra.head_fall");
    /** ヒュドラの専用音（今はマイクラの音を仮に鳴らす。sounds.json で差し替える） */
    public static final RegistryObject<SoundEvent> HYDRA_ROAR = register("hydra.roar");
    public static final RegistryObject<SoundEvent> HYDRA_GROWL = register("hydra.growl");
    public static final RegistryObject<SoundEvent> HYDRA_LEAP = register("hydra.leap");
    public static final RegistryObject<SoundEvent> HYDRA_BEAM_CHARGE = register("hydra.beam_charge");
    public static final RegistryObject<SoundEvent> HYDRA_BEAM_FIRE = register("hydra.beam_fire");
    public static final RegistryObject<SoundEvent> HYDRA_ORB_CHARGE = register("hydra.orb_charge");
    public static final RegistryObject<SoundEvent> HYDRA_ORB_FIRE = register("hydra.orb_fire");
    public static final RegistryObject<SoundEvent> HYDRA_TAIL_CHARGE = register("hydra.tail_charge");
    public static final RegistryObject<SoundEvent> HYDRA_WAVE = register("hydra.wave");
    public static final RegistryObject<SoundEvent> HYDRA_SLAM_LOCK = register("hydra.slam_lock");
    public static final RegistryObject<SoundEvent> HYDRA_SLAM_IMPACT = register("hydra.slam_impact");
    public static final RegistryObject<SoundEvent> HYDRA_TORNADO = register("hydra.tornado");
    public static final RegistryObject<SoundEvent> HYDRA_MORTAR = register("hydra.mortar");
    public static final RegistryObject<SoundEvent> HYDRA_GEYSER = register("hydra.geyser");
    public static final RegistryObject<SoundEvent> HYDRA_HEAD_CUT = register("hydra.head_cut");
    public static final RegistryObject<SoundEvent> HYDRA_DEATH = register("hydra.death");

    /** 奥義「水蛟ノ匣」の水の音: 顕現のムービー全体（7.1 秒）/ 防いだ / 弾いた（tools/kusari/mizuchi_sound.py で作る） */
    public static final RegistryObject<SoundEvent> MIZUCHI_CAST = register("mizuchi.cast");
    public static final RegistryObject<SoundEvent> MIZUCHI_GUARD = register("mizuchi.guard");
    public static final RegistryObject<SoundEvent> MIZUCHI_PARRY = register("mizuchi.parry");
    /** 「水蛟ノ牙」: 溜め（1.6 秒）/ 放つ */
    public static final RegistryObject<SoundEvent> MIZUCHI_FANG_CHARGE = register("mizuchi.fang_charge");
    public static final RegistryObject<SoundEvent> MIZUCHI_FANG_FIRE = register("mizuchi.fang_fire");
    /** 「水蛟ノ息吹」: 水を取り込む（1.3 秒）/ 蒸気が噴き出す / 続いている間の「シュッ」 */
    public static final RegistryObject<SoundEvent> MIZUCHI_BREATH_IN = register("mizuchi.breath_in");
    public static final RegistryObject<SoundEvent> MIZUCHI_STEAM = register("mizuchi.steam");
    public static final RegistryObject<SoundEvent> MIZUCHI_PUFF = register("mizuchi.puff");
    /** 神格「海神穿ち」: 水が集まって回転が上がる（4.5 秒。90 tick で放つ）/ 渦と蛇の咆哮（tools/kusari/watatsumi_sound.py） */
    public static final RegistryObject<SoundEvent> WATATSUMI_CHARGE = register("watatsumi.charge");
    public static final RegistryObject<SoundEvent> WATATSUMI_ROAR = register("watatsumi.roar");

    private static RegistryObject<SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, name)));
    }
}
