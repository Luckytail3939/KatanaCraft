package luckytail.katanacraft.client.hydra;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.entity.hydra.HydraTornado;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ヒュドラまわりの、画面側だけの演出。
 *  - ビームの焦げ跡: 当たった地面に紫の跡が残る（最初は光り、だんだん暗い紫になって、12秒ほどで消える）
 *  - 竜巻に巻き込まれている間、画面のふちが水色にぼやける
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class HydraClientFx {
    private HydraClientFx() {}

    // ------------------------------------------------------------------ ビームの焦げ跡

    public static final int SCORCH_LIFE = 240, SCORCH_FADE = 80, SCORCH_HOT = 30;
    private static final int MAX_SCORCH = 500;

    private record Scorch(double x, double y, double z, float r, long born, int seed) {}

    private static final List<Scorch> SCORCH = new ArrayList<>();
    /** 同じビームの跡を出しすぎない（ビームごとの、最後に跡を置いた時刻） */
    private static final Map<Integer, Long> LAST = new HashMap<>();

    /** ビームが地面（上向きの面）に当たった所に跡を置く。key はビームごとの番号 */
    public static void addScorch(Vec3 at, double radius, int key) {
        ClientLevel lv = Minecraft.getInstance().level;
        if (lv == null) return;
        long now = lv.getGameTime();
        Long last = LAST.get(key);
        if (last != null && now - last < 2) return;
        if (!SCORCH.isEmpty()) {
            // 直前の跡とほとんど同じ所なら、置かない
            Scorch p = SCORCH.get(SCORCH.size() - 1);
            if (now - p.born() < 3 && (p.x() - at.x) * (p.x() - at.x) + (p.z() - at.z) * (p.z() - at.z) < radius * radius * 0.15) return;
        }
        LAST.put(key, now);
        SCORCH.add(new Scorch(at.x, at.y + 0.02, at.z, (float) radius, now, lv.random.nextInt()));
        while (SCORCH.size() > MAX_SCORCH) SCORCH.remove(0);
    }

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || SCORCH.isEmpty()) return;
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        ClientLevel lv = Minecraft.getInstance().level;
        if (lv == null) return;
        long now = lv.getGameTime();
        SCORCH.removeIf(s -> now - s.born() > SCORCH_LIFE || now < s.born());
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource bs = Minecraft.getInstance().renderBuffers().bufferSource();
        Matrix4f m = ps.last().pose();
        VertexConsumer dark = bs.getBuffer(FxTypes.GROUND);
        float pt = event.getPartialTick();
        for (Scorch s : SCORCH) {
            float age = (now - s.born()) + pt;
            float a = age > SCORCH_LIFE - SCORCH_FADE ? (SCORCH_LIFE - age) / SCORCH_FADE : 1F;
            // 焼けた跡: 暗い紫
            fan(m, dark, s, cam, 1F, 0.22F, 0.04F, 0.3F, 0.7F * a);
        }
        bs.endBatch(FxTypes.GROUND);
        VertexConsumer hot = bs.getBuffer(FxTypes.GROUND_GLOW);
        for (Scorch s : SCORCH) {
            float age = (now - s.born()) + pt;
            if (age > SCORCH_HOT) continue;
            // 当たったばかり: 明るい紫に光る
            float h = 1F - age / SCORCH_HOT;
            fan(m, hot, s, cam, 0.8F, 0.85F, 0.35F, 1F, 0.8F * h);
        }
        bs.endBatch(FxTypes.GROUND_GLOW);
    }

    /** ぎざぎざの丸（中心が濃く、ふちが透明） */
    private static void fan(Matrix4f m, VertexConsumer vc, Scorch s, Vec3 cam, float scale, float r, float g, float b, float a) {
        int n = 14;
        float cx = (float) (s.x() - cam.x), cy = (float) (s.y() - cam.y), cz = (float) (s.z() - cam.z);
        for (int i = 0; i < n; i++) {
            float a0 = i * Mth.TWO_PI / n, a1 = (i + 1) * Mth.TWO_PI / n;
            float r0 = s.r() * scale * jag(s.seed(), i), r1 = s.r() * scale * jag(s.seed(), (i + 1) % n);
            vc.vertex(m, cx, cy, cz).color(r, g, b, a).endVertex();
            vc.vertex(m, cx + Mth.cos(a0) * r0, cy, cz + Mth.sin(a0) * r0).color(r, g, b, 0F).endVertex();
            vc.vertex(m, cx + Mth.cos(a1) * r1, cy, cz + Mth.sin(a1) * r1).color(r, g, b, 0F).endVertex();
            vc.vertex(m, cx, cy, cz).color(r, g, b, a).endVertex();
        }
    }

    private static float jag(int seed, int i) {
        int h = seed * 31 + i * 7919;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        return 0.75F + (h & 0xFF) / 255F * 0.5F;
    }

    // ------------------------------------------------------------------ 竜巻に巻き込まれている間の画面のふち

    private static final ResourceLocation VIGNETTE = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/edge_glow.png");
    private static float edge;

    /** 自分が竜巻の中で持ち上げられているか */
    private static boolean caught(LocalPlayer p) {
        for (HydraTornado t : p.level().getEntitiesOfClass(HydraTornado.class, p.getBoundingBox().inflate(5, HydraTornado.HEIGHT, 5))) {
            double dx = p.getX() - t.getX(), dz = p.getZ() - t.getZ();
            if (dx * dx + dz * dz > (HydraTornado.RADIUS + 0.8) * (HydraTornado.RADIUS + 0.8)) continue;
            if (p.getY() > t.getY() + 0.6 && p.getY() < t.getY() + HydraTornado.HEIGHT * 0.75 && !p.onGround()) return true;
        }
        return false;
    }

    public static final IGuiOverlay TORNADO_EDGE = (gui, g, partialTick, width, height) -> {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        boolean in = caught(mc.player);
        edge = Mth.clamp(edge + (in ? 0.06F : -0.03F), 0F, 1F);
        if (edge <= 0F) return;
        float t = mc.player.tickCount + partialTick;
        float a = edge * (0.8F + 0.2F * Mth.sin(t * 0.4F));
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        // ふちほど水色に光る（足し合わせ）
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        RenderSystem.setShaderColor(0.25F * a, 0.6F * a, 0.75F * a, 1F);
        g.blit(VIGNETTE, 0, 0, -90, 0F, 0F, width, height, width, height);
        // もう一度、少し内側まで（渦の水しぶきのにじみ）
        RenderSystem.setShaderColor(0.1F * a, 0.3F * a, 0.4F * a, 1F);
        int inset = (int) (width * 0.06F * (1 + Mth.sin(t * 0.3F)));
        g.blit(VIGNETTE, -inset, -inset, -90, 0F, 0F, width + inset * 2, height + inset * 2, width + inset * 2, height + inset * 2);
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    };

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        SCORCH.clear();
        LAST.clear();
        edge = 0;
    }
}
