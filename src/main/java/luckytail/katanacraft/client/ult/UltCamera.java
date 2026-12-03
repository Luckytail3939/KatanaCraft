package luckytail.katanacraft.client.ult;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.combat.UltimateManager;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 奥義のカメラワーク（使用者の画面だけ）。
 * 見えない「カメラ用の入れ物」（Marker）をカメラにして、毎フレーム位置と向きを決める。
 *
 * ショット（tick は UltimateManager の時間割）
 *  1. 0〜22     俯瞰で引いていき、足元から領域が広がる様子
 *  2. 22〜62    横から刀のアップ。体の正面でゆっくりと抜刀
 *  3. 62〜84    正面の低い位置から見上げる（傾けた画角）。両手で振りかぶる
 *  4. 84〜90    背後から寄る。斬る瞬間に画角を一気に絞る
 *  5. 90〜HIT+4 光波を後ろから追いかける
 *  6. 〜140     裂けた空間を、敵の横から
 *  7. 〜時が動き出す  背中越しに、遠くの裂け目と、ゆっくりした納刀。鍔が鳴ると技名が浮かぶ
 *  8. 〜200     いつもの視点へ戻る
 * 各ショットの位置は「使用者の足元」「正面」「右」「上」を基準にした相対値なので、数字を変えれば調整できる。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class UltCamera {
    private UltCamera() {}

    private static UltClient.ClientDomain active;
    private static Marker cam;
    private static CameraType savedType;
    private static float yaw, pitch, roll, fov = 70F;
    private static float lockYaw;
    private static float camEye = 1.62F;

    public static boolean isActive() {
        return active != null;
    }

    public static void begin(UltClient.ClientDomain d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (active == null) savedType = mc.options.getCameraType();
        active = d;
        camEye = mc.player.getEyeHeight();
        // カメラの目の高さをプレイヤーと揃える（揃えないと、切り替えた瞬間にカメラが上下にずれる）
        cam = new Marker(EntityType.MARKER, mc.level) {
            @Override
            protected float getEyeHeight(net.minecraft.world.entity.Pose pose, net.minecraft.world.entity.EntityDimensions dims) {
                return camEye;
            }
        };
        cam.refreshDimensions();
        lockYaw = d.yaw;
        mc.player.setYRot(d.yaw);
        mc.player.setXRot(0F);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.setCameraEntity(cam);
    }

    public static void endIf(int casterId) {
        if (active != null && active.casterId == casterId) forceEnd();
    }

    public static void forceEnd() {
        if (active == null) return;
        Minecraft mc = Minecraft.getInstance();
        active = null;
        cam = null;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (savedType != null) mc.options.setCameraType(savedType);
    }

    // ------------------------------------------------------------------ ショット

    private record Shot(Vec3 pos, Vec3 look, float fov, float roll) {}

    private static float smooth(float x) {
        x = Mth.clamp(x, 0F, 1F);
        return x * x * (3F - 2F * x);
    }

    private static float seg(float t, float a, float b) {
        return Mth.clamp((t - a) / (b - a), 0F, 1F);
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, float f) {
        return a.add(b.subtract(a).scale(f));
    }

    /** 光波の位置（SLASH から HIT まで、だんだん速く） */
    public static Vec3 wavePos(UltClient.ClientDomain d, float t) {
        float f = seg(t, UltimateManager.SLASH, UltimateManager.HIT);
        f = f * f;
        Vec3 from = d.center.add(0, 1.3, 0).add(d.forward().scale(1.2));
        return lerp(from, d.targetPos, f);
    }

    private static Shot shot(UltClient.ClientDomain d, float t, float partial) {
        Vec3 o = d.center;
        Vec3 f = d.forward();
        Vec3 r = new Vec3(-f.z, 0, f.x);           // 使用者から見て右
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 tgt = d.targetPos;

        if (t < 22) {
            float u = smooth(seg(t, 0, 22));
            Vec3 a = o.add(f.scale(-5)).add(up.scale(3.5)).add(r.scale(3));
            Vec3 b = o.add(f.scale(-9)).add(up.scale(8)).add(r.scale(6));
            return new Shot(lerp(a, b, u), o.add(0, 1, 0), 70F + 10F * u, 0F);
        }
        if (t < 62) {
            float u = smooth(seg(t, 22, 62));
            Vec3 a = o.add(r.scale(1.9)).add(f.scale(0.8)).add(up.scale(1.2));
            Vec3 b = o.add(r.scale(1.35)).add(f.scale(1.3)).add(up.scale(1.45));
            return new Shot(lerp(a, b, u), o.add(f.scale(0.35)).add(up.scale(1.15 + 0.2 * u)), 48F, 0F);
        }
        if (t < 84) {
            float u = smooth(seg(t, 62, 84));
            Vec3 a = o.add(f.scale(3.2)).add(up.scale(0.35)).add(r.scale(-0.9));
            Vec3 b = o.add(f.scale(2.6)).add(up.scale(0.25)).add(r.scale(-0.6));
            return new Shot(lerp(a, b, u), o.add(up.scale(1.9)), 62F, -8F * u);
        }
        if (t < 90) {
            float u = seg(t, 84, 90);
            Vec3 a = o.add(f.scale(-2.4)).add(up.scale(2.1)).add(r.scale(1.1));
            Vec3 b = o.add(f.scale(-1.7)).add(up.scale(1.8)).add(r.scale(0.8));
            float punch = u < 0.35F ? Mth.lerp(u / 0.35F, 88F, 58F) : 58F;
            return new Shot(lerp(a, b, smooth(u)), o.add(f.scale(5)).add(up.scale(1.2)), punch, 0F);
        }
        if (t < UltimateManager.HIT + 4) {
            Vec3 w = wavePos(d, t);
            Vec3 dir = tgt.subtract(o.add(0, 1.3, 0));
            dir = dir.lengthSqr() < 1e-4 ? f : dir.normalize();
            return new Shot(w.subtract(dir.scale(3.5)).add(up.scale(0.9)).add(r.scale(0.6)), tgt, 76F, 3F);
        }
        Vec3 dir = tgt.subtract(o);
        Vec3 df = new Vec3(dir.x, 0, dir.z);
        df = df.lengthSqr() < 1e-4 ? f : df.normalize();
        Vec3 dr = new Vec3(-df.z, 0, df.x);
        if (t < 140) {
            // 高さ50mの裂け目の全体が入るよう、大きく引いて見上げる。敵の周りを少し回り込む
            float u = smooth(seg(t, UltimateManager.HIT + 4, 140));
            double ang = Mth.lerp(u, -0.4F, 0.4F);
            double dist = Mth.lerp(u, 34F, 40F);
            Vec3 side = df.scale(-Math.cos(ang) * dist).add(dr.scale(Math.sin(ang) * dist + 6));
            return new Shot(tgt.add(side).add(up.scale(3)), tgt.add(up.scale(15)), 78F, 0F);
        }
        if (t < UltimateManager.RESUME + 4) {
            float u = smooth(seg(t, 140, UltimateManager.RESUME + 4));
            Vec3 a = o.add(f.scale(-2.9)).add(up.scale(2.0)).add(r.scale(-1.0));
            Vec3 b = o.add(f.scale(-2.3)).add(up.scale(1.85)).add(r.scale(-0.85));
            return new Shot(lerp(a, b, u), o.add(f.scale(7)).add(up.scale(1.3)), 64F, 0F);
        }
        // いつもの視点へ
        Minecraft mc = Minecraft.getInstance();
        float u = smooth(seg(t, UltimateManager.RESUME + 4, UltimateManager.END));
        Shot last = shot(d, UltimateManager.RESUME + 3.9F, partial);
        Vec3 eye = mc.player.getEyePosition(partial);
        Vec3 look = eye.add(mc.player.getViewVector(partial).scale(8));
        return new Shot(lerp(last.pos(), eye, u), lerp(last.look(), look, u), Mth.lerp(u, last.fov(), (float) (double) mc.options.fov().get()), 0F);
    }

    /** 壁に埋まらないよう、使用者の胸からの見通しで寄せる */
    private static Vec3 unclip(Vec3 anchor, Vec3 want) {
        Minecraft mc = Minecraft.getInstance();
        BlockHitResult hit = mc.level.clip(new ClipContext(anchor, want, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cam));
        if (hit.getType() == HitResult.Type.MISS) return want;
        Vec3 dir = want.subtract(anchor);
        double len = dir.length();
        return len < 1e-4 ? want : anchor.add(dir.scale(Math.max(0.2, hit.getLocation().distanceTo(anchor) - 0.25) / len));
    }

    // ------------------------------------------------------------------ 毎フレーム

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return;
        float partial = event.renderTickTime;

        // 止まっている間・奥義の間は、マウスで向きを変えられない
        if (UltClient.frozenLocal || active != null) {
            float y = active != null ? lockYaw : p.getYRot();
            if (active != null) {
                p.setYRot(y); p.yRotO = y; p.setXRot(0F); p.xRotO = 0F; p.yHeadRot = y; p.yHeadRotO = y; p.yBodyRot = y; p.yBodyRotO = y;
            }
        }
        if (active == null || cam == null) return;
        if (mc.getCameraEntity() != cam) mc.setCameraEntity(cam);

        float t = active.time(partial);
        Shot s = shot(active, t, partial);
        Vec3 pos = t < UltimateManager.RESUME + 4 ? unclip(active.center.add(0, 1.5, 0), s.pos()) : s.pos();
        double feetY = pos.y - camEye; // 入れ物の位置は足元。目の高さ分下げる
        cam.setPos(pos.x, feetY, pos.z);
        cam.xo = cam.xOld = pos.x;
        cam.yo = cam.yOld = feetY;
        cam.zo = cam.zOld = pos.z;
        Vec3 d = s.look().subtract(pos);
        double h = Math.sqrt(d.x * d.x + d.z * d.z);
        yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        pitch = (float) (-Mth.atan2(d.y, h) * Mth.RAD_TO_DEG);
        roll = s.roll();
        fov = s.fov();
        // 斬る瞬間・時が動き出す瞬間の揺れ
        float shake = 0F;
        if (t >= UltimateManager.SLASH && t < UltimateManager.SLASH + 5) shake = 1.2F * (1F - (t - UltimateManager.SLASH) / 5F);
        if (t >= UltimateManager.HIT && t < UltimateManager.HIT + 8) shake = Math.max(shake, 1.5F * (1F - (t - UltimateManager.HIT) / 8F));
        float sr = active.sinceResume(partial);
        if (sr >= 0 && sr < 18) shake = Math.max(shake, 4F * (1F - sr / 18F));
        if (shake > 0) {
            yaw += (float) Math.sin(t * 7.3) * shake;
            pitch += (float) Math.cos(t * 9.1) * shake;
        }
        cam.setYRot(yaw);
        cam.setXRot(pitch);
        cam.yRotO = yaw;
        cam.xRotO = pitch;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (active == null) return;
        event.setYaw(yaw);
        event.setPitch(pitch);
        event.setRoll(roll);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (active != null && event.usedConfiguredFov()) event.setFOV(fov);
    }

    /** 奥義の間は手を描かない（カメラが体の外にあるため） */
    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (active != null) event.setCanceled(true);
    }

    /** 奥義の間は HUD を隠す */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onOverlay(RenderGuiOverlayEvent.Pre event) {
        if (active != null) event.setCanceled(true);
    }

    /** 映画のような上下の黒帯 */
    @SubscribeEvent
    public static void onGuiPost(RenderGuiEvent.Post event) {
        if (active == null) return;
        float t = active.time(event.getPartialTick());
        float in = smooth(seg(t, 0, 10));
        float out = 1F - smooth(seg(t, UltimateManager.END - 8, UltimateManager.END));
        int w = event.getWindow().getGuiScaledWidth(), h = event.getWindow().getGuiScaledHeight();
        int bar = Math.round(h * 0.11F * Math.min(in, out));
        if (bar <= 0) return;
        event.getGuiGraphics().fill(0, 0, w, bar, 0xFF000000);
        event.getGuiGraphics().fill(0, h - bar, w, h, 0xFF000000);
    }
}
