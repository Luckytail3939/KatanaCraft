package luckytail.katanacraft.forge;

import luckytail.katanacraft.item.BlueprintItem;
import luckytail.katanacraft.item.ForgeHammerItem;
import luckytail.katanacraft.item.ForgedPartItem;
import luckytail.katanacraft.item.IronSandItem;
import luckytail.katanacraft.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeHooks;

import javax.annotation.Nullable;

/**
 * 1つの鍛冶場（溶鉱炉の座標ごと）の状態。ForgeSavedData に保存され、毎tick ForgeEvents から動かされる。
 *
 * 火床の温度
 *  ・燃料が燃えている間、目標温度 = 600℃ + 風量 × 10（風量100で1600℃）。燃料が無いと常温へ。
 *  ・鞴を踏むと風量が上がり、毎tick少しずつ落ちる。風量が多いほど燃料の減りが速い。
 *
 * 作業の流れ（phase）
 *  NONE      設計図が選ばれていない
 *  PLACING   3×3のマスに材料を置く
 *  HEATING   材料がそろった → 鋼が火床の温度に向かって熱される
 *  HAMMERING 光る所を叩く（FORGE・FOLD）。鋼はだんだん冷え、冷えすぎると HEATING に戻る
 *  QUENCH    みずぶねで焼き入れ（ゲージ）。油なら完成、水なら爆発
 *  SMELTING  （玉鋼）炉の中で温度を保つ
 *  PAINTING  （土置き）筆で焼刃土を塗る。熱は要らない
 *  GRINDING  （荒研ぎ）砥石と紙やすりでこする。熱は要らない
 */
public class ForgeData {

    public enum Phase { NONE, PLACING, HEATING, HAMMERING, QUENCH, SMELTING, PAINTING, GRINDING }

    // スロット
    public static final int SLOT_FUEL = 0, SLOT_GRID = 1, SLOT_OUTPUT = 10, SLOT_BLUEPRINT = 11, SIZE = 12;

    // 火床
    public static final float AMBIENT = 20F;
    public static final float BASE_BURN_TEMP = 600F;
    public static final float TEMP_PER_AIR = 10F;
    public static final float MAX_AIR = 100F;
    public static final float AIR_DECAY = 0.5F;
    public static final float AIR_PER_PUMP = 15F;
    public static final int PUMP_COOLDOWN = 4;
    // 鋼
    public static final float WORK_HEAT_RATE = 0.02F;   // 熱される速さ（火床との差の割合/tick）
    public static final float WORK_COOL = 0.6F;         // 叩いている間に冷える量/tick
    public static final float WORK_COOL_PER_HIT = 8F;
    /** 冷えて炉に戻した時、最低これだけ熱し直す(tick)。境目で「叩く⇔熱す」が細かく往復しないように */
    public static final int REHEAT_MIN_TICKS = 40;
    /** 熱し直しの時は、作業できる温度よりこれだけ上まで熱してから戻る（炉がそこまで熱くなければ炉の温度まで） */
    public static final float REHEAT_MARGIN = 60F;
    public static final int QUENCH_OIL = 100;           // 焼き入れ1回で減る油(mB)
    /** 玉鋼の出来栄えのうち、砂鉄の純度が占める割合（残りは温度の保ち方） */
    public static final float SMELT_PURITY_WEIGHT = 0.6F;

    /** 叩きの評価 0=空振り 1=可 2=良 3=優 → 点数 */
    public static final float[] HIT_SCORE = {0F, 0.45F, 0.75F, 1F};
    public static final float[] QUENCH_SCORE = {0.2F, 0.55F, 0.8F, 1F};

    public final SimpleContainer inv = new SimpleContainer(SIZE);

    float temperature = AMBIENT;
    float air;
    float burnLeft;
    float burnTotal;
    int pumpCooldown;

