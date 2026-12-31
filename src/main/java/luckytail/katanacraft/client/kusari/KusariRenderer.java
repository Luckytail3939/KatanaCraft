package luckytail.katanacraft.client.kusari;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.combat.KusariPlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 鞭の形態（変形中も含む）の鎖蛇: 手の中の柄から、9 枚の刃と鎖を世界の中に描く。刃は紫の毒の気をまとう（KusariAura）。
 * 手に持った物の描画（ItemRenderer）から呼ばれる時は、手の位置と向きは渡された pose がそのまま正しい。
 * 一人称ビューモデルの時は KusariClient.onStage が draw を呼ぶ。
 */
public class KusariRenderer extends BlockEntityWithoutLevelRenderer {
    private static KusariRenderer instance;

    public static KusariRenderer get() {
        if (instance == null) instance = new KusariRenderer();
        return instance;
    }

    private static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/kusari_glow.png");
    private static final ResourceLocation AURA = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/entity/kusari_aura.png");
    private static final ResourceLocation HILT = part("hilt"), LINK = part("link"), DRAWN = part("drawn"), SHEATHED = part("sheathed");
    private static final ResourceLocation[] SEG = new ResourceLocation[KusariWhip.SEGS], LATCH = new ResourceLocation[KusariWhip.SEGS - 1];
    static {
        for (int i = 0; i < SEG.length; i++) SEG[i] = part("seg" + i);
        for (int i = 0; i < LATCH.length; i++) LATCH[i] = part("latch" + i);
    }
    /** 鎖の輪 1 つの間隔（ブロック・大きくした後） */
    private static final float PITCH = 0.085F;

