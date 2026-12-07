package luckytail.katanacraft.client.ult;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.combat.UltimateManager;
import luckytail.katanacraft.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 奥義の音（クライアント側）。
 *  - 止まった時の中にいる人（使用者・止められた人・領域の中から見ている人）には、
 *    他の音をすべて消して、奥義の音だけを距離に関係なくはっきり聞かせる
 *  - 外から見ている人には、その場所から普通に聞こえる
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class UltSounds {
    private UltSounds() {}

    /** 奥義の音（これだけは消さない） */
    public static final class Instance extends AbstractSoundInstance {
        Instance(SoundEvent sound, float volume, float pitch, Vec3 pos, boolean global) {
            super(sound, SoundSource.PLAYERS, RandomSource.create());
            this.volume = volume;
            this.pitch = pitch;
            this.x = pos.x;
            this.y = pos.y;
            this.z = pos.z;
            this.attenuation = global ? SoundInstance.Attenuation.NONE : SoundInstance.Attenuation.LINEAR;
        }
    }

    /** 時の中にいるか（＝他の音が消え、奥義の音がはっきり聞こえる） */
    public static boolean inside(UltClient.ClientDomain d) {
        Minecraft mc = Minecraft.getInstance();
        if (d.local || UltClient.frozenLocal) return true;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        return cam.distanceTo(d.center) <= d.radius + 2 || cam.distanceTo(d.targetPos) <= 24;
    }

    public static void play(UltClient.ClientDomain d, SoundEvent sound, float volume, float pitch, Vec3 at) {
        boolean global = inside(d);
        Minecraft mc = Minecraft.getInstance();
        if (!global && mc.gameRenderer.getMainCamera().getPosition().distanceTo(at) > 16 * Math.max(1F, volume) + 16) return;
        mc.getSoundManager().play(new Instance(sound, global ? Math.min(1F, volume) : volume, pitch, at, global));
    }

    /** 時間割に合わせて鳴らす（毎tick） */
    static void tick(UltClient.ClientDomain d) {
        float t = d.time(0F);
        Vec3 c = d.center.add(0, 1.2, 0);
        Vec3 tg = d.targetPos;
        if (d.once("s_start")) {
            if (inside(d)) Minecraft.getInstance().getSoundManager().stop(); // 時が止まる: 周りの音がすべて消える
            play(d, SoundEvents.BEACON_ACTIVATE, 2F, 0.5F, c);
            play(d, SoundEvents.BELL_RESONATE, 2F, 0.6F, c);
            play(d, SoundEvents.AMETHYST_BLOCK_RESONATE, 2F, 0.5F, c);
        }
        if (t >= UltimateManager.DRAW && d.once("s_draw")) {
            play(d, SoundEvents.GRINDSTONE_USE, 0.6F, 1.8F, c);
            play(d, SoundEvents.ARMOR_EQUIP_IRON, 1F, 0.6F, c);
        }
        if (t >= UltimateManager.RAISE && d.once("s_raise")) play(d, SoundEvents.BEACON_POWER_SELECT, 1.2F, 0.7F, c);
        if (t >= UltimateManager.SLASH && d.once("s_slash")) {
            play(d, SoundEvents.PLAYER_ATTACK_SWEEP, 2F, 0.45F, c);
            play(d, SoundEvents.TRIDENT_THUNDER, 1.2F, 1.6F, c);
            play(d, SoundEvents.TRIDENT_RIPTIDE_3, 1.5F, 0.8F, c);
        }
        if (t >= UltimateManager.HIT && d.once("s_hit")) {
            play(d, ModSounds.RIFT_SHATTER.get(), 4F, 1F, tg);          // 空間が割れる
            play(d, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.5F, 0.6F, tg);
            play(d, SoundEvents.ENDER_DRAGON_FLAP, 1.5F, 0.5F, tg);
        }
        // スローモーションの終わり: 最後に向かって盛り上がる音（約1.9秒）なので、時が動き出す38tick前から鳴らす
        if (t >= d.resumeTick() - 38 && d.resumeAt < 0 && d.once("s_slowmo")) {
            play(d, ModSounds.TIME_RESUME_SLOWMO.get(), 4F, 1F, c);
        }
        // 文字が斬られる音: 一番鋭いところ（鳴り始めから約0.45秒＝9tick）が斬る瞬間に来るよう、少し前から鳴らす
        if (d.title && t >= UltimateManager.TITLE_CUT - 9 && d.resumeAt < 0 && d.once("s_cut")) {
            play(d, ModSounds.TITLE_CUT.get(), 1F, 1F, c);
        }
        if (t >= UltimateManager.SHEATHE && d.once("s_sheathe")) {
            play(d, SoundEvents.ARMOR_EQUIP_IRON, 1.2F, 1.8F, c);
            play(d, SoundEvents.ANVIL_PLACE, 0.4F, 2F, c); // 鍔鳴り
        }
        if (d.resumeAt >= 0 && t >= UltimateManager.HIT && d.once("s_resume")) {
            play(d, ModSounds.TIME_RESUME_EXPLOSION.get(), 6F, 1F, tg); // 大爆発
            play(d, SoundEvents.WARDEN_SONIC_BOOM, 2F, 0.7F, tg);
        }
    }

    /** 時が止まっている間は、奥義の音以外をすべて消す */
    public static boolean silenced() {
        for (UltClient.ClientDomain d : UltClient.DOMAINS) {
            if (d.resumeAt < 0 && !d.ended && inside(d)) return true;
        }
        return false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlaySound(PlaySoundEvent event) {
        if (event.getSound() == null || event.getSound() instanceof Instance) return;
        if (Minecraft.getInstance().player != null && silenced()) event.setSound(null);
    }
}