    Phase phase = Phase.NONE;
    int blueprint = -1;
    float workHeat = AMBIENT;
    int hits;
    float hitScore;
    private int reheatTicks;
    // 製錬
    float smeltProgress;
    float smeltScore;
    float smeltWeight;
    // 折り返し
    boolean foldStarted;
    float carbon;
    float impurity;
    int folds;
    float foldHitScore;
    boolean shiden;
    boolean meishi;
    boolean kusari;
    /** 荒研ぎを始めたプレイヤー（途中でやめると経験値を消費する）。保存はしない */
    @Nullable
    private java.util.UUID grinder;
    /** 鍛冶台に収められた設計図（ビット）。基本の設計図は常に入っている */
    int library;

    @Nullable
    Direction dir;
    private int checkTimer;

    // ------------------------------------------------------------------ 参照

    @Nullable
    public ForgeStructure.Layout layout(BlockPos furnace) {
        return dir == null ? null : new ForgeStructure.Layout(furnace, dir);
    }

    @Nullable
    public Blueprints.Blueprint blueprint() {
        return Blueprints.get(blueprint);
    }

    public int libraryMask() {
        return library | Blueprints.basicMask();
    }

    public boolean knows(int index) {
        return (libraryMask() & (1 << index)) != 0;
    }

    /** 叩き始めた・溶かし始めた（材料を戻せない） */
    public boolean started() {
        return hits > 0 || smeltProgress > 0;
    }

    /** 作業中で材料を動かせない状態か */
    public boolean locked() {
        return started() || phase == Phase.HAMMERING || phase == Phase.QUENCH || phase == Phase.SMELTING;
    }

    /** 今の出来栄え 0〜1 */
    public float quality() {
        Blueprints.Blueprint bp = blueprint();
        if (bp != null && bp.smelt()) {
            float control = smeltWeight <= 0 ? 0F : smeltScore / smeltWeight;
            return SMELT_PURITY_WEIGHT * avgPurity(bp) / 100F + (1F - SMELT_PURITY_WEIGHT) * control;
        }
        return hits <= 0 ? 0F : hitScore / hits;
    }

    /** 製錬の進み具合 0〜1 */
    public float smeltFraction() {
        Blueprints.Blueprint bp = blueprint();
        return bp == null || bp.workTicks() <= 0 ? 0F : Math.min(1F, smeltProgress / bp.workTicks());
    }

    /** 折り返しの表示用: 炭素（0.01%）・不純物・回数。始まる前は材料からの見込み */
    public int foldCarbon(Blueprints.Blueprint bp) {
        return Math.round(foldStarted ? carbon : Smithing.averageCarbon(bp, inv, SLOT_GRID));
    }

    public int foldImpurity(Blueprints.Blueprint bp) {
        return Math.round(foldStarted ? impurity : Smithing.averageImpurity(bp, inv, SLOT_GRID));
    }

    /** 3×3 に置いた砂鉄の平均純度（砂鉄を使わない設計図は 0） */
    public int avgPurity(Blueprints.Blueprint bp) {
        int sum = 0, n = 0;
        for (int i = 0; i < 9; i++) {
            if (bp.cell(i).is(ModItems.IRON_SAND.get())) {
                ItemStack s = inv.getItem(SLOT_GRID + i);
                if (!s.isEmpty()) { sum += IronSandItem.getPurity(s); n++; }
            }
        }
        return n == 0 ? 0 : Math.round(sum / (float) n);
    }

    @Nullable
    public static MizubuneBlockEntity tank(Level level, @Nullable ForgeStructure.Layout l) {
        if (l == null) return null;
        return level.getBlockEntity(l.tank()) instanceof MizubuneBlockEntity m ? m : null;
    }

    public static boolean isFuel(ItemStack stack) {
        return ForgeHooks.getBurnTime(stack, RecipeType.SMELTING) > 0;
    }

    // ------------------------------------------------------------------ 毎tick

