package luckytail.katanacraft.client.kusari;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.client.ClientKatanaState;
import luckytail.katanacraft.client.fp.FpViewmodel;
import luckytail.katanacraft.client.meishi.YomigaeriClient;
import luckytail.katanacraft.combat.KatanaAction;
import luckytail.katanacraft.combat.KusariPlan;
import luckytail.katanacraft.item.KusarihebiItem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 鎖蛇の鞭（クライアント側）: 誰がいま鞭の形態か・どの振りをしているか・どれだけ伸びているか・手の位置。
 *  - 三人称（と、PlayerAnimator の腕を見せる一人称の技）: 手に持った物の描画（KusariRenderer.renderByItem）から描く
 *  - 一人称ビューモデル（FpViewmodel）: 縮んでいる時は手と一緒に刀の形で描き（renderFp）、伸びている間は世界の中に描く（onStage）
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, value = Dist.CLIENT)
public final class KusariClient {
    private KusariClient() {}

    static final class State {
        final KusariBody body = new KusariBody();
        /** 今の振り（null = していない） */
        @Nullable
        KusariPlan.Clip clip;
        long start;
        boolean slammed;
        /** 最後に描いた時の手の行列（刀モデルの座標 → 足もとの座標）と、その時刻 */
        @Nullable
        Matrix4f hand;
        long handTick;
        /** 形態（NBT）が届くまでの間も、鞭にしておく時刻 */
        long keep;
        /** 納刀した後、形態（NBT）が届くまで鞭を出さない時刻 */
        long closed;
        /** 振った跡: 少し前の刃の位置（世界の座標） */
        final ArrayDeque<Trail> trail = new ArrayDeque<>();

        /** 前の振り（まだ縮みきっていないうちに次へ移った時、続けて縮んでいく） */
        @Nullable
        KusariPlan.Clip prev;
        float prevStart;
        /** 刃ごとの、最後に噛み合った時刻（光らせる） */
        final float[] lockAt = new float[KusariWhip.SEGS];
        /** 今、鍔元から何枚が噛み合っているか */
        int locked = KusariWhip.SEGS;

        State() {
            java.util.Arrays.fill(lockAt, -100F);
        }

        float time(float partial) {
            return now() - start + partial;
        }

        /** 刃 i の、今の伸び具合（0 = 噛み合っている、1 = 伸びきっている） */
        float gap(int i, float partial) {
            return Math.max(KusariPlan.gap(clip, i, time(partial)), KusariPlan.gap(prev, i, now() + partial - prevStart));
        }

        float[] gaps(float partial) {
            float[] g = new float[KusariWhip.SEGS];
            for (int i = 0; i < g.length; i++) g[i] = gap(i, partial);
            return g;
        }

        /** 全体の伸び具合（平均） */
        float ext(float partial) {
            float s = 0;
            for (float g : gaps(partial)) s += g;
            return s / KusariWhip.SEGS;
        }

        /** 切っ先の刃（最後に噛み合う）の伸び具合 */
        float tip(float partial) {
            return gap(KusariWhip.SEGS - 1, partial);
        }

        /** 振りを変える（null = 振るのをやめる）。伸びていた刃は、そのまま順に縮み続ける */
        void swing(@Nullable KusariPlan.Clip next) {
            int last = KusariWhip.SEGS - 1;
            if (clip != null && KusariPlan.gap(clip, last, time(0F)) >= KusariPlan.gap(prev, last, now() - prevStart)) {
                prev = clip;
                prevStart = now() - Math.max(time(0F), clip.ret0);
            }
            if (tip(0F) <= 0) prev = null;
            clip = next;
            start = now();
            slammed = false;
        }
    }

    record Trail(float time, Vec3[] at) {}

    private static final Map<Integer, State> STATES = new HashMap<>();

    static long now() {
        return ClientKatanaState.clientTicks;
    }

    // ------------------------------------------------------------------ 状態

    /** 鞭の形態か（刀に戻す技で、納刀した後は false） */
    public static boolean whip(@Nullable Entity e) {
        if (!(e instanceof Player p) || !KusarihebiItem.isWhip(p.getMainHandItem()) || YomigaeriClient.odachiState(p) > 0) return false;
        State s = STATES.get(p.getId());
        return s == null || now() >= s.closed;
    }

    /** 鞭の描き方で描くか（変形の途中も含む） */
    private static boolean visible(Player p, @Nullable State s) {
        if (!(p.getMainHandItem().getItem() instanceof KusarihebiItem)) return false;
        if (s != null && s.clip != null && s.clip.divine) return true;
        if (s != null && s.clip == KusariPlan.CLOSE) return s.time(0F) < KusariPlan.CLOSE_SHEATHE;
        return whip(p) || s != null && (s.clip == KusariPlan.OPEN || now() < s.keep);
    }

