package luckytail.katanacraft.client.shinkoku;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.raiju.RaijuFx;
import luckytail.katanacraft.combat.ShinkokuPlan;
import luckytail.katanacraft.registry.ModEffects;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * 神刻断ち・神格のまわりの細かな演出。
 *  - 無音の溜め: 刻断ちの直前に世界の音が消え、一太刀と同時に轟音が戻る
 *  - 静止した世界: 舞い上がった砂・葉・水しぶき・火の粉が、時が止まると空中で止まり、動き出すと落ちる（亀裂へも引かれる）
 *  - 衝撃波: 爆風が通った地面から草や葉・土・水しぶきが吹き飛ぶ
 *  - 余韻: 爆発の後、金の灰と光の羽がゆっくり降る。砕けた刀の破片は光になって散る
 *  - 神格のオーラ: 背中の光輪・体のまわりの金の紋様・光る目。命が燃える心拍が画面の縁で脈打つ
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class ShinkokuFx {
    private ShinkokuFx() {}

    // ------------------------------------------------------------------ 小さな粒（自前で動かして描く）

    enum Kind {
        SAND(0.78F, 0.68F, 0.48F, 0.9F, false, 0.04F, 0.09F),
        DIRT(0.45F, 0.33F, 0.22F, 0.9F, false, 0.04F, 0.09F),
        LEAF(0.35F, 0.62F, 0.25F, 0.95F, false, 0.012F, 0.16F),
        WATER(0.55F, 0.75F, 1.0F, 0.6F, false, 0.05F, 0.08F),
        EMBER(1.0F, 0.5F, 0.15F, 1.0F, true, -0.004F, 0.07F),
        ASH(0.75F, 0.7F, 0.6F, 0.7F, false, 0.012F, 0.06F),
        FEATHER(1.0F, 0.85F, 0.45F, 0.9F, true, 0.006F, 0.35F),
        SHARD(0.95F, 0.95F, 1.0F, 1.0F, true, 0.04F, 0.12F),
        MOTE(1.0F, 0.9F, 0.55F, 1.0F, true, -0.01F, 0.08F);

        final float r, g, b, a, gravity, size;
        final boolean glow;
        Kind(float r, float g, float b, float a, boolean glow, float gravity, float size) {
            this.r = r; this.g = g; this.b = b; this.a = a; this.glow = glow; this.gravity = gravity; this.size = size;
        }
    }

    static final class Mote {
        Kind kind;
        double x, y, z, vx, vy, vz;
        float age, life, size, rot, spin, phase;
        /** 止まった時の中にいる粒（その奥義の始まり。-1 = 止まらない） */
        long castStart = -1;
        Vec3 pull;
        Mote(Kind k, double x, double y, double z, double vx, double vy, double vz, float life, float size) {
            this.kind = k; this.x = x; this.y = y; this.z = z; this.vx = vx; this.vy = vy; this.vz = vz; this.life = life; this.size = size;
        }
    }

    private static final List<Mote> MOTES = new ArrayList<>();

    // ------------------------------------------------------------------ 爆発の煙（ふくらむ煙のかたまり）

    static final class Puff {
        double x, y, z, vx, vy, vz;
        float age, life, s0, s1, rot, spin, buoy, heat;
        double dist;
        Puff(double x, double y, double z, double vx, double vy, double vz, float life, float s0, float s1, float buoy, float heat, float rot, float spin) {
            this.x = x; this.y = y; this.z = z; this.vx = vx; this.vy = vy; this.vz = vz;
            this.life = life; this.s0 = s0; this.s1 = s1; this.buoy = buoy; this.heat = heat; this.rot = rot; this.spin = spin;
        }
        float size() {
            float u = Mth.clamp(age / life, 0F, 1F);
            return s0 + (s1 - s0) * (1F - (1F - u) * (1F - u));
        }
    }

    private static final List<Puff> PUFFS = new ArrayList<>();
    private static final net.minecraft.resources.ResourceLocation SMOKE =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/fx/smoke_puff.png");

    private static void puff(Puff p) {
        if (PUFFS.size() < 1400) PUFFS.add(p);
    }

    /** 爆ぜた瞬間: 火柱の煙・きのこ雲の傘 */
    private static void boomSmoke(Vec3 g, RandomSource r) {
        // 火柱（立ちのぼる）
        for (int i = 0; i < 110; i++) {
            double a = r.nextDouble() * Math.PI * 2, rr = r.nextDouble() * 10;
            puff(new Puff(g.x + Math.cos(a) * rr, g.y + r.nextDouble() * 12, g.z + Math.sin(a) * rr,
                    Math.cos(a) * 0.1, 1.0 + r.nextDouble() * 1.6, Math.sin(a) * 0.1,
                    180 + r.nextFloat() * 100, 5F + r.nextFloat() * 4, 12F + r.nextFloat() * 10, 0.012F, 1F, r.nextFloat() * 6, (r.nextFloat() - 0.5F) * 0.02F));
        }
        // きのこ雲の傘（高く上がってから横へ広がる）
        for (int i = 0; i < 90; i++) {
            double a = r.nextDouble() * Math.PI * 2, rr = r.nextDouble() * 8;
            puff(new Puff(g.x + Math.cos(a) * rr, g.y + 10, g.z + Math.sin(a) * rr,
                    Math.cos(a) * (0.6 + r.nextDouble() * 0.9), 2.4 + r.nextDouble() * 1.4, Math.sin(a) * (0.6 + r.nextDouble() * 0.9),
                    220 + r.nextFloat() * 100, 8F + r.nextFloat() * 6, 24F + r.nextFloat() * 16, 0.0F, 1F, r.nextFloat() * 6, (r.nextFloat() - 0.5F) * 0.015F));
        }
    }

    /** 衝撃波の輪に沿って、地を這う煙 */
    private static void ringSmoke(Vec3 g, double R, RandomSource r) {
        for (int i = 0; i < 16; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            double out = 0.4 + r.nextDouble() * 0.5;
            puff(new Puff(g.x + Math.cos(a) * R, g.y + 1 + r.nextDouble() * 3, g.z + Math.sin(a) * R,
                    Math.cos(a) * out, 0.05 + r.nextDouble() * 0.12, Math.sin(a) * out,
                    120 + r.nextFloat() * 120, 5F + r.nextFloat() * 4, 14F + r.nextFloat() * 10, 0.003F, 0.6F, r.nextFloat() * 6, (r.nextFloat() - 0.5F) * 0.02F));
        }
    }
    private static final int MAX = 4000;

    private static void add(Mote m) {
        if (MOTES.size() < MAX) MOTES.add(m);
    }

    /** 足元のブロックから、舞い上がる粒の種類 */
    private static Kind kindAt(BlockState bs) {
        if (bs.is(Blocks.WATER) || !bs.getFluidState().isEmpty()) return Kind.WATER;
        if (bs.is(BlockTags.LEAVES) || bs.is(Blocks.GRASS_BLOCK) || bs.is(BlockTags.FLOWERS) || bs.is(Blocks.GRASS) || bs.is(Blocks.TALL_GRASS)
                || bs.is(Blocks.MOSS_BLOCK)) return Kind.LEAF;
        if (bs.is(BlockTags.SAND) || bs.is(Blocks.GRAVEL) || bs.is(Blocks.SANDSTONE)) return Kind.SAND;
        return Kind.DIRT;
    }

    private static BlockState surface(net.minecraft.world.level.Level level, double x, double z, double[] outY) {
        int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
        BlockPos bp = new BlockPos(Mth.floor(x), h - 1, Mth.floor(z));
        outY[0] = h;
        return level.getBlockState(bp);
    }

    /** 時が止まる直前: まわりの地面から砂や葉が舞い上がる（そのまま宙で止まる） */
    static void kickUp(ShinkokuPlan plan, long castStart) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RandomSource r = mc.level.random;
        double[] gy = new double[1];
        for (int i = 0; i < 700; i++) {
            double a = r.nextDouble() * Math.PI * 2, rr = Math.sqrt(r.nextDouble()) * 44;
            double x = plan.center.x + Math.cos(a) * rr, z = plan.center.z + Math.sin(a) * rr;
            BlockState bs = surface(mc.level, x, z, gy);
            if (Math.abs(gy[0] - plan.center.y) > 12) continue;
            Kind k = i % 7 == 0 ? Kind.EMBER : kindAt(bs);
            Mote m = new Mote(k, x, gy[0] + 0.1, z, r.nextGaussian() * 0.04, 0.12 + r.nextDouble() * 0.35, r.nextGaussian() * 0.04,
                    ShinkokuPlan.BOOM + 40, k.size * (0.6F + r.nextFloat() * 0.8F));
            if (k == Kind.EMBER) m.vy *= 0.5;
            m.castStart = castStart;
            m.pull = plan.riftMid();
            m.spin = (r.nextFloat() - 0.5F) * 0.4F;
            m.phase = r.nextFloat() * 10F;
            add(m);
        }
    }

    // ------------------------------------------------------------------ 毎tick

    private static long lastTick = -1;
    private static double lastGround;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        long now = ClientKatanaState.clientTicks;
        if (now == lastTick) return;
        lastTick = now;
        RandomSource r = mc.level.random;
        // 奥義ごとの出来事
        for (ShinkokuClient.CastView c : ShinkokuClient.views()) {
            float t = (float) Math.floor(ShinkokuPlan.eff(now - c.start()));
            if (LAST_T.size() > 32) LAST_T.clear();
            Float last = LAST_T.put(c.start(), t);
            if (last != null && last == t) continue;
            ShinkokuPlan plan = c.plan();
            if (t == 2) kickUp(plan, c.start());
            lastGround = plan.center.y;
            if (t == ShinkokuPlan.SLASH && c.inside()) {
                // 無音から轟音へ
                Vec3 p = mc.gameRenderer.getMainCamera().getPosition();
                // まず切り裂く音、そこに雷鳴と轟音が重なる（亀裂が開く音はその後）
                mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        luckytail.katanacraft.registry.ModSounds.GIANT_SLASH.get(), 1.0F, 1.0F));
                mc.level.playLocalSound(p.x, p.y, p.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 6F, 0.5F, false);
                mc.level.playLocalSound(p.x, p.y, p.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 3F, 0.55F, false);
                mc.level.playLocalSound(p.x, p.y, p.z, SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 3F, 0.7F, false);
            }
            // 衝撃波の通り道から、草や葉・土・水しぶきが外へ吹き飛ぶ
            float bt = t - ShinkokuPlan.BOOM;
            if (bt == 0) boomSmoke(new Vec3(plan.center.x, plan.center.y + 1, plan.center.z), r);
            if (bt >= 0 && bt < 26) {
                float xx = Mth.clamp(bt / 26F, 0F, 1F);
                ringSmoke(new Vec3(plan.center.x, plan.center.y, plan.center.z), 120 * 1.3 * (1 - Math.pow(1 - xx, 3)) * 0.95, r);
            }
            if (bt >= 0 && bt < 30) {
                float x = Mth.clamp(bt / 26F, 0F, 1F);
                double R = 120 * 1.3 * (1 - Math.pow(1 - x, 3));
                double[] gy = new double[1];
                Vec3 g = plan.center;
                for (int i = 0; i < 70; i++) {
                    double a = r.nextDouble() * Math.PI * 2, rr = R * (0.9 + r.nextDouble() * 0.12);
                    double px = g.x + Math.cos(a) * rr, pz = g.z + Math.sin(a) * rr;
                    BlockState bs = surface(mc.level, px, pz, gy);
                    if (Math.abs(gy[0] - g.y) > 25) continue;
                    Kind k = kindAt(bs);
                    double out = 0.6 + r.nextDouble() * 0.7;
                    add(new Mote(k, px, gy[0] + 0.2, pz, Math.cos(a) * out, 0.25 + r.nextDouble() * 0.5, Math.sin(a) * out,
                            30 + r.nextFloat() * 30, k.size * (0.8F + r.nextFloat())));
                    if (k == Kind.WATER && i % 3 == 0) mc.level.addParticle(ParticleTypes.SPLASH, px, gy[0] + 0.1, pz, 0, 0.3, 0);
                    if (i % 4 == 0) mc.level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, px, gy[0] + 0.3, pz, Math.cos(a) * 0.2, 0.05, Math.sin(a) * 0.2);
                }
            }
            // 余韻: 金の灰と光の羽
            if (bt >= 14 && bt < 220 && c.inside()) {
                int n = bt < 80 ? 8 : 3;
                for (int i = 0; i < n; i++) {
                    double a = r.nextDouble() * Math.PI * 2, rr = Math.sqrt(r.nextDouble()) * 70;
                    Kind k = i % 3 == 0 ? Kind.FEATHER : Kind.ASH;
                    Mote m = new Mote(k, plan.center.x + Math.cos(a) * rr, plan.center.y + 35 + r.nextDouble() * 35, plan.center.z + Math.sin(a) * rr,
                            0, -0.02, 0, 260 + r.nextFloat() * 80, k.size * (0.7F + r.nextFloat() * 0.7F));
                    m.phase = r.nextFloat() * 10F;
                    m.spin = (r.nextFloat() - 0.5F) * 0.08F;
                    add(m);
                }
            }
        }
        // 煙
        for (int i = PUFFS.size() - 1; i >= 0; i--) {
            Puff p = PUFFS.get(i);
            p.age++;
            if (p.age > p.life) { PUFFS.remove(i); continue; }
            p.vx *= 0.955; p.vz *= 0.955;
            p.vy = p.vy * 0.95 + p.buoy;
            // 高い所では横へ広がる（きのこ雲の傘）
            if (p.y > 90 + lastGround) { p.vy *= 0.8; }
            p.x += p.vx; p.y += p.vy; p.z += p.vz;
            p.rot += p.spin;
            p.heat = Math.max(0F, p.heat - 0.035F);
        }
        // 動かす
        for (int i = MOTES.size() - 1; i >= 0; i--) {
            Mote m = MOTES.get(i);
            boolean frozen = false;
            float ct = m.castStart >= 0 ? ShinkokuPlan.eff(now - m.castStart) : -1;
            if (m.castStart >= 0 && ct >= ShinkokuPlan.STOP && ct < ShinkokuPlan.RESUME) frozen = true;
            if (m.castStart >= 0 && ct >= ShinkokuPlan.BOOM) {
                MOTES.remove(i); // 亀裂に呑まれて爆ぜた
                continue;
            }
            m.age++;
            if (m.age > m.life) {
                MOTES.remove(i);
                continue;
            }
            if (frozen) continue;
            switch (m.kind) {
                case ASH, FEATHER -> {
                    // ゆらゆらと降る
                    m.vx = Mth.sin(m.age * 0.05F + m.phase) * 0.05;
                    m.vz = Mth.cos(m.age * 0.043F + m.phase) * 0.05;
                    m.vy = -(m.kind == Kind.FEATHER ? 0.06 : 0.04) - 0.01 * Mth.sin(m.age * 0.1F + m.phase);
                }
                case MOTE -> {
                    m.vx *= 0.92; m.vz *= 0.92;
                    m.vy = m.vy * 0.92 + 0.008;
                }
                default -> {
                    m.vy -= m.kind.gravity;
                    double drag = m.kind == Kind.LEAF ? 0.93 : 0.97;
                    m.vx *= drag; m.vy *= drag; m.vz *= drag;
                    if (m.kind == Kind.LEAF) { m.vx += Mth.sin(m.age * 0.2F + m.phase) * 0.01; }
                }
            }
            // 時が動き出した後は、亀裂の真ん中へ引かれる
            if (m.pull != null && m.castStart >= 0 && ct >= ShinkokuPlan.RESUME) {
                Vec3 d = m.pull.subtract(m.x, m.y, m.z);
                double l = d.length();
                if (l > 1) {
                    double k = 0.035 + 0.04 * Mth.clamp((ct - ShinkokuPlan.RESUME) / 20F, 0F, 1F);
                    m.vx += d.x / l * k; m.vy += d.y / l * k + m.kind.gravity; m.vz += d.z / l * k;
                }
            }
            // 刀の破片は少し飛んでから光の粒になる
            if (m.kind == Kind.SHARD && m.age > 14) {
                m.kind = Kind.MOTE;
                m.size *= 0.7F;
                m.life = m.age + 30 + (m.phase * 3);
            }
            m.x += m.vx; m.y += m.vy; m.z += m.vz;
            m.rot += m.spin;
        }
    }

    /** 刀が砕けた: 破片が飛び散り、光になって消える */
    public static void shatterKatana(Player p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RandomSource r = mc.level.random;
        Vec3 hand = p.getEyePosition().add(p.getViewVector(1F).scale(0.8)).add(0, -0.5, 0);
        for (int i = 0; i < 40; i++) {
            Mote m = new Mote(Kind.SHARD, hand.x, hand.y, hand.z, r.nextGaussian() * 0.18, 0.12 + r.nextDouble() * 0.2, r.nextGaussian() * 0.18,
                    80, 0.06F + r.nextFloat() * 0.12F);
            m.spin = (r.nextFloat() - 0.5F) * 0.8F;
            m.phase = r.nextFloat() * 10F;
            add(m);
        }
        mc.level.playLocalSound(hand.x, hand.y, hand.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.5F, 0.6F, false);
        mc.level.playLocalSound(hand.x, hand.y, hand.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.2F, 1.4F, false);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        MOTES.clear();
        PUFFS.clear();
        restoreVolume();
    }

    // ------------------------------------------------------------------ 描画

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        if (!PUFFS.isEmpty()) renderPuffs(ps, buf, camera, cam, partial);
        boolean auras = false;
        for (Player p : mc.level.players()) if (p.hasEffect(ModEffects.DIVINITY.get())) { auras = true; break; }
        if (MOTES.isEmpty() && !auras) return;
        Vector3f lv = camera.getLeftVector(), uv = camera.getUpVector();
        Vec3 left = new Vec3(lv.x(), lv.y(), lv.z()), up = new Vec3(uv.x(), uv.y(), uv.z());
        long now = ClientKatanaState.clientTicks;
        if (!MOTES.isEmpty()) {
            VertexConsumer vc = buf.getBuffer(RenderType.debugQuads());
            drawMotes(ps.last().pose(), vc, cam, left, up, partial, now, false);
            buf.endBatch(RenderType.debugQuads());
        }
        VertexConsumer vc = buf.getBuffer(RenderType.lightning());
        if (!MOTES.isEmpty()) drawMotes(ps.last().pose(), vc, cam, left, up, partial, now, true);
        for (Player p : mc.level.players()) {
            if (!p.hasEffect(ModEffects.DIVINITY.get())) continue;
            boolean self = p == mc.player && mc.getCameraEntity() == p && mc.options.getCameraType() == CameraType.FIRST_PERSON;
            aura(ps, vc, cam, p, partial, self);
        }
        buf.endBatch(RenderType.lightning());
    }

    private static void renderPuffs(PoseStack ps, MultiBufferSource.BufferSource buf, Camera camera, Vec3 cam, float partial) {
        Vector3f lv = camera.getLeftVector(), uv = camera.getUpVector();
        Vec3 left = new Vec3(lv.x(), lv.y(), lv.z()), up = new Vec3(uv.x(), uv.y(), uv.z());
        for (Puff p : PUFFS) {
            double dx = p.x - cam.x, dy = p.y - cam.y, dz = p.z - cam.z;
            p.dist = dx * dx + dy * dy + dz * dz;
        }
        PUFFS.sort((a, b) -> Double.compare(b.dist, a.dist)); // 遠い順（半透明を正しく重ねる）
        Matrix4f m = ps.last().pose();
        org.joml.Matrix3f n = ps.last().normal();
        RenderType rt = RenderType.entityTranslucent(SMOKE);
        VertexConsumer vc = buf.getBuffer(rt);
        for (Puff p : PUFFS) {
            float u = Mth.clamp(p.age / p.life, 0F, 1F);
            float a = Mth.clamp(p.age / 4F, 0F, 1F) * (1F - u) * (1F - u) * 0.85F;
            if (a <= 0.01F) continue;
            // 熱いうちは下から照らされた橙、冷めると灰色から黒へ
            float h = p.heat;
            float gray = 0.22F + 0.18F * (1F - u);
            float cr = gray + h * 0.75F, cg = gray + h * 0.35F, cb = gray + h * 0.08F;
            puffQuad(m, n, vc, p, cam, left, up, partial, Mth.clamp(cr, 0F, 1F), Mth.clamp(cg, 0F, 1F), Mth.clamp(cb, 0F, 1F), a, 1F);
        }
        buf.endBatch(rt);
        // 火の照り返し（熱い煙だけ、加算で光らせる）
        RenderType glow = RenderType.eyes(SMOKE);
        VertexConsumer gv = buf.getBuffer(glow);
        for (Puff p : PUFFS) {
            if (p.heat <= 0.05F) continue;
            float k = p.heat * p.heat * 0.8F;
            puffQuad(m, n, gv, p, cam, left, up, partial, k, k * 0.5F, k * 0.12F, 1F, 0.8F);
        }
        buf.endBatch(glow);
    }

    private static void puffQuad(Matrix4f m, org.joml.Matrix3f n, VertexConsumer vc, Puff p, Vec3 cam, Vec3 left, Vec3 up, float pt,
                                 float r, float g, float b, float a, float scale) {
        double x = p.x + p.vx * pt - cam.x, y = p.y + p.vy * pt - cam.y, z = p.z + p.vz * pt - cam.z;
        float s = p.size() * scale;
        float c = Mth.cos(p.rot), sn = Mth.sin(p.rot);
        Vec3 ax = left.scale(c * s).add(up.scale(sn * s)), ay = left.scale(-sn * s).add(up.scale(c * s));
        Vec3 o = new Vec3(x, y, z);
        Vec3[] q = {o.subtract(ax).subtract(ay), o.add(ax).subtract(ay), o.add(ax).add(ay), o.subtract(ax).add(ay)};
        float[][] uv = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
        for (int i = 0; i < 4; i++) {
            vc.vertex(m, (float) q[i].x, (float) q[i].y, (float) q[i].z).color(r, g, b, a).uv(uv[i][0], uv[i][1])
                    .overlayCoords(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).uv2(0xF000F0).normal(n, 0, 1, 0).endVertex();
        }
    }

    private static void drawMotes(Matrix4f m, VertexConsumer vc, Vec3 cam, Vec3 left, Vec3 up, float partial, long now, boolean glow) {
        for (Mote mo : MOTES) {
            if (mo.kind.glow != glow) continue;
            float ct = mo.castStart >= 0 ? ShinkokuPlan.eff(now - mo.castStart) : -1;
            boolean frozen = mo.castStart >= 0 && ct >= ShinkokuPlan.STOP && ct < ShinkokuPlan.RESUME;
            float pt = frozen ? 0F : partial;
            double x = mo.x + mo.vx * pt - cam.x, y = mo.y + mo.vy * pt - cam.y, z = mo.z + mo.vz * pt - cam.z;
            if (x * x + y * y + z * z > 200 * 200) continue;
            float fade = Mth.clamp((mo.life - mo.age) / 20F, 0F, 1F) * Mth.clamp(mo.age / 3F + 0.3F, 0F, 1F);
            float a = mo.kind.a * fade;
            if (glow && mo.kind == Kind.EMBER) a *= 0.7F + 0.3F * Mth.sin(now * 0.5F + mo.phase);
            float s = mo.size;
            float rot = mo.rot + mo.spin * pt;
            float c = Mth.cos(rot), sn = Mth.sin(rot);
            // 羽と葉は細長く
            float sx = s, sy = mo.kind == Kind.FEATHER ? s * 0.3F : mo.kind == Kind.LEAF ? s * 0.6F : s;
            Vec3 ax = left.scale(c * sx).add(up.scale(sn * sx)), ay = left.scale(-sn * sy).add(up.scale(c * sy));
            float r = mo.kind.r, g = mo.kind.g, b = mo.kind.b;
            if (mo.kind == Kind.LEAF) { g *= 0.8F + 0.2F * Mth.sin(mo.phase * 3); }
            Vec3 p = new Vec3(x, y, z);
            Vec3[] q = {p.subtract(ax).subtract(ay), p.add(ax).subtract(ay), p.add(ax).add(ay), p.subtract(ax).add(ay)};
            for (int i = 0; i < 4; i++) vc.vertex(m, (float) q[i].x, (float) q[i].y, (float) q[i].z).color(r, g, b, a).endVertex();
            for (int i = 3; i >= 0; i--) vc.vertex(m, (float) q[i].x, (float) q[i].y, (float) q[i].z).color(r, g, b, a).endVertex();
            if (glow && (mo.kind == Kind.FEATHER || mo.kind == Kind.MOTE)) {
                // にじむ光
                Vec3 bx = left.scale(s * 2.2), by = up.scale(s * 2.2);
                Vec3[] h = {p.subtract(bx).subtract(by), p.add(bx).subtract(by), p.add(bx).add(by), p.subtract(bx).add(by)};
                for (int i = 0; i < 4; i++) vc.vertex(m, (float) h[i].x, (float) h[i].y, (float) h[i].z).color(r, g * 0.8F, b * 0.5F, a * 0.15F).endVertex();
            }
        }
    }

    /** 神格のオーラ: 足元・背中・頭上の金の魔法陣と、立ちのぼる金の粒、光る目 */
    private static void aura(PoseStack ps, VertexConsumer vc, Vec3 cam, Player p, float partial, boolean self) {
        float t = ClientKatanaState.clientTicks + partial;
        Vec3 pos = p.getPosition(partial);
        float by = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot) * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(-Mth.sin(by), 0, Mth.cos(by));
        float pulse = 0.8F + 0.2F * Mth.sin(t * 0.25F);
        // 足元の魔法陣（ゆっくり回る）
        ps.pushPose();
        ps.translate(pos.x - cam.x, pos.y + 0.06 - cam.y, pos.z - cam.z);
        ps.mulPose(Axis.YP.rotation(t * 0.02F));
        circle(ps, vc, 2.1F, t, 0.85F * pulse, true);
        ps.popPose();
        // 立ちのぼる金の粒
        java.util.Random r = new java.util.Random(p.getId() * 31L);
        for (int k = 0; k < 12; k++) {
            float ph = (t * 0.02F + r.nextFloat()) % 1F;
            double a = r.nextDouble() * Math.PI * 2, rr = 0.4 + r.nextDouble() * 1.4;
            Vec3 q = pos.add(Math.cos(a) * rr, ph * 2.6, Math.sin(a) * rr);
            RaijuFx.bolt(ps.last(), vc, q.subtract(cam), q.add(0, 0.14, 0).subtract(cam), k, 0.02F, 1, 0F, 1F, 0.85F, 0.4F, Mth.sin(ph * Mth.PI));
        }
        if (self) return;
        // 背中の魔法陣（頭の後ろ、体の向きに立つ）
        // 頭の位置と向きは、描かれたモデルから取る（技のモーションで体が傾いても、顔からずれないように）
        Matrix4f head = luckytail.katanacraft.client.HeadTrack.head(p, ps.last().pose(), cam, partial);
        Vec3 mid = head == null ? pos.add(0, p.getEyeHeight() + 0.05, 0) : onHead(head, 0, -0.25F, 0).add(cam);
        Vec3 hc = mid.subtract(fwd.scale(0.45));
        ps.pushPose();
        ps.translate(hc.x - cam.x, hc.y - cam.y, hc.z - cam.z);
        ps.mulPose(Axis.YP.rotationDegrees(-by * Mth.RAD_TO_DEG));
        ps.mulPose(Axis.XP.rotationDegrees(90));
        ps.mulPose(Axis.YP.rotation(-t * 0.03F));
        circle(ps, vc, 0.85F, t, 0.95F * pulse, false);
        ps.popPose();
        // 頭上の小さな魔法陣
        ps.pushPose();
        ps.translate(mid.x - cam.x, mid.y + 0.58 - cam.y, mid.z - cam.z);
        ps.mulPose(Axis.YP.rotation(-t * 0.05F));
        circle(ps, vc, 0.45F, t, 0.8F * pulse, false);
        ps.popPose();
        // 光る目
        float hy = Mth.lerp(partial, p.yHeadRotO, p.yHeadRot) * Mth.DEG_TO_RAD;
        float xr = p.getViewXRot(partial) * Mth.DEG_TO_RAD;
        Vec3 hf = new Vec3(-Mth.sin(hy) * Mth.cos(xr), -Mth.sin(xr), Mth.cos(hy) * Mth.cos(xr));
        Vec3 hr = new Vec3(-Mth.cos(hy), 0, -Mth.sin(hy));
        Vec3 eye = p.getEyePosition(partial).add(hf.scale(0.27)).add(0, -0.02, 0);
        for (int s = -1; s <= 1; s += 2) {
            Vec3 e = eye.add(hr.scale(0.12 * s));
            if (head != null) {
                // モデルの顔の、目の所（顔の面からわずかに手前）
                e = onHead(head, -0.125F * s, -0.22F, -0.288F).add(cam);
                hr = onHead(head, -1F, 0F, 0F).subtract(onHead(head, 0F, 0F, 0F)).normalize();
            }
            RaijuFx.bolt(ps.last(), vc, e.subtract(hr.scale(0.06)).subtract(cam), e.add(hr.scale(0.06)).subtract(cam), s, 0.03F, 1, 0F, 1F, 0.95F, 0.7F, 1F);
            RaijuFx.bolt(ps.last(), vc, e.subtract(hr.scale(0.2)).subtract(cam), e.add(hr.scale(0.2)).subtract(cam), s + 9, 0.02F, 1, 0F, 1F, 0.8F, 0.3F, 0.5F * pulse);
        }
    }

    /** 頭のモデルの上の点（1 = 1 ブロック）。カメラからの位置を返す */
    private static Vec3 onHead(Matrix4f head, float x, float y, float z) {
        Vector3f v = head.transformPosition(new Vector3f(x, y, z));
        return new Vec3(v.x, v.y, v.z);
    }

    /**
     * 金の魔法陣（xz 面、半径 R）: 三重の輪、回る刻みの帯、六芒星、八芒星、6つの小さな輪、中心の太陽。
     * big = 足元用（刻みや輪を多く）
     */
    private static void circle(PoseStack ps, VertexConsumer vc, float R, float t, float al, boolean big) {
        PoseStack.Pose pose = ps.last();
        float w = R * 0.009F + 0.004F, wt = w * 0.55F; // 太い線と細い線
        float cr = 1F, cg = 0.86F, cb = 0.45F;
        // 輪（外から内へ、太さを変えて何重にも）
        float[][] rings = {{1.0F, 1.6F}, {0.975F, 0.5F}, {0.92F, 1F}, {0.865F, 0.5F}, {0.83F, 0.8F}, {0.7F, 0.5F}, {0.62F, 1F},
                {0.5F, 0.5F}, {0.42F, 0.8F}, {0.34F, 0.5F}, {0.2F, 0.8F}, {0.12F, 0.5F}};
        for (float[] rr : rings) RaijuFx.ring(pose, vc, R * rr[0], w * rr[1], 0F, cr, cg, cb, al);
        RaijuFx.ring(pose, vc, R * 1.05F, w * 3F, 0F, cr, cg * 0.8F, cb * 0.5F, al * 0.22F);
        // 外の帯: 文字のような刻み（逆回り）
        int glyphs = big ? 96 : 60;
        for (int k = 0; k < glyphs; k++) {
            float a = k / (float) glyphs * Mth.TWO_PI - t * 0.025F;
            float c = Mth.cos(a), s = Mth.sin(a), tc = -s, ts = c;
            float r0 = R * 0.925F, r1 = R * 0.97F, rm = R * 0.9475F, d = R * 0.012F;
            switch (k % 5) {
                case 0 -> line(pose, vc, c * r0, s * r0, c * r1, s * r1, wt, al);
                case 1 -> { line(pose, vc, c * r0 + tc * d, s * r0 + ts * d, c * r1 - tc * d, s * r1 - ts * d, wt, al); line(pose, vc, c * rm - tc * d, s * rm - ts * d, c * rm + tc * d, s * rm + ts * d, wt, al); }
                case 2 -> { line(pose, vc, c * r0, s * r0, c * rm + tc * d, s * rm + ts * d, wt, al); line(pose, vc, c * rm + tc * d, s * rm + ts * d, c * r1, s * r1, wt, al); }
                case 3 -> { line(pose, vc, c * rm - tc * d, s * rm - ts * d, c * rm + tc * d, s * rm + ts * d, wt, al); line(pose, vc, c * r1 - tc * d, s * r1 - ts * d, c * r1 + tc * d, s * r1 + ts * d, wt, al); }
                default -> dot(pose, vc, c * rm, s * rm, d * 0.8F, wt, al);
            }
        }
        // 二つ目の帯: 細かい目盛り（順回り）
        int ticks = big ? 120 : 72;
        for (int k = 0; k < ticks; k++) {
            float a = k / (float) ticks * Mth.TWO_PI + t * 0.015F;
            float r0 = R * (k % 6 == 0 ? 0.835F : 0.848F);
            line(pose, vc, Mth.cos(a) * r0, Mth.sin(a) * r0, Mth.cos(a) * R * 0.865F, Mth.sin(a) * R * 0.865F, wt, al);
        }
        // 星形: 十二芒星、六芒星、八芒星、五芒星
        star(pose, vc, R * 0.83F, 12, 5, t * 0.01F, wt, al);
        star(pose, vc, R * 0.7F, 6, 2, -t * 0.02F, w, al);
        star(pose, vc, R * 0.7F, 6, 1, -t * 0.02F, wt, al);
        star(pose, vc, R * 0.62F, 8, 3, t * 0.03F, w * 0.8F, al);
        star(pose, vc, R * 0.62F, 8, 2, t * 0.03F + Mth.PI / 8, wt, al);
        star(pose, vc, R * 0.34F, 5, 2, -t * 0.04F, wt, al);
        // 十二の小さな輪（太陽と月の満ち欠けを交互に）
        for (int k = 0; k < 12; k++) {
            float a = k / 12F * Mth.TWO_PI + Mth.PI / 12 + t * 0.012F;
            float cx = Mth.cos(a) * R * 0.765F, cz = Mth.sin(a) * R * 0.765F;
            float rr = R * 0.05F;
            circ(pose, vc, cx, cz, rr, wt, al, 14);
            if (k % 2 == 0) {
                circ(pose, vc, cx, cz, rr * 0.45F, wt, al, 10);
                for (int j = 0; j < 8; j++) {
                    float b = j / 8F * Mth.TWO_PI;
                    line(pose, vc, cx + Mth.cos(b) * rr * 0.55F, cz + Mth.sin(b) * rr * 0.55F, cx + Mth.cos(b) * rr * 0.85F, cz + Mth.sin(b) * rr * 0.85F, wt, al);
                }
            } else {
                float ph = k / 12F * Mth.TWO_PI;
                float kk = Mth.cos(ph);
                float r2 = rr * 0.7F;
                for (int j = 0; j < 8; j++) {
                    float b0 = -Mth.HALF_PI + j / 8F * Mth.PI, b1 = -Mth.HALF_PI + (j + 1) / 8F * Mth.PI;
                    line(pose, vc, cx + Mth.cos(b0) * r2, cz + Mth.sin(b0) * r2, cx + Mth.cos(b1) * r2, cz + Mth.sin(b1) * r2, wt, al);
                    line(pose, vc, cx + Mth.cos(b0) * r2 * kk, cz + Mth.sin(b0) * r2, cx + Mth.cos(b1) * r2 * kk, cz + Mth.sin(b1) * r2, wt, al);
                }
            }
        }
        // 内側の目盛りと、外側の小さな点の輪
        for (int k = 0; k < 36; k++) {
            float a = k / 36F * Mth.TWO_PI - t * 0.02F;
            line(pose, vc, Mth.cos(a) * R * 0.42F, Mth.sin(a) * R * 0.42F, Mth.cos(a) * R * (k % 3 == 0 ? 0.47F : 0.45F), Mth.sin(a) * R * (k % 3 == 0 ? 0.47F : 0.45F), wt, al);
        }
        if (big) {
            for (int k = 0; k < 36; k++) {
                float a = k / 36F * Mth.TWO_PI + t * 0.01F;
                dot(pose, vc, Mth.cos(a) * R * 1.1F, Mth.sin(a) * R * 1.1F, R * 0.012F, wt, al * 0.8F);
            }
        }
        // 中心の太陽
        for (int k = 0; k < 16; k++) {
            float a = k / 16F * Mth.TWO_PI + t * 0.05F;
            float l = k % 2 == 0 ? 0.3F : 0.25F;
            line(pose, vc, Mth.cos(a) * R * 0.21F, Mth.sin(a) * R * 0.21F, Mth.cos(a) * R * l, Mth.sin(a) * R * l, wt, al);
        }
        star(pose, vc, R * 0.12F, 6, 2, t * 0.06F, wt, al);
    }

    private static void circ(PoseStack.Pose pose, VertexConsumer vc, float cx, float cz, float r, float w, float al, int n) {
        for (int i = 0; i < n; i++) {
            float b0 = i / (float) n * Mth.TWO_PI, b1 = (i + 1) / (float) n * Mth.TWO_PI;
            line(pose, vc, cx + Mth.cos(b0) * r, cz + Mth.sin(b0) * r, cx + Mth.cos(b1) * r, cz + Mth.sin(b1) * r, w, al);
        }
    }

    private static void dot(PoseStack.Pose pose, VertexConsumer vc, float cx, float cz, float r, float w, float al) {
        circ(pose, vc, cx, cz, r, w, al, 6);
    }

    private static void line(PoseStack.Pose pose, VertexConsumer vc, float x0, float z0, float x1, float z1, float w, float al) {
        RaijuFx.bolt(pose, vc, new Vec3(x0, 0, z0), new Vec3(x1, 0, z1), 0, w, 1, 0F, 1F, 0.9F, 0.55F, al);
    }

    private static void star(PoseStack.Pose pose, VertexConsumer vc, float r, int n, int step, float rot, float w, float al) {
        for (int i = 0; i < n; i++) {
            float a0 = rot + i * Mth.TWO_PI / n, a1 = rot + (i + step) * Mth.TWO_PI / n;
            line(pose, vc, Mth.cos(a0) * r, Mth.sin(a0) * r, Mth.cos(a1) * r, Mth.sin(a1) * r, w, al);
        }
    }

    // ------------------------------------------------------------------ 命が燃える心拍（画面の縁）

    /** 心拍の位相 0〜1（ドクン、ドクンの音と画面の縁を揃える） */
    private static float beatPhase;
    private static boolean hadDivinity;
    /** 打った直後の大きな鼓動の残り回数 */
    private static int strongBeats;

    private static float beatPeriod(Player p) {
        float hp = Mth.clamp(p.getHealth() / Math.max(1F, p.getMaxHealth()), 0F, 1F);
        return 12F + 14F * hp; // 命が減るほど速く
    }

    @SubscribeEvent
    public static void onHeartTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null || mc.level == null || mc.isPaused()) return;
        boolean has = p.hasEffect(ModEffects.DIVINITY.get());
        if (has && !hadDivinity) {
            // 打った瞬間: すぐに大きく脈打ち始める
            beatPhase = 0.999F;
            strongBeats = 8;
        }
        hadDivinity = has;
        if (!has) return;
        beatPhase += 1F / beatPeriod(p);
        if (beatPhase >= 1F) {
            beatPhase -= 1F;
            if (ShinkokuClient.localActive()) return;
            float hp = Mth.clamp(p.getHealth() / Math.max(1F, p.getMaxHealth()), 0F, 1F);
            float vol = strongBeats > 0 ? 1.0F - (8 - strongBeats) * 0.06F : 0.3F + 0.5F * (1F - hp);
            if (strongBeats > 0) strongBeats--;
            float pitch = 0.95F + 0.15F * (1F - hp);
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    luckytail.katanacraft.registry.ModSounds.HEARTBEAT.get(), pitch, vol));
        }
    }

    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null || !p.hasEffect(ModEffects.DIVINITY.get()) || ShinkokuClient.localActive()) return;
        float hp = Mth.clamp(p.getHealth() / Math.max(1F, p.getMaxHealth()), 0F, 1F);
        float ph = (beatPhase + (mc.isPaused() ? 0F : event.getPartialTick()) / beatPeriod(p)) % 1F;
        // ドクン、ドクン（2つの山）
        float beat = (float) (Math.exp(-Math.pow((ph - 0.05) * 18, 2)) + 0.65 * Math.exp(-Math.pow((ph - 0.22) * 18, 2)));
        float k = (strongBeats > 0 ? 1F : 0.35F + 0.65F * (1F - hp)) * beat;
        if (k <= 0.02F) return;
        int w = event.getWindow().getGuiScaledWidth(), h = event.getWindow().getGuiScaledHeight();
        var g = event.getGuiGraphics();
        int ew = Math.max(8, Math.min(w, h) / 6);
        int a = Math.round(150 * k);
        int red = 0x9A1206, gold = 0xC8901E;
        g.fillGradient(0, 0, w, ew, (a << 24) | red, 0x00000000 | red);
        g.fillGradient(0, h - ew, w, h, red, (a << 24) | red);
        int steps = 10;
        for (int i = 0; i < steps; i++) {
            int aa = Math.round(a * (1F - i / (float) steps));
            int x0 = i * ew / steps, x1 = (i + 1) * ew / steps;
            g.fill(x0, 0, x1, h, (aa << 24) | red);
            g.fill(w - x1, 0, w - x0, h, (aa << 24) | red);
        }
        // 金のふち
        int ga = Math.round(70 * k);
        g.fill(0, 0, w, 2, (ga << 24) | gold);
        g.fill(0, h - 2, w, h, (ga << 24) | gold);
        g.fill(0, 0, 2, h, (ga << 24) | gold);
        g.fill(w - 2, 0, w, h, (ga << 24) | gold);
    }

    // ------------------------------------------------------------------ 無音の溜め

    private static final java.util.Map<Long, Float> LAST_T = new java.util.HashMap<>();

    private static boolean silenced;

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        float want = 1F;
        for (ShinkokuClient.CastView c : ShinkokuClient.views()) {
            if (!c.inside()) continue;
            float t = ShinkokuPlan.eff(ClientKatanaState.clientTicks + event.renderTickTime - c.start());
            // 撃ち出す音が鳴り終わってから、一太刀の直前にすっと音が消える（およそ0.4秒の無音）
            float s0 = ShinkokuPlan.SLASH - 9;
            if (t >= s0 && t < ShinkokuPlan.SLASH) want = Math.min(want, 1F - Mth.clamp((t - s0) / 2F, 0F, 1F));
        }
        if (want < 0.999F) {
            float base = mc.options.getSoundSourceVolume(SoundSource.MASTER);
            mc.getSoundManager().updateSourceVolume(SoundSource.MASTER, base * want);
            silenced = true;
        } else if (silenced) {
            restoreVolume();
        }
    }

    private static void restoreVolume() {
        if (!silenced) return;
        Minecraft mc = Minecraft.getInstance();
        mc.getSoundManager().updateSourceVolume(SoundSource.MASTER, mc.options.getSoundSourceVolume(SoundSource.MASTER));
        silenced = false;
    }
}