    void tick(ServerLevel level, BlockPos pos, BlockState state) {
        if (--checkTimer <= 0) {
            checkTimer = 10;
            ForgeStructure.Layout l = ForgeStructure.detect(level, pos);
            dir = l == null ? null : l.dir();
        }
        if (pumpCooldown > 0) pumpCooldown--;

        // 燃料
        if (burnLeft > 0) burnLeft -= 1F + air / MAX_AIR;
        if (burnLeft <= 0) {
            burnLeft = 0;
            ItemStack stack = inv.getItem(SLOT_FUEL);
            int burn = ForgeHooks.getBurnTime(stack, RecipeType.SMELTING);
            if (burn > 0) {
                burnLeft = burnTotal = burn;
                if (stack.hasCraftingRemainingItem() && stack.getCount() == 1) inv.setItem(SLOT_FUEL, stack.getCraftingRemainingItem());
                else inv.removeItem(SLOT_FUEL, 1);
            }
        }
        boolean burning = burnLeft > 0;

        // 風量と温度
        if (dir == null) air = 0;
        air = Math.max(0F, air - AIR_DECAY);
        float target = burning ? BASE_BURN_TEMP + air * TEMP_PER_AIR : AMBIENT;
        temperature = approach(temperature, target, target > temperature ? 0.015F : 0.008F);

        // 溶鉱炉の火の見た目（バニラ側が自分で燃えている時は触らない）
        if (state.hasProperty(AbstractFurnaceBlock.LIT) && state.getValue(AbstractFurnaceBlock.LIT) != burning) {
            if (burning || temperature < 100F) level.setBlock(pos, state.setValue(AbstractFurnaceBlock.LIT, burning), 3);
        }

        // 設計図を鍛冶台に収める
        ItemStack bpStack = inv.getItem(SLOT_BLUEPRINT);
        if (!bpStack.isEmpty()) {
            Blueprints.Blueprint bp = BlueprintItem.getBlueprint(bpStack);
            if (bp != null && !knows(Blueprints.indexOf(bp))) {
                library |= 1 << Blueprints.indexOf(bp);
                inv.removeItem(SLOT_BLUEPRINT, 1);
                level.playSound(null, pos, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 1F, 1F);
            }
        }

        tickWork(level, pos);
    }

