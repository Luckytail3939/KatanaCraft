package luckytail.katanacraft.client.meikai.sea;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.meikai.sea.MeikaiSeaLayout;
import luckytail.katanacraft.network.S2CCoffinPacket;
import luckytail.katanacraft.registry.ModBlocks;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.Pose;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 石棺から第二層へ行くムービー（入った本人の画面だけ）。
 * <ol>
 *   <li>入る（4秒）: 斜め上から棺を見る → 真上から、ふたが横からすべって閉まる → ドンと揺れて暗転</li>
 *   <li>落ちる（〜4秒）: 真下を向いたまま、ゆっくり回りながら冥海へ落ちていく</li>
 *   <li>着く（7.5秒）: カメラを切り替えて 小皿の滝の遠景 → 桟橋から岩屋（カロンの船着き場） → 立つ自分の正面</li>
 * </ol>
 * カメラは見えないマーカーに付け替えて動かす。その間、操作と手・HUD は止める。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class MeikaiCinema {
    private MeikaiCinema() {}

    private static final int NONE = 0, ENTER = 1, FALL = 2, ARRIVE = 3, ASCEND = 4, ASC_ARRIVE = 5;
    private static final int ASC_LIFT = 60, ASC_T = 170;
    /** 昇っていく棺（この画面でだけ、もとの場所から消す） */
    private static BlockPos[] liftPos;
    private static net.minecraft.world.level.block.state.BlockState[] liftState;
    private static final float EYE = 1.62F;
    private static final int ENTER_T = 80, ARRIVE_T = 150;

    private static int phase = NONE;
    private static int ticks;
    private static Vec3 at = Vec3.ZERO;
    private static float yaw;
    private static Marker cam;
    private static CameraType prevType;
    /** 着いてから END が来るまで（念のため、来なければ自分で終える） */
    private static int guard;

    // ------------------------------------------------------------------ 受け取り

    public static void handle(S2CCoffinPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        switch (p.kind) {
            case S2CCoffinPacket.ENTER -> start(ENTER, p);
            case S2CCoffinPacket.FALL -> start(FALL, p);
            case S2CCoffinPacket.ARRIVE -> start(ARRIVE, p);
            case S2CCoffinPacket.ASCEND -> start(ASCEND, p);
            case S2CCoffinPacket.ASCEND_ARRIVE -> start(ASC_ARRIVE, p);
            default -> stop();
        }
    }

    private static void start(int ph, S2CCoffinPacket p) {
        phase = ph;
        ticks = 0;
        guard = 0;
        at = new Vec3(p.x, p.y, p.z);
        yaw = p.yaw;
        if (ph == ASCEND) {
            Vec3 h = dir(yaw).scale(0.5);
            liftPos = new BlockPos[]{BlockPos.containing(at.add(h)), BlockPos.containing(at.subtract(h))};
            liftState = new net.minecraft.world.level.block.state.BlockState[]{
                    Minecraft.getInstance().level.getBlockState(liftPos[0]), Minecraft.getInstance().level.getBlockState(liftPos[1])};
        }
        ensureCam();
    }

    private static void ensureCam() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        // 世界が変わったら作り直す
        if (cam == null || cam.level() != mc.level) {
            cam = new Marker(EntityType.MARKER, mc.level) {
                @Override
                protected float getEyeHeight(Pose pose, EntityDimensions dims) {
                    return EYE;   // プレイヤーと同じにして、付け替えた時にカメラが上下しないように
                }
            };
        }
        if (prevType == null) prevType = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.setCameraEntity(cam);
    }

    private static void stop() {
        Minecraft mc = Minecraft.getInstance();
        phase = NONE;
        restoreLift();
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (prevType != null) mc.options.setCameraType(prevType);
        prevType = null;
        cam = null;
    }

    /** 消しておいた棺をもとに戻す（同じ世界にいる時だけ） */
    private static void restoreLift() {
        Minecraft mc = Minecraft.getInstance();
        if (liftPos != null && mc.level != null) {
            for (int i = 0; i < 2; i++) {
                if (mc.level.getBlockState(liftPos[i]).isAir() && liftState[i].getBlock() instanceof luckytail.katanacraft.meikai.sea.SarcophagusBlock)
                    mc.level.setBlock(liftPos[i], liftState[i], 3);
            }
        }
        liftPos = null;
    }

    public static boolean active() {
        return phase != NONE;
    }

    // ------------------------------------------------------------------ 時間

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || phase == NONE) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            phase = NONE;
            cam = null;
            prevType = null;
            return;
        }
        ticks++;
        // 次元が変わると世界が作り直されるので、カメラも付け直す
        if (cam == null || cam.level() != mc.level || mc.getCameraEntity() != cam) ensureCam();
        if (phase == FALL) fallFx(mc);
        if (phase == ASCEND && ticks == ASC_LIFT && liftPos != null) {
            for (BlockPos bp : liftPos) {
                if (mc.level.getBlockState(bp).getBlock() instanceof luckytail.katanacraft.meikai.sea.SarcophagusBlock)
                    mc.level.setBlock(bp, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            }
        }
        if (phase == ASCEND && liftPos != null && mc.level.dimension() != luckytail.katanacraft.meikai.sea.MeikaiSea.SEA) liftPos = null;
        if ((phase == ASCEND && ticks > ASC_LIFT) || phase == ASC_ARRIVE) glowFx(mc);
        if (phase == ASC_ARRIVE && ticks > 140) stop();
        if (phase == ARRIVE && ticks > ARRIVE_T + 60) stop();
        if (phase == FALL && ticks > 260) stop();
    }

    /** 毎フレーム、カメラを置き直す */
    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START || phase == NONE || cam == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float t = ticks + e.renderTickTime;
        Shot s = switch (phase) {
            case ENTER -> enterShot(t);
            case FALL -> fallShot(mc, e.renderTickTime, t);
            case ASCEND -> ascendShot(mc, e.renderTickTime, t);
            case ASC_ARRIVE -> ascArriveShot(mc, e.renderTickTime, t);
            default -> arriveShot(t);
        };
        double y = s.pos.y - EYE;
        cam.setPos(s.pos.x, y, s.pos.z);
        cam.xo = cam.xOld = s.pos.x;
        cam.yo = cam.yOld = y;
        cam.zo = cam.zOld = s.pos.z;
        cam.setYRot(s.yaw);
        cam.setXRot(s.pitch);
        cam.yRotO = s.yaw;
        cam.xRotO = s.pitch;
    }

    private record Shot(Vec3 pos, float yaw, float pitch) {
        static Shot look(Vec3 from, Vec3 to) {
            Vec3 d = to.subtract(from);
            double h = Math.sqrt(d.x * d.x + d.z * d.z);
            float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90F;
            float pitch = (float) -(Mth.atan2(d.y, h) * Mth.RAD_TO_DEG);
            return new Shot(from, yaw, pitch);
        }
    }

    private static Vec3 dir(float yawDeg) {
        float r = yawDeg * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(r), 0, Mth.cos(r));
    }

    private static double ease(double x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    // ---- 入る

    private static Shot enterShot(float t) {
        Vec3 head = dir(yaw);                 // 頭の向き
        Vec3 side = new Vec3(-head.z, 0, head.x);
        if (t < 24) {
            // 斜め上、足もとの側から（ゆっくり寄る）
            double k = ease(t / 24.0);
            Vec3 from = at.add(head.scale(-4.6 + k * 0.8)).add(side.scale(2.2)).add(0, 3.4 - k * 0.4, 0);
            return Shot.look(from, at.add(0, 0.6, 0));
        }
        // 真上から。ふたが閉まると、少しずつ上がっていく
        double k = ease((t - 24) / 56.0);
        float shake = 0;
        if (t > 58 && t < 66) shake = (float) Math.sin(t * 9) * (66 - t) * 0.12F;
        Vec3 from = at.add(0, 4.2 + k * 3.5, 0).add(head.scale(-0.01));
        return new Shot(from.add(0, shake * 0.05, 0), yaw + 180F + (float) (k * 25) + shake, 89.9F);
    }

    /** ふたの位置（0 = 横にずれて開いている、1 = 閉まった） */
    private static float lidClose(float t) {
        return (float) ease((t - 28) / 30.0);
    }

    // ---- 落ちる

    private static Shot fallShot(Minecraft mc, float partial, float t) {
        Vec3 p = mc.player.getPosition(partial);
        // 足の少し下から真下を見る（自分の体は映らない）
        return new Shot(p.add(0, -0.4, 0), yaw + t * 1.6F, 89.9F);
    }

    private static void fallFx(Minecraft mc) {
        var r = mc.level.random;
        Vec3 p = mc.player.position();
        for (int i = 0; i < 6; i++) {
            // 下から上へ流れていく水しぶきと塵（落ちている速さを感じるように）
            double a = r.nextDouble() * Math.PI * 2, d = 1.5 + r.nextDouble() * 5;
            mc.level.addParticle(i % 2 == 0 ? ParticleTypes.FALLING_WATER : ParticleTypes.WHITE_ASH,
                    p.x + Math.cos(a) * d, p.y - 6 - r.nextDouble() * 10, p.z + Math.sin(a) * d, 0, 2.5, 0);
        }
    }

    // ---- 昇る（第二層 → 第一層）

    private static Shot ascendShot(Minecraft mc, float partial, float t) {
        if (t < ASC_LIFT) return enterShot(t);
        // 棺の横の低い所から、昇っていく棺を見上げる（ゆっくり回りこむ）
        double r = liftRise(t);
        double a = Math.toRadians(yaw + 70 + (t - ASC_LIFT) * 0.35);
        Vec3 from = new Vec3(at.x + Math.cos(a) * 7.5, at.y + 1.2 + r * 0.25, at.z + Math.sin(a) * 7.5);
        return Shot.look(from, at.add(0, r + 0.4, 0));
    }

    private static double liftRise(float t) {
        return t > ASC_LIFT ? Math.pow(t - ASC_LIFT, 2) * 0.004 : 0;
    }

    private static Shot ascArriveShot(Minecraft mc, float partial, float t) {
        Vec3 p = mc.player.getPosition(partial).add(0, 1.1, 0);
        double a = Math.toRadians(yaw + 200 - t * 0.6);
        Vec3 from = new Vec3(p.x + Math.cos(a) * 5, at.y - 4.5, p.z + Math.sin(a) * 5);
        return Shot.look(from, p);
    }

    /** 体のまわりにただよう、ぼんやりした光 */
    private static void glowFx(Minecraft mc) {
        var r = mc.level.random;
        Vec3 p = phase == ASCEND ? at.add(0, liftRise(ticks), 0) : mc.player.position();
        for (int i = 0; i < 3; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = 0.4 + r.nextDouble() * 1.6;
            mc.level.addParticle(i == 0 ? ParticleTypes.END_ROD : ParticleTypes.GLOW, p.x + Math.cos(a) * d, p.y + r.nextDouble() * 2.2,
                    p.z + Math.sin(a) * d, 0, 0.03 + r.nextDouble() * 0.05, 0);
        }
    }

    // ---- 着く

    private static Shot arriveShot(float t) {
        MeikaiSeaLayout.Leaf b = MeikaiSeaLayout.LEAVES[MeikaiSeaLayout.CENTER];
        Vec3 face = dir(yaw);                  // 立った人が向いている向き（岩屋のほう）
        if (t < 50) {
            // 1: 海の上の遠景。縁からぐるりとあふれる滝と、上へ重なる葉
            double k = t / 50.0;
            Vec3 from = at.add(-110 + k * 40, 30 + k * 8, 170 - k * 10);
            Vec3 to = new Vec3(b.cx(), b.top() + 25, b.cz());
            return Shot.look(from, to);
        }
        if (t < 95) {
            // 2: 桟橋の先から、低い位置で岩屋（カロンの船着き場）へ寄っていく
            double k = (t - 50) / 45.0;
            Vec3 from = at.add(face.scale(-16 + k * 6)).add(5 - k * 2, 1.2 + k * 0.6, 0);
            return Shot.look(from, at.add(face.scale(22)).add(0, 5, 0));
        }
        // 3: 立ち上がった自分の正面。少しずつ引いていく
        double k = ease((t - 95) / 55.0);
        Vec3 from = at.add(face.scale(3.2 + k * 2.2)).add(0, 1.55 + k * 0.5, 0);
        return Shot.look(from, at.add(0, 1.4, 0));
    }

    // ------------------------------------------------------------------ ふた

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent e) {
        if ((phase != ENTER && phase != ASCEND) || e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float t = ticks + e.getPartialTick();
        float k = lidClose(t);
        double rise = phase == ASCEND ? liftRise(t) : 0;
        Vec3 head = dir(yaw);
        Vec3 side = new Vec3(-head.z, 0, head.x);
        Vec3 c = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(at.add(0, 1, 0)));
        // 昇っている間は、光に包まれて明るく
        int lit = rise > 0 ? LightTexture.FULL_BRIGHT : Math.max(light, LightTexture.pack(6, 0));
        // 棺そのもの（昇り始めたら、もとの場所のブロックの代わりに描く）
        if (phase == ASCEND && t >= ASC_LIFT && liftState != null) {
            for (int i = 0; i < 2; i++) {
                ps.pushPose();
                ps.translate(liftPos[i].getX() - c.x, liftPos[i].getY() + rise - c.y, liftPos[i].getZ() - c.z);
                mc.getBlockRenderer().renderSingleBlock(liftState[i], ps, buf, lit, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, RenderType.cutout());
                ps.popPose();
            }
        }
        // ふた: 閉まる前は横に 1.1 ずれて、少し持ち上がって傾いている
        Vec3 off = side.scale(1.1 * (1 - k)).add(0, 0.35 * (1 - k) * (1 - k) + rise, 0);
        ps.pushPose();
        ps.translate(at.x + off.x - c.x, at.y - 0.13 + off.y - c.y, at.z + off.z - c.z);
        ps.mulPose(Axis.YP.rotationDegrees(180F - yaw));
        ps.mulPose(Axis.ZP.rotationDegrees(-12F * (1 - k)));
        // ふたの形は「頭が北・ブロックの角が原点、長さ2ブロック」。棺の中心が原点に来るように
        ps.translate(-0.5, 0, -1.0);
        mc.getBlockRenderer().renderSingleBlock(ModBlocks.SARCOPHAGUS_LID.get().defaultBlockState(), ps, buf,
                lit, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, RenderType.cutout());
        ps.popPose();
        buf.endBatch();
    }

    // ------------------------------------------------------------------ 操作・手・HUD を止める

    @SubscribeEvent
    public static void onInput(MovementInputUpdateEvent e) {
        if (phase == NONE) return;
        var in = e.getInput();
        in.forwardImpulse = 0;
        in.leftImpulse = 0;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void onHand(RenderHandEvent e) {
        if (phase != NONE) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onOverlay(RenderGuiOverlayEvent.Pre e) {
        if (phase != NONE && !e.getOverlay().id().getPath().equals("meikai_cinema")) e.setCanceled(true);
    }

    /** 黒い帯（シネマスコープ）と暗転 */
    public static final IGuiOverlay OVERLAY = (gui, g, partial, w, h) -> {
        if (phase == NONE) return;
        float t = ticks + partial;
        int bar = (int) (h * 0.11F);
        float black;
        switch (phase) {
            case ENTER -> {
                bar = (int) (bar * Math.min(1, t / 12F));
                black = t > 62 ? Math.min(1, (t - 62) / 16F) : 0;
                // 入ってすぐ（斜めから真上へ）切り替わる時に、ほんの少し暗く
                if (t > 21 && t < 27) black = Math.max(black, 1 - Math.abs(t - 24) / 3F);
            }
            case FALL -> black = Math.max(0, 1 - t / 14F) * 0.95F;
            case ASCEND, ASC_ARRIVE -> {
                // 白い光に包まれていく / 白い光の中から出てくる（入る所は「入る」と同じ）
                float white = phase == ASCEND ? Mth.clamp((t - (ASC_T - 70)) / 70F, 0, 1) : Mth.clamp(1 - t / 40F, 0, 1);
                white = white * white * (3 - 2 * white);
                if (phase == ASCEND) {
                    bar = (int) (bar * Math.min(1, t / 12F));
                    if (t > 21 && t < 27) {
                        float d = 1 - Math.abs(t - 24) / 3F;
                        g.fill(0, 0, w, h, ((int) (d * 255) << 24));
                    }
                } else if (t > 50) bar = (int) (bar * Math.max(0, 1 - (t - 50) / 20F));
                int ba = (int) ((1 - white) * 255);
                if (bar > 0 && ba > 0) {
                    g.fill(0, 0, w, bar, ba << 24);
                    g.fill(0, h - bar, w, h, ba << 24);
                }
                if (white > 0) g.fill(0, 0, w, h, ((int) (white * 255) << 24) | 0xFFFBF2);
                return;
            }
            default -> {
                // カメラの切り替えのところで一瞬暗く、最後はゆっくり帯を引っこめる
                black = Math.max(0, 1 - t / 10F);
                for (float cut : new float[]{50, 95}) {
                    if (Math.abs(t - cut) < 3) black = Math.max(black, 1 - Math.abs(t - cut) / 3F);
                }
                if (t > ARRIVE_T - 15) black = Math.max(black, (t - (ARRIVE_T - 15)) / 15F * 0.6F);
            }
        }
        g.fill(0, 0, w, bar, 0xFF000000);
        g.fill(0, h - bar, w, h, 0xFF000000);
        if (black > 0) g.fill(0, 0, w, h, ((int) (Mth.clamp(black, 0, 1) * 255) << 24));
    };
}
