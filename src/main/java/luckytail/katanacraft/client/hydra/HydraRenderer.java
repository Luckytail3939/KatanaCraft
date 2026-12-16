package luckytail.katanacraft.client.hydra;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ult.FxTypes;
import luckytail.katanacraft.entity.hydra.HydraEntity;
import luckytail.katanacraft.entity.hydra.HydraHead;
import luckytail.katanacraft.entity.hydra.HydraRig;
import luckytail.katanacraft.entity.hydra.HydraVenomBall;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * ヒュドラ（GeckoLib）。目・口の中・脇腹の斑は hydra_glowmask.png で紫に光る。
 * 高圧の毒液ビームもここで描く（流れる紫の水流を、太さの違う3重の帯で）。
 */
public class HydraRenderer extends GeoEntityRenderer<HydraEntity> {
    private static final ResourceLocation SLAM_RING = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/hydra/slam_ring.png");
    private static final ResourceLocation SLAM_FILL = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/hydra/slam_fill.png");
    private static final ResourceLocation BEAM = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/hydra/beam.png");

    public HydraRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new HydraModel());
        this.shadowRadius = 0F;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }

    /** 倒れても横倒しにしない（首を垂れて沈む） */
    @Override
    protected void applyRotations(HydraEntity e, PoseStack ps, float age, float yaw, float partial) {
        ps.mulPose(Axis.YP.rotationDegrees(180F - yaw));
    }

    @Override
    public void render(HydraEntity e, float yaw, float partial, PoseStack ps, MultiBufferSource buf, int light) {
        super.render(e, yaw, partial, ps, buf, light);
        drawBeams(e, partial, ps, buf);
        drawVortex(e, partial, ps, buf);
        drawOrb(e, partial, ps, buf);
        drawSlamMarks(e, partial, ps, buf);
        drawBurntStumps(e, partial, ps, buf);
    }

    private static final ResourceLocation EMBER = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/hydra/ember_block.png");

    /** 焼いた首の切り口: 赤く焼けて光る（脈打ちながら、だんだん冷めるが、生え直すまで消えない） */
    private void drawBurntStumps(HydraEntity e, float partial, PoseStack ps, MultiBufferSource buf) {
        double time = e.level().getGameTime() + partial;
        Vec3 pos = e.getPosition(partial);
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
        float pitch = e.bodyPitch(partial);
        for (int k = 0; k < HydraRig.SLOTS; k++) {
            HydraHead h = e.heads[k];
            if (h.mode != HydraHead.DEAD || !h.burnt) continue;
            double since = time - (h.t0 + HydraHead.DYING_TIME);
            float heat = (float) Math.max(0.4, 1 - since / 300.0) * (0.8F + 0.2F * (float) Math.sin(time * 0.35 + k));
            HydraRig.Pose p = e.headPose(k, time, pos, yaw, pitch);
            Vec3 tip = HydraRig.toWorld(p.pos, pos, yaw).subtract(pos);
            Vec3 d = HydraRig.toWorld(p.pos.add(p.dir), pos, yaw).subtract(pos).subtract(tip).normalize();
            ps.pushPose();
            ps.translate(tip.x, tip.y, tip.z);
            ps.pushPose();
            ps.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
            HydraFx.glow(ps.last().pose(), buf.getBuffer(FxTypes.GLOW), 2.4F, 1F, 0.35F, 0.1F, 0.55F * heat);
            ps.popPose();
            ps.mulPose(Axis.YP.rotation((float) Math.atan2(d.x, d.z)));
            ps.mulPose(Axis.XP.rotation((float) -Math.asin(Mth.clamp(d.y, -1, 1))));
            VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(EMBER));
            HydraFx.cube(ps, vc, 0, 0, 0.05F, 1.3F, 1.3F, 0.22F, heat, heat, heat, 1F, 0, 0xF000F0);
            HydraFx.cube(ps, vc, 0, 0, 0.14F, 0.8F, 0.8F, 0.12F, 1F, 0.9F * heat, 0.7F * heat, 1F, 0.4F, 0xF000F0);
            ps.popPose();
        }
    }

    /**
     * 叩きつけの予告: 当たる所の地面に円を出す（地形の凹凸に沿わせる）。
     * 黒い縁取り＋光る輪＋輪から立ちのぼる光の壁で、どこからでもはっきり見えるように。
     * 狙っている間は紫で明滅しながらプレイヤーを追い、止まったら赤く光って中が満ちていき、振り下ろす直前に白く光る。
     */
    private void drawSlamMarks(HydraEntity e, float partial, PoseStack ps, MultiBufferSource buf) {
        double time = e.level().getGameTime() + partial;
        Vec3 pos = e.getPosition(partial);
        for (int k = 0; k < HydraRig.SLOTS; k++) {
            HydraHead h = e.heads[k];
            if (h.mode != HydraHead.SLAM) continue;
            double el = time - h.t0;
            if (el < 4 || el > HydraHead.SLAM_STRIKE + 2) continue;
            Vec3 T = h.target();
            float R = (float) HydraHead.SLAM_RADIUS;
            boolean locked = el >= HydraHead.SLAM_LOCK;
            float in = (float) Math.min(1, (el - 4) / 6.0);
            float fill = locked ? (float) Mth.clamp((el - HydraHead.SLAM_LOCK) / (HydraHead.SLAM_STRIKE - HydraHead.SLAM_LOCK), 0, 1) : 0F;
            boolean flash = el >= HydraHead.SLAM_STRIKE - 5;
            float r, g, b;
            if (flash) {
                r = 1F; g = 0.85F; b = 0.85F;
            } else if (locked) {
                r = 1F; g = 0.18F; b = 0.22F;
            } else {
                r = 0.8F; g = 0.35F; b = 1F;
            }
            float pulse = locked ? 0.85F + 0.15F * (float) Math.sin(time * 2.4) : 0.6F + 0.3F * (float) Math.sin(time * 0.6);
            int N = 128;
            Matrix4f m = ps.last().pose();
            VertexConsumer solid = buf.getBuffer(FxTypes.GROUND);
            // 黒い縁取り（明るい地面でも輪が浮き立つ）
            band(m, solid, e, T, pos, R - 0.85, R + 0.22, N, 0.05F, 0.0F, 0.07F, 0.75F * in);
            // 中の塗り: 追っている間はうっすら、止まったら外から内へ満ちていく
            float fa = locked ? 0.38F : 0.12F * in;
            double inner = locked ? (R - 0.72) * (1 - fill) : 0;
            fillRing(m, solid, e, T, pos, inner, R - 0.72, r * 0.8F, g * 0.4F, b * 0.5F, fa);
            // くっきりした線: 外の輪（太め）と内の輪（細め）
            float lr = Math.min(1F, r * 1.05F + 0.1F), lg = Math.min(1F, g + 0.15F), lb = Math.min(1F, b + 0.1F);
            band(m, solid, e, T, pos, R - 0.2, R, N, lr, lg, lb, 0.95F * in);
            band(m, solid, e, T, pos, R - 0.72, R - 0.6, N, lr, lg, lb, 0.85F * in);
            // 内向きの刻み（8本）: 狙いの印
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4 + (locked ? 0 : time * 0.03);
                tick(m, solid, e, T, pos, a, R - 1.5, R - 0.72, 0.09, lr, lg, lb, 0.9F * in);
            }
            // うっすらした光（線のまわりのにじみ。控えめに）
            VertexConsumer glow = buf.getBuffer(FxTypes.GROUND_GLOW);
            band(m, glow, e, T, pos, R - 0.6, R + 0.05, 64, r, g, b, 0.35F * pulse * in);
            // 光の壁（輪から立ちのぼって消える）
            VertexConsumer wall = buf.getBuffer(FxTypes.GLOW);
            float H = locked ? 1.4F + 0.3F * (float) Math.sin(time * 1.5) : 0.8F;
            int W = 64;
            for (int i = 0; i < W; i++) {
                double a0 = i * Math.PI * 2 / W, a1 = (i + 1) * Math.PI * 2 / W;
                float x0 = (float) (T.x + Math.cos(a0) * R - pos.x), z0 = (float) (T.z + Math.sin(a0) * R - pos.z);
                float x1 = (float) (T.x + Math.cos(a1) * R - pos.x), z1 = (float) (T.z + Math.sin(a1) * R - pos.z);
                float y0 = (float) (gAt(e, T, a0, R) - pos.y), y1 = (float) (gAt(e, T, a1, R) - pos.y);
                float al = 0.5F * pulse * in;
                wall.vertex(m, x0, y0, z0).color(r, g, b, al).endVertex();
                wall.vertex(m, x1, y1, z1).color(r, g, b, al).endVertex();
                wall.vertex(m, x1, y1 + H, z1).color(r, g, b, 0F).endVertex();
                wall.vertex(m, x0, y0 + H, z0).color(r, g, b, 0F).endVertex();
            }
        }
    }

    /** 地面に沿った輪の帯（内側の半径 ri・外側 ro） */
    private static void band(Matrix4f m, VertexConsumer vc, HydraEntity e, Vec3 T, Vec3 pos, double ri, double ro, int N,
                             float r, float g, float b, float a) {
        double[] yi = new double[N + 1], yo = new double[N + 1];
        for (int i = 0; i <= N; i++) {
            double an = i * Math.PI * 2 / N;
            yi[i] = gAt(e, T, an, ri);
            yo[i] = gAt(e, T, an, ro);
        }
        for (int i = 0; i < N; i++) {
            double a0 = i * Math.PI * 2 / N, a1 = (i + 1) * Math.PI * 2 / N;
            gv(m, vc, T, pos, a0, ri, yi[i], r, g, b, a);
            gv(m, vc, T, pos, a1, ri, yi[i + 1], r, g, b, a);
            gv(m, vc, T, pos, a1, ro, yo[i + 1], r, g, b, a);
            gv(m, vc, T, pos, a0, ro, yo[i], r, g, b, a);
        }
    }

    /** 内向きの刻み（角度 a、半径 r0〜r1、幅 2*hw） */
    private static void tick(Matrix4f m, VertexConsumer vc, HydraEntity e, Vec3 T, Vec3 pos, double a, double r0, double r1, double hw,
                             float r, float g, float b, float al) {
        double ca = Math.cos(a), sa = Math.sin(a), px = -sa * hw, pz = ca * hw;
        double[][] pts = {{ca * r0 + px, sa * r0 + pz}, {ca * r1 + px, sa * r1 + pz}, {ca * r1 - px, sa * r1 - pz}, {ca * r0 - px, sa * r0 - pz}};
        for (double[] q : pts) {
            double y = groundY(e.level(), T.x + q[0], T.z + q[1], T.y - 1) + 0.04;
            vc.vertex(m, (float) (T.x + q[0] - pos.x), (float) (y - pos.y), (float) (T.z + q[1] - pos.z)).color(r, g, b, al).endVertex();
        }
    }

    /** 地面に沿って塗った輪（ri〜ro）。中を満たすのに使う */
    private static void fillRing(Matrix4f m, VertexConsumer vc, HydraEntity e, Vec3 T, Vec3 pos, double ri, double ro, float r, float g, float b, float a) {
        if (a <= 0.01F || ro - ri < 0.05) return;
        int N = 64, rings = 5;
        for (int j = 0; j < rings; j++) {
            double r0 = ri + (ro - ri) * j / rings, r1 = ri + (ro - ri) * (j + 1) / rings;
            for (int i = 0; i < N; i++) {
                double a0 = i * Math.PI * 2 / N, a1 = (i + 1) * Math.PI * 2 / N;
                gv(m, vc, T, pos, a0, r0, gAt(e, T, a0, r0), r, g, b, a);
                gv(m, vc, T, pos, a1, r0, gAt(e, T, a1, r0), r, g, b, a);
                gv(m, vc, T, pos, a1, r1, gAt(e, T, a1, r1), r, g, b, a);
                gv(m, vc, T, pos, a0, r1, gAt(e, T, a0, r1), r, g, b, a);
            }
        }
    }

    private static double gAt(HydraEntity e, Vec3 T, double a, double rr) {
        return groundY(e.level(), T.x + Math.cos(a) * rr, T.z + Math.sin(a) * rr, T.y - 1) + 0.04;
    }

    private static void gv(Matrix4f m, VertexConsumer vc, Vec3 T, Vec3 pos, double a, double rr, double y, float r, float g, float b, float al) {
        vc.vertex(m, (float) (T.x + Math.cos(a) * rr - pos.x), (float) (y - pos.y), (float) (T.z + Math.sin(a) * rr - pos.z)).color(r, g, b, al).endVertex();
    }

    /** (x,z) の地面の高さ（ハーフブロックなども、当たり判定の上面で）。ref のあたりを探す */
    private static double groundY(net.minecraft.world.level.Level lv, double x, double z, double ref) {
        net.minecraft.core.BlockPos.MutableBlockPos mp = new net.minecraft.core.BlockPos.MutableBlockPos();
        int bx = Mth.floor(x), bz = Mth.floor(z), top = Mth.floor(ref) + 3;
        for (int y = top; y >= top - 9; y--) {
            mp.set(bx, y, bz);
            net.minecraft.world.level.block.state.BlockState st = lv.getBlockState(mp);
            if (!st.getFluidState().isEmpty()) return y + st.getFluidState().getHeight(lv, mp);
            net.minecraft.world.phys.shapes.VoxelShape sh = st.getCollisionShape(lv, mp);
            if (!sh.isEmpty()) return y + sh.max(net.minecraft.core.Direction.Axis.Y);
        }
        return ref;
    }

    /** 地面に寝かせた円（中心 c、半径 rad） */
    private static void disc(PoseStack ps, VertexConsumer vc, Vec3 c, float rad, float r, float g, float b, float a) {
        if (rad <= 0.01F) return;
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        float x = (float) c.x, y = (float) c.y, z = (float) c.z;
        vc.vertex(m, x - rad, y, z - rad).color(r, g, b, a).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(0xF000F0).normal(n, 0, 1, 0).endVertex();
        vc.vertex(m, x - rad, y, z + rad).color(r, g, b, a).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(0xF000F0).normal(n, 0, 1, 0).endVertex();
        vc.vertex(m, x + rad, y, z + rad).color(r, g, b, a).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(0xF000F0).normal(n, 0, 1, 0).endVertex();
        vc.vertex(m, x + rad, y, z - rad).color(r, g, b, a).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(0xF000F0).normal(n, 0, 1, 0).endVertex();
    }

    /** 頭上の巨大な水球と、そこから撃つ極太の水流 */
    private void drawOrb(HydraEntity e, float partial, PoseStack ps, MultiBufferSource buf) {
        if (e.action != HydraEntity.ACT_ORB) return;
        double time = e.level().getGameTime() + partial;
        double el = time - e.actionT0;
        if (el < 0 || el > HydraEntity.ORB_END) return;
        Vec3 pos = e.getPosition(partial);
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
        float pitch = e.bodyPitch(partial);
        Vec3 o = HydraRig.toWorld(HydraRig.ORB_LOCAL, pos, yaw);
        Vec3 oc = o.subtract(pos);
        double g = Mth.clamp(el / HydraEntity.ORB_CHARGE, 0, 1);
        g = 1 - (1 - g) * (1 - g);
        double fade = Mth.clamp((HydraEntity.ORB_END - el) / 14.0, 0, 1);
        float r = (float) (6.5 * g * fade * (1 + 0.05 * Math.sin(time * 0.5)));
        float flow = (float) (time * 0.06 % 1.0);
        // 首から水球へ水を送る流れ
        if (el < HydraEntity.ORB_CHARGE + 10) {
            VertexConsumer vs = buf.getBuffer(RenderType.energySwirl(BEAM, 0, -flow * 3));
            for (int k = 0; k < HydraRig.SLOTS; k++) {
                HydraHead h = e.heads[k];
                if (h.mode != HydraHead.ORB || time - h.t0 < 10) continue;
                HydraRig.Pose p = e.headPose(k, time, pos, yaw, pitch);
                Vec3 m = HydraRig.toWorld(p.mouth(), pos, yaw).subtract(pos);
                ribbon(ps, vs, m, oc, 0.55F, 0.4F, 0.25F, 0.85F);
            }
        }
        if (r > 0.05F) voxelOrb(ps, buf, oc, r, time);
        // 極太の水流で薙ぎ払う
        if (el >= HydraEntity.ORB_CHARGE && el < HydraEntity.ORB_CHARGE + HydraEntity.ORB_FIRE) {
            Vec3 aim = e.orbAim(el);
            Vec3 dir = aim.subtract(o).normalize();
            Vec3 far = o.add(dir.scale(140));
            BlockHitResult bh = e.level().clip(new ClipContext(o, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
            Vec3 end = bh.getType() == HitResult.Type.MISS ? far : bh.getLocation();
            if (bh.getType() == HitResult.Type.BLOCK && bh.getDirection() == net.minecraft.core.Direction.UP)
                HydraClientFx.addScorch(bh.getLocation(), 3.4, e.getId() * 32 + 31);
            float f = (float) Math.min(1, Math.min((el - HydraEntity.ORB_CHARGE) / 6.0, (HydraEntity.ORB_CHARGE + HydraEntity.ORB_FIRE - el) / 8.0));
            float scroll = (float) (time * 0.22 % 1.0);
            VertexConsumer vc = buf.getBuffer(RenderType.energySwirl(BEAM, 0, -scroll));
            Vec3 b = end.subtract(pos);
            ribbon(ps, vc, oc, b, 5.6F * f, 0.3F, 0.1F, 0.5F);
            ribbon(ps, vc, oc, b, 3.6F * f, 0.7F, 0.35F, 1.0F);
            ribbon(ps, vc, oc, b, 1.4F * f, 1.0F, 0.9F, 1.0F);
            var lv = e.level();
            for (int i = 0; i < 4; i++) {
                lv.addParticle(ParticleTypes.SPLASH, end.x + (lv.random.nextDouble() - 0.5) * 3, end.y + 0.3, end.z + (lv.random.nextDouble() - 0.5) * 3,
                        (lv.random.nextDouble() - 0.5) * 0.8, 0.6, (lv.random.nextDouble() - 0.5) * 0.8);
            }
            lv.addParticle(ParticleTypes.CLOUD, end.x, end.y + 0.5, end.z, 0, 0.15, 0);
        }
    }

    private static final ResourceLocation WATER_BLOCK = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/hydra/water_block.png");
    /** 水球の箱の並び（半径 ORB_G マスの球）: {x, y, z, 見える面} */
    private static final int ORB_G = 6;
    private static final int[][] ORB_CELLS = orbCells();

    private static int[][] orbCells() {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        double R = ORB_G + 0.35;
        for (int x = -ORB_G; x <= ORB_G; x++) {
            for (int y = -ORB_G; y <= ORB_G; y++) {
                for (int z = -ORB_G; z <= ORB_G; z++) {
                    if (!in(x, y, z, R)) continue;
                    int f = (in(x, y, z + 1, R) ? 0 : 1) | (in(x, y, z - 1, R) ? 0 : 2) | (in(x + 1, y, z, R) ? 0 : 4)
                            | (in(x - 1, y, z, R) ? 0 : 8) | (in(x, y + 1, z, R) ? 0 : 16) | (in(x, y - 1, z, R) ? 0 : 32);
                    if (f != 0) out.add(new int[]{x, y, z, f});
                }
            }
        }
        return out.toArray(new int[0][]);
    }

    private static boolean in(int x, int y, int z, double R) {
        return x * x + y * y + z * z <= R * R;
    }

    /**
     * 頭上の水球: マイクラらしく、水の箱を積んだ球。ゆっくり回り、表面の箱がぷるぷる揺れる。
     * 少し光る（発光）。中心には紫の光。
     */
    private static void voxelOrb(PoseStack ps, MultiBufferSource buf, Vec3 c, float r, double time) {
        float cell = r / (ORB_G + 0.35F);
        ps.pushPose();
        ps.translate(c.x, c.y, c.z);
        // 中の光
        ps.pushPose();
        ps.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        HydraFx.glow(ps.last().pose(), buf.getBuffer(FxTypes.GLOW), r * 1.7F, 0.55F, 0.35F, 1F, 0.55F);
        ps.popPose();
        ps.mulPose(Axis.YP.rotation((float) (time * 0.02)));
        ps.mulPose(Axis.XP.rotation((float) Math.sin(time * 0.013) * 0.2F));
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(WATER_BLOCK));
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        float h = cell * 0.5F;
        for (int[] q : ORB_CELLS) {
            // 表面の箱は、波打つように少し出入りする
            float wob = 1F + 0.06F * (float) Math.sin(time * 0.25 + q[0] * 0.9 + q[1] * 1.3 + q[2] * 0.7);
            float x = q[0] * cell * wob, y = q[1] * cell * wob, z = q[2] * cell * wob;
            float lum = 0.82F + 0.18F * (float) Math.sin(time * 0.15 + q[1] * 0.6);
            HydraFx.boxAt(m, n, vc, x, y, z, h, 0.8F * lum, 0.82F * lum, 1F, 0.78F, 0xF000F0, q[3]);
        }
        ps.popPose();
    }

    /** 中心 c・半径 r の球（緯度経度の帯）。u を回して流れて見せる */
    private static void sphere(PoseStack ps, VertexConsumer vc, Vec3 c, float r, float spin, float alpha) {
        Matrix4f m = ps.last().pose();
        Matrix3f n = ps.last().normal();
        int lat = 10, lon = 18;
        for (int i = 0; i < lat; i++) {
            double t0 = Math.PI * i / lat, t1 = Math.PI * (i + 1) / lat;
            for (int j = 0; j < lon; j++) {
                double p0 = Math.PI * 2 * j / lon, p1 = Math.PI * 2 * (j + 1) / lon;
                float u0 = j / (float) lon * 3 + spin, u1 = (j + 1) / (float) lon * 3 + spin;
                float v0 = i / (float) lat * 2, v1 = (i + 1) / (float) lat * 2;
                sv(vc, m, n, c, r, t0, p0, u0, v0, alpha);
                sv(vc, m, n, c, r, t0, p1, u1, v0, alpha);
                sv(vc, m, n, c, r, t1, p1, u1, v1, alpha);
                sv(vc, m, n, c, r, t1, p0, u0, v1, alpha);
            }
        }
    }

    private static void sv(VertexConsumer vc, Matrix4f m, Matrix3f n, Vec3 c, float r, double th, double ph, float u, float v, float a) {
        float nx = (float) (Math.sin(th) * Math.cos(ph)), ny = (float) Math.cos(th), nz = (float) (Math.sin(th) * Math.sin(ph));
        vc.vertex(m, (float) c.x + nx * r, (float) c.y + ny * r, (float) c.z + nz * r).color(1F, 1F, 1F, a).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(0xF000F0).normal(n, nx, ny, nz).endVertex();
    }

    /** 尾の溜め: 体の周りで水が渦を巻く（溜めるほど大きく・高く・速く。振ると弾けて消える） */
    private void drawVortex(HydraEntity e, float partial, PoseStack ps, MultiBufferSource buf) {
        if (e.action != HydraEntity.ACT_TAIL) return;
        double t = e.level().getGameTime() + partial;
        double el = t - e.actionT0;
        double end = HydraEntity.TAIL_CHARGE + HydraEntity.TAIL_SWEEP;
        if (el < 0 || el > end) return;
        float k = (float) Math.min(1, el / HydraEntity.TAIL_CHARGE);
        float fade = (float) Mth.clamp(Math.min(el / 15.0, (end - el) / 8.0), 0, 1);
        VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucent(HydraGeyserRenderer.WATER));
        for (int i = 0; i < 3; i++) {
            float r = 7.5F + 4.5F * k + i * 2.2F;
            float h = 1.2F + 3.5F * k - i * 0.6F;
            float spin = (float) (t * (0.06 + 0.18 * k) * (i % 2 == 0 ? 1 : 1.3)) + i;
            ps.pushPose();
            ps.translate(0, 0.4 + i * 0.5, 0);
            ps.mulPose(Axis.YP.rotation(spin));
            // 内側へ巻き込む、少しすぼまった筒
            HydraGeyserRenderer.column(vc, ps, r, r * 0.82F, h, (float) (t * 0.1), (0.75F - i * 0.15F) * fade, 0xF000F0);
            ps.popPose();
        }
    }

    private void drawBeams(HydraEntity e, float partial, PoseStack ps, MultiBufferSource buf) {
        double time = e.level().getGameTime() + partial;
        Vec3 pos = e.getPosition(partial);
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
        float pitch = e.bodyPitch(partial);
        for (int k = 0; k < HydraRig.SLOTS; k++) {
            HydraHead h = e.heads[k];
            if (h.mode != HydraHead.BEAM) continue;
            double el = time - h.t0;
            if (el < HydraHead.BEAM_CHARGE || el > HydraHead.BEAM_END) continue;
            HydraRig.Pose p = e.headPose(k, time, pos, yaw, pitch);
            Vec3 m = HydraRig.toWorld(p.mouth(), pos, yaw);
            Vec3 dir = h.target().subtract(m).normalize();
            Vec3 far = m.add(dir.scale(72));
            BlockHitResult bh = e.level().clip(new ClipContext(m, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
            Vec3 end = bh.getType() == HitResult.Type.MISS ? far : bh.getLocation();
            if (bh.getType() == HitResult.Type.BLOCK && bh.getDirection() == net.minecraft.core.Direction.UP)
                HydraClientFx.addScorch(bh.getLocation(), 1.5, e.getId() * 32 + k);
            // 出始め・終わりは細く
            float f = (float) Math.min(1, Math.min((el - HydraHead.BEAM_CHARGE) / 5.0, (HydraHead.BEAM_END - el) / 6.0));
            float scroll = (float) (time * 0.18 % 1.0);
            VertexConsumer vc = buf.getBuffer(RenderType.energySwirl(BEAM, 0, -scroll));
            Vec3 a = m.subtract(pos), b = end.subtract(pos);
            ribbon(ps, vc, a, b, 1.15F * f, 0.35F, 0.12F, 0.55F);
            ribbon(ps, vc, a, b, 0.65F * f, 0.75F, 0.35F, 1.0F);
            ribbon(ps, vc, a, b, 0.22F * f, 1.0F, 0.85F, 1.0F);
            // 当たった所のしぶき
            if (e.level().random.nextFloat() < 0.6F) {
                var lv = e.level();
                for (int i = 0; i < 3; i++) {
                    lv.addParticle(ParticleTypes.SPLASH, end.x, end.y, end.z, (lv.random.nextDouble() - 0.5) * 0.6, 0.4, (lv.random.nextDouble() - 0.5) * 0.6);
                }
                lv.addParticle(HydraVenomBall.VENOM, end.x, end.y + 0.3, end.z, 0, 0.05, 0);
            }
        }
    }

    /** a から b への、十字に組んだ2枚の帯（幅 w） */
    private static void ribbon(PoseStack ps, VertexConsumer vc, Vec3 a, Vec3 b, float w, float r, float g, float bl) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 1e-3) return;
        Vec3 dir = d.scale(1 / len);
        Vec3 s1 = dir.cross(new Vec3(0, 1, 0));
        if (s1.lengthSqr() < 1e-4) s1 = new Vec3(1, 0, 0);
        s1 = s1.normalize();
        Vec3 s2 = s1.cross(dir).normalize();
        Matrix4f mat = ps.last().pose();
        Matrix3f nm = ps.last().normal();
        float v1 = (float) (len / 3.0);
        for (Vec3 s : new Vec3[] {s1.scale(w / 2), s2.scale(w / 2)}) {
            v(vc, mat, nm, a.subtract(s), 0, 0, r, g, bl);
            v(vc, mat, nm, a.add(s), 1, 0, r, g, bl);
            v(vc, mat, nm, b.add(s), 1, v1, r, g, bl);
            v(vc, mat, nm, b.subtract(s), 0, v1, r, g, bl);
        }
    }

    private static void v(VertexConsumer vc, Matrix4f m, Matrix3f n, Vec3 p, float u, float v, float r, float g, float b) {
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, 1F).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(0xF000F0).normal(n, 0, 1, 0).endVertex();
    }
}