    @Nullable
    private static KusariPlan.Clip clipFor(KatanaAction action) {
        return switch (action) {
            case LIGHT_1 -> KusariPlan.LIGHT_1;
            case LIGHT_2 -> KusariPlan.LIGHT_2;
            case LIGHT_3 -> KusariPlan.LIGHT_3;
            case HEAVY -> KusariPlan.HEAVY;
            case FLURRY -> KusariPlan.FLURRY;
            case DASH_STORM -> KusariPlan.DASH;
            default -> null;    // 弾き・受けなどは、縮んだ刀のまま
        };
    }

    public static void onAction(Player player, KatanaAction action) {
        if (!(player.getMainHandItem().getItem() instanceof KusarihebiItem)) {
            STATES.remove(player.getId());
            return;
        }
        boolean whip = whip(player);
        State s = STATES.get(player.getId());
        if (action == KatanaAction.ART) {
            if (s == null) STATES.put(player.getId(), s = new State());
            s.swing(whip ? KusariPlan.CLOSE : KusariPlan.OPEN);
            s.keep = whip ? 0 : now() + KusariPlan.OPEN_END + 20;
            s.closed = 0;
        } else if (action == KatanaAction.EXHAUSTED || action == KatanaAction.EMPOWERED || action == KatanaAction.GUARD_DOWN) {
            return;
        } else if (action == KatanaAction.GUARD_UP) {
            // 構えで攻撃を取り消した
            if (s != null && s.clip != null && s.clip != KusariPlan.OPEN && s.clip != KusariPlan.CLOSE) s.swing(null);
            return;
        } else {
            if (!whip) {
                STATES.remove(player.getId());
                return;
            }
            if (s == null) STATES.put(player.getId(), s = new State());
            s.swing(clipFor(action));
            s.keep = 0;
        }
    }

    /** 神格「海神穿ち」: 刀・鞭のどちらの形態からでも、鎖を天へ伸ばして前へ倒す（len: 形態に関わらず鞭として描く長さ） */
    public static void divine(Player player, KusariPlan.Clip clip, int len) {
        if (!(player.getMainHandItem().getItem() instanceof KusarihebiItem)) return;
        State s = STATES.computeIfAbsent(player.getId(), k -> new State());
        s.swing(clip);
        s.keep = now() + len;
        s.closed = 0;
    }

    /** 一人称で、PlayerAnimator の腕を見せている間か（一人称ビューモデルは使わない） */
    public static boolean armsBusy(Player p) {
        if (luckytail.katanacraft.client.mizuchi.MizuchiFangClient.arms(p)) return true;
        State s = STATES.get(p.getId());
        if (s == null || s.clip == null) return false;
        float t = s.time(0F);
        return s.clip == KusariPlan.OPEN ? t < 42 : s.clip == KusariPlan.CLOSE ? t < KusariPlan.CLOSE_END
                : s.clip == KusariPlan.FLURRY ? t < 25 : s.clip == KusariPlan.DASH && t < 39;
    }

    /** モデルの切り替え（katanacraft:kusari）: 1 = 鞭のモデルで描く */
    public static float model(@Nullable LivingEntity entity) {
        modelFor = entity == null ? -1 : entity.getId();
        return entity instanceof Player p && visible(p, STATES.get(p.getId())) ? 1F : 0F;
    }

    // ------------------------------------------------------------------ 三人称: 今描いているプレイヤー

