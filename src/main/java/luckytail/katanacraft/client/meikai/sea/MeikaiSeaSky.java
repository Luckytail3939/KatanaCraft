package luckytail.katanacraft.client.meikai.sea;

import com.mojang.blaze3d.vertex.PoseStack;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.meikai.sea.MeikaiSea;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/** 冥海（第二層）の見た目: 空はなく、暗い霧が海の上に立ちこめている */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class MeikaiSeaSky {
    private MeikaiSeaSky() {}

    public static final ResourceLocation EFFECTS_ID = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "meikai_sea");

    public static class Effects extends DimensionSpecialEffects {
        public Effects() {
            super(Float.NaN, false, SkyType.NONE, false, false);
        }

        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
            return color;
        }

        @Override
        public boolean isFoggyAt(int x, int z) {
            return false;
        }

        @Override
        public boolean renderClouds(ClientLevel level, int ticks, float partial, PoseStack ps, double camX, double camY, double camZ, Matrix4f proj) {
            return true;
        }

        @Override
        public boolean renderSky(ClientLevel level, int ticks, float partial, PoseStack ps, Camera camera, Matrix4f proj, boolean foggy, Runnable setupFog) {
            return true;
        }
    }

    /** 遠くは霧に沈む（水の中はバニラのまま） */
    @SubscribeEvent
    public static void onFog(ViewportEvent.RenderFog e) {
        Minecraft mc = Minecraft.getInstance();
        if (!MeikaiSea.isSea(mc.level) || e.getMode() != FogRenderer.FogMode.FOG_TERRAIN) return;
        if (e.getCamera().getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) return;
        float far = Math.min(e.getFarPlaneDistance(), 360F);
        e.setFarPlaneDistance(far);
        e.setNearPlaneDistance(far * 0.18F);
        e.setCanceled(true);
    }
}