    private void tickWork(ServerLevel level, BlockPos pos) {
        Blueprints.Blueprint bp = blueprint();
        if (bp == null) {
            phase = Phase.NONE;
            workHeat = AMBIENT;
            return;
        }
        boolean matches = bp.matches(inv, SLOT_GRID);
        switch (phase) {
            case NONE -> phase = Phase.PLACING;
            case PLACING -> {
                workHeat = AMBIENT;
                if (matches && dir != null) {
                    phase = switch (bp.kind()) {
                        case CLAY -> Phase.PAINTING;
                        case GRIND -> Phase.GRINDING;
                        default -> Phase.HEATING;
                    };
                }
            }
            case PAINTING, GRINDING -> {
                if (!matches) { // 刀身を抜いた → 研ぎの途中なら中止扱い
                    if (phase == Phase.GRINDING) chargeGrinder(level);
                    phase = Phase.PLACING;
                }
            }
            case HEATING -> {
                if (!matches && !started()) { phase = Phase.PLACING; break; }
                workHeat = approach(workHeat, temperature, WORK_HEAT_RATE);
                if (reheatTicks > 0) { reheatTicks--; break; }
                // 初回は作業できる温度ちょうどで、熱し直しは少し余裕を持たせてから戻る
                float need = bp.forgeMin();
                if (started()) need = Math.max(bp.forgeMin(), Math.min(bp.forgeMin() + REHEAT_MARGIN, temperature - 10F));
                if (workHeat >= need && dir != null) {
                    if (bp.smelt()) phase = Phase.SMELTING;
                    else if (bp.kind() == Blueprints.Kind.FORGE && bp.quench() && hits >= bp.hits()) phase = Phase.QUENCH; // 焼き入れ（冷えて熱し直した後も）
                    else phase = Phase.HAMMERING;
                }
            }
            case HAMMERING -> {
                workHeat = Math.max(AMBIENT, workHeat - WORK_COOL);
                if (workHeat < bp.forgeMin()) { // 冷えた → 炉に戻して熱し直す
                    phase = Phase.HEATING;
                    reheatTicks = REHEAT_MIN_TICKS;
                }
            }
            case QUENCH -> {
                // 炉から出しているので冷えていく。冷えすぎたら焼き入れできないので熱し直し
                workHeat = Math.max(AMBIENT, workHeat - WORK_COOL * 0.5F);
                if (workHeat < Smithing.quenchMin(bp)) {
                    phase = Phase.HEATING;
                    reheatTicks = REHEAT_MIN_TICKS;
                }
            }
            case SMELTING -> {
                // 炉の中にあるので、鋼の温度は炉の温度について行く
                workHeat = approach(workHeat, temperature, WORK_HEAT_RATE);
                if (workHeat < bp.forgeMin()) {
                    phase = Phase.HEATING;
                    reheatTicks = REHEAT_MIN_TICKS;
                    break;
                }
                if (smeltProgress < bp.workTicks()) {
                    // 理想の温度帯: 速く・満点 / 低め: 遅く・少し減点 / 高すぎ: 速いが大きく減点
                    float rate, score;
                    if (workHeat < bp.idealMin()) { rate = 0.5F; score = 0.6F; }
                    else if (workHeat <= bp.idealMax()) { rate = 1F; score = 1F; }
                    else { rate = 1F; score = 0.4F; }
                    smeltProgress = Math.min(bp.workTicks(), smeltProgress + rate);
                    smeltScore += score * rate;
                    smeltWeight += rate;
                    if (level.getGameTime() % 10 == 0) {
                        level.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 1, 0.2, 0, 0.2, 0);
                    }
                }
                if (smeltProgress >= bp.workTicks()) finishSmelt(level, pos, bp);
            }
        }
    }

    private static float approach(float value, float target, float rate) {
        float diff = target - value;
        float step = diff * rate;
        if (Math.abs(step) < 0.3F) step = Math.copySign(Math.min(0.3F, Math.abs(diff)), diff);
        step = Math.max(-15F, Math.min(15F, step));
        return value + step;
    }

    // ------------------------------------------------------------------ 完成品を出す

    /** 完成品の枠に入れられるか */
    private boolean canOutput(ItemStack result) {
        ItemStack out = inv.getItem(SLOT_OUTPUT);
        return out.isEmpty() || (ItemStack.isSameItemSameTags(out, result) && out.getCount() + result.getCount() <= out.getMaxStackSize());
    }

    /** 材料を消費し、完成品を枠に入れ、作業を初期化 */
    private void output(Blueprints.Blueprint bp, ItemStack result) {
        bp.consume(inv, SLOT_GRID);
        ItemStack out = inv.getItem(SLOT_OUTPUT);
        if (out.isEmpty()) inv.setItem(SLOT_OUTPUT, result);
        else { out.grow(result.getCount()); inv.setChanged(); }
        cancel();
    }

    private void outputFull(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("message.katanacraft.forge.output_full").withStyle(ChatFormatting.GOLD), true);
    }

    /** 製錬の完成。完成品の枠が空くまで待つ */
    private void finishSmelt(ServerLevel level, BlockPos pos, Blueprints.Blueprint bp) {
        ItemStack result = bp.resultStack();
        Smithing.tamahagane(result, bp, avgPurity(bp), quality(), level.random);
        if (!canOutput(result)) return;
        output(bp, result);
        level.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.4F, 0.6F);
        level.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 1F, 0.8F);
        level.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 8, 0.25, 0.05, 0.25, 0);
    }

    // ------------------------------------------------------------------ 操作（ForgeMenu.handleAction から）

    public void pump(Level level, BlockPos furnace) {
        if (dir == null || pumpCooldown > 0) return;
        air = Math.min(MAX_AIR, air + AIR_PER_PUMP);
        pumpCooldown = PUMP_COOLDOWN;
        BlockPos bellows = furnace.relative(dir.getOpposite());
        level.playSound(null, bellows, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.25F, 0.6F + level.random.nextFloat() * 0.2F);
        level.playSound(null, bellows, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.6F, 0.7F);
        if (level instanceof ServerLevel sl && burnLeft > 0) {
            sl.sendParticles(ParticleTypes.FLAME, furnace.getX() + 0.5, furnace.getY() + 1.02, furnace.getZ() + 0.5, 6, 0.2, 0.02, 0.2, 0.02);
        }
    }

    public void select(int index, Level level, BlockPos furnace) {
        ForgeStructure.Layout l = layout(furnace);
        if (locked() || l == null || !l.hasWorkbench(level) || Blueprints.get(index) == null || !knows(index)) return;
        if (blueprint != index) {
            blueprint = index;
            cancel();
        }
    }

    /** 荒研ぎを始めた（最初にこすった時に画面から届く） */
    public void startGrind(ServerPlayer player) {
        if (phase == Phase.GRINDING && grinder == null) grinder = player.getUUID();
    }

    /** 中止ボタン。荒研ぎの途中なら経験値を消費する */
    public void abort(ServerPlayer player) {
        if (phase == Phase.GRINDING && player.getUUID().equals(grinder)) Smithing.chargeAbort(player);
        grinder = null;
        cancel();
    }

    /** 画面を閉じた。荒研ぎの途中なら経験値を消費する（研ぎの様子は画面と一緒に消える） */
    public void onClose(ServerPlayer player) {
        if (phase == Phase.GRINDING && player.getUUID().equals(grinder)) {
            Smithing.chargeAbort(player);
            grinder = null;
        }
    }

    private void chargeGrinder(ServerLevel level) {
        if (grinder != null && level.getPlayerByUUID(grinder) instanceof ServerPlayer sp) Smithing.chargeAbort(sp);
        grinder = null;
    }

    public void cancel() {
        hits = 0;
        hitScore = 0;
        smeltProgress = 0;
        smeltScore = 0;
        smeltWeight = 0;
        foldStarted = false;
        carbon = 0;
        impurity = 0;
        folds = 0;
        foldHitScore = 0;
        shiden = false;
        meishi = false;
        kusari = false;
        reheatTicks = 0;
        workHeat = AMBIENT;
        phase = blueprint() == null ? Phase.NONE : Phase.PLACING;
    }

    public void hit(int grade, ServerPlayer player, BlockPos furnace) {
        Blueprints.Blueprint bp = blueprint();
        if (phase != Phase.HAMMERING || bp == null) return;
        grade = Math.max(0, Math.min(3, grade));

        // 折り返しの始まり: 材料の炭素・不純物を読む
        if (bp.fold() && !foldStarted) {
            if (folds >= Smithing.MAX_FOLDS) return;
            foldStarted = true;
            carbon = Smithing.averageCarbon(bp, inv, SLOT_GRID);
            impurity = Smithing.averageImpurity(bp, inv, SLOT_GRID);
            shiden = Smithing.anyShiden(bp, inv, SLOT_GRID);
            meishi = Smithing.anyMeishi(bp, inv, SLOT_GRID);
            kusari = Smithing.anyKusari(bp, inv, SLOT_GRID);
        }
        if (bp.fold() && folds >= Smithing.MAX_FOLDS) return;

        // 叩いた瞬間の鋼の温度で点数が変わる（理想の温度帯なら満点）
        float score = HIT_SCORE[grade] * Smithing.hitHeatFactor(bp, workHeat);
        hitScore += score;
        hits++;

        Level level = player.level();
        ForgeStructure.Layout l = layout(furnace);
        BlockPos anvil = l != null ? l.anvil() : furnace;

        if (bp.fold()) {
            foldHitScore += score;
            if (hits % Smithing.HITS_PER_FOLD == 0) fold(bp, level, anvil);
        }
        workHeat -= WORK_COOL_PER_HIT;

        if (grade == 0) {
            level.playSound(null, anvil, SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.BLOCKS, 0.6F, 0.8F);
        } else {
            level.playSound(null, anvil, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.35F + grade * 0.1F, 0.9F + grade * 0.15F + level.random.nextFloat() * 0.1F);
            if (level instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.LAVA, anvil.getX() + 0.5, anvil.getY() + 1.05, anvil.getZ() + 0.5, grade, 0.15, 0.02, 0.15, 0);
            }
        }
        // 手に持った槌が少し傷む
        ItemStack held = player.getMainHandItem();
        if (held.getItem() instanceof ForgeHammerItem && grade > 0) {
            held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        }

        if (bp.kind() == Blueprints.Kind.FORGE && hits >= bp.hits()) {
            if (bp.quench()) {
                phase = Phase.QUENCH;
            } else { // 甲伏せ・素延べ: 叩き終わったら完成
                ItemStack result = bp.resultStack();
                Smithing.forged(result, bp, inv, SLOT_GRID, quality());
                if (!canOutput(result)) { outputFull(player); hits--; hitScore -= score; return; }
                output(bp, result);
                level.playSound(null, anvil, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.5F, 1.2F);
            }
        }
    }

    /** 1回折り返す: 脱炭・不純物の変化 */
    private void fold(Blueprints.Blueprint bp, Level level, BlockPos anvil) {
        float h = foldHitScore / Smithing.HITS_PER_FOLD;
        foldHitScore = 0;
        folds++;
        carbon -= Smithing.DECARB_PER_FOLD;
        if (workHeat > bp.idealMax() + Smithing.OVERHEAT_MARGIN) {
            carbon -= Smithing.DECARB_OVERHEAT; // 過熱: 火花となって炭素が燃える
            if (level instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.FIREWORK, anvil.getX() + 0.5, anvil.getY() + 1.1, anvil.getZ() + 0.5, 10, 0.2, 0.1, 0.2, 0.08);
            }
        }
        if (workHeat < bp.idealMin()) {
            impurity += 4F * (1F - h) + 1F; // 鍛接不良: 不純物が噛み込む
        } else {
            impurity *= 0.85F - 0.15F * h;  // よく叩くほど不純物が抜ける
        }
        carbon = Math.max(0F, carbon);
        impurity = Math.max(0F, Math.min(100F, impurity));
        level.playSound(null, anvil, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.3F, 1.5F);
    }

    /** 折り返しを終えて皮鉄・心鉄にする */
    public void finishFold(ServerPlayer player, BlockPos furnace) {
        Blueprints.Blueprint bp = blueprint();
        if (bp == null || !bp.fold() || folds < 1 || hits % Smithing.HITS_PER_FOLD != 0) return;
        if (phase != Phase.HAMMERING && phase != Phase.HEATING) return;
        ItemStack result = bp.resultStack();
        Smithing.folded(result, bp, carbon, impurity, folds, quality(), shiden, meishi, kusari,
                Smithing.find(inv, SLOT_GRID, ModItems.BROKEN_KATANA.get()));
        if (!canOutput(result)) { outputFull(player); return; }
        output(bp, result);
        player.level().playSound(null, furnace, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.5F, 1.1F);
    }

    /** 土置きの完了（clay・edge は 0〜100%、even は均一さ 0〜100） */
    public void finishClay(int clay, int edge, int even, ServerPlayer player, BlockPos furnace) {
        Blueprints.Blueprint bp = blueprint();
        if (bp == null || phase != Phase.PAINTING) return;
        ItemStack blade = Smithing.find(inv, SLOT_GRID, ModItems.BLADE_HIZUKURI.get());
        ItemStack result = bp.resultStack();
        Smithing.clay(result, blade, clay, edge, even);
        if (!canOutput(result)) { outputFull(player); return; }
        output(bp, result);
        player.level().playSound(null, furnace, SoundEvents.MUD_PLACE, SoundSource.BLOCKS, 1F, 1F);
    }

    /** 荒研ぎの完了（polish・over は 0〜100） */
    public void finishGrind(int polish, int over, ServerPlayer player, BlockPos furnace) {
        Blueprints.Blueprint bp = blueprint();
        if (bp == null || phase != Phase.GRINDING) return;
        ItemStack blade = Smithing.find(inv, SLOT_GRID, ModItems.BLADE_YAKIIRE.get());
        ItemStack result = bp.resultStack();
        Smithing.aratogi(result, blade, polish, over);
        if (!canOutput(result)) { outputFull(player); return; }
        grinder = null;
        output(bp, result);
        player.level().playSound(null, furnace, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 1F, 1.2F);
    }

    public void quench(int grade, ServerPlayer player, BlockPos furnace) {
        Blueprints.Blueprint bp = blueprint();
        if (phase != Phase.QUENCH || bp == null) return;
        Level level = player.level();
        ForgeStructure.Layout l = layout(furnace);
        MizubuneBlockEntity tank = tank(level, l);
        if (l == null || tank == null || tank.getFluid() == MizubuneBlockEntity.Fluid.NONE) {
            player.displayClientMessage(Component.translatable("message.katanacraft.forge.no_tank").withStyle(ChatFormatting.GOLD), true);
            return;
        }
        BlockPos tankPos = l.tank();

        // 水に熱い鋼を入れると爆発する。鋼は失われる
        if (tank.getFluid() == MizubuneBlockEntity.Fluid.WATER) {
            bp.consume(inv, SLOT_GRID);
            cancel();
            level.explode(null, tankPos.getX() + 0.5, tankPos.getY() + 0.8, tankPos.getZ() + 0.5, 2.0F, Level.ExplosionInteraction.NONE);
            player.displayClientMessage(Component.translatable("message.katanacraft.forge.water_explosion").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (tank.getAmount() < QUENCH_OIL) {
            player.displayClientMessage(Component.translatable("message.katanacraft.forge.no_oil").withStyle(ChatFormatting.GOLD), true);
            return;
        }

        grade = Math.max(0, Math.min(3, grade));
        ItemStack result = bp.resultStack();
        if (bp == Blueprints.YAKIIRE) {
            Smithing.yakiire(result, bp, Smithing.find(inv, SLOT_GRID, ModItems.BLADE_TSUCHIOKI.get()), grade, workHeat, level.random);
        } else {
            // 焼き入れの瞬間に鋼が冷めているほど減点
            float q = (0.7F * quality() + 0.3F * QUENCH_SCORE[grade]) * Smithing.quenchHeatFactor(bp, workHeat);
            ForgedPartItem.setQuality(result, Math.round(q * 100F));
        }
        if (!canOutput(result)) { outputFull(player); return; }
        tank.drain(MizubuneBlockEntity.Fluid.OIL, QUENCH_OIL);
        output(bp, result);

        level.playSound(null, tankPos, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 1F, 0.8F);
        level.playSound(null, tankPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.7F, 1.2F);
        if (level instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, tankPos.getX() + 0.5, tankPos.getY() + 0.8, tankPos.getZ() + 0.5, 12, 0.25, 0.1, 0.25, 0.02);
            sl.sendParticles(ParticleTypes.FLAME, tankPos.getX() + 0.5, tankPos.getY() + 0.7, tankPos.getZ() + 0.5, 6, 0.2, 0.05, 0.2, 0.01);
        }
    }

    // ------------------------------------------------------------------ 保存

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("Temperature", temperature);
        tag.putFloat("Air", air);
        tag.putFloat("BurnLeft", burnLeft);
        tag.putFloat("BurnTotal", burnTotal);
        tag.putString("Phase", phase.name());
        Blueprints.Blueprint bp = blueprint();
        if (bp != null) tag.putString("Blueprint", bp.id());
        tag.putFloat("WorkHeat", workHeat);
        tag.putInt("Hits", hits);
        tag.putFloat("HitScore", hitScore);
        tag.putFloat("SmeltProgress", smeltProgress);
        tag.putFloat("SmeltScore", smeltScore);
        tag.putFloat("SmeltWeight", smeltWeight);
        tag.putBoolean("FoldStarted", foldStarted);
        tag.putFloat("Carbon", carbon);
        tag.putFloat("Impurity", impurity);
        tag.putInt("Folds", folds);
        tag.putFloat("FoldHitScore", foldHitScore);
        tag.putBoolean("Shiden", shiden);
        tag.putBoolean("Meishi", meishi);
        tag.putBoolean("Kusari", kusari);
        ListTag known = new ListTag();
        for (int i = 0; i < Blueprints.ALL.size(); i++) {
            if ((library & (1 << i)) != 0) known.add(StringTag.valueOf(Blueprints.ALL.get(i).id()));
        }
        tag.put("Library", known);
        ListTag items = new ListTag();
        for (int i = 0; i < SIZE; i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            CompoundTag it = s.save(new CompoundTag());
            it.putByte("Slot", (byte) i);
            items.add(it);
        }
        tag.put("Items", items);
        return tag;
    }

    public static ForgeData load(CompoundTag tag) {
        ForgeData d = new ForgeData();
        d.temperature = tag.getFloat("Temperature");
        d.air = tag.getFloat("Air");
        d.burnLeft = tag.getFloat("BurnLeft");
        d.burnTotal = tag.getFloat("BurnTotal");
        try { d.phase = Phase.valueOf(tag.getString("Phase")); } catch (IllegalArgumentException e) { d.phase = Phase.NONE; }
        Blueprints.Blueprint bp = Blueprints.byId(tag.getString("Blueprint"));
        d.blueprint = bp == null ? -1 : Blueprints.indexOf(bp);
        d.workHeat = tag.getFloat("WorkHeat");
        d.hits = tag.getInt("Hits");
        d.hitScore = tag.getFloat("HitScore");
        d.smeltProgress = tag.getFloat("SmeltProgress");
        d.smeltScore = tag.getFloat("SmeltScore");
        d.smeltWeight = tag.getFloat("SmeltWeight");
        d.foldStarted = tag.getBoolean("FoldStarted");
        d.carbon = tag.getFloat("Carbon");
        d.impurity = tag.getFloat("Impurity");
        d.folds = tag.getInt("Folds");
        d.foldHitScore = tag.getFloat("FoldHitScore");
        d.shiden = tag.getBoolean("Shiden");
        d.meishi = tag.getBoolean("Meishi");
        d.kusari = tag.getBoolean("Kusari");
        for (Tag t : tag.getList("Library", Tag.TAG_STRING)) {
            Blueprints.Blueprint b = Blueprints.byId(t.getAsString());
            if (b != null) d.library |= 1 << Blueprints.indexOf(b);
        }
        for (Tag t : tag.getList("Items", Tag.TAG_COMPOUND)) {
            CompoundTag it = (CompoundTag) t;
            int slot = it.getByte("Slot");
            if (slot >= 0 && slot < SIZE) d.inv.setItem(slot, ItemStack.of(it));
        }
        return d;
    }

    /** 溶鉱炉が壊された時に落とすもの（中身＋鍛冶台に収めた設計図） */
    public SimpleContainer dropsOnBreak() {
        SimpleContainer drops = new SimpleContainer(SIZE + Blueprints.ALL.size());
        for (int i = 0; i < SIZE; i++) drops.setItem(i, inv.getItem(i).copy());
        for (int i = 0; i < Blueprints.ALL.size(); i++) {
            if ((library & (1 << i)) != 0) drops.setItem(SIZE + i, BlueprintItem.create(Blueprints.ALL.get(i)));
        }
        return drops;
    }
}
