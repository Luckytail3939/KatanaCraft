package luckytail.katanacraft.client.fp;

import luckytail.katanacraft.Katanacraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * 一人称ビューモデルの GeckoLib モデル。
 *  geo/fp_arms(.slim).geo.json        … 腕（上腕・前腕に分かれていて肘が曲がる）と、刀・鞘をつける骨
 *  animations/fp_katana.animation.json … iai / idle_drawn / sheathe
 * どちらも Blockbench（Bedrock / GeckoLib 形式）で開いて直せる。テクスチャはプレイヤーのスキン。
 */
public class FpModel extends GeoModel<FpViewmodel> {
    private static final ResourceLocation GEO = rl("geo/fp_arms.geo.json");
    private static final ResourceLocation GEO_SLIM = rl("geo/fp_arms_slim.geo.json");
    public static final ResourceLocation ANIM = rl("animations/fp_katana.animation.json");

    private static ResourceLocation rl(String path) {
        return ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, path);
    }

    @Override
    public ResourceLocation getModelResource(FpViewmodel animatable) {
        AbstractClientPlayer p = Minecraft.getInstance().player;
        return p != null && "slim".equals(p.getModelName()) ? GEO_SLIM : GEO;
    }

    @Override
    public ResourceLocation getTextureResource(FpViewmodel animatable) {
        AbstractClientPlayer p = Minecraft.getInstance().player;
        return p != null ? p.getSkinTextureLocation() : net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin();
    }

    @Override
    public ResourceLocation getAnimationResource(FpViewmodel animatable) {
        return ANIM;
    }
}
