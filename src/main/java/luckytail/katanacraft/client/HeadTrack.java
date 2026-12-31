package luckytail.katanacraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.kosmx.playerAnim.core.impl.AnimationProcessor;
import dev.kosmx.playerAnim.impl.Helper;
import dev.kosmx.playerAnim.impl.IUpperPartHelper;
import dev.kosmx.playerAnim.impl.animation.IBendHelper;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * 今描いたプレイヤーの、頭の本当の位置と向きを覚えておく（光る目など、顔に付ける光のため）。
 * 技のモーション（体の傾き・腰の曲げ・首の動き）は見た目だけの動きなので、
 * プレイヤーの目の高さや視線から計算すると、顔からずれてしまう。描いたモデルそのものから取る。
 */
public class HeadTrack extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    private record Seen(Matrix4f pose, float time) {}

    private static final Map<Integer, Seen> SEEN = new HashMap<>();

    public HeadTrack(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        pose.pushPose();
        // 腰から上は、腰の曲げといっしょに動く。ふつうは Player Animator が、このレイヤーの pose にもう掛けてくれている
        // （isUpperPart。ここでもう一度掛けると、曲げが二重になって顔からずれる）。掛かっていない時だけ、自分で掛ける
        AnimationProcessor a = ClipPose.current(player);
        if (a != null && Helper.isBendEnabled() && !((Object) this instanceof IUpperPartHelper u && u.isUpperPart()))
            IBendHelper.rotateMatrixStack(pose, a.getBend("body"));
        getParentModel().head.translateAndRotate(pose);
        if (SEEN.size() > 64) SEEN.clear();
        SEEN.put(player.getId(), new Seen(new Matrix4f(pose.last().pose()), ClientKatanaState.clientTicks + partialTick));
        pose.popPose();
    }

    /**
     * 頭の行列（頭のモデルの座標 → カメラから見た世界の座標）。モデルの座標は 1 = 1 ブロック、下が +y、顔の前が -z、プレイヤーの左が +x。
     * 直前に描かれていなければ null。
     *
     * @param view 今の描画のカメラの向きの行列
     */
    @Nullable
    public static Matrix4f head(Player p, Matrix4f view, Vec3 cam, float partial) {
        Seen s = SEEN.get(p.getId());
        if (s == null || Math.abs(s.time() - (ClientKatanaState.clientTicks + partial)) > 1.01F) return null;
        Matrix4f m = new Matrix4f(view).invert().mul(s.pose());
        // 影の描画や持ち物の画面で覚えたもの（別のカメラの行列）は使わない
        Vector3f o = m.getTranslation(new Vector3f());
        Vec3 want = p.getPosition(partial).add(0, p.getBbHeight() * 0.75, 0).subtract(cam);
        return want.distanceToSqr(o.x, o.y, o.z) < 16 ? m : null;
    }
}
