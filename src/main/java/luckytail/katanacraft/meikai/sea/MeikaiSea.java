package luckytail.katanacraft.meikai.sea;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.network.ModNetwork;
import luckytail.katanacraft.network.S2CCoffinPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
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
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.InputStream;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * 冥界第二層「冥海」。
 * <ul>
 *   <li>冥海の水: ふつうの船は浮かずに沈む。水に浸かっていると最大HPが少しずつ削られる（上がると少しずつ戻る）。</li>
 *   <li>湖底の石棺: 入ると「ふたが閉まる → 落ちていく → カロンの船着き場に着く」の演出で、第二層へ。</li>
 *   <li>カロンの船着き場: 最初に誰かが来た時に、Bの小皿の南の崖に建てる（structures/charon_dock.nbt）。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID)
public final class MeikaiSea {
    private MeikaiSea() {}

    public static final ResourceKey<Level> SEA = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "meikai_sea"));

    // ================================================================== 冥海の水

    /** 最大HPを削る量の上限（これ以上は削らない: 最大HPが 6 を下回らない） */
    private static final double CURSE_FLOOR = 6;
    private static final UUID CURSE_ID = UUID.fromString("3b0f7a52-6d1e-4c1a-9c55-6a0e1f5c2b71");
    private static final String CURSE = "katanacraft.sea_curse";
    private static final String SOAK = "katanacraft.sea_soak";

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel sl) || sl.dimension() != SEA) return;
        // 前の版で湧いた光るイカ（集まって重くなる）を片づける。今は湧かない
        if (sl.getGameTime() % 100 == 0) {
            for (net.minecraft.world.entity.GlowSquid g : sl.getEntities(EntityTypeTest.forClass(net.minecraft.world.entity.GlowSquid.class), g -> true)) g.discard();
        }
        // ふつうの船は沈む
        for (Boat b : sl.getEntities(EntityTypeTest.forClass(Boat.class), b -> b.isInWater() || b.isUnderWater())) {
            Vec3 v = b.getDeltaMovement();
            b.setDeltaMovement(v.x * 0.92, Math.min(v.y, -0.06) - 0.02, v.z * 0.92);
            b.hurtMarked = true;
            CompoundTag t = b.getPersistentData();
            int n = t.getInt("katanacraft.sink") + 1;
            t.putInt("katanacraft.sink", n);
            if (n == 1) {
                sl.playSound(null, b.blockPosition(), SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, SoundSource.NEUTRAL, 1F, 0.6F);
                for (Entity p : b.getPassengers()) {
                    if (p instanceof ServerPlayer sp) sp.displayClientMessage(Component.translatable("message.katanacraft.sea_boat_sink"), true);
                }
            }
            if (n % 4 == 0) sl.sendParticles(ParticleTypes.BUBBLE, b.getX(), b.getY() + 0.4, b.getZ(), 6, 0.6, 0.2, 0.6, 0.05);
            // 底に着いたら（それか長く沈んでいたら）、その場に船の形で残らず、ばらばらになる
            if ((b.onGround() && n > 40) || n > 600) {
                b.ejectPassengers();
                b.spawnAtLocation(b.getDropItem());
                b.discard();
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        CompoundTag pd = p.getPersistentData();
        if (pd.contains(COFFIN)) coffinTick(p, pd.getCompound(COFFIN));
        // 前の版で冥海に来た人のために、帰りの石棺がなければ置く
        if (p.tickCount % 200 == 0 && p.serverLevel().dimension() == SEA) {
            ensureReturnShrine(p.serverLevel());
            ensureCharon(p.serverLevel());
        }
        if (p.tickCount % 20 != 0) return;
        double curse = pd.getDouble(CURSE);
        boolean soaked = p.serverLevel().dimension() == SEA && p.isInWater() && !p.isCreative() && !p.isSpectator();
        int soak = pd.getInt(SOAK);
        if (soaked) {
            soak++;
            // 浸かって 4 秒ごとに ハート半分（1）ずつ
            if (soak % 4 == 0) {
                double max = p.getAttributeBaseValue(Attributes.MAX_HEALTH) - curse;
                if (max - 1 >= CURSE_FLOOR) {
                    curse += 1;
                    p.serverLevel().sendParticles(ParticleTypes.SOUL, p.getX(), p.getY() + 1, p.getZ(), 6, 0.3, 0.4, 0.3, 0.02);
                    p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 0.8F, 0.6F);
                    p.displayClientMessage(Component.translatable("message.katanacraft.sea_curse", (int) Math.round(curse)), true);
                }
            }
        } else {
            soak = 0;
            // 水から上がっていれば 10 秒ごとにハート半分ずつ戻る
            if (curse > 0 && p.tickCount % 200 == 0) curse = Math.max(0, curse - 1);
        }
        pd.putInt(SOAK, soak);
        pd.putDouble(CURSE, curse);
        applyCurse(p, curse);
    }

    private static void applyCurse(ServerPlayer p, double curse) {
        AttributeInstance a = p.getAttribute(Attributes.MAX_HEALTH);
        if (a == null) return;
        AttributeModifier cur = a.getModifier(CURSE_ID);
        if (cur != null && cur.getAmount() == -curse) return;
        if (cur != null) a.removeModifier(CURSE_ID);
        if (curse > 0) a.addPermanentModifier(new AttributeModifier(CURSE_ID, "katanacraft sea curse", -curse, AttributeModifier.Operation.ADDITION));
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    // ================================================================== 石棺 → 第二層

    private static final String COFFIN = "katanacraft.coffin";
    private static final int ENTER_T = 80, ARRIVE_T = 150, FALL_H = 200, FALL_MAX_T = 160;

    public static void enterCoffin(ServerPlayer p, BlockPos head, Direction facing) {
        if (p.getPersistentData().contains(COFFIN) || p.isPassenger()) return;
        if (p.server.getLevel(SEA) == null) return;
        Vec3 c = Vec3.atBottomCenterOf(head).subtract(facing.getStepX() * 0.5, -0.13, facing.getStepZ() * 0.5);
        CompoundTag t = new CompoundTag();
        // 冥海の石棺は、第一層へ帰る石棺
        if (p.serverLevel().dimension() == SEA) {
            t.putInt("phase", 11);
            t.putInt("t", 0);
            t.putDouble("x", c.x);
            t.putDouble("y", c.y);
            t.putDouble("z", c.z);
            p.getPersistentData().put(COFFIN, t);
            p.teleportTo(c.x, c.y, c.z);
            p.setYRot(facing.toYRot() + 180F);
            p.setDeltaMovement(Vec3.ZERO);
            p.serverLevel().playSound(null, head, SoundEvents.DEEPSLATE_TILES_STEP, SoundSource.BLOCKS, 1F, 0.6F);
            send(p, S2CCoffinPacket.ASCEND, c, facing.toYRot());
            return;
        }
        t.putInt("phase", 1);
        t.putInt("t", 0);
        t.putDouble("x", c.x);
        t.putDouble("y", c.y);
        t.putDouble("z", c.z);
        p.getPersistentData().put(COFFIN, t);
        float yaw = facing.toYRot() + 180F; // 頭の側に立って、足の側を向く
        p.teleportTo(c.x, c.y, c.z);
        p.setYRot(yaw);
        p.setDeltaMovement(Vec3.ZERO);
        p.serverLevel().playSound(null, head, SoundEvents.DEEPSLATE_TILES_STEP, SoundSource.BLOCKS, 1F, 0.6F);
        send(p, S2CCoffinPacket.ENTER, c, facing.toYRot());
    }

    private static void coffinTick(ServerPlayer p, CompoundTag t) {
        int phase = t.getInt("phase"), n = t.getInt("t") + 1;
        t.putInt("t", n);
        p.fallDistance = 0;
        switch (phase) {
            case 1 -> {
                Vec3 c = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
                if (p.position().distanceToSqr(c) > 0.04) p.teleportTo(c.x, c.y, c.z);
                p.setDeltaMovement(Vec3.ZERO);
                ServerLevel sl = p.serverLevel();
                if (n == 22) {
                    // 魂だけが棺の底へ沈んでいく
                    p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 400, 0, false, false));
                    sl.sendParticles(ParticleTypes.SOUL, c.x, c.y + 0.6, c.z, 24, 0.3, 0.5, 0.6, 0.02);
                    sl.playSound(null, c.x, c.y, c.z, SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.2F, 0.5F);
                }
                if (n == 30) sl.playSound(null, c.x, c.y, c.z, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 1.0F, 0.35F);
                if (n == 58) {
                    sl.playSound(null, c.x, c.y, c.z, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.9F, 0.35F);
                    sl.playSound(null, c.x, c.y, c.z, SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 1.2F, 0.5F);
                }
                if (n >= ENTER_T) startFall(p, t);
            }
            case 2 -> {
                Vec3 land = landing(p.server.getLevel(SEA));
                // 横には流されない
                Vec3 v = p.getDeltaMovement();
                p.setDeltaMovement(0, Math.min(v.y, -0.6), 0);
                p.hurtMarked = true;
                if (p.serverLevel().dimension() != SEA || p.getY() < land.y + 28 || n > FALL_MAX_T) arrive(p, t);
            }
            case 3 -> {
                Vec3 land = new Vec3(t.getDouble("lx"), t.getDouble("ly"), t.getDouble("lz"));
                if (p.position().distanceToSqr(land) > 0.04) p.teleportTo(land.x, land.y, land.z);
                p.setDeltaMovement(Vec3.ZERO);
                if (n >= ARRIVE_T) finish(p);
            }
            case 11 -> {
                // 棺に入り、ふたが閉まる → 棺ごと光に包まれて天へ昇っていく
                Vec3 c = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
                double rise = n > ASC_LIFT ? Math.pow(n - ASC_LIFT, 2) * 0.004 : 0;
                p.teleportTo(c.x, c.y + rise, c.z);
                p.setDeltaMovement(Vec3.ZERO);
                ServerLevel sl = p.serverLevel();
                if (n == 22) {
                    p.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 400, 0, false, false));
                    sl.sendParticles(ParticleTypes.SOUL, c.x, c.y + 0.6, c.z, 24, 0.3, 0.5, 0.6, 0.02);
                    sl.playSound(null, c.x, c.y, c.z, SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.2F, 0.5F);
                }
                if (n == 30) sl.playSound(null, c.x, c.y, c.z, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 1.0F, 0.35F);
                if (n == 58) sl.playSound(null, c.x, c.y, c.z, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.9F, 0.35F);
                if (n == ASC_LIFT) sl.playSound(null, c.x, c.y, c.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.5F, 0.6F);
                if (n == ASC_LIFT + 10) sl.playSound(null, c.x, c.y, c.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.5F, 0.6F);
                if (n > ASC_LIFT && n % 2 == 0) {
                    sl.sendParticles(ParticleTypes.END_ROD, c.x, c.y + rise + 0.5, c.z, 3, 0.8, 0.6, 0.8, 0.02);
                    sl.sendParticles(ParticleTypes.GLOW, c.x, c.y + rise + 0.4, c.z, 2, 0.6, 0.4, 0.6, 0.0);
                }
                if (n == ASC_T - 30) sl.playSound(null, c.x, c.y + rise, c.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.2F, 0.6F);
                if (n >= ASC_T) ascendArrive(p, t);
            }
            case 13 -> {
                p.fallDistance = 0;
                if (n % 3 == 0) p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1, p.getZ(), 2, 0.6, 0.8, 0.6, 0.01);
                if (n >= ASC_ARRIVE_T || (n > 20 && p.onGround())) finish(p);
            }
            default -> finish(p);
        }
    }

    private static final int ASC_LIFT = 60, ASC_T = 170, ASC_ARRIVE_T = 70;

    /** 第一層の中央の島の上へ。光の中から、ゆっくり降りてくる */
    private static void ascendArrive(ServerPlayer p, CompoundTag t) {
        ServerLevel top = p.server.getLevel(luckytail.katanacraft.meikai.MeikaiTravel.MEIKAI);
        if (top == null) {
            finish(p);
            return;
        }
        top.getChunk(0, 0);
        int h = top.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0);
        Vec3 to = new Vec3(0.5, h + 7, 0.5);
        t.putInt("phase", 13);
        t.putInt("t", 0);
        teleport(p, top, to, p.getYRot(), 0F);
        p.setDeltaMovement(Vec3.ZERO);
        p.removeEffect(MobEffects.INVISIBILITY);
        p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 160, 0, false, false));
        top.playSound(null, to.x, to.y, to.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 2F, 0.5F);
        send(p, S2CCoffinPacket.ASCEND_ARRIVE, to, p.getYRot());
    }

    private static void startFall(ServerPlayer p, CompoundTag t) {
        ServerLevel sea = p.server.getLevel(SEA);
        if (sea == null) {
            finish(p);
            return;
        }
        ensureDock(sea);  // 画面が暗い間に建てておく
        Vec3 land = landing(sea);
        Vec3 from = new Vec3(land.x, land.y + FALL_H, land.z + 30);
        t.putInt("phase", 2);
        t.putInt("t", 0);
        teleport(p, sea, from, 180F, 90F);
        p.setDeltaMovement(0, -1.0, 0);
        send(p, S2CCoffinPacket.FALL, from, 180F);
    }

    private static void arrive(ServerPlayer p, CompoundTag t) {
        ServerLevel sea = p.server.getLevel(SEA);
        if (sea == null) {
            finish(p);
            return;
        }
        ensureDock(sea);
        ensureReturnShrine(sea);
        Vec3 land = landing(sea);
        t.putInt("phase", 3);
        t.putInt("t", 0);
        t.putDouble("lx", land.x);
        t.putDouble("ly", land.y);
        t.putDouble("lz", land.z);
        if (p.serverLevel() != sea) teleport(p, sea, land, 180F, 0F);
        else p.teleportTo(sea, land.x, land.y, land.z, 180F, 0F);
        p.setDeltaMovement(Vec3.ZERO);
        p.removeEffect(MobEffects.INVISIBILITY);
        sea.playSound(null, land.x, land.y, land.z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 1F, 0.6F);
        send(p, S2CCoffinPacket.ARRIVE, land, 180F);
    }

    private static void finish(ServerPlayer p) {
        p.getPersistentData().remove(COFFIN);
        p.removeEffect(MobEffects.INVISIBILITY);
        send(p, S2CCoffinPacket.END, p.position(), p.getYRot());
        if (p.serverLevel().dimension() == SEA) p.displayClientMessage(Component.translatable("message.katanacraft.sea_arrive"), false);
    }

    /** 演出の途中で抜けた人は、戻ってきた時に着いたことにする */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !p.getPersistentData().contains(COFFIN)) return;
        CompoundTag t = p.getPersistentData().getCompound(COFFIN);
        int ph = t.getInt("phase");
        if (ph == 11) ascendArrive(p, t);
        else if (ph < 3) arrive(p, t);
        finish(p);
    }

    /** 演出の間は傷つかない */
    @SubscribeEvent
    public static void onAttack(LivingAttackEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.getPersistentData().contains(COFFIN)) e.setCanceled(true);
    }

    public static boolean inCinema(ServerPlayer p) {
        return p.getPersistentData().contains(COFFIN);
    }

    private static void send(ServerPlayer p, int kind, Vec3 v, float yaw) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new S2CCoffinPacket(kind, v.x, v.y, v.z, yaw));
    }

    private static void teleport(ServerPlayer p, ServerLevel dest, Vec3 pos, float yaw, float pitch) {
        p.changeDimension(dest, new ITeleporter() {
            @Override
            public PortalInfo getPortalInfo(Entity entity, ServerLevel destWorld, Function<ServerLevel, PortalInfo> defaultPortalInfo) {
                return new PortalInfo(pos, Vec3.ZERO, yaw, pitch);
            }

            @Override
            public Entity placeEntity(Entity entity, ServerLevel currentWorld, ServerLevel destWorld, float y, Function<Boolean, Entity> repositionEntity) {
                return repositionEntity.apply(false);
            }

            @Override
            public boolean playTeleportSound(ServerPlayer player, ServerLevel sourceWorld, ServerLevel destWorld) {
                return false;
            }
        });
    }

    // ================================================================== カロンの船着き場

    public static final ResourceLocation DOCK = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "charon_dock");
    /** 船着き場の .nbt の中の数値（岩屋の入口 x・床の南の端 z・水面 y・桟橋の上の立つ所） */
    private static final int DOCK_MOUTH_X = 40, DOCK_FRONT_Z = 47, DOCK_WATER_Y = 23;
    private static final int LAND_X = 40, LAND_Y = 28, LAND_Z = 52;
    /** カロンの立つ所（岩屋の奥） */
    private static final int CHARON_Z = 20;

    /** 船着き場の .nbt を置く角（最小の隅） */
    public static BlockPos dockOrigin() {
        double[] m = MeikaiSeaLayout.dockMouth();
        return new BlockPos((int) Math.round(m[0]) - DOCK_MOUTH_X, MeikaiSeaLayout.SEA_Y - 1 - DOCK_WATER_Y,
                (int) Math.floor(m[1]) - DOCK_FRONT_Z);
    }

    /** 石棺から来た人が立つ所（桟橋の上） */
    public static Vec3 landing(ServerLevel sea) {
        BlockPos o = dockOrigin();
        return new Vec3(o.getX() + LAND_X + 0.5, o.getY() + LAND_Y, o.getZ() + LAND_Z + 0.5);
    }

    public static final class State extends SavedData {
        public boolean dock, shrine, charon;

        static State load(CompoundTag t) {
            State s = new State();
            s.dock = t.getBoolean("Dock");
            s.shrine = t.getBoolean("Shrine");
            s.charon = t.getBoolean("Charon");
            return s;
        }

        @Override
        public CompoundTag save(CompoundTag t) {
            t.putBoolean("Dock", dock);
            t.putBoolean("Shrine", shrine);
            t.putBoolean("Charon", charon);
            return t;
        }
    }

    /** 岩屋の奥に立つカロン（一度だけ。倒されたら、もう出ない） */
    public static void ensureCharon(ServerLevel sea) {
        State s = state(sea);
        if (s.charon || !s.dock) return;
        BlockPos o = dockOrigin();
        double x = o.getX() + DOCK_MOUTH_X + 0.5, y = o.getY() + LAND_Y, z = o.getZ() + CHARON_Z + 0.5;
        if (!sea.isLoaded(BlockPos.containing(x, y, z))) return;
        var c = new luckytail.katanacraft.entity.charon.CharonEntity(luckytail.katanacraft.registry.ModEntities.CHARON.get(), sea);
        c.moveTo(x, y, z, 0F, 0F);   // 入口（南）を向く
        c.setYBodyRot(0F);
        c.setYHeadRot(0F);
        c.setHome(BlockPos.containing(x, y, z));
        sea.addFreshEntity(c);
        s.charon = true;
        s.setDirty();
        Katanacraft.LOGGER.info("[KatanaCraft] Charon placed at {} {} {}", x, y, z);
    }

    /** 帰りの石棺の祠: 中央の葉の下、茎の根元の島（茎の南） */
    public static void ensureReturnShrine(ServerLevel sea) {
        State s = state(sea);
        if (s.shrine) return;
        MeikaiSeaLayout.Leaf c = MeikaiSeaLayout.LEAVES[MeikaiSeaLayout.CENTER];
        int x = (int) Math.round(c.cx()), z = (int) Math.round(c.cz() + c.stemR() * 2.6 + 18);
        sea.getChunk(x >> 4, z >> 4);
        MeikaiSeaLayout.Column col = new MeikaiSeaLayout.Column();
        MeikaiSeaLayout.compute(x + 0.5, z + 0.5, col);
        int floor = (int) Math.floor(col.ground + 0.5);
        if (floor < MeikaiSeaLayout.SEA_Y - 1) floor = MeikaiSeaLayout.SEA_Y - 1;   // 浅瀬なら水の上に台を
        SarcophagusBlock.placeShrine(sea, x, floor, z);
        s.shrine = true;
        s.setDirty();
        Katanacraft.LOGGER.info("[KatanaCraft] Return sarcophagus placed at {} {} {}", x, floor + 1, z);
    }

    public static State state(ServerLevel sl) {
        return sl.getDataStorage().computeIfAbsent(State::load, State::new, "katanacraft_meikai_sea");
    }

    /** 船着き場がまだなければ建てる（岩屋の中と桟橋のまわりをくり抜いてから置く） */
    public static void ensureDock(ServerLevel sea) {
        State s = state(sea);
        if (s.dock) return;
        Optional<StructureTemplate> ot = sea.getStructureManager().get(DOCK);
        CompoundTag nbt = readDockNbt(sea);
        if (ot.isEmpty() || nbt == null) {
            Katanacraft.LOGGER.warn("[KatanaCraft] charon_dock.nbt が見つかりません");
            s.dock = true;
            s.setDirty();
            return;
        }
        StructureTemplate tpl = ot.get();
        BlockPos o = dockOrigin();
        ListTag size = nbt.getList("size", 3);
        int sx = size.getInt(0), sy = size.getInt(1), sz = size.getInt(2);
        // 列ごとの、.nbt のブロックがある一番上と、ブロックのある所
        int[] colTop = new int[sx * sz];
        java.util.Arrays.fill(colTop, -1);
        java.util.BitSet filled = new java.util.BitSet(sx * sy * sz);
        ListTag blocks = nbt.getList("blocks", 10);
        for (int i = 0; i < blocks.size(); i++) {
            ListTag pos = blocks.getCompound(i).getList("pos", 3);
            int x = pos.getInt(0), y = pos.getInt(1), z = pos.getInt(2);
            filled.set((y * sz + z) * sx + x);
            colTop[z * sx + x] = Math.max(colTop[z * sx + x], y);
        }
        // 区画を先に作っておく
        for (int cx = o.getX() >> 4; cx <= (o.getX() + sx) >> 4; cx++) {
            for (int cz = o.getZ() >> 4; cz <= (o.getZ() + sz) >> 4; cz++) sea.getChunk(cx, cz);
        }
        // 岩屋の正面（入口のアーチ）の位置: 列 x ごとに、床より上の壁のいちばん前の z
        int[] facade = new int[sx];
        java.util.Arrays.fill(facade, -1);
        for (int i = 0; i < blocks.size(); i++) {
            ListTag pos = blocks.getCompound(i).getList("pos", 3);
            int x = pos.getInt(0), y = pos.getInt(1), z = pos.getInt(2);
            if (y >= LAND_Y + 2 && z <= DOCK_FRONT_Z) facade[x] = Math.max(facade[x], z);
        }
        // 壁のない列は、となりの列の正面にそろえる（岩に細い切れ目ができないように）
        for (int pass = 0; pass < 2; pass++) {
            for (int x = 0; x < sx; x++) {
                if (facade[x] >= 0) continue;
                int l = x > 0 ? facade[x - 1] : -1, r = x + 1 < sx ? facade[x + 1] : -1;
                facade[x] = Math.max(l, r);
            }
            for (int x = sx - 1; x >= 0; x--) {
                if (facade[x] < 0 && x + 1 < sx) facade[x] = facade[x + 1];
            }
        }
        // となりの列とならす（端の細い列で、島の岩に切れ目ができないように）
        int[] fs = facade.clone();
        for (int x = 0; x < sx; x++) {
            for (int d = -3; d <= 3; d++) {
                int xx = x + d;
                if (xx >= 0 && xx < sx) facade[x] = Math.max(facade[x], fs[xx]);
            }
        }
        // 岩屋の中の天井の高さ: まわり（半径6）の .nbt のいちばん高い所。屋根のない列にも島の岩が残らないように
        int[] roof = new int[sx * sz];
        for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
                int best = -1;
                for (int dz = -6; dz <= 6; dz++) {
                    for (int dx = -6; dx <= 6; dx++) {
                        int xx = x + dx, zz = z + dz;
                        if (xx < 0 || zz < 0 || xx >= sx || zz >= sz || dx * dx + dz * dz > 36) continue;
                        best = Math.max(best, colTop[zz * sx + xx]);
                    }
                }
                roof[z * sx + x] = best;
            }
        }
        // 岩屋の中の列: 入口から床の上を歩いて行ける所（壁で止まる）
        java.util.BitSet inside = new java.util.BitSet(sx * sz);
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        q.add(new int[]{DOCK_MOUTH_X, DOCK_FRONT_Z - 2});
        while (!q.isEmpty()) {
            int[] c = q.poll();
            int x = c[0], z = c[1];
            if (x < 0 || z < 0 || x >= sx || z > DOCK_FRONT_Z || inside.get(z * sx + x)) continue;
            boolean floor = false, wall = false;
            for (int y = LAND_Y - 4; y < LAND_Y; y++) floor |= filled.get((y * sz + z) * sx + x);
            for (int y = LAND_Y + 1; y <= LAND_Y + 2; y++) wall |= filled.get((y * sz + z) * sx + x);
            if (!floor || wall) continue;
            inside.set(z * sx + x);
            q.add(new int[]{x + 1, z});
            q.add(new int[]{x - 1, z});
            q.add(new int[]{x, z + 1});
            q.add(new int[]{x, z - 1});
        }
        BlockState water = Blocks.WATER.defaultBlockState(), rock = Blocks.DEEPSLATE.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
                boolean in = inside.get(z * sx + x);
                // 岩屋の中: 床から、そのすぐ上の天井（.nbt のブロック）まで空ける。天井がなければまわりの屋根の高さまで
                int ceil = -1;
                if (in) {
                    for (int y = LAND_Y + 1; y < sy; y++) {
                        if (filled.get((y * sz + z) * sx + x)) {
                            ceil = y - 1;
                            break;
                        }
                    }
                    if (ceil < 0) ceil = roof[z * sx + x];
                }
                for (int y = 0; y < sy + 40; y++) {
                    if (y < sy && filled.get((y * sz + z) * sx + x)) continue;
                    if (y >= sy && z <= facade[x]) break;
                    m.set(o.getX() + x, o.getY() + y, o.getZ() + z);
                    BlockState want;
                    boolean front = z > facade[x];                                       // 岩屋の正面より前（入口の前は空ける）
                    if (z < DOCK_FRONT_Z - 3 && y < LAND_Y - 1 && !(front && y > DOCK_WATER_Y)) want = rock; // 岩屋の床の下は岩
                    else if (y <= DOCK_WATER_Y) want = water;                            // 桟橋の下は海
                    else if (front || (in && y <= ceil)) want = air;                     // 入口の前・桟橋の上・岩屋の中
                    else continue;                                                       // ほかは地形のまま（島の岩が岩屋にぴったりかぶさる）
                    if (sea.getBlockState(m) != want) sea.setBlock(m, want, 2);
                }
            }
        }
        tpl.placeInWorld(sea, o, o, new StructurePlaceSettings(), sea.random, 2);
        s.dock = true;
        s.setDirty();
        ensureCharon(sea);
        Katanacraft.LOGGER.info("[KatanaCraft] Charon's dock placed at {}", o);
    }

    private static CompoundTag readDockNbt(ServerLevel sea) {
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(DOCK.getNamespace(), "structures/" + DOCK.getPath() + ".nbt");
        try {
            var res = sea.getServer().getResourceManager().getResource(file);
            if (res.isEmpty()) return null;
            try (InputStream in = res.get().open()) {
                return NbtIo.readCompressed(in);
            }
        } catch (Exception ex) {
            Katanacraft.LOGGER.warn("[KatanaCraft] charon_dock.nbt を読めません", ex);
            return null;
        }
    }

    /** 冥海にいるか（クライアントの見た目にも使う） */
    public static boolean isSea(Level level) {
        return level != null && level.dimension() == SEA;
    }
}