    private static ResourceLocation part(String n) {
        return ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "item/kusarihebi_" + n + "_3d");
    }

    /** 変形に使うモデルを読み込ませる */
    public static void registerModels(java.util.function.Consumer<ResourceLocation> out) {
        out.accept(HILT);
        out.accept(LINK);
        for (ResourceLocation r : SEG) out.accept(r);
        for (ResourceLocation r : LATCH) out.accept(r);
    }

    private KusariRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    private static void model(ResourceLocation id, ItemStack stack, PoseStack ps, VertexConsumer vc, int light) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel m = mc.getModelManager().getModel(id);
        mc.getItemRenderer().renderModelLists(m, stack, light, OverlayTexture.NO_OVERLAY, ps, vc);
    }

    private static PoseStack stack(Matrix4f base, Matrix4f local) {
        PoseStack ps = new PoseStack();
        ps.last().pose().set(base).mul(local);
        // 陰のための向き（拡大の分は除く）
        ps.last().pose().normal(ps.last().normal());
        Vector3f c = ps.last().normal().getColumn(0, new Vector3f());
        ps.last().normal().scale(1F / Math.max(1.0E-4F, c.length()));
        return ps;
    }

    @Override
    public void renderByItem(ItemStack item, ItemDisplayContext ctx, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        boolean hand = ctx == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND || ctx == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        if (hand && KusariClient.renderHeld(pose.last().pose(), this, item, buffers, light)) model(HILT, item, pose, vc(buffers, item), light);
        else model(hand || ctx.firstPerson() ? DRAWN : SHEATHED, item, pose, vc(buffers, item), light);     // 持ち物の欄・額縁などでは、いつもの姿
    }

    private static VertexConsumer vc(MultiBufferSource buffers, ItemStack item) {
        return ItemRenderer.getFoilBufferDirect(buffers, Sheets.cutoutBlockSheet(), true, item.hasFoil());
    }

    /**
     * 柄より先を描く（形は s.body.shape に出来ている）。
     * @param feet 足もとの座標 → 描画先
     * @param at   足もとの位置（世界）
     */
    void draw(KusariClient.State s, Matrix4f feet, Vec3 at, ItemStack item, MultiBufferSource buffers, int light, float partial) {
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(at);
        draw(s, s.body.shape, feet, new Vector3f((float) eye.x, (float) eye.y, (float) eye.z), item, buffers, light, partial);
        trail(s, s.body.shape, feet, at, buffers.getBuffer(RenderType.eyes(GLOW)), s.ext(partial) * (0.3F + 0.7F * heat(item)), KusariClient.now() + partial);
    }

    private static float heat(ItemStack item) {
        net.minecraft.client.multiplayer.ClientLevel level = Minecraft.getInstance().level;
        return level == null ? 0F : luckytail.katanacraft.item.KusarihebiItem.venomHeat(item, level.getGameTime());
    }

    /** 刃・鎖と、まとう気（eye: カメラの位置。feet の前の座標で） */
    void draw(KusariClient.State s, KusariWhip whip, Matrix4f feet, Vector3f eye, ItemStack item, MultiBufferSource buffers, int light, float partial) {
        float t = s.time(partial), e = s.ext(partial), now = KusariClient.now() + partial;
        VertexConsumer vc = vc(buffers, item);
        Matrix4f[] segs = new Matrix4f[KusariWhip.SEGS];
        for (int i = 0; i < KusariWhip.SEGS; i++) {
            segs[i] = whip.seg(i);
            model(SEG[i], item, stack(feet, segs[i]), vc, light);
            if (i < LATCH.length) model(LATCH[i], item, stack(feet, whip.latch(i, segs[i], KusariPlan.latch(s.clip, i, t, s.gap(i + 1, partial)))), vc, light);
        }
        links(whip, item, feet, vc, light);

        // 光（重ねて足す）: 刃の溝・まとう気
        float front = KusariPlan.auraFront(s.clip, t), heat = heat(item), power = KusariPlan.aura(s.clip, t, e) * heat;       // 毒が切れると、気も光も消える
        VertexConsumer glow = buffers.getBuffer(RenderType.eyes(GLOW));
        groove(feet, segs, glow, front, power, now, s.lockAt);
        VertexConsumer aura = buffers.getBuffer(RenderType.eyes(AURA));
        KusariAura.build(whip, front, power, eye, now,
                (x, y, z, u, v, r, g, b) -> v(aura, feet, x, y, z, u, v, r, g, b));
    }

    /** 刃の間の鎖: 伸びた分だけ輪が増え、1 つおきに 90 度ひねる */
    private static void links(KusariWhip whip, ItemStack item, Matrix4f feet, VertexConsumer vc, int light) {
        for (int i = 0; i < KusariWhip.SEGS; i++) {
            Vector3f[] c = whip.chain[i];
            float size = 1F + 0.45F * (whip.grow[i] - 1F), len = 0;
            for (int k = 0; k < KusariWhip.SUB; k++) len += c[k].distance(c[k + 1]);
            if (len < 0.02F) continue;
            // 刃の中まで少し入れて、つながって見えるように
            int n = Math.max(1, Math.round(len / PITCH)) + 1;
            for (int j = 0; j < n; j++) {
                float d = len * j / (n - 1F);
                int k = 0;
                float seg = c[0].distance(c[1]);
                while (k < KusariWhip.SUB - 1 && d > seg) {
                    d -= seg;
                    k++;
                    seg = c[k].distance(c[k + 1]);
                }
                if (seg < 1.0E-5F) continue;
                Vector3f y = new Vector3f(c[k + 1]).sub(c[k]).normalize(), p = new Vector3f(c[k]).fma(Math.min(d, seg), y);
                Vector3f z = new Vector3f(whip.spine[i]).fma(-whip.spine[i].dot(y), y);
                if (z.lengthSquared() < 1.0E-4F) continue;
                z.normalize();
                Vector3f x = new Vector3f(y).cross(z);
                Matrix4f m = new Matrix4f(x.x, x.y, x.z, 0, y.x, y.y, y.z, 0, z.x, z.y, z.z, 0, p.x, p.y, p.z, 1);
                if ((j & 1) == 1) m.rotateY((float) Math.PI / 2F);
                model(LINK, item, stack(feet, m.scale(size)), vc, light);
            }
        }
    }

    private static final int FULL = 0xF000F0;

    private static void v(VertexConsumer vc, Matrix4f m, float x, float y, float z, float u, float w, float r, float g, float b) {
        vc.vertex(m, x, y, z).color(r, g, b, 1F).uv(u, w).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(FULL).normal(0, 1, 0).endVertex();
    }

    /** 毒の溝: 刃の両面で、鋼と刃の境目が淡く光る */
    private static void groove(Matrix4f feet, Matrix4f[] segs, VertexConsumer vc, float front, float power, float now, float[] lockAt) {
        for (int i = 0; i < KusariWhip.SEGS; i++) {
            float in = Math.max(0F, Math.min(1F, front * KusariWhip.SEGS - i));
            if (in <= 0 || power <= 0) continue;
            float g = 0.8F * power * (0.75F + 0.25F * (float) Math.sin(now * 0.5F - i * 0.8F));
            g *= 1F + 2.2F * (float) Math.exp(-Math.max(0F, now - lockAt[i]) * 0.7F);      // 噛み合った瞬間に光る
            float[] q = KusariWhip.SEG[i];
            Matrix4f m = new Matrix4f(feet).mul(segs[i]);
            float y0 = q[4] / 16F, z0 = q[5] / 16F, y1 = y0 + (q[6] / 16F - y0) * in, z1 = z0 + (q[7] / 16F - z0) * in;
            for (int side = -1; side <= 1; side += 2) {
                float x = (KusariWhip.CX + side * 0.137F) / 16F;
                // 芯の細い線と、まわりの淡いにじみ
                strip(vc, m, x, y0, z0, y1, z1, 0.10F / 16F, 0.95F * g, 0.50F * g, 1.0F * g, side);
                strip(vc, m, x + side * 0.0006F, y0, z0, y1, z1, 0.42F / 16F, 0.30F * g, 0.09F * g, 0.42F * g, side);
            }
        }
    }

    private static void strip(VertexConsumer vc, Matrix4f m, float x, float y0, float z0, float y1, float z1, float w, float r, float g, float b, int side) {
        if (side > 0) {
            v(vc, m, x, y0, z0 - w, 0, 0, r, g, b);
            v(vc, m, x, y1, z1 - w, 1, 0, r, g, b);
            v(vc, m, x, y1, z1 + w, 1, 1, r, g, b);
            v(vc, m, x, y0, z0 + w, 0, 1, r, g, b);
        } else {
            v(vc, m, x, y0, z0 + w, 0, 1, r, g, b);
            v(vc, m, x, y1, z1 + w, 1, 1, r, g, b);
            v(vc, m, x, y1, z1 - w, 1, 0, r, g, b);
            v(vc, m, x, y0, z0 - w, 0, 0, r, g, b);
        }
    }

    /** 跡を残す時間（tick）と、位置を覚える間隔 */
    private static final float TRAIL = 2.4F, SAMPLE = 0.25F;

    /** 振った跡: 少し前の刃の位置との間を、紫の光の膜でつなぐ（先の方ほど濃い・動いていない所には出ない） */
    private static void trail(KusariClient.State s, KusariWhip whip, Matrix4f feet, Vec3 at, VertexConsumer vc, float ext, float now) {
        int n = KusariWhip.SEGS + 1;
        Vec3[] cur = new Vec3[n];
        for (int i = 0; i < n; i++) {
            Vector3f q = i == n - 1 ? whip.end[i - 1] : new Vector3f(whip.start[i]).lerp(whip.end[i], 0.5F);
            cur[i] = at.add(q.x, q.y, q.z);
        }
        java.util.ArrayDeque<KusariClient.Trail> d = s.trail;
        while (!d.isEmpty() && (now - d.peekLast().time() > TRAIL || d.peekLast().time() > now + 0.01F)) d.removeLast();
        if (ext > 0.25F) {
            Vec3[] a = cur;
            float ta = now;
            for (KusariClient.Trail o : d) {
                Vec3[] b = o.at();
                float dt = Math.max(0.05F, ta - o.time()), f0 = Math.max(0F, 1 - (now - ta) / TRAIL), f1 = Math.max(0F, 1 - (now - o.time()) / TRAIL);
                if (ta - o.time() > 0.01F) {
                    float k0 = power(a[1], b[1], dt) * ext / n;
                    for (int i = 1; i < n - 1; i++) {
                        float k1 = power(a[i + 1], b[i + 1], dt) * ext * (i + 1) / n;
                        if (k0 > 0.004F || k1 > 0.004F) quad(vc, feet, rel(a[i], at), rel(a[i + 1], at), rel(b[i + 1], at), rel(b[i], at),
                                k0 * f0, k1 * f0, k1 * f1, k0 * f1);
                        k0 = k1;
                    }
                }
                a = b;
                ta = o.time();
            }
        }
        if (d.isEmpty() || now - d.peekFirst().time() >= SAMPLE) d.addFirst(new KusariClient.Trail(now, cur));
    }

    /** 1 tick にどれだけ動いたか → 跡の濃さ */
    private static float power(Vec3 a, Vec3 b, float dt) {
        return 0.34F * Math.max(0F, Math.min(1F, ((float) a.distanceTo(b) / dt - 0.35F) / 0.9F));
    }

    private static Vector3f rel(Vec3 p, Vec3 at) {
        return new Vector3f((float) (p.x - at.x), (float) (p.y - at.y), (float) (p.z - at.z));
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float ka, float kb, float kc, float kd) {
        p(vc, m, a, ka);
        p(vc, m, b, kb);
        p(vc, m, c, kc);
        p(vc, m, d, kd);
        p(vc, m, d, kd);
        p(vc, m, c, kc);
        p(vc, m, b, kb);
        p(vc, m, a, ka);
    }

    private static void p(VertexConsumer vc, Matrix4f m, Vector3f q, float k) {
        v(vc, m, q.x, q.y, q.z, 0.5F, 0.5F, 0.66F * k, 0.34F * k, 0.98F * k);
    }
}
