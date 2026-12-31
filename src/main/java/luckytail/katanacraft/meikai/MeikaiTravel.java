package luckytail.katanacraft.meikai;

import luckytail.katanacraft.Config;
import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.Function;

/**
 * 冥界への行き来。
 *  - 冥蜘蛛の森の門 → 冥界（第一層）。着いた所に帰り門を建てる
 *  - 冥界の帰り門 → 門をくぐる前にいた所
 *  - 古代都市の下の侵食された岩盤を掘り抜く → 冥界の天井近くへ落ちる
 *  - このMODを入れると、火打石ではネザーゲートが開かない（冥府の炎が要る）
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MeikaiTravel {
    private MeikaiTravel() {}

    public static final ResourceKey<Level> MEIKAI = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "meikai"));

    private static final String RETURN = "katanacraft.meikai_return";

    // ------------------------------------------------------------------ 門

    public static void throughGate(ServerPlayer p, BlockPos gate, Direction.Axis axis) {
        ServerLevel from = p.serverLevel();
        if (from.dimension() == MEIKAI) {
            goBack(p);
            return;
        }
        ServerLevel meikai = p.server.getLevel(MEIKAI);
        if (meikai == null) return;
        // くぐってきた側へ少し戻った所を、帰り先に覚えておく
        Vec3 n = axis == Direction.Axis.X ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0);
        Vec3 c = Vec3.atBottomCenterOf(gate);
        double side = Math.signum(p.position().subtract(c).dot(n));
        if (side == 0) side = 1;
        Vec3 back = c.add(n.scale(2.5 * side));
        CompoundTag t = new CompoundTag();
        t.putString("dim", from.dimension().location().toString());
        t.putDouble("x", back.x);
        t.putDouble("y", gateFloor(from, gate));
        t.putDouble("z", back.z);
        p.getPersistentData().put(RETURN, t);
        int x = p.getBlockX(), z = p.getBlockZ();
        teleport(p, meikai, level -> arrive(level, x, z, false));
        p.setPortalCooldown();
        meikai.playSound(null, p.blockPosition(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.2F, 0.5F);
        p.displayClientMessage(Component.translatable("message.katanacraft.meikai_enter"), true);
    }

    /** 門の下の床の高さ */
    private static double gateFloor(ServerLevel level, BlockPos gate) {
        BlockPos q = gate;
        while (q.getY() > level.getMinBuildHeight() && level.getBlockState(q.below()).is(ModBlocks.MEIKAI_PORTAL.get())) q = q.below();
        return q.getY();
    }

    /** 冥界から、来た所へ戻る */
    public static void goBack(ServerPlayer p) {
        CompoundTag t = p.getPersistentData().getCompound(RETURN);
        ServerLevel dest = null;
        if (t.contains("dim")) {
            ResourceLocation id = ResourceLocation.tryParse(t.getString("dim"));
            if (id != null) dest = p.server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
        }
        Vec3 pos;
        if (dest == null || dest.dimension() == MEIKAI) {
            dest = p.server.overworld();
            BlockPos sp = dest.getSharedSpawnPos();
            pos = Vec3.atBottomCenterOf(dest.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sp));
        } else {
            pos = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
        }
        Vec3 fp = pos;
        teleport(p, dest, level -> fp);
        p.setPortalCooldown();
    }

    // ------------------------------------------------------------------ 侵食された岩盤

    public static void fallThrough(ServerPlayer p, BlockPos pos) {
        ServerLevel meikai = p.server.getLevel(MEIKAI);
        if (meikai == null) return;
        CompoundTag t = new CompoundTag();
        t.putString("dim", Level.OVERWORLD.location().toString());
        BlockPos top = p.server.overworld().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
        t.putDouble("x", top.getX() + 0.5);
        t.putDouble("y", top.getY());
        t.putDouble("z", top.getZ() + 0.5);
        p.getPersistentData().put(RETURN, t);
        int x = pos.getX(), z = pos.getZ();
        p.server.execute(() -> {
            teleport(p, meikai, level -> arrive(level, x, z, true));
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 25, 0, false, false, true));
            p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false));
            p.displayClientMessage(Component.translatable("message.katanacraft.meikai_fall"), true);
            meikai.playSound(null, p.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.6F, 0.5F);
        });
    }

    // ------------------------------------------------------------------ 着地点と帰り門

    /**
     * 冥界の地面に帰り門を建て、その前に立たせる。fall なら上から落とす。
     * 第一層は中心に大穴があるので、着く場所は「同じ向きのまま、穴の外の陸（リング）」へ寄せる。
     */
    private static Vec3 arrive(ServerLevel level, int x, int z, boolean fall) {
        double r = Math.sqrt((double) x * x + (double) z * z);
        double ang = r < 1 ? 0 : Math.atan2(z, x);
        double rh = MeikaiLayout.holeRadius(ang);
        double target = rh + 350 + (r % 1400);      // 穴の縁から 350〜1750 の所
        int ax = (int) Math.round(Math.cos(ang) * target), az = (int) Math.round(Math.sin(ang) * target);
        BlockPos ground = null;
        for (int i = 0; i < 12 && ground == null; i++) {
            int ox = ax + (i == 0 ? 0 : (int) Math.round(Math.cos(i * 2.4) * 24 * i)), oz = az + (i == 0 ? 0 : (int) Math.round(Math.sin(i * 2.4) * 24 * i));
            level.getChunk(ox >> 4, oz >> 4);
            ground = findFloor(level, ox, oz);
        }
        if (ground == null) ground = new BlockPos(ax, 200, az);
        BlockPos gate = findReturnGate(level, ground);
        if (gate == null) gate = buildReturnGate(level, ground);
        Vec3 stand = Vec3.atBottomCenterOf(gate).add(0, 0, 2.5);
        if (fall) {
            double ceil = MeikaiLayout.ceilingY(Math.sqrt(stand.x * stand.x + stand.z * stand.z), rh, ang, stand.x, stand.z);
            return new Vec3(stand.x, Math.min(stand.y + 90, Math.min(level.getMaxBuildHeight() - 30, ceil - 8)), stand.z);
        }
        return stand;
    }

    /** (x,z) の、天井の下で最初の地面（その上の空いた所）。水の上や狭い所はだめ。なければ null */
    private static BlockPos findFloor(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int air = 0;
        for (int y = level.getMaxBuildHeight() - 8; y > level.getMinBuildHeight() + 40; y--) {
            BlockState s = level.getBlockState(m.set(x, y, z));
            if (s.isAir()) {
                air++;
            } else {
                if (air >= 4 && s.getFluidState().isEmpty() && s.isSolid()) return new BlockPos(x, y + 1, z);
                air = 0;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ 大穴に落ちた時

    /**
     * 大穴の底（雲海の下）まで落ちると、霧の中を漂って縁へ打ち上げられる。
     * （第二層ができたら、ここで次の層へ降りるようにする）
     */
    @SubscribeEvent
    public static void onPlayerTick(net.minecraftforge.event.TickEvent.PlayerTickEvent e) {
        if (e.phase != net.minecraftforge.event.TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        if (p.level().dimension() != MEIKAI || p.isSpectator()) return;
        if (p.getY() > MeikaiLayout.CEIL_LOST_Y && MeikaiLayout.ceilingFog(p.getX(), MeikaiLayout.CEIL_FOG_Y1, p.getZ()) > 0.5) {
            lostInCeilingFog(p);
            return;
        }
        if (p.getY() > MeikaiLayout.CLOUD_Y - 12) return;
        ServerLevel level = p.serverLevel();
        // 湖の底の大穴から落ちた: この先は第二層（まだ開いていない）。島へ戻す
        if (MeikaiLake.nearLake(p.getX(), p.getZ())) {
            BlockPos isl = findFloor(level, 4, 3);
            if (isl == null) isl = new BlockPos(4, MeikaiLayout.RES_WATER + 6, 3);
            p.fallDistance = 0;
            p.setDeltaMovement(Vec3.ZERO);
            p.teleportTo(level, isl.getX() + 0.5, isl.getY() + 4, isl.getZ() + 0.5, p.getYRot(), p.getXRot());
            // 底の穴へ落ちた（第二層へは石棺から）: 打ちつけられてダメージ
            p.hurt(p.damageSources().fall(), 10F);
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 4, 0, false, false, true));
            p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0, false, false));
            p.displayClientMessage(Component.translatable("message.katanacraft.meikai_layer2_closed"), true);
            level.playSound(null, p.blockPosition(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.2F, 0.6F);
            return;
        }
        double ang = Math.atan2(p.getZ(), p.getX());
        double rr = MeikaiLayout.holeRadius(ang) + 70;
        int x = (int) Math.round(Math.cos(ang) * rr), z = (int) Math.round(Math.sin(ang) * rr);
        BlockPos ground = null;
        for (int i = 0; i < 10 && ground == null; i++) {
            int ox = x + (int) Math.round(Math.cos(ang) * 20 * i), oz = z + (int) Math.round(Math.sin(ang) * 20 * i);
            level.getChunk(ox >> 4, oz >> 4);
            ground = findFloor(level, ox, oz);
        }
        if (ground == null) ground = new BlockPos(x, 220, z);
        p.fallDistance = 0;
        p.setDeltaMovement(Vec3.ZERO);
        p.teleportTo(level, ground.getX() + 0.5, ground.getY() + 6, ground.getZ() + 0.5, p.getYRot(), p.getXRot());
        p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 6, 0, false, false, true));
        p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0, false, false));
        p.displayClientMessage(Component.translatable("message.katanacraft.meikai_abyss"), true);
        level.playSound(null, p.blockPosition(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.2F, 0.6F);
    }

    /**
     * 天井の霧の奥へ行こうとした: 霧の中で上下がわからなくなり、気づくと下へ向かって霧から出てくる。
     * 少しずれた所の、霧の下の方へ移し、下を向かせて下へ進ませる（ゆっくり落ちる）。
     */
    private static void lostInCeilingFog(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        var rnd = p.getRandom();
        double a = rnd.nextDouble() * Math.PI * 2, d = 20 + rnd.nextDouble() * 40;
        double x = p.getX() + Math.cos(a) * d, z = p.getZ() + Math.sin(a) * d;
        double y = MeikaiLayout.CEIL_FOG_Y0 - 12;          // 霧の雲の下（真っ白から、ゆっくり見えてくる）
        float yaw = rnd.nextFloat() * 360F - 180F;
        Vec3 down = Vec3.directionFromRotation(55F, yaw).scale(0.9);
        net.minecraft.world.entity.Entity root = p.getRootVehicle();
        if (root != p) {
            // 鳥などに乗っている時は、乗り物ごと
            root.teleportTo(x, y, z);
            root.setYRot(yaw);
            root.setDeltaMovement(down);
            root.hurtMarked = true;
        } else {
            p.teleportTo(level, x, y, z, yaw, 55F);
            p.setDeltaMovement(down);
            p.hurtMarked = true;
        }
        p.fallDistance = 0;
        p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 6, 0, false, false, true));
        p.displayClientMessage(Component.translatable("message.katanacraft.meikai_ceiling_lost"), true);
        level.playSound(null, p.blockPosition(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.2F, 0.5F);
    }

    private static BlockPos findReturnGate(ServerLevel level, BlockPos near) {
        for (BlockPos q : BlockPos.betweenClosed(near.offset(-20, -12, -20), near.offset(20, 12, 20))) {
            if (level.getBlockState(q).is(ModBlocks.MEIKAI_PORTAL.get())) {
                BlockPos b = q.immutable();
                while (level.getBlockState(b.below()).is(ModBlocks.MEIKAI_PORTAL.get())) b = b.below();
                return b;
            }
        }
        return null;
    }

    /** 小さな帰り門（3×4の門、黒石の枠と台） */
    private static BlockPos buildReturnGate(ServerLevel level, BlockPos ground) {
        BlockPos base = ground;
        BlockState floor = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        BlockState frame = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
        BlockState accent = Blocks.CRYING_OBSIDIAN.defaultBlockState();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                level.setBlock(base.offset(dx, -1, dz), floor, 3);
                for (int dy = -2; dy >= -6; dy--) {
                    BlockPos q = base.offset(dx, dy, dz);
                    if (level.getBlockState(q).isAir() || !level.getFluidState(q).isEmpty()) level.setBlock(q, floor, 3);
                }
                for (int dy = 0; dy <= 6; dy++) level.setBlock(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 3);
            }
        }
        BlockState portal = ModBlocks.MEIKAI_PORTAL.get().defaultBlockState().setValue(MeikaiPortalBlock.AXIS, Direction.Axis.X);
        for (int dy = 0; dy <= 4; dy++) {
            level.setBlock(base.offset(-2, dy, 0), dy == 4 ? accent : frame, 3);
            level.setBlock(base.offset(2, dy, 0), dy == 4 ? accent : frame, 3);
        }
        for (int dx = -2; dx <= 2; dx++) level.setBlock(base.offset(dx, 5, 0), dx == 0 ? accent : frame, 3);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = 0; dy <= 3; dy++) level.setBlock(base.offset(dx, dy, 0), portal, 2 | 16);
        }
        level.setBlock(base.offset(-3, 0, 2), Blocks.SOUL_LANTERN.defaultBlockState(), 3);
        level.setBlock(base.offset(3, 0, 2), Blocks.SOUL_LANTERN.defaultBlockState(), 3);
        return base;
    }

    private static void teleport(ServerPlayer p, ServerLevel dest, Function<ServerLevel, Vec3> where) {
        p.changeDimension(dest, new ITeleporter() {
            @Override
            public PortalInfo getPortalInfo(Entity entity, ServerLevel destWorld, Function<ServerLevel, PortalInfo> defaultPortalInfo) {
                return new PortalInfo(where.apply(destWorld), Vec3.ZERO, entity.getYRot(), entity.getXRot());
            }

            @Override
            public Entity placeEntity(Entity entity, ServerLevel currentWorld, ServerLevel destWorld, float yaw, Function<Boolean, Entity> repositionEntity) {
                return repositionEntity.apply(false);
            }

            @Override
            public boolean playTeleportSound(ServerPlayer player, ServerLevel sourceWorld, ServerLevel destWorld) {
                return false;
            }
        });
    }

    // ------------------------------------------------------------------ ネザーゲートの封印

    @SubscribeEvent
    public static void onPortalSpawn(BlockEvent.PortalSpawnEvent event) {
        if (!Config.NETHER_PORTAL_LOCK.get()) return;
        event.setCanceled(true);
        if (event.getLevel() instanceof ServerLevel sl) {
            BlockPos pos = event.getPos();
            sl.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8F, 0.6F);
            for (ServerPlayer p : sl.players()) {
                if (p.blockPosition().distSqr(pos) < 64) {
                    p.displayClientMessage(Component.translatable("message.katanacraft.nether_locked"), true);
                }
            }
        }
    }
}
