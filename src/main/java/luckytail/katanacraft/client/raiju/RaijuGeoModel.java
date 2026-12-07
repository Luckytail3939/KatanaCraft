package luckytail.katanacraft.client.raiju;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.raiju.RaijuArmorPieceEntity;
import luckytail.katanacraft.entity.raiju.RaijuEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * 雷獣まわりの GeckoLib モデル（雷獣・幻影・欠片・はがれた鎧で共通の作り）。
 *  geo/entity/&lt;geo&gt;.geo.json, animations/entity/&lt;anim&gt;.animation.json, textures/entity/raiju/&lt;tex&gt;.png
 */
public class RaijuGeoModel<T extends GeoAnimatable> extends GeoModel<T> {
    private static final String[] ARMOR_BONES = {"armor_chest", "armor_back", "armor_shoulder_l", "armor_shoulder_r",
            "armor_hip_l", "armor_hip_r", "armor_helm", "armor_belly", "armor_neck", "armor_tail", "armor_tail2",
            "armor_leg_fl", "armor_leg_fr", "armor_leg_bl", "armor_leg_br"};

    private final ResourceLocation geo, anim, tex;

    public RaijuGeoModel(String geo, String anim, String tex) {
        this.geo = rl("geo/entity/" + geo + ".geo.json");
        this.anim = anim == null ? null : rl("animations/entity/" + anim + ".animation.json");
        this.tex = rl("textures/entity/raiju/" + tex + ".png");
    }

    private static ResourceLocation rl(String p) {
        return ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, p);
    }

    @Override
    public ResourceLocation getModelResource(T animatable) { return geo; }

    @Override
    public ResourceLocation getTextureResource(T animatable) { return tex; }

    @Override
    public ResourceLocation getAnimationResource(T animatable) {
        return anim != null ? anim : rl("animations/entity/raiju.animation.json");
    }

    @Override
    public void setCustomAnimations(T animatable, long instanceId, AnimationState<T> state) {
        super.setCustomAnimations(animatable, instanceId, state);
        if (animatable instanceof RaijuEntity r) {
            boolean off = r.isArmorOff();
            for (String b : ARMOR_BONES) {
                CoreGeoBone bone = getAnimationProcessor().getBone(b);
                if (bone != null) bone.setHidden(off);
            }
        }
        if (animatable instanceof RaijuArmorPieceEntity p) {
            int t = p.type();
            for (int i = 0; i < RaijuArmorPieceEntity.BONES.length; i++) {
                CoreGeoBone bone = getAnimationProcessor().getBone(RaijuArmorPieceEntity.BONES[i]);
                if (bone != null) bone.setHidden(i != t);
            }
        }
    }
}
