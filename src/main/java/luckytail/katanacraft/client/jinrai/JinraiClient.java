package luckytail.katanacraft.client.jinrai;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import luckytail.katanacraft.Config;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.combat.JinraiManager;
import luckytail.katanacraft.network.C2SJinraiDashPacket;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CJinraiPacket;
import luckytail.katanacraft.registry.ModEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 紫電・迅雷降臨のクライアント側。
 *  - 動いた跡に残像（サンデヴィスタン風）
 *  - 画面が緑がかる
 *  - 空中でジャンプ → 視線の方へ瞬く
 *  - 一人の時、周りの飛び道具もゆっくりに（生き物はサーバー側で遅くなる）
 *  - 雷の反動で減った最大体力を、左からひび割れた灰色のハートで表示
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class JinraiClient {
    private JinraiClient() {}

    /** 迅雷降臨の最中のプレイヤー → 周りの時間の遅さ */
    private static final Map<Integer, Float> ACTIVE = new HashMap<>();

    // ---- 自分 ----
    private static long startTime = -1000, endTime = -1000;
    private static boolean wasActive;

    public static boolean localActive() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && ACTIVE.containsKey(mc.player.getId());
    }

    public static boolean isActive(Entity e) {
        return ACTIVE.containsKey(e.getId());
    }

    public static void handle(S2CJinraiPacket p) {
        Minecraft mc = Minecraft.getInstance();
        boolean local = mc.player != null && p.entityId == mc.player.getId();
        if (p.active) {
            // 雷を身に受けて、弾けさせる
            if (!ACTIVE.containsKey(p.entityId) && mc.level != null && mc.level.getEntity(p.entityId) instanceof Player pl)
                luckytail.katanacraft.client.KatanaAnimationHooks.playThirdPerson(pl, "jinrai_cast", 2);
            ACTIVE.put(p.entityId, p.slow);
            if (local) {
                startTime = ClientKatanaState.clientTicks;
                maxBlinks = JinraiManager.blinks(p.level);
                blinksUsed = 0;
            }
        } else {
            ACTIVE.remove(p.entityId);
            if (local) {
                endTime = ClientKatanaState.clientTicks;
                dashTicks = 0;
            }
        }
    }

    // ------------------------------------------------------------------ 残像

    private static final int GHOST_LIFE = 12;
    private static final int MAX_GHOSTS = 24;

    private record Ghost(double x, double y, double z, float bodyYaw, float headYaw, float pitch,
                         float limbPos, float limbSpeed, float age, boolean crouch, long born) {}

    private static final Map<Integer, ArrayDeque<Ghost>> GHOSTS = new HashMap<>();
    private static final Map<Integer, Vec3> LAST = new HashMap<>();

    private static void record(Player p, long now, boolean force) {
        // 1tick前の位置から、さらに動きの反対側へ少し下げる（描かれている体より前に出ないように）
        Vec3 prev = new Vec3(p.xo, p.yo, p.zo);
        Vec3 mv = p.position().subtract(prev);
        Vec3 pos = prev.subtract(mv.x * 0.6, 0, mv.z * 0.6);
        Vec3 last = LAST.get(p.getId());
        if (!force && last != null && last.distanceToSqr(pos) < 0.3 * 0.3) return;
        LAST.put(p.getId(), pos);
        ArrayDeque<Ghost> q = GHOSTS.computeIfAbsent(p.getId(), k -> new ArrayDeque<>());
        q.addLast(new Ghost(pos.x, pos.y, pos.z, p.yBodyRot, p.yHeadRot, p.getXRot(),
                p.walkAnimation.position(), p.walkAnimation.speed(), p.tickCount, p.isCrouching(), now));
        while (q.size() > MAX_GHOSTS) q.removeFirst();
    }

    /** 指定の位置・向きに残像を1つ置く（極磁雷葬など、他の技からも使う） */
    public static void ghostAt(Player p, Vec3 pos, float bodyYaw, long now) {
        ArrayDeque<Ghost> q = GHOSTS.computeIfAbsent(p.getId(), k -> new ArrayDeque<>());
        q.addLast(new Ghost(pos.x, pos.y, pos.z, bodyYaw, bodyYaw, p.getXRot(),
                p.walkAnimation.position(), p.walkAnimation.speed(), p.tickCount, p.isCrouching(), now));
        while (q.size() > MAX_GHOSTS) q.removeFirst();
    }

    /** 残像の色（緑 → 青緑 → 紫 → 桃 と移ろう） */
    private static final float[][] PALETTE = {
            {0.35F, 1.00F, 0.55F},
            {0.30F, 1.00F, 0.95F},
            {0.62F, 0.48F, 1.00F},
            {1.00F, 0.42F, 0.85F},
    };

    private static float[] color(long born) {
        float h = (born * 0.09F) % PALETTE.length;
        int i = (int) h;
        float f = h - i;
        float[] a = PALETTE[i], b = PALETTE[(i + 1) % PALETTE.length];
        return new float[] {Mth.lerp(f, a[0], b[0]), Mth.lerp(f, a[1], b[1]), Mth.lerp(f, a[2], b[2])};
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || GHOSTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float partial = event.getPartialTick();
        float now = ClientKatanaState.clientTicks + partial;
        Vec3 cam = event.getCamera().getPosition();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();

        for (Map.Entry<Integer, ArrayDeque<Ghost>> en : GHOSTS.entrySet()) {
            Entity e = level.getEntity(en.getKey());
            if (!(e instanceof AbstractClientPlayer pl) || pl.isInvisible()) continue;
            EntityRenderer<? super AbstractClientPlayer> r = mc.getEntityRenderDispatcher().getRenderer(pl);
            if (!(r instanceof PlayerRenderer pr)) continue;
            PlayerModel<AbstractClientPlayer> model = pr.getModel();
            ResourceLocation skin = pl.getSkinTextureLocation();
            VertexConsumer vc = buf.getBuffer(RenderType.entityTranslucentEmissive(skin));
            boolean self = pl == mc.player;

            for (Ghost g : en.getValue()) {
                float f = (now - g.born()) / GHOST_LIFE;
                if (f < 0F || f >= 1F) continue;
                // 一人称では、目の前に重なる残像は描かない
                if (self && firstPerson && cam.distanceToSqr(g.x(), g.y() + pl.getEyeHeight(), g.z()) < 1.6 * 1.6) continue;
                float alpha = 0.5F * (1F - f) * (1F - f);
                float[] c = color(g.born());

                ps.pushPose();
                ps.translate(g.x() - cam.x, g.y() - cam.y, g.z() - cam.z);
                ps.mulPose(Axis.YP.rotationDegrees(180F - g.bodyYaw()));
                luckytail.katanacraft.client.ClipPose.body(ps, luckytail.katanacraft.client.ClipPose.current(pl)); // 本体と同じ腰の高さ・ひねり
                ps.scale(-1F, -1F, 1F);
                ps.scale(0.9375F, 0.9375F, 0.9375F);
                ps.translate(0F, -1.501F, 0F);

                model.young = false;
                model.riding = false;
                model.crouching = g.crouch();
                model.attackTime = 0F;
                model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
                model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
                model.setupAnim(pl, g.limbPos(), g.limbSpeed(), g.age(), Mth.wrapDegrees(g.headYaw() - g.bodyYaw()), g.pitch());
                model.renderToBuffer(ps, vc, 0xF000F0, OverlayTexture.NO_OVERLAY, c[0], c[1], c[2], alpha);
                ps.popPose();
            }
        }
        buf.endBatch();
    }

    // ------------------------------------------------------------------ 毎tick

    // 空中の瞬き
    private static final int DASH_TICKS = 6;
    private static final double DASH_SPEED = 1.8;
    private static boolean prevJump;
    private static int blinksUsed;
    private static int maxBlinks = 1;
    private static int dashTicks;
    private static int airTicks;
    private static Vec3 dashDir = Vec3.ZERO;
    private static long dashTime = -1000;

    // 飛び道具の巻き戻し
    private record Snap(Projectile e, Vec3 pos, Vec3 vel, float yRot, float xRot) {}
    private static final List<Snap> SNAPS = new ArrayList<>();

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null) {
            reset();
            return;
        }
        if (event.phase == TickEvent.Phase.START) {
            tickDash(mc, p);
            float slow = localSlow();
            SmoothSlow.tick(slow);
            snapshotProjectiles(level);
            return;
        }
        // ---- END ----
        for (Snap s : SNAPS) {
            if (s.e().isRemoved()) continue;
            s.e().setPos(s.pos());
            s.e().setDeltaMovement(s.vel());
            s.e().setYRot(s.yRot());
            s.e().setXRot(s.xRot());
            s.e().xo = s.pos().x;
            s.e().yo = s.pos().y;
            s.e().zo = s.pos().z;
        }
        SNAPS.clear();

        long now = ClientKatanaState.clientTicks;
        ACTIVE.keySet().removeIf(id -> level.getEntity(id) == null && (mc.player == null || id != mc.player.getId()));
        for (Integer id : ACTIVE.keySet()) {
            if (level.getEntity(id) instanceof Player pl) {
                record(pl, now, false);
                // 体の周りで小さく弾ける雷
                if (pl.getRandom().nextInt(3) == 0) {
                    level.addParticle(ParticleTypes.ELECTRIC_SPARK,
                            pl.getX() + (pl.getRandom().nextDouble() - 0.5) * 0.8, pl.getY() + pl.getRandom().nextDouble() * 1.8,
                            pl.getZ() + (pl.getRandom().nextDouble() - 0.5) * 0.8, 0, 0, 0);
                }
            }
        }
        // 古い残像を片付ける
        Iterator<Map.Entry<Integer, ArrayDeque<Ghost>>> it = GHOSTS.entrySet().iterator();
        while (it.hasNext()) {
            ArrayDeque<Ghost> q = it.next().getValue();
            while (!q.isEmpty() && now - q.peekFirst().born() > GHOST_LIFE) q.removeFirst();
            if (q.isEmpty()) it.remove();
        }
        LAST.keySet().removeIf(id -> !ACTIVE.containsKey(id));

        boolean active = localActive();
        if (active && !wasActive) p.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1F, 1.8F);
        wasActive = active;
    }

    private static void tickDash(Minecraft mc, LocalPlayer p) {
        boolean active = localActive();
        boolean jump = mc.options.keyJump.isDown();
        if (p.onGround() || p.isInWater() || p.onClimbable()) {
            blinksUsed = 0;
            airTicks = 0;
        } else {
            airTicks++;
        }
        if (active && jump && !prevJump && airTicks > 1 && blinksUsed < maxBlinks && dashTicks <= 1 && mc.screen == null
                && !p.getAbilities().flying && !p.isPassenger() && !p.isFallFlying() && !p.isSpectator()) {
            blinksUsed++;
            dashTicks = DASH_TICKS;
            dashDir = p.getLookAngle().normalize();
            dashTime = ClientKatanaState.clientTicks;
            ModNetwork.CHANNEL.sendToServer(new C2SJinraiDashPacket());
        }
        prevJump = jump;
        if (!active) dashTicks = 0;
        if (dashTicks > 0) {
            dashTicks--;
            p.setDeltaMovement(dashDir.scale(dashTicks > 0 ? DASH_SPEED : DASH_SPEED * 0.3));
            p.fallDistance = 0F;
        }
    }

    private static void snapshotProjectiles(ClientLevel level) {
        SNAPS.clear();
        // ゲーム速度方式: サーバーの飛び道具は遅くなるが、手元の飛び道具は普段の速さで先に進んでしまう。
        // 手元でも同じ割合で tick を飛ばして、ずれ（カクつき）を減らす
        float slow = localSlow();
        if (slow <= 0F) return;
        double speed = 1.0 - slow;
        long tk = ClientKatanaState.clientTicks;
        if (Math.floor((tk + 1) * speed) != Math.floor(tk * speed)) return;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof Projectile pr)) continue;
            if (pr.getOwner() != null && ACTIVE.containsKey(pr.getOwner().getId())) continue;
            if (pr.getOwner() != null && JinraiManager.immuneToSlow(pr.getOwner())) continue;
            SNAPS.add(new Snap(pr, pr.position(), pr.getDeltaMovement(), pr.getYRot(), pr.getXRot()));
        }
    }

    /** 一人で遊んでいる時の、周りの時間の遅さ（迅雷降臨の最中） */
    private static float localSlow() {
        float slow = 0F;
        for (float v : ACTIVE.values()) slow = Math.max(slow, v);
        return slow;
    }

    private static void reset() {
        ACTIVE.clear();
        GHOSTS.clear();
        LAST.clear();
        SNAPS.clear();
        dashTicks = 0;
        wasActive = false;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    /** 速くなっても、視野が広がりすぎないように */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onFov(ComputeFovModifierEvent event) {
        if (!localActive()) return;
        float pulse = Math.max(0F, 1F - (ClientKatanaState.clientTicks - dashTime) / 6F) * 0.12F;
        event.setNewFovModifier(Math.min(event.getNewFovModifier(), 1.15F) + pulse);
    }

    // ------------------------------------------------------------------ 画面の緑


    /** 0〜1: 迅雷降臨の画面の強さ（始まりと終わりはなめらかに） */
    private static float strength(float partial) {
        float t = ClientKatanaState.clientTicks + partial;
        if (localActive()) return Mth.clamp((t - startTime) / 6F, 0F, 1F);
        return Mth.clamp(1F - (t - endTime) / 10F, 0F, 1F);
    }

    public static final IGuiOverlay TINT = (gui, g, partialTick, width, height) -> {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float s = strength(partialTick);
        if (s <= 0F) return;
        float t = ClientKatanaState.clientTicks + partialTick;
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();

        // 画面の引き伸ばしと縁の深緑は、シェーダー（renderScreen）で描く
        RenderSystem.defaultBlendFunc();

        // 始まりの閃光
        float flash = Math.max(0F, 1F - (t - startTime) / 8F);
        if (localActive() && flash > 0F) {
            int fa = (int) (255 * 0.55F * flash * flash);
            g.fill(0, 0, width, height, (fa << 24) | 0xC8FFD8);
        }
        // 瞬いた瞬間
        float dash = Math.max(0F, 1F - (t - dashTime) / 5F);
        if (dash > 0F) {
            int da = (int) (255 * 0.18F * dash);
            g.fill(0, 0, width, height, (da << 24) | 0x9CFFE0);
        }

        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    };

    /** 空中で瞬ける残りの回数（体幹ゲージの上、KatanaHud から）。cy = 菱形の中心の高さ */
    public static void drawBlinks(net.minecraft.client.gui.GuiGraphics g, int cx, int cy, float t) {
        if (!localActive()) return;
        int n = maxBlinks, left = n - blinksUsed;
        int step = 5;
        int x0 = cx - (n - 1) * step / 2;
        float a = Mth.clamp((t - startTime) / 6F, 0F, 1F);
        for (int i = 0; i < n; i++) {
            boolean lit = i < left;
            boolean justUsed = i == left && t - dashTime < 6F;
            int col = lit ? 0x7CFFA8 : justUsed ? 0xE8FFF0 : 0x1F4A2C;
            int alpha = (int) (255 * a * (lit || justUsed ? 0.95F : 0.7F));
            // 縁取り → 中身
            diamond(g, x0 + i * step, cy, (alpha << 24) | 0x06140A, 3);
            diamond(g, x0 + i * step, cy, (alpha << 24) | col, 2);
        }
    }

    /** 小さな菱形（半径 r） */
    private static void diamond(net.minecraft.client.gui.GuiGraphics g, int cx, int cy, int argb, int r) {
        for (int dy = -r + 1; dy < r; dy++) {
            int w = r - 1 - Math.abs(dy);
            g.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, argb);
        }
    }


    // ------------------------------------------------------------------ 画面の引き伸ばし・縁の深緑（シェーダー）

    public static net.minecraft.client.renderer.ShaderInstance VIEW_SHADER;
    private static com.mojang.blaze3d.pipeline.TextureTarget copy;

    @SubscribeEvent
    public static void onRenderScreen(RenderLevelStageEvent event) {
        if (luckytail.katanacraft.client.ShaderCompat.skip(event)) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || VIEW_SHADER == null) return;
        float s = strength(event.getPartialTick());
        if (s <= 0F) return;
        Minecraft mc = Minecraft.getInstance();
        com.mojang.blaze3d.pipeline.RenderTarget main = mc.getMainRenderTarget();
        if (copy == null || copy.width != main.width || copy.height != main.height) {
            if (copy != null) copy.destroyBuffers();
            copy = new com.mojang.blaze3d.pipeline.TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            copy.setFilterMode(org.lwjgl.opengl.GL11.GL_LINEAR);
        }
        GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, copy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, copy.width, copy.height,
                org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT, org.lwjgl.opengl.GL11.GL_NEAREST);
        main.bindWrite(false);

        float t = ClientKatanaState.clientTicks + event.getPartialTick();
        float dash = Math.max(0F, 1F - (t - dashTime) / 6F);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> VIEW_SHADER);
        RenderSystem.setShaderTexture(0, copy.getColorTextureId());
        VIEW_SHADER.safeGetUniform("Strength").set(s);
        VIEW_SHADER.safeGetUniform("Dash").set(dash);
        VIEW_SHADER.safeGetUniform("Aspect").set(main.width / (float) Math.max(1, main.height));
        VIEW_SHADER.safeGetUniform("Time").set(t / 20F);
        com.mojang.blaze3d.vertex.BufferBuilder b = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        b.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX);
        b.vertex(-1, -1, 0).uv(0, 0).endVertex();
        b.vertex(1, -1, 0).uv(1, 0).endVertex();
        b.vertex(1, 1, 0).uv(1, 1).endVertex();
        b.vertex(-1, 1, 0).uv(0, 1).endVertex();
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.end());
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    // ------------------------------------------------------------------ ひび割れたハート

    private static final ResourceLocation CRACKED = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "textures/gui/cracked_heart.png");
    private static boolean shifted;

    private static int lostHearts(Player p) {
        MobEffectInstance e = p.getEffect(ModEffects.JINRAI_BACKLASH.get());
        return e == null ? 0 : e.getAmplifier() + 1;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() != VanillaGuiOverlay.PLAYER_HEALTH.type()) return;
        shifted = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.gui instanceof ForgeGui fg) || !fg.shouldDrawSurvivalElements()) return;
        if (!Config.JINRAI_CRACKED_HEARTS.get()) return;
        int lost = lostHearts(mc.player);
        if (lost <= 0) return;
        int shown = Mth.ceil((mc.player.getMaxHealth() + mc.player.getAbsorptionAmount()) / 2F);
        if (shown + lost > 10) return; // 2段になる時は、バニラどおりに

        var g = event.getGuiGraphics();
        int w = event.getWindow().getGuiScaledWidth(), h = event.getWindow().getGuiScaledHeight();
        int left = w / 2 - 91, top = h - fg.leftHeight;
        RenderSystem.enableBlend();
        for (int i = 0; i < lost; i++) g.blit(CRACKED, left + i * 8, top, 0F, 0F, 9, 9, 9, 9);
        RenderSystem.disableBlend();
        // 本物のハートは、ひび割れたハートの右に並べる
        g.pose().pushPose();
        g.pose().translate(lost * 8, 0, 0);
        shifted = true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onOverlayPost(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.PLAYER_HEALTH.type() || !shifted) return;
        event.getGuiGraphics().pose().popPose();
        shifted = false;
    }
}
