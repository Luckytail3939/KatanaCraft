package luckytail.katanacraft.client.ult;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

/**
 * 奥義の光の描き方（RenderType）。バニラの雷と同じ仕組みで描くので、他の描画に邪魔されにくい。
 *  GLOW      加算で光る。ブロックの奥行きは見る（壁の向こうは隠れる）
 *  GLOW_XRAY 加算で光る。壁の向こうでも見える（ロックオンの印）
 *  DARK      普通の重ね方（空間の裂け目の奥の闇）
 */
public final class FxTypes extends RenderType {
    private FxTypes(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling, boolean sort,
                    Runnable setup, Runnable clear) {
        super(name, format, mode, size, crumbling, sort, setup, clear);
    }

    public static final RenderType GLOW = create("katanacraft_glow", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
            4096, false, false, CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    public static final RenderType GLOW_XRAY = create("katanacraft_glow_xray", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
            1024, false, false, CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setDepthTestState(NO_DEPTH_TEST)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    public static final RenderType DARK = create("katanacraft_dark", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
            1024, false, true, CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .createCompositeState(false));

    /** 地面に描く印（予告の円など）: 半透明の色だけ。地面より少し手前に描いて、ちらつかない。描いた順に重なる（並べ替えない） */
    public static final RenderType GROUND = create("katanacraft_ground", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
            16384, false, false, CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                    .createCompositeState(false));

    /** 地面に描く光（足し合わせて光る） */
    public static final RenderType GROUND_GLOW = create("katanacraft_ground_glow", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
            4096, false, false, CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setCullState(NO_CULL)
                    .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                    .createCompositeState(false));

    /**
     * 焦げ跡: 半透明で、奥行きを書かない（跡どうしが重なっても、奥行きの取り合いでちらつかない。描いた順に重なる）
     */
    public static RenderType scorch(net.minecraft.resources.ResourceLocation tex) {
        return create("katanacraft_scorch", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, true, true,
                RenderType.CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                        .setTextureState(new TextureStateShard(tex, false, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .setWriteMaskState(COLOR_WRITE)
                        .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                        .createCompositeState(true));
    }
}
