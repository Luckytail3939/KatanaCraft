package luckytail.katanacraft.entity.arachne;

import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.registry.ModEntities;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * アラクネの糸（2点を結ぶ一本の糸）。位置が一端、END がもう一端。
 *  ANCHOR: 宙の足場（アラクネが移り、子蜘蛛が降りてくる）
 *  SNARE : 行動阻害の糸。触れると足を取られる（大きく遅くなる）
 *  TRAP  : 設置型の糸。触れるとダメージと毒
 *  DROP  : 子蜘蛛が降りる細い糸（すぐ消える）
 * SNARE・TRAP は刀で斬れる（刀を振った先が糸にかかれば切れる）。
 */
public class ArachneStrand extends Entity {
    public static final int KIND_ANCHOR = 0, KIND_SNARE = 1, KIND_TRAP = 2, KIND_DROP = 3;

    private static final EntityDataAccessor<Vector3f> END = SynchedEntityData.defineId(ArachneStrand.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(ArachneStrand.class, EntityDataSerializers.INT);
    private static final DustParticleOptions SILK = new DustParticleOptions(new Vector3f(0.85F, 0.8F, 0.95F), 0.8F);

    private int life = 400;
    private final Map<Integer, Integer> touched = new HashMap<>();

    public ArachneStrand(EntityType<? extends ArachneStrand> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static ArachneStrand spawn(ServerLevel sl, @Nullable Entity owner, Vec3 a, Vec3 b, int kind, int life) {
        ArachneStrand s = new ArachneStrand(ModEntities.ARACHNE_STRAND.get(), sl);
        s.setPos(a.x, a.y, a.z);
        s.entityData.set(END, new Vector3f((float) b.x, (float) b.y, (float) b.z));
        s.entityData.set(KIND, kind);
        s.life = life;
        sl.addFreshEntity(s);
        return s;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(END, new Vector3f());
        entityData.define(KIND, KIND_ANCHOR);
    }

    public Vec3 end() {
        Vector3f v = entityData.get(END);
        return new Vec3(v.x(), v.y(), v.z());
    }

    public int kind() {
        return entityData.get(KIND);
    }

    @Override
    public boolean isNoGravity() {
        return true;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return new AABB(position(), end()).inflate(1.0);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 128 * 128;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (--life <= 0) {
            discard();
            return;
        }
        int k = kind();
        if (k == KIND_ANCHOR || k == KIND_DROP) return;
        ServerLevel sl = (ServerLevel) level();
        Vec3 a = position(), b = end();
        // 刀で斬る
        for (ServerPlayer p : sl.getEntitiesOfClass(ServerPlayer.class, new AABB(a, b).inflate(6))) {
            if (p.swinging && p.swingTime <= 1 && p.getMainHandItem().getItem() instanceof KatanaItem) {
                Vec3 reach = p.getEyePosition().add(p.getLookAngle().scale(1.8));
                if (segDist(reach, a, b) < 2.2 || segDist(p.position().add(0, 1, 0), a, b) < 1.4) {
                    cut(sl);
                    return;
                }
            }
        }
        // 触れた
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(a, b).inflate(1.2), x -> x.isAlive()
                && !(x instanceof ArachneEntity) && !(x instanceof Spider) && !(x instanceof Player pl && (pl.isCreative() || pl.isSpectator())))) {
            double dist = Math.min(segDist(e.position().add(0, 0.2, 0), a, b), segDist(e.position().add(0, e.getBbHeight() * 0.6, 0), a, b));
            if (dist > 0.45 + e.getBbWidth() * 0.5) continue;
            if (k == KIND_SNARE) {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 4, false, true));
                e.setDeltaMovement(e.getDeltaMovement().multiply(0.3, 0.5, 0.3));
                e.hurtMarked = true;
            } else if (k == KIND_TRAP) {
                int until = touched.getOrDefault(e.getId(), 0);
                if (until <= tickCount) {
                    touched.put(e.getId(), tickCount + 15);
                    e.invulnerableTime = 0;
                    e.hurt(damageSources().magic(), 5.0F);
                    e.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 1, false, true));
                    e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 2, false, true));
                    sl.sendParticles(SILK, e.getX(), e.getY(0.4), e.getZ(), 8, 0.3, 0.3, 0.3, 0);
                }
            }
        }
    }

    private void cut(ServerLevel sl) {
        Vec3 a = position(), b = end();
        for (int i = 0; i <= 8; i++) {
            Vec3 q = a.lerp(b, i / 8.0);
            sl.sendParticles(SILK, q.x, q.y, q.z, 2, 0.1, 0.1, 0.1, 0);
        }
        Vec3 m = a.lerp(b, 0.5);
        sl.playSound(null, m.x, m.y, m.z, SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 1.0F, 1.3F);
        discard();
    }

    static double segDist(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double l = ab.lengthSqr();
        double t = l < 1e-6 ? 0 : Math.max(0, Math.min(1, p.subtract(a).dot(ab) / l));
        return p.distanceTo(a.add(ab.scale(t)));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        life = tag.getInt("Life");
        entityData.set(KIND, tag.getInt("Kind"));
        entityData.set(END, new Vector3f(tag.getFloat("EX"), tag.getFloat("EY"), tag.getFloat("EZ")));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Life", life);
        tag.putInt("Kind", kind());
        Vec3 e = end();
        tag.putFloat("EX", (float) e.x);
        tag.putFloat("EY", (float) e.y);
        tag.putFloat("EZ", (float) e.z);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return new net.minecraft.network.protocol.game.ClientboundAddEntityPacket(this);
    }
}
