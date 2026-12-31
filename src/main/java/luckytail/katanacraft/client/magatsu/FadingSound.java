package luckytail.katanacraft.client.magatsu;

import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * 元の音を包んで、あとから「だんだん小さくして消す」ことができる音。
 * 大蜘蛛の演出で、音をブツッと切らずに引かせるために使う（MagatsuClient）。
 */
final class FadingSound implements TickableSoundInstance {
    /** まわりの音 / 大蜘蛛の声（長く尾を引かせる） / 消さない音 */
    enum Kind { AROUND, VOICE, KEEP }

    private static final Set<FadingSound> LIVE = Collections.newSetFromMap(new WeakHashMap<>());

    private final SoundInstance in;
    private final Kind kind;
    private int age, len;
    private float mul = 1F;
    private boolean stopped;

    FadingSound(SoundInstance in, Kind kind) {
        this.in = in;
        this.kind = kind;
        LIVE.add(this);
    }

    /** 今鳴っている音のうち、kind のものを ticks かけて消す（もう消え始めている音はそのまま） */
    static void fadeAll(Kind kind, int ticks) {
        for (FadingSound s : LIVE) if (s.kind == kind && s.len == 0) s.len = Math.max(1, ticks);
    }

    @Override
    public void tick() {
        if (len == 0) return;
        float u = Math.min(1F, ++age / (float) len);
        mul = (1F - u) * (1F - u * 0.5F);
        if (u >= 1F) stopped = true;
    }

    @Override public boolean isStopped() { return stopped; }
    @Override public float getVolume() { return in.getVolume() * mul; }

    @Override public ResourceLocation getLocation() { return in.getLocation(); }
    @Override public WeighedSoundEvents resolve(SoundManager m) { return in.resolve(m); }
    @Override public Sound getSound() { return in.getSound(); }
    @Override public SoundSource getSource() { return in.getSource(); }
    @Override public boolean isLooping() { return in.isLooping(); }
    @Override public boolean isRelative() { return in.isRelative(); }
    @Override public int getDelay() { return in.getDelay(); }
    @Override public float getPitch() { return in.getPitch(); }
    @Override public double getX() { return in.getX(); }
    @Override public double getY() { return in.getY(); }
    @Override public double getZ() { return in.getZ(); }
    @Override public Attenuation getAttenuation() { return in.getAttenuation(); }
    @Override public boolean canStartSilent() { return in.canStartSilent(); }
    @Override public boolean canPlaySound() { return in.canPlaySound(); }
    @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary lib, Sound sound, boolean looping) { return in.getStream(lib, sound, looping); }
}
