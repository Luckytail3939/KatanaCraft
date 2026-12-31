package luckytail.katanacraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer;
import dev.kosmx.playerAnim.core.data.KeyframeAnimation;
import dev.kosmx.playerAnim.core.impl.AnimationProcessor;
import dev.kosmx.playerAnim.core.util.Vec3f;
import dev.kosmx.playerAnim.impl.IAnimatedPlayer;
import dev.kosmx.playerAnim.impl.IMutableModel;
import dev.kosmx.playerAnim.impl.animation.AnimationApplier;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import luckytail.katanacraft.Katanacraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * プレイヤーの形をした絵（分身・残像）に、player_animation の姿勢（肘・膝・腰の曲げも）を当てる。
 * プレイヤー本体は Player Animator が動かすので、これは本体以外を描く時だけ使う。
 */
public final class ClipPose {
    private ClipPose() {}

    private record Cached(KeyframeAnimation anim, AnimationApplier pose) {}

    private static final Map<String, Cached> CACHE = new HashMap<>();

    /** 動きの始まりの姿勢（無ければ null） */
    @Nullable
    public static AnimationApplier first(String name) {
        KeyframeAnimation anim = PlayerAnimationRegistry.getAnimation(ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, name));
        if (anim == null) return null;
        Cached c = CACHE.get(name);
        if (c == null || c.anim() != anim) { // 初めて、または資源を読み直した後
            AnimationApplier a = new AnimationApplier(new KeyframeAnimationPlayer(anim));
            a.setTickDelta(0F);
            CACHE.put(name, c = new Cached(anim, a));
        }
        return c.pose();
    }

    /** プレイヤー本体の、今の動き（動いていなければ null） */
    @Nullable
    public static AnimationProcessor current(AbstractClientPlayer pl) {
        AnimationProcessor a = ((IAnimatedPlayer) pl).playerAnimator_getAnimation();
        return a.isActive() ? a : null;
    }

    /** 体全体の位置と向き（向きを合わせた後、モデルの大きさを掛ける前に呼ぶ） */
    public static void body(PoseStack ps, @Nullable AnimationProcessor a) {
        if (a == null) return;
        Vec3f p = a.get3DTransform("body", TransformType.POSITION, Vec3f.ZERO);
        Vec3f r = a.get3DTransform("body", TransformType.ROTATION, Vec3f.ZERO);
        ps.translate(p.getX(), p.getY() + 0.7, p.getZ());
        ps.mulPose(Axis.ZP.rotation(r.getZ()));
        ps.mulPose(Axis.YP.rotation(r.getY()));
        ps.mulPose(Axis.XP.rotation(r.getX()));
        ps.translate(0, -0.7, 0);
    }

    /** 上半身に付いた点（右・上・前。直立の時の位置）が、今の動きでどこへ行くか */
    public static Vec3 upper(AbstractClientPlayer pl, Vec3 at) {
        AnimationProcessor a = current(pl);
        if (a == null) return at;
        Vec3f p = a.get3DTransform("body", TransformType.POSITION, Vec3f.ZERO);
        Vec3f r = a.get3DTransform("body", TransformType.ROTATION, Vec3f.ZERO);
        double waist = 1.056; // 腰の曲がる高さ
        Vector3f v = new Vector3f((float) at.x, (float) (at.y - waist), (float) -at.z);
        v.rotateX(-a.getBend("body").getRight());
        v.add(0F, (float) (waist - 0.7), 0F);
        v.rotateX(r.getX()).rotateY(r.getY()).rotateZ(r.getZ());
        return new Vec3(v.x + p.getX(), v.y + 0.7 + p.getY(), -(v.z + p.getZ()));
    }

    /** 手足・胴・頭の姿勢（setupAnim の後に呼ぶ。次の setupAnim で元に戻る） */
    public static void parts(PlayerModel<?> m, AnimationApplier a) {
        m.head.setPos(0F, 0F, 0F);
        m.body.setPos(0F, 0F, 0F);
        m.rightLeg.setPos(-1.9F, 12F, 0.1F);
        m.leftLeg.setPos(1.9F, 12F, 0.1F);
        a.updatePart("head", m.head);
        a.updatePart("torso", m.body);
        a.updatePart("rightArm", m.rightArm);
        a.updatePart("leftArm", m.leftArm);
        a.updatePart("rightLeg", m.rightLeg);
        a.updatePart("leftLeg", m.leftLeg);
        ((IMutableModel) m).getEmoteSupplier().set(a); // 腰の曲げを、頭と腕にも伝える
    }
}
