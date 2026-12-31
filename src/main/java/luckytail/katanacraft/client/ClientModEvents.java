package luckytail.katanacraft.client;

import luckytail.katanacraft.Katanacraft;
import luckytail.katanacraft.item.KatanaItem;
import luckytail.katanacraft.client.screen.ForgeScreen;
import luckytail.katanacraft.client.screen.TogiScreen;
import luckytail.katanacraft.registry.ModEntities;
import luckytail.katanacraft.registry.ModMenus;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;

/** クライアント専用の登録処理（MODバス） */
@Mod.EventBusSubscriber(modid = Katanacraft.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientModEvents {
    private ClientModEvents() {}

    /** 「Mods」画面の「設定」ボタンで、KatanaCraft の設定画面を開く（Katanacraft のコンストラクタから、クライアントの時だけ呼ぶ） */
    public static void registerConfigScreen(net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext context) {
        context.registerExtensionPoint(net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory(
                        (mc, parent) -> new luckytail.katanacraft.client.screen.KatanaConfigScreen(parent)));
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            // 鍛冶の画面
            MenuScreens.register(ModMenus.FORGE.get(), ForgeScreen::new);
            MenuScreens.register(ModMenus.TOGI.get(), TogiScreen::new);
            MenuScreens.register(ModMenus.WAZA.get(), luckytail.katanacraft.client.screen.WazaScreen::new);

            // 抜刀中は "katanacraft:drawn" = 1 → models/item/<刀>.json の overrides で抜刀モデルに切り替わる
            ResourceLocation drawn = ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "drawn");
            for (Item item : ForgeRegistries.ITEMS.getValues()) {
                if (item instanceof KatanaItem) {
                    ItemProperties.register(item, drawn,
                            (stack, level, entity, seed) -> entity != null && ClientDrawState.isDrawn(entity) ? 1F : 0F);
                    // 神格の技「冥糸・禍津大蜘蛛」: 刀身が黒く怪しく光る（3段階のモデル）
                    ItemProperties.register(item, ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "magatsu"),
                            (stack, level, entity, seed) -> luckytail.katanacraft.client.magatsu.MagatsuClient.bladeDark(entity));
                    // 奥義「冥糸・黄泉還り」: 大太刀（0.5）・赤黒く光る大太刀（0.8）。自分の一人称では、刀身の長い版（0.6・1）
                    ItemProperties.register(item, ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "odachi"),
                            (stack, level, entity, seed) -> luckytail.katanacraft.client.meishi.YomigaeriClient.odachiModel(entity));
                    // 鎖蛇の固有技: 鞭に変形している間のモデル（KusariRenderer）
                    if (item instanceof luckytail.katanacraft.item.KusarihebiItem)
                        ItemProperties.register(item, ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "kusari"),
                                (stack, level, entity, seed) -> luckytail.katanacraft.client.kusari.KusariClient.model(entity));
                }
            }
        });
    }

    /** 一人称ビューモデルのアニメーションを、リソースの再読み込み（F3+T）で読み直す */
    @SubscribeEvent
    public static void onRegisterReloadListeners(net.minecraftforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) rm -> {
            luckytail.katanacraft.client.fp.FpPlayer.invalidate();
            luckytail.katanacraft.client.shinkoku.RiftWorlds.invalidate();
            luckytail.katanacraft.client.magatsu.MagatsuLost.invalidate();
        });
    }

    /** 腰に差す用の3Dモデルを読み込ませる（アイテムとしては直接参照されないため） */
    @SubscribeEvent
    public static void onRegisterAdditionalModels(ModelEvent.RegisterAdditional event) {
        for (Item item : ForgeRegistries.ITEMS.getValues()) {
            if (item instanceof KatanaItem katana) {
                event.register(katana.getHipModelLocation());
                event.register(katana.getDrawnModelLocation());  // 一人称ビューモデル
                event.register(katana.getSheathModelLocation());
            }
        }
        // 奥義「冥糸・黄泉還り」の大太刀（一人称ビューモデル用）
        event.register(ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "item/meishi_odachi_fp_3d"));
        event.register(ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "item/meishi_odachi_crimson_fp_3d"));
        // 鎖蛇の変形（柄・刃9枚・掛け金・鎖の輪）
        luckytail.katanacraft.client.kusari.KusariRenderer.registerModels(event::register);
    }

    /** プレイヤーの描画に「帯刀」レイヤーを追加（通常体型・細身体型の両方） */
    @SubscribeEvent
    public static void onRegisterLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            PlayerRenderer renderer = event.getSkin(skin);
            if (renderer != null) renderer.addLayer(new KatanaHipLayer(renderer));
            if (renderer != null) renderer.addLayer(new HeadTrack(renderer));
        }
    }

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(ClientKeys.GUARD);
        event.register(ClientKeys.TECH_WHEEL);
    }

    /** 鎖蛇: 耐久値のバーの上に、毒の残りのゲージ */
    @SubscribeEvent
    public static void onRegisterItemDecorations(net.minecraftforge.client.event.RegisterItemDecorationsEvent event) {
        event.register(luckytail.katanacraft.registry.ModItems.KUSARIHEBI.get(), new luckytail.katanacraft.client.kusari.KusariVenomBar());
    }

    @SubscribeEvent
    public static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
        // 経験値バーの位置に体幹ゲージ（刀を持っている時は経験値バーを非表示にする: ClientForgeEvents）
        event.registerAbove(VanillaGuiOverlay.EXPERIENCE_BAR.id(), "posture", KatanaHud.POSTURE);
        // 画面中央下部のルーン
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "runes", KatanaHud.RUNES);
        // ホットバーの右に奥義のゲージ（奥義を装備した紫電を持っている時）
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "ult_gauge", luckytail.katanacraft.client.ult.UltHud.GAUGE);
        // 画面の左端に、水蛟ノ匣の残り（水の球）
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "mizuchi_gauge", luckytail.katanacraft.client.mizuchi.MizuchiClient.GAUGE);
        event.registerAboveAll("technique_wheel", luckytail.katanacraft.client.ult.TechniqueRadialScreen.OVERLAY);
        event.registerBelowAll("jinrai_tint", luckytail.katanacraft.client.jinrai.JinraiClient.TINT);
        event.registerBelowAll("chikurai_edge", luckytail.katanacraft.client.chikurai.ChikuraiClient.EDGE);
        event.registerBelowAll("hydra_tornado_edge", luckytail.katanacraft.client.hydra.HydraClientFx.TORNADO_EDGE);
        event.registerBelowAll("meikai_fog", luckytail.katanacraft.client.meikai.MeikaiSky.FOG_OVERLAY);
        // 石棺から第二層へのムービーの黒い帯と暗転（いちばん上に）
        event.registerAboveAll("meikai_cinema", luckytail.katanacraft.client.meikai.sea.MeikaiCinema.OVERLAY);
    }

    /** 地上の空の描き方（止まった時の中では雨や雪も止まる。それ以外はバニラのまま） */
    @SubscribeEvent
    public static void onDimensionEffects(net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent event) {
        event.register(net.minecraft.world.level.dimension.BuiltinDimensionTypes.OVERWORLD_EFFECTS,
                new luckytail.katanacraft.client.ult.FrozenWeather());
        // 冥界第一層の空（大穴の上の月・ふつうの雲なし）
        event.register(luckytail.katanacraft.client.meikai.MeikaiSky.EFFECTS_ID, new luckytail.katanacraft.client.meikai.MeikaiSky.Effects());
        // 冥界第二層（冥海）: 空のない、霧の海
        event.register(luckytail.katanacraft.client.meikai.sea.MeikaiSeaSky.EFFECTS_ID, new luckytail.katanacraft.client.meikai.sea.MeikaiSeaSky.Effects());
    }

    /** 奥義の演出用の粒子 */
    @SubscribeEvent
    public static void onRegisterParticles(net.minecraftforge.client.event.RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(luckytail.katanacraft.registry.ModParticles.GLOW.get(), luckytail.katanacraft.client.particle.FxParticles.GlowProvider::new);
        event.registerSpriteSet(luckytail.katanacraft.registry.ModParticles.MIST.get(), luckytail.katanacraft.client.particle.FxParticles.MistProvider::new);
        event.registerSpriteSet(luckytail.katanacraft.registry.ModParticles.ASH.get(), luckytail.katanacraft.client.particle.FxParticles.AshProvider::new);
        event.registerSpriteSet(luckytail.katanacraft.registry.ModParticles.STEAM.get(), luckytail.katanacraft.client.mizuchi.SteamParticle.Provider::new);
        event.registerSpriteSet(luckytail.katanacraft.registry.ModParticles.FALLS_MIST.get(), luckytail.katanacraft.client.meikai.FallsMist.Provider::new);
        event.registerSpriteSet(luckytail.katanacraft.registry.ModParticles.VENOM_DROP.get(), luckytail.katanacraft.client.hydra.VenomDrop.Provider::new);
    }

    /** 止まった時の白黒シェーダー */
    @SubscribeEvent
    public static void onRegisterShaders(net.minecraftforge.client.event.RegisterShadersEvent event) throws java.io.IOException {
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "domain_gray"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX),
                s -> luckytail.katanacraft.client.ult.UltRenderer.GRAY_SHADER = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "shinkoku_warp"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX),
                s -> luckytail.katanacraft.client.shinkoku.ShinkokuClient.WARP_SHADER = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "magatsu_warp"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX),
                s -> luckytail.katanacraft.client.magatsu.MagatsuClient.WARP_SHADER = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "magatsu_lost"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX),
                s -> luckytail.katanacraft.client.magatsu.MagatsuLost.SHADER = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "magatsu_glass"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY),
                s -> luckytail.katanacraft.client.magatsu.MagatsuLost.GLASS = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "magatsu_void"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX),
                s -> luckytail.katanacraft.client.magatsu.MagatsuVoid.SHADER = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "shinkoku_portal"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR),
                s -> luckytail.katanacraft.client.shinkoku.RiftWorlds.PORTAL_SHADER = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "depth_copy"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX),
                s -> luckytail.katanacraft.client.DepthCopy.SHADER = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "gate_disp"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_TEX),
                s -> luckytail.katanacraft.client.shinkoku.ShinkokuClient.GATE_DISP_SHADER = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "ult_marble"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX),
                s -> luckytail.katanacraft.client.ult.UltMarble.SHADER = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "jinrai_view"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX),
                s -> luckytail.katanacraft.client.jinrai.JinraiClient.VIEW_SHADER = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "mizuchi_fluid"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY),
                s -> luckytail.katanacraft.client.mizuchi.MizuchiClient.FLUID = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "watatsumi_water"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY),
                s -> luckytail.katanacraft.client.mizuchi.WatatsumiClient.WATER = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "watatsumi_rift"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY),
                s -> luckytail.katanacraft.client.mizuchi.WatatsumiClient.RIFT = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "watatsumi_warp"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX),
                s -> luckytail.katanacraft.client.mizuchi.WatatsumiClient.WARP = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "watatsumi_sky"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX),
                s -> luckytail.katanacraft.client.mizuchi.WatatsumiClient.SKY = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "watatsumi_impact"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX),
                s -> luckytail.katanacraft.client.mizuchi.WatatsumiClient.IMPACT = s);
        event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "watatsumi_flash"),
                        com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX),
                s -> luckytail.katanacraft.client.mizuchi.WatatsumiClient.FLASH = s);
        luckytail.katanacraft.client.ult.VfxBridge.clearCache();
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.SLASH_WAVE.get(), SlashWaveRenderer::new);
        event.registerEntityRenderer(ModEntities.SPIRIT_SPIDERLING.get(), luckytail.katanacraft.client.spirit.SpiritSpiderlingRenderer::new);
        event.registerEntityRenderer(ModEntities.HYDRA.get(), luckytail.katanacraft.client.hydra.HydraRenderer::new);
        event.registerEntityRenderer(ModEntities.HYDRA_VENOM.get(), luckytail.katanacraft.client.hydra.HydraVenomRenderer::new);
        event.registerEntityRenderer(ModEntities.HYDRA_GEYSER.get(), luckytail.katanacraft.client.hydra.HydraGeyserRenderer::new);
        event.registerEntityRenderer(ModEntities.HYDRA_WAVE.get(), luckytail.katanacraft.client.hydra.HydraWaveRenderer::new);
        event.registerEntityRenderer(ModEntities.HYDRA_TORNADO.get(), luckytail.katanacraft.client.hydra.HydraTornadoRenderer::new);
        event.registerEntityRenderer(ModEntities.HYDRA_MORTAR.get(), luckytail.katanacraft.client.hydra.HydraMortarRenderer::new);
        // カロン（冥界第二層）
        event.registerEntityRenderer(ModEntities.CHARON.get(), luckytail.katanacraft.client.charon.CharonRenderer::new);
        event.registerEntityRenderer(ModEntities.CHARON_SKULL.get(), luckytail.katanacraft.client.charon.CharonPartsRenderers.Skull::new);
        event.registerEntityRenderer(ModEntities.CHARON_SPIKE.get(), luckytail.katanacraft.client.charon.CharonPartsRenderers.Spike::new);
        event.registerEntityRenderer(ModEntities.CHARON_TURRET.get(), luckytail.katanacraft.client.charon.CharonPartsRenderers.Turret::new);
        event.registerEntityRenderer(ModEntities.CHARON_PRISON.get(), luckytail.katanacraft.client.charon.CharonPartsRenderers.Prison::new);
        event.registerEntityRenderer(ModEntities.CHARON_PALM.get(), luckytail.katanacraft.client.charon.CharonPartsRenderers.Palm::new);
        event.registerEntityRenderer(ModEntities.CHARON_GIANT_BONE.get(), luckytail.katanacraft.client.charon.CharonPartsRenderers.GiantBone::new);
        event.registerEntityRenderer(ModEntities.CHARON_BONE_SEG.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        event.registerEntityRenderer(ModEntities.CHARON_OAR.get(), luckytail.katanacraft.client.charon.CharonPartsRenderers.Oar::new);
        event.registerEntityRenderer(ModEntities.KAGINAWA_HOOK.get(), luckytail.katanacraft.client.hraesvelgr.KaginawaHookRenderer::new);
        event.registerEntityRenderer(ModEntities.HRAESVELGR.get(), luckytail.katanacraft.client.hraesvelgr.HraesvelgrRenderer::new);
        event.registerEntityRenderer(ModEntities.ARACHNE.get(), luckytail.katanacraft.client.arachne.ArachneRenderer::new);
        event.registerEntityRenderer(ModEntities.ARACHNE_STRAND.get(), luckytail.katanacraft.client.arachne.ArachneStrandRenderer::new);
        event.registerEntityRenderer(ModEntities.ARACHNE_VENOM.get(), luckytail.katanacraft.client.arachne.ArachneVenomRenderer::new);
        event.registerEntityRenderer(ModEntities.SPIRIT_WEB.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        event.registerEntityRenderer(ModEntities.RAIJU.get(), luckytail.katanacraft.client.raiju.RaijuRenderer::new);
        event.registerEntityRenderer(ModEntities.STINGRAY.get(), luckytail.katanacraft.client.stingray.StingrayRenderer::new);
        event.registerEntityRenderer(ModEntities.RAIJU_BOLT.get(), luckytail.katanacraft.client.raiju.RaijuBoltRenderer::new);
        event.registerEntityRenderer(ModEntities.RAIJU_SHARD.get(), luckytail.katanacraft.client.raiju.RaijuShardRenderer::new);
        event.registerEntityRenderer(ModEntities.RAIJU_PHANTOM.get(), luckytail.katanacraft.client.raiju.RaijuPhantomRenderer::new);
        event.registerEntityRenderer(ModEntities.RAIJU_ARMOR_PIECE.get(), luckytail.katanacraft.client.raiju.RaijuArmorPieceRenderer::new);
    }
}
