package luckytail.katanacraft.meikai;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.entity.hraesvelgr.HraesvelgrEntity;
import luckytail.katanacraft.entity.hydra.HydraEntity;
import luckytail.katanacraft.entity.hydra.HydraRig;
import luckytail.katanacraft.entity.hydra.HydraVenomBall;
import luckytail.katanacraft.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 冥界第一層の湖（中心の浮かぶ貯水池）とヒュドラ。
 * <ul>
 *   <li>プレイヤーが湖に近づくと、まだ倒されていなければヒュドラが現れる（ワールドに1体）。</li>
 *   <li>ヒュドラが生きている間、湖の水（紫）に入ると猛毒（毒 III ＋ 衰弱の黒い毒）。</li>
 *   <li>倒すと: 湖の底のいたるところに、下（第二層）へ続く穴が開き、水位が少しずつ下がって水が抜けていく。
 *       湖の区画は澄んだ水の湖（meikai_reservoir_clear）に塗り替わる。</li>
 * </ul>
 * 状態はワールド（冥界）ごとに保存する（MeikaiLake.State）。
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MeikaiLake {
    private MeikaiLake() {}

    /** 地形の生成（別スレッド）から見る: 倒した後に作られる湖の区画には水を張らない */
    public static volatile boolean drainedForWorldgen;

    /** 水を抜く底（湖の底の一番深い所より下） */
    private static final int DRAIN_BOTTOM = 42;
    /** 1 tick に水を抜く区画の数 */
    private static final int CHUNKS_PER_TICK = 14;
    /** 湖の底に開く穴の数 */
    public static final int HOLES = 16;
    private static final ResourceKey<Biome> RESERVOIR = ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "meikai_reservoir"));
    private static final ResourceKey<Biome> CLEAR = ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "meikai_reservoir_clear"));

    // ---------------------------------------------------------------- 保存する状態

    public static final class State extends SavedData {
        public boolean defeated;
        public UUID hydra;
        public int lostTicks;
        /** 今抜いている水の高さ（まだ抜いていなければ -1） */
        public int drainY = -1;
        public int drainIdx;
        public long holeSeed;
        /** 開け終えた穴（ビット） */
        public int holesDone;
        public boolean finished;
        /** 湖の底に石棺を置いた */
        public boolean coffin;
        /** 中央の陸地に明かりを置き終えた区画（すでに作られたワールドのため） */
        public final Set<Long> lit = new HashSet<>();
        /** 抜く時に読み込まれていなかった区画（読み込まれたら抜く・塗り替える） */
        public final Set<Long> missed = new HashSet<>();

        static State load(CompoundTag t) {
            State s = new State();
            s.defeated = t.getBoolean("Defeated");
            if (t.hasUUID("Hydra")) s.hydra = t.getUUID("Hydra");
            s.drainY = t.contains("DrainY") ? t.getInt("DrainY") : -1;
            s.drainIdx = t.getInt("DrainIdx");
            s.holeSeed = t.getLong("HoleSeed");
            s.holesDone = t.getInt("HolesDone");
            s.finished = t.getBoolean("Finished");
            s.coffin = t.getBoolean("Coffin");
            for (long l : t.getLongArray("Missed")) s.missed.add(l);
            for (long l : t.getLongArray("Lit2")) s.lit.add(l);
            return s;
        }

        @Override
        public CompoundTag save(CompoundTag t) {
            t.putBoolean("Defeated", defeated);
            if (hydra != null) t.putUUID("Hydra", hydra);
            t.putInt("DrainY", drainY);
            t.putInt("DrainIdx", drainIdx);
            t.putLong("HoleSeed", holeSeed);
            t.putInt("HolesDone", holesDone);
            t.putBoolean("Finished", finished);
            t.putBoolean("Coffin", coffin);
            t.put("Missed", new LongArrayTag(new ArrayList<>(missed)));
            t.put("Lit2", new LongArrayTag(new ArrayList<>(lit)));
            return t;
        }
    }

    public static State state(ServerLevel sl) {
        return sl.getDataStorage().computeIfAbsent(State::load, State::new, "katanacraft_meikai_lake");
    }

    /** 湖にかかる区画（中心から近い順） */
    private static final List<ChunkPos> BASIN = new ArrayList<>();

    static {
        int R = (int) Math.ceil((MeikaiLayout.RES_OUTER + 18) / 16.0);
        for (int cx = -R; cx <= R; cx++) {
            for (int cz = -R; cz <= R; cz++) {
                double nx = Mth.clamp(0, cx * 16, cx * 16 + 15), nz = Mth.clamp(0, cz * 16, cz * 16 + 15);
                if (Math.sqrt(nx * nx + nz * nz) < MeikaiLayout.RES_OUTER + 2) BASIN.add(new ChunkPos(cx, cz));
            }
        }
        BASIN.sort(java.util.Comparator.comparingDouble(c -> (double) c.x * c.x + (double) c.z * c.z));
    }

    /** 中央の陸地にかかる区画 */
    private static final List<ChunkPos> ISLAND_CHUNKS = new ArrayList<>();

    static {
        int R = (int) Math.ceil((MeikaiLayout.RES_ISLAND + 12) / 16.0);
        for (int cx = -R; cx <= R; cx++) {
            for (int cz = -R; cz <= R; cz++) {
                double nx = Mth.clamp(0, cx * 16, cx * 16 + 15), nz = Mth.clamp(0, cz * 16, cz * 16 + 15);
                if (Math.sqrt(nx * nx + nz * nz) < MeikaiLayout.RES_ISLAND + 10) ISLAND_CHUNKS.add(new ChunkPos(cx, cz));
            }
        }
    }

    /**
     * 中央の陸地を明るく: 地形を作る時に置く見えない明かり（MeikaiWatersFeature）を、
     * それより前に作られたワールドにも、読み込まれている区画から一度だけ置く。
     */
    private static void lightIsland(ServerLevel sl, State s) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (ChunkPos c : ISLAND_CHUNKS) {
            if (s.lit.contains(c.toLong()) || !sl.hasChunk(c.x, c.z)) continue;
            for (int x = c.getMinBlockX(); x <= c.getMaxBlockX(); x++) {
                for (int z = c.getMinBlockZ(); z <= c.getMaxBlockZ(); z++) {
                    if (Math.floorMod(x, 7) != 3 || Math.floorMod(z, 7) != 3) continue;
                    if (Math.sqrt((double) x * x + (double) z * z) > MeikaiLayout.RES_ISLAND + 10) continue;
                    int top = sl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    m.set(x, top - 1, z);
                    if (!sl.getFluidState(m).isEmpty() || top - 1 < MeikaiLayout.RES_WATER) continue;
                    m.set(x, top + 2, z);
                    net.minecraft.world.level.block.state.BlockState old = sl.getBlockState(m);
                    // 前に置いた明るすぎる明かりも、月明かりくらいに直す
                    if (!old.isAir() && !old.is(net.minecraft.world.level.block.Blocks.LIGHT)) continue;
                    sl.setBlock(m, net.minecraft.world.level.block.Blocks.LIGHT.defaultBlockState()
                            .setValue(net.minecraft.world.level.block.LightBlock.LEVEL, MeikaiWatersFeature.ISLAND_LIGHT), 3);
                }
            }
            s.lit.add(c.toLong());
            s.setDirty();
        }
    }

    // ---------------------------------------------------------------- 毎 tick

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel sl) || sl.dimension() != MeikaiTravel.MEIKAI) return;
        State s = state(sl);
        drainedForWorldgen = s.defeated;
        long t = sl.getGameTime();
        if (t % 100 == 0 && s.lit.size() < ISLAND_CHUNKS.size()) lightIsland(sl, s);
        if (!s.defeated) {
            if (t % 40 == 0) checkSpawn(sl, s);
            if (t % 10 == 0) poisonWater(sl);
        } else {
            if (s.holesDone != (1 << HOLES) - 1 && t % 20 == 0) carveHoles(sl, s);
            if (s.drainY >= DRAIN_BOTTOM) drainStep(sl, s);
            if (t % 40 == 0 && !s.missed.isEmpty()) catchUp(sl, s);
            if (s.drainY >= DRAIN_BOTTOM && t % 2 == 0) vortexFx(sl, s);
            if (s.finished && !s.coffin && t % 40 == 0) placeCoffin(sl, s);
        }
    }

    // ---------------------------------------------------------------- ヒュドラが現れる

    private static void checkSpawn(ServerLevel sl, State s) {
        boolean near = false;
        for (ServerPlayer p : sl.players()) {
            double r = Math.sqrt(p.getX() * p.getX() + p.getZ() * p.getZ());
            if (r < 260 && p.getY() < 240 && !p.isSpectator()) near = true;
        }
        if (s.hydra != null) {
            Entity h = sl.getEntity(s.hydra);
            if (h != null && h.isAlive()) {
                s.lostTicks = 0;
                return;
            }
            // 湖の近くに人がいるのに長く見つからない: いなくなったとみなす
            if (near && (s.lostTicks += 40) > 1200) {
                s.hydra = null;
                s.lostTicks = 0;
                s.setDirty();
            }
            return;
        }
        if (!near) return;
        double a = sl.random.nextDouble() * Math.PI * 2;
        double x = Math.cos(a) * 110, z = Math.sin(a) * 110;
        BlockPos bp = BlockPos.containing(x, MeikaiLayout.RES_WATER, z);
        if (!sl.isLoaded(bp)) return;
        HydraEntity h = ModEntities.HYDRA.get().create(sl);
        if (h == null) return;
        h.moveTo(x, MeikaiLayout.RES_WATER + 0.9 - HydraRig.WATER_REL, z, (float) (a * Mth.RAD_TO_DEG) + 90F, 0F);
        h.finalizeSpawn(sl, sl.getCurrentDifficultyAt(bp), MobSpawnType.EVENT, null, null);
        sl.addFreshEntity(h);
        s.hydra = h.getUUID();
        s.setDirty();
        for (ServerPlayer p : sl.players()) {
            if (p.distanceToSqr(h) < 300 * 300) {
                p.displayClientMessage(Component.translatable("message.katanacraft.hydra_rise"), false);
                p.playNotifySound(SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 1F, 0.5F);
            }
        }
    }

    // ---------------------------------------------------------------- 毒の湖

    private static void poisonWater(ServerLevel sl) {
        Set<Integer> done = new HashSet<>();
        for (ServerPlayer p : sl.players()) {
            double r = Math.sqrt(p.getX() * p.getX() + p.getZ() * p.getZ());
            if (r > MeikaiLayout.RES_OUTER + 60) continue;
            for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(48))) {
                if (!done.add(le.getId()) || le instanceof HydraEntity || le instanceof HraesvelgrEntity || !le.isInWater()) continue;
                double lr = Math.sqrt(le.getX() * le.getX() + le.getZ() * le.getZ());
                if (lr > MeikaiLayout.RES_OUTER + 2 || le.getY() > MeikaiLayout.RES_WATER + 2) continue;
                if (le instanceof ServerPlayer sp && (sp.isCreative() || sp.isSpectator())) continue;
                le.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 2));
                le.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 0));
                sl.sendParticles(HydraVenomBall.VENOM, le.getX(), le.getY() + 0.5, le.getZ(), 6, 0.4, 0.3, 0.4, 0);
                if (le instanceof ServerPlayer sp && sl.getGameTime() % 40 == 0) {
                    sp.displayClientMessage(Component.translatable("message.katanacraft.hydra_poison_water"), true);
                }
            }
        }
    }

    // ---------------------------------------------------------------- 倒した後

    public static void onHydraDefeated(ServerLevel sl, HydraEntity h) {
        State s = state(sl);
        if (s.defeated) return;
        s.defeated = true;
        s.hydra = null;
        s.drainY = MeikaiLayout.RES_WATER;
        s.drainIdx = 0;
        // 湖の底のいたるところに穴（1つめは倒れた所の近く）
        s.holeSeed = sl.random.nextLong() ^ ((long) Math.floor(h.getX()) << 20) ^ (long) Math.floor(h.getZ());
        s.holesDone = 0;
        lastHoles = null;
        carveHoles(sl, s);
        s.setDirty();
        drainedForWorldgen = true;
        for (ServerPlayer p : sl.players()) {
            if (p.distanceToSqr(h) < 400 * 400) {
                p.displayClientMessage(Component.translatable("message.katanacraft.hydra_defeated"), false);
                p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1F, 1F);
            }
        }
    }

    /** 湖の底の穴（x, z, 半径）。倒した時の種から決まる */
    public record Hole(double x, double z, double r) {}

    private static List<Hole> lastHoles;
    private static long lastSeed;

    public static List<Hole> holes(long seed) {
        if (lastHoles != null && lastSeed == seed) return lastHoles;
        java.util.Random rnd = new java.util.Random(seed);
        List<Hole> out = new ArrayList<>();
        int tries = 0;
        while (out.size() < HOLES && tries++ < 2000) {
            double a = rnd.nextDouble() * Math.PI * 2;
            double r = MeikaiLayout.RES_ISLAND + 22 + rnd.nextDouble() * (MeikaiLayout.RES_BASIN - 40 - MeikaiLayout.RES_ISLAND);
            double rad = 4 + rnd.nextDouble() * 6;
            double x = Math.cos(a) * r, z = Math.sin(a) * r;
            boolean ok = true;
            for (Hole o : out) {
                if (Math.hypot(o.x - x, o.z - z) < o.r + rad + 7) ok = false;
            }
            if (ok) out.add(new Hole(x, z, rad));
        }
        lastHoles = out;
        lastSeed = seed;
        return out;
    }

    /** 倒した後の湖の底の穴（まだ倒していなければ空） */
    public static List<Hole> holes(ServerLevel sl) {
        State s = state(sl);
        return s.defeated ? holes(s.holeSeed) : List.of();
    }

    /** 湖の底に、下（雲海の向こう・第二層）へ続く穴を開ける（読み込まれている所だけ。残りはあとで） */
    private static void carveHoles(ServerLevel sl, State s) {
        List<Hole> hs = holes(s.holeSeed);
        for (int i = 0; i < hs.size(); i++) {
            if ((s.holesDone & (1 << i)) != 0) continue;
            if (carveHole(sl, hs.get(i))) {
                s.holesDone |= 1 << i;
                s.setDirty();
            }
        }
        for (int i = hs.size(); i < HOLES; i++) s.holesDone |= 1 << i;
    }

    private static boolean carveHole(ServerLevel sl, Hole h) {
        int R = (int) Math.ceil(h.r) + 2;
        for (int dx = -R; dx <= R; dx += 4) {
            for (int dz = -R; dz <= R; dz += 4) {
                if (!sl.isLoaded(BlockPos.containing(h.x + dx, 60, h.z + dz))) return false;
            }
        }
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = (int) Math.floor(h.x - R); x <= h.x + R; x++) {
            for (int z = (int) Math.floor(h.z - R); z <= h.z + R; z++) {
                double d = Math.sqrt((x + 0.5 - h.x) * (x + 0.5 - h.x) + (z + 0.5 - h.z) * (z + 0.5 - h.z));
                // ふちはぎざぎざに、下ほど少し狭く
                double rim = h.r + Math.sin(Math.atan2(z - h.z, x - h.x) * 5 + h.r) * 1.0;
                for (int y = MeikaiLayout.RES_WATER + 2; y > 4; y--) {
                    double rr = rim - Math.max(0, (MeikaiLayout.RES_WATER - y) * 0.04);
                    if (d > rr) continue;
                    m.set(x, y, z);
                    if (!sl.getBlockState(m).isAir()) sl.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
        sl.playSound(null, h.x, MeikaiLayout.RES_WATER, h.z, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 5F, 0.4F);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, h.x, MeikaiLayout.RES_WATER, h.z, 1, h.r * 0.4, 1, h.r * 0.4, 0);
        return true;
    }

    /**
     * 水が抜けきったら、湖の底に石棺を置く（第二層への入口）。穴をよけて、島から少し離れた所に。
     * 深層岩の台と、四隅に魂のランタン。
     */
    private static void placeCoffin(ServerLevel sl, State s) {
        List<Hole> hs = holes(s.holeSeed);
        double cr = (MeikaiLayout.RES_ISLAND + MeikaiLayout.RES_BASIN) * 0.5;
        int cx = 0, cz = 0;
        boolean found = false;
        for (int i = 0; i < 48 && !found; i++) {
            double a = i * (Math.PI * 2 / 48);
            int x = (int) Math.round(Math.cos(a) * cr), z = (int) Math.round(Math.sin(a) * cr);
            boolean ok = true;
            for (Hole h : hs) {
                if (Math.hypot(h.x() - x, h.z() - z) < h.r() + 9) ok = false;
            }
            if (ok) {
                cx = x;
                cz = z;
                found = true;
            }
        }
        if (!found) return;
        BlockPos probe = new BlockPos(cx, MeikaiLayout.RES_WATER, cz);
        for (int dx = -4; dx <= 4; dx += 4) {
            for (int dz = -4; dz <= 4; dz += 4) {
                if (!sl.isLoaded(probe.offset(dx, 0, dz))) return;
            }
        }
        // 湖の底の高さ（水の抜けた後の、いちばん上の岩）
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int floor = -1;
        for (int y = MeikaiLayout.RES_WATER + 2; y > 8; y--) {
            BlockState st = sl.getBlockState(m.set(cx, y, cz));
            if (!st.isAir() && st.getFluidState().isEmpty() && st.isSolid()) {
                floor = y;
                break;
            }
        }
        if (floor < 0) return;
        luckytail.katanacraft.meikai.sea.SarcophagusBlock.placeShrine(sl, cx, floor, cz);
        s.coffin = true;
        s.setDirty();
        sl.playSound(null, cx, floor + 1, cz, SoundEvents.ENDER_CHEST_OPEN, SoundSource.BLOCKS, 2F, 0.3F);
        for (ServerPlayer p : sl.players()) {
            if (Math.sqrt(p.getX() * p.getX() + p.getZ() * p.getZ()) < 500) p.displayClientMessage(Component.translatable("message.katanacraft.sarcophagus_appear"), false);
        }
        luckytail.katanacraft.Katanacraft.LOGGER.info("[KatanaCraft] Sarcophagus placed at {} {} {}", cx, floor + 1, cz);
    }

    /** 水位を1段ずつ下げる（湖全体を少しずつ） */
    private static void drainStep(ServerLevel sl, State s) {
        int y = s.drainY;
        List<ChunkAccess> swapped = new ArrayList<>();
        for (int n = 0; n < CHUNKS_PER_TICK && s.drainIdx < BASIN.size(); n++, s.drainIdx++) {
            ChunkPos cp = BASIN.get(s.drainIdx);
            LevelChunk ch = sl.getChunkSource().getChunkNow(cp.x, cp.z);
            if (ch == null) {
                s.missed.add(cp.toLong());
                continue;
            }
            drainChunk(sl, ch, y, y);
            // 最初の段で、湖の区画を澄んだ水の湖に塗り替える
            if (y == MeikaiLayout.RES_WATER && swapBiome(sl, ch)) swapped.add(ch);
        }
        if (!swapped.isEmpty()) sl.getChunkSource().chunkMap.resendBiomesForChunks(swapped);
        if (s.drainIdx >= BASIN.size()) {
            s.drainIdx = 0;
            s.drainY--;
            if (s.drainY < DRAIN_BOTTOM) {
                s.finished = true;
                for (ServerPlayer p : sl.players()) {
                    if (Math.sqrt(p.getX() * p.getX() + p.getZ() * p.getZ()) < 400) p.displayClientMessage(Component.translatable("message.katanacraft.hydra_drained"), true);
                }
            }
        }
        s.setDirty();
    }

    /** あとで読み込まれた区画: 今の水位まで一度に抜いて、塗り替える */
    private static void catchUp(ServerLevel sl, State s) {
        List<ChunkAccess> swapped = new ArrayList<>();
        for (Long l : new ArrayList<>(s.missed)) {
            ChunkPos cp = new ChunkPos(l);
            LevelChunk ch = sl.getChunkSource().getChunkNow(cp.x, cp.z);
            if (ch == null) continue;
            int low = s.finished ? DRAIN_BOTTOM : Math.max(DRAIN_BOTTOM, s.drainY + 1);
            drainChunk(sl, ch, MeikaiLayout.RES_WATER + 1, low);
            if (swapBiome(sl, ch)) swapped.add(ch);
            s.missed.remove(l);
        }
        if (!swapped.isEmpty()) sl.getChunkSource().chunkMap.resendBiomesForChunks(swapped);
        s.setDirty();
    }

    private static void drainChunk(ServerLevel sl, LevelChunk ch, int top, int bottom) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int x0 = ch.getPos().getMinBlockX(), z0 = ch.getPos().getMinBlockZ();
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = x0 + dx, z = z0 + dz;
                if (Math.sqrt((double) x * x + (double) z * z) > MeikaiLayout.RES_OUTER + 1) continue;
                for (int y = top; y >= bottom; y--) {
                    BlockState st = ch.getBlockState(m.set(x, y, z));
                    if (!st.getFluidState().is(FluidTags.WATER)) continue;
                    if (st.hasProperty(BlockStateProperties.WATERLOGGED)) {
                        sl.setBlock(m, st.setValue(BlockStateProperties.WATERLOGGED, false), 2 | 16);
                    } else {
                        sl.setBlock(m, Blocks.AIR.defaultBlockState(), 2 | 16);
                    }
                }
            }
        }
    }

    /** 湖の区画の生物群系を、澄んだ水の湖へ */
    private static boolean swapBiome(ServerLevel sl, LevelChunk ch) {
        var reg = sl.registryAccess().registryOrThrow(Registries.BIOME);
        Holder<Biome> clear = reg.getHolder(CLEAR).orElse(null);
        if (clear == null) return false;
        boolean[] changed = {false};
        ch.fillBiomesFromNoise((qx, qy, qz, sampler) -> {
            Holder<Biome> cur = ch.getNoiseBiome(qx, qy, qz);
            if (cur.is(RESERVOIR)) {
                changed[0] = true;
                return clear;
            }
            return cur;
        }, sl.getChunkSource().randomState().sampler());
        if (changed[0]) ch.setUnsaved(true);
        return changed[0];
    }

    /** 水が抜けていく間、穴のまわりに渦（人の近くの穴だけ） */
    private static void vortexFx(ServerLevel sl, State s) {
        double t = sl.getGameTime() * 0.25;
        for (Hole h : holes(s.holeSeed)) {
            boolean near = false;
            for (ServerPlayer p : sl.players()) if (Math.hypot(p.getX() - h.x, p.getZ() - h.z) < 140) near = true;
            if (!near) continue;
            for (int i = 0; i < 4; i++) {
                double a = t + i * Math.PI / 2, r = h.r + 1.5 + (i % 2) * 2.5;
                double x = h.x + Math.cos(a) * r, z = h.z + Math.sin(a) * r;
                sl.sendParticles(ParticleTypes.SPLASH, x, s.drainY + 1, z, 3, 0.5, 0.1, 0.5, 0.2);
                sl.sendParticles(ParticleTypes.BUBBLE_POP, x, s.drainY + 0.8, z, 1, 0.5, 0.1, 0.5, 0.05);
            }
            if (sl.getGameTime() % 30 == 0) sl.playSound(null, h.x, s.drainY, h.z, SoundEvents.WATER_AMBIENT, SoundSource.AMBIENT, 3F, 0.5F);
        }
    }

    /** 湖（湖跡）の近くか: 湖の底の穴から落ちた人を島へ戻す時に使う */
    public static boolean nearLake(double x, double z) {
        return Math.sqrt(x * x + z * z) < MeikaiLayout.RES_OUTER + 60;
    }
}
