package luckytail.katanacraft.client.ult;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * 止まった時の中では、雨や雪も宙で止まり、空は暗くなる（赤い月だけが浮かぶ）。
 *
 * 地上（オーバーワールド）の空の描き方を、これに差し替える（それ以外はバニラと同じ）。
 * 時の中から見ている時だけ、雨と雪を「止まった瞬間の形」のまま描き、雨粒の跳ねや雨音も出さない。
 * 描き方はバニラの雨と同じで、時間だけを止めている。
 */
public class FrozenWeather extends DimensionSpecialEffects.OverworldEffects {

    private static final ResourceLocation RAIN = ResourceLocation.withDefaultNamespace("textures/environment/rain.png");
    private static final ResourceLocation SNOW = ResourceLocation.withDefaultNamespace("textures/environment/snow.png");

    private final float[] sizeX = new float[1024];
    private final float[] sizeZ = new float[1024];
    private int frozenTicks = -1;

    public FrozenWeather() {
        for (int i = 0; i < 32; ++i) {
            for (int j = 0; j < 32; ++j) {
                float f = j - 16, f1 = i - 16;
                float f2 = Mth.sqrt(f * f + f1 * f1);
                sizeX[i << 5 | j] = -f1 / f2;
                sizeZ[i << 5 | j] = f / f2;
            }
        }
    }

    private static boolean frozenView() {
        return UltSounds.silenced();
    }

    /** 止まった時の中では、空を描かない（暗い空 ＝ 霧の色だけになる）。赤い月は UltRenderer が描く */
    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partialTick, com.mojang.blaze3d.vertex.PoseStack poseStack,
                             Camera camera, org.joml.Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
        return UltRenderer.skyDarkness(partialTick) > 0.02F;
    }

    @Override
    public boolean tickRain(ClientLevel level, int ticks, Camera camera) {
        return frozenView(); // 止まっている間は雨粒の跳ね・雨音を出さない
    }

    @Override
    public boolean renderSnowAndRain(ClientLevel level, int ticks, float partialTick, LightTexture lightTexture,
                                     double camX, double camY, double camZ) {
        if (!frozenView()) {
            frozenTicks = -1;
            return false; // いつもどおりバニラが描く
        }
        if (frozenTicks < 0) frozenTicks = ticks;
        render(level, frozenTicks, partialTick, lightTexture, camX, camY, camZ);
        return true;
    }

    private void render(ClientLevel level, int ticks, float partialTick, LightTexture lightTexture, double camX, double camY, double camZ) {
        float rain = level.getRainLevel(partialTick);
        if (rain <= 0F) return;
        float partial = 0F; // 時を止める
        lightTexture.turnOnLightLayer();
        int ix = Mth.floor(camX), iy = Mth.floor(camY), iz = Mth.floor(camZ);
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder bb = tesselator.getBuilder();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        int range = Minecraft.useFancyGraphics() ? 10 : 5;
        RenderSystem.depthMask(Minecraft.useShaderTransparency());
        int mode = -1;
        float time = ticks + partial;
        RenderSystem.setShader(GameRenderer::getParticleShader);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        for (int z = iz - range; z <= iz + range; ++z) {
            for (int x = ix - range; x <= ix + range; ++x) {
                int idx = (z - iz + 16) * 32 + x - ix + 16;
                double dx = sizeX[idx] * 0.5, dz = sizeZ[idx] * 0.5;
                m.set(x, camY, z);
                Biome biome = level.getBiome(m).value();
                if (!biome.hasPrecipitation()) continue;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                int y0 = Math.max(iy - range, top), y1 = Math.max(iy + range, top);
                int ly = Math.max(top, iy);
                if (y0 == y1) continue;
                RandomSource rs = RandomSource.create((long) (x * x * 3121 + x * 45238971 ^ z * z * 418711 + z * 13761));
                m.set(x, y0, z);
                Biome.Precipitation p = biome.getPrecipitationAt(m);
                if (p == Biome.Precipitation.RAIN) {
                    if (mode != 0) {
                        if (mode >= 0) tesselator.end();
                        mode = 0;
                        RenderSystem.setShaderTexture(0, RAIN);
                        bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
                    }
                    int k = ticks + x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761 & 31;
                    float v = -(k + partial) / 32F * (3F + rs.nextFloat());
                    double ddx = x + 0.5 - camX, ddz = z + 0.5 - camZ;
                    float dist = (float) Math.sqrt(ddx * ddx + ddz * ddz) / range;
                    float a = ((1F - dist * dist) * 0.5F + 0.5F) * rain;
                    m.set(x, ly, z);
                    int light = LevelRenderer.getLightColor(level, m);
                    bb.vertex(x - camX - dx + 0.5, y1 - camY, z - camZ - dz + 0.5).uv(0F, y0 * 0.25F + v).color(1F, 1F, 1F, a).uv2(light).endVertex();
                    bb.vertex(x - camX + dx + 0.5, y1 - camY, z - camZ + dz + 0.5).uv(1F, y0 * 0.25F + v).color(1F, 1F, 1F, a).uv2(light).endVertex();
                    bb.vertex(x - camX + dx + 0.5, y0 - camY, z - camZ + dz + 0.5).uv(1F, y1 * 0.25F + v).color(1F, 1F, 1F, a).uv2(light).endVertex();
                    bb.vertex(x - camX - dx + 0.5, y0 - camY, z - camZ - dz + 0.5).uv(0F, y1 * 0.25F + v).color(1F, 1F, 1F, a).uv2(light).endVertex();
                } else if (p == Biome.Precipitation.SNOW) {
                    if (mode != 1) {
                        if (mode >= 0) tesselator.end();
                        mode = 1;
                        RenderSystem.setShaderTexture(0, SNOW);
                        bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
                    }
                    float v = -((ticks & 511) + partial) / 512F;
                    float u = (float) (rs.nextDouble() + time * 0.01 * rs.nextGaussian());
                    float v2 = (float) (rs.nextDouble() + time * rs.nextGaussian() * 0.001);
                    double ddx = x + 0.5 - camX, ddz = z + 0.5 - camZ;
                    float dist = (float) Math.sqrt(ddx * ddx + ddz * ddz) / range;
                    float a = ((1F - dist * dist) * 0.3F + 0.5F) * rain;
                    m.set(x, ly, z);
                    int light = LevelRenderer.getLightColor(level, m);
                    int sky = light >> 16 & 0xFFFF, block = light & 0xFFFF;
                    int ls = (sky * 3 + 240) / 4, lb = (block * 3 + 240) / 4;
                    bb.vertex(x - camX - dx + 0.5, y1 - camY, z - camZ - dz + 0.5).uv(0F + u, y0 * 0.25F + v + v2).color(1F, 1F, 1F, a).uv2(lb, ls).endVertex();
                    bb.vertex(x - camX + dx + 0.5, y1 - camY, z - camZ + dz + 0.5).uv(1F + u, y0 * 0.25F + v + v2).color(1F, 1F, 1F, a).uv2(lb, ls).endVertex();
                    bb.vertex(x - camX + dx + 0.5, y0 - camY, z - camZ + dz + 0.5).uv(1F + u, y1 * 0.25F + v + v2).color(1F, 1F, 1F, a).uv2(lb, ls).endVertex();
                    bb.vertex(x - camX - dx + 0.5, y0 - camY, z - camZ - dz + 0.5).uv(0F + u, y1 * 0.25F + v + v2).color(1F, 1F, 1F, a).uv2(lb, ls).endVertex();
                }
            }
        }
        if (mode >= 0) tesselator.end();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        lightTexture.turnOffLightLayer();
    }
}