    /** いま描いているプレイヤーの足もとの行列（向きは世界のまま → 描画先）。持ち物の描画は、この中で呼ばれる */
    @Nullable
    private static Matrix4f feet;
    private static int feetId;
    private static float feetPartial;
    /** 直前に刀のモデルを選んだ相手（ItemProperties が覚える） */
    private static int modelFor = -1;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        feet = null;
        Player p = event.getEntity();
        if (!visible(p, STATES.get(p.getId()))) return;
        // 持ち物の画面の中の自分: 鞭は出さず、刀のまま見せる
        if (Minecraft.getInstance().screen != null && event.getPartialTick() == 1F && event.getPackedLight() == 0xF000F0) return;
        feet = new Matrix4f(event.getPoseStack().last().pose());
        feetId = p.getId();
        feetPartial = event.getPartialTick();
    }

    @SubscribeEvent
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        feet = null;
    }

    /** 手に持った物の描画から: 鞭を描く。描けない時（持ち物の欄など）は false */
    static boolean renderHeld(Matrix4f pose, KusariRenderer r, net.minecraft.world.item.ItemStack item, MultiBufferSource buffers, int light) {
        Minecraft mc = Minecraft.getInstance();
        if (feet == null || feetId != modelFor || mc.level == null || !(mc.level.getEntity(feetId) instanceof Player p)) return false;
        State s = STATES.computeIfAbsent(feetId, k -> new State());
        Vec3 at = p.getPosition(feetPartial);
        // 一人称ビューモデルで描いている自分が、影などのために描かれる時: 形はそのまま使う
        if (!viewmodel(p)) {
            s.hand = new Matrix4f(feet).invert().mul(pose);
            s.handTick = now();
            pose(s, p, at, feetPartial);
        }
        r.draw(s, feet, at, item, buffers, light, feetPartial);
        return true;
    }

    private static void pose(State s, Player p, Vec3 at, float partial) {
        s.body.pose(s.clip, s.time(partial), s.gaps(partial), s.hand, yaw(p, partial), partial, now() + partial, floor((ClientLevel) p.level(), at));
    }

    private static float yaw(Player p, float partial) {
        return p.getViewYRot(partial) * ((float) Math.PI / 180F);
    }

    // ------------------------------------------------------------------ 一人称ビューモデル: 鞭は世界の中に描く

    /** 一人称ビューモデルの、刀の骨の行列（刀モデルの座標 → カメラの座標）。手は世界の後に描かれるので、1 フレーム前の物 */
    private static final Matrix4f fpBone = new Matrix4f();
    private static long fpTick = -100;
    /** 手を描く時の画角（GameRenderer.renderItemInHand は 70 度） */
    private static final float HAND_FOV = 1F / (float) Math.tan(Math.toRadians(35));

    private static void captureFp(Matrix4f bone) {
        fpBone.set(bone);
        fpTick = now();
    }

    /** 世界の中に描き始める伸び具合（これより縮んでいれば、手と一緒に刀の形で描く） */
    private static final float WORLD = 0.02F;
    private static final KusariWhip fpWhip = new KusariWhip();

    /** 一人称ビューモデルの刀の骨から呼ばれる: 位置を覚え、縮んでいる時は、刃と紫の気を手と一緒に描く（柄は呼んだ側が描く） */
    public static void renderFp(Matrix4f bone, net.minecraft.world.item.ItemStack item, MultiBufferSource buffers, int light) {
        captureFp(bone);
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        State s = STATES.computeIfAbsent(p.getId(), k -> new State());
        float partial = Minecraft.getInstance().getFrameTime();
        if (s.tip(partial) > WORLD) return;
        Matrix4f m = new Matrix4f(bone);
        KusariBody.rest(fpWhip, m);
        KusariRenderer.get().draw(s, fpWhip, new Matrix4f(), new Vector3f(), item, buffers, light, partial);
    }

    private static boolean viewmodel(Entity p) {
        Minecraft mc = Minecraft.getInstance();
        return p == mc.player && mc.getCameraEntity() == p && mc.options.getCameraType().isFirstPerson() && FpViewmodel.active();
    }

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || STATES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || !viewmodel(p) || now() - fpTick > 3) return;
        State s = STATES.get(p.getId());
        if (s == null || !visible(p, s) || armsBusy(p)) return;
        float partial = event.getPartialTick(), e = s.ext(partial);
        Camera cam = event.getCamera();
        Vec3 at = p.getPosition(partial), rel = at.subtract(cam.getPosition());
        Matrix4f view = new Matrix4f(event.getPoseStack().last().pose()), proj = event.getProjectionMatrix();
        // 世界の投影 = 画角 × 歩く揺れ。揺れだけを取り出す（行ごとに、画角の倍率で割る）
        float sx = row(proj.m00(), proj.m10(), proj.m20()), sy = row(proj.m01(), proj.m11(), proj.m21());
        Matrix4f bob = new Matrix4f(
                proj.m00() / sx, proj.m01() / sy, -proj.m03(), 0,
                proj.m10() / sx, proj.m11() / sy, -proj.m13(), 0,
                proj.m20() / sx, proj.m21() / sy, -proj.m23(), 0,
                proj.m30() / sx, proj.m31() / sy, -proj.m33(), 1);
        // カメラの座標（手と同じ見え方）→ 足もとの座標
        Matrix4f toFeet = new Matrix4f().translate((float) -rel.x, (float) -rel.y, (float) -rel.z).mul(new Matrix4f(view).invert()).mul(bob.invert());
        // 手と世界では画角が違う: 鞭の付け根が、画面の上で柄の端に重なる位置に直す
        Vector3f port = new Vector3f(KusariWhip.CX / 16F, KusariWhip.SEG[0][0] / 16F, KusariWhip.SEG[0][1] / 16F);
        Vector3f q = fpBone.transformPosition(new Vector3f(port));
        q.x *= HAND_FOV / sy;
        q.y *= HAND_FOV / sy;
        toFeet.transformPosition(q);
        Matrix4f turn = new Matrix4f(toFeet).mul(fpBone);
        Vector3f x = turn.transformDirection(new Vector3f(1, 0, 0)).normalize(), y = turn.transformDirection(new Vector3f(0, 1, 0)).normalize(),
                z = turn.transformDirection(new Vector3f(0, 0, 1)).normalize();
        Matrix4f rigid = new Matrix4f(x.x, x.y, x.z, 0, y.x, y.y, y.z, 0, z.x, z.y, z.z, 0, q.x, q.y, q.z, 1).scale(KusariBody.SCALE)
                .translate(-port.x, -port.y, -port.z);
        // 伸び始め・縮み終わりは、手の画角で描いた刀とぴったり重なる形から、なめらかに移る
        Matrix4f same = new Matrix4f(toFeet).scale(HAND_FOV / sy, HAND_FOV / sy, 1F).mul(fpBone);
        float k = Math.min(1F, e / 0.45F);
        s.hand = same.lerp(rigid, k * k * (3 - 2 * k));
        s.handTick = now();
        pose(s, p, at, partial);
        if (s.tip(partial) <= WORLD) return;     // 刀の形: 手と一緒に描く（renderFp）
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        int light = LevelRenderer.getLightColor(p.level(), BlockPos.containing(p.getEyePosition(partial)));
        KusariRenderer.get().draw(s, view.translate((float) rel.x, (float) rel.y, (float) rel.z), at, p.getMainHandItem(), buffers, light, partial);
        buffers.endBatch();
    }

    private static float row(float a, float b, float c) {
        return Math.max(1.0E-4F, (float) Math.sqrt(a * a + b * b + c * c));
    }

    // ------------------------------------------------------------------ 毎 tick: 鞭の物理

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            STATES.clear();
            return;
        }
        if (mc.isPaused()) return;
        for (Player p : level.players()) {
            if (whip(p)) STATES.computeIfAbsent(p.getId(), k -> new State());
        }
        for (Iterator<Map.Entry<Integer, State>> it = STATES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, State> en = it.next();
            State s = en.getValue();
            if (!(level.getEntity(en.getKey()) instanceof Player p) || !p.isAlive() || !(p.getMainHandItem().getItem() instanceof KusarihebiItem)) {
                it.remove();
                continue;
            }
            if (s.clip == KusariPlan.CLOSE && s.time(0F) >= KusariPlan.CLOSE_SHEATHE && s.closed == 0) s.closed = now() + 30;
            if (s.clip != null && s.time(0F) >= s.clip.end) s.clip = null;
            if (!visible(p, s)) {
                if (s.clip == null && now() >= s.closed) it.remove();
                continue;
            }
            Matrix4f hand = s.hand != null && now() - s.handTick < 5 ? s.hand : guess(p);
            Vector3f delta = new Vector3f((float) (p.getX() - p.xo), (float) (p.getY() - p.yo), (float) (p.getZ() - p.zo));
            s.body.tick(s.clip, s.time(1F), s.gaps(1F), hand, yaw(p, 1F), delta, floor(level, p.position()));
            slam(level, p, s);
        }
        cue(mc, level);
    }

    /** 自分の刀の、前の tick の毒の残り（-1 = 覚えていない）と、その刀が鞭だったか */
    private static float lastVenom = -1;
    private static boolean lastWhip;

    /** 自分だけに聞こえる合図: 毒が切れた・満ちた */
    private static void cue(Minecraft mc, ClientLevel level) {
        LocalPlayer p = mc.player;
        if (p == null || !KusarihebiItem.hasVenom(p.getMainHandItem())) {
            lastVenom = -1;
            return;
        }
        boolean whip = KusarihebiItem.isWhip(p.getMainHandItem());
        float v = KusarihebiItem.venom(p.getMainHandItem(), level.getGameTime());
        if (lastVenom >= 0 && whip == lastWhip) {
            if (whip && v <= 0 && lastVenom > 0) p.playSound(SoundEvents.FIRE_EXTINGUISH, 0.35F, 1.7F);
            if (!whip && v >= 1 && lastVenom < 1) p.playSound(SoundEvents.BREWING_STAND_BREW, 0.6F, 1.5F);
        }
        lastVenom = v;
        lastWhip = whip;
    }

    /** 噛み合う音: 刃 1 枚ごとに「ガチャ」。間隔が短いので、tick ではなく画面の 1 コマごとに調べる */
    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || STATES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        float partial = event.renderTickTime;
        for (Map.Entry<Integer, State> en : STATES.entrySet()) {
            State s = en.getValue();
            if (!(mc.level.getEntity(en.getKey()) instanceof Player p) || !visible(p, s)) continue;
            int n = 0;
            while (n < KusariWhip.SEGS && s.gap(n, partial) <= 0) n++;
            for (int i = s.locked; i < n; i++) s.lockAt[i] = now() + partial;
            if (n > s.locked) clack(mc.level, p, n - 1);
            s.locked = n;
        }
    }

    private static void clack(ClientLevel level, Player p, int i) {
        float u = i / (KusariWhip.SEGS - 1F), v = 0.96F + 0.08F * level.random.nextFloat();
        double x = p.getX(), y = p.getY() + 1.1, z = p.getZ();
        // 先の刃ほど軽く、高い音
        level.playLocalSound(x, y, z, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.42F - 0.12F * u, (1.25F + 0.65F * u) * v, false);
        level.playLocalSound(x, y, z, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.75F - 0.2F * u, (1.0F + 0.7F * u) * v, false);
        if (i == KusariWhip.SEGS - 1) {
            // 最後の 1 枚: 一本の刀に締まる
            level.playLocalSound(x, y, z, SoundEvents.ARMOR_EQUIP_NETHERITE, SoundSource.PLAYERS, 0.9F, 1.5F, false);
            level.playLocalSound(x, y, z, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.8F, 1.5F, false);
        }
    }

    /** 描かれていない間の手の位置（右手を下げたあたり） */
    private static Matrix4f guess(Player p) {
        float yaw = p.yBodyRot * ((float) Math.PI / 180F);
        return new Matrix4f().rotateY(-yaw).translate(-0.36F, 0.95F, 0.25F).rotateX(2.2F).scale(KusariBody.SCALE)
                .translate(-KusariWhip.CX / 16F, -KusariWhip.SEG[0][0] / 16F, -KusariWhip.SEG[0][1] / 16F);
    }

    /** 叩きつけ: 鞭の当たった線に沿って、土が跳ねる */
    private static void slam(ClientLevel level, Player p, State s) {
        float at = s.clip == KusariPlan.OPEN ? 29 : s.clip == KusariPlan.LIGHT_3 ? 9.5F : s.clip == KusariPlan.DASH ? 28 : -1;
        if (at < 0 || s.slammed || s.time(0F) < at || s.hand == null) return;
        s.slammed = true;
        RandomSource r = level.random;
        for (int i = 2; i < KusariWhip.SEGS; i++) {
            Vector3f q = new Vector3f(s.body.shape.start[i]).lerp(s.body.shape.end[i], 0.5F);
            double x = p.getX() + q.x, y = p.getY() + q.y, z = p.getZ() + q.z;
            BlockState st = level.getBlockState(BlockPos.containing(x, y - 0.6, z));
            if (st.isAir()) continue;
            for (int k = 0; k < 6; k++) level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, st), x, y + 0.1, z,
                    r.nextGaussian() * 0.12, 0.15 + r.nextDouble() * 0.2, r.nextGaussian() * 0.12);
        }
    }

    private static KusariWhip.Floor floor(ClientLevel level, Vec3 at) {
        return (x, y, z) -> {
            float f = floor(level, at.x + x, at.y + y - 0.05, at.z + z);
            return f == f ? (float) (f - at.y) + 0.06F : Float.NaN;
        };
    }

    /** その場所がブロックの中なら、上の面の高さ。中でなければ NaN */
    private static float floor(ClientLevel level, double x, double y, double z) {
        for (int up = 0; up < 2; up++) {
            BlockPos bp = BlockPos.containing(x, y + up, z);
            VoxelShape s = level.getBlockState(bp).getCollisionShape(level, bp);
            if (s.isEmpty()) return up == 0 ? Float.NaN : bp.getY();
            double top = bp.getY() + s.max(net.minecraft.core.Direction.Axis.Y);
            if (y > top) return Float.NaN;
            if (top < bp.getY() + 0.99) return (float) top;
        }
        return Float.NaN;   // 高い壁の中: そのまま
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        STATES.clear();
        feet = null;
    }
}
