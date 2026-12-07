package luckytail.katanacraft.client.stingray;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.stingray.StingrayEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** エイ（geo/entity/stingray.geo.json, textures/entity/stingray.png） */
public class StingrayRenderer extends GeoEntityRenderer<StingrayEntity> {
    public StingrayRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new DefaultedEntityGeoModel<>(ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "stingray")));
        this.shadowRadius = 0.6F;
    }
}
