package luckytail.katanacraft.registry;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.effect.KatanaEffect;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModEffects {
    public static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, Katanacraft.MODID);

    /** 体勢崩し: 行動不能（移動ほぼ不可・攻撃/ガード入力を受け付けない） */
    public static final RegistryObject<MobEffect> GUARD_BREAK = EFFECTS.register("guard_break",
            () -> new KatanaEffect(MobEffectCategory.HARMFUL, 0xC23B22)
                    .addAttributeModifier(Attributes.MOVEMENT_SPEED, "6f1d3c2a-8a51-4c6e-9d0e-2b7a51c4e901",
                            -0.95D, AttributeModifier.Operation.MULTIPLY_TOTAL));

    /** 無防備: 被ダメージ上昇（倍率はコンフィグ） */
    public static final RegistryObject<MobEffect> VULNERABLE = EFFECTS.register("vulnerable",
            () -> new KatanaEffect(MobEffectCategory.HARMFUL, 0x8E2DE2));

    /** 神格: 神格剤を打った状態。神刻断ちが撃てる。命を燃やす */
    public static final RegistryObject<MobEffect> DIVINITY = EFFECTS.register("divinity",
            luckytail.katanacraft.effect.DivinityEffect::new);

    /** 神格の反動: 動き・攻撃が鈍る */
    public static final RegistryObject<MobEffect> DIVINITY_BACKLASH = EFFECTS.register("divinity_backlash",
            () -> new KatanaEffect(MobEffectCategory.HARMFUL, 0x5B4A6B)
                    .addAttributeModifier(Attributes.MOVEMENT_SPEED, "3a0e5b9e-6f4b-4d6a-9b77-0e8c3c2f1a01",
                            -0.3D, AttributeModifier.Operation.MULTIPLY_TOTAL)
                    .addAttributeModifier(Attributes.ATTACK_DAMAGE, "3a0e5b9e-6f4b-4d6a-9b77-0e8c3c2f1a02",
                            -0.3D, AttributeModifier.Operation.MULTIPLY_TOTAL)
                    .addAttributeModifier(Attributes.ATTACK_SPEED, "3a0e5b9e-6f4b-4d6a-9b77-0e8c3c2f1a03",
                            -0.3D, AttributeModifier.Operation.MULTIPLY_TOTAL));

    /** 雷の反動: 紫電・迅雷降臨の後、最大体力が減る（牛乳では消えない） */
    public static final RegistryObject<MobEffect> JINRAI_BACKLASH = EFFECTS.register("jinrai_backlash",
            luckytail.katanacraft.effect.JinraiBacklashEffect::new);

    /** 魂蝕: 冥糸の死の刃の傷。最大体力が割合で減る（時間で戻る。牛乳では消えない） */
    public static final RegistryObject<MobEffect> SOUL_ROT = EFFECTS.register("soul_rot",
            luckytail.katanacraft.effect.SoulRotEffect::new);

    /** 冥毒: 防御を無視する魂のスリップダメージ（牛乳では消えない） */
    public static final RegistryObject<MobEffect> SOUL_POISON = EFFECTS.register("soul_poison",
            luckytail.katanacraft.effect.SoulPoisonEffect::new);
}
