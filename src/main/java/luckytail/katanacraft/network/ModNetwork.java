package luckytail.katanacraft.network;

import luckytail.katanacraft.Katanacraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ModNetwork {
    private ModNetwork() {}

    private static final String VERSION = "4";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(Katanacraft.MODID, "main"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        int id = 0;
        CHANNEL.messageBuilder(C2SInputPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SInputPacket::encode).decoder(C2SInputPacket::new)
                .consumerMainThread(C2SInputPacket::handle).add();
        CHANNEL.messageBuilder(C2SGuardPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SGuardPacket::encode).decoder(C2SGuardPacket::new)
                .consumerMainThread(C2SGuardPacket::handle).add();
        CHANNEL.messageBuilder(S2CCombatStatePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CCombatStatePacket::encode).decoder(S2CCombatStatePacket::new)
                .consumerMainThread(S2CCombatStatePacket::handle).add();
        CHANNEL.messageBuilder(S2CActionPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CActionPacket::encode).decoder(S2CActionPacket::new)
                .consumerMainThread(S2CActionPacket::handle).add();
        CHANNEL.messageBuilder(C2SForgeActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SForgeActionPacket::encode).decoder(C2SForgeActionPacket::new)
                .consumerMainThread(C2SForgeActionPacket::handle).add();
        CHANNEL.messageBuilder(C2SUltimatePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SUltimatePacket::encode).decoder(C2SUltimatePacket::new)
                .consumerMainThread(C2SUltimatePacket::handle).add();
        CHANNEL.messageBuilder(S2CUltimatePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CUltimatePacket::encode).decoder(S2CUltimatePacket::new)
                .consumerMainThread(S2CUltimatePacket::handle).add();
        CHANNEL.messageBuilder(S2CFreezePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CFreezePacket::encode).decoder(S2CFreezePacket::new)
                .consumerMainThread(S2CFreezePacket::handle).add();
        CHANNEL.messageBuilder(S2CJinraiPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CJinraiPacket::encode).decoder(S2CJinraiPacket::new)
                .consumerMainThread(S2CJinraiPacket::handle).add();
        CHANNEL.messageBuilder(S2CRaieiPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CRaieiPacket::encode).decoder(S2CRaieiPacket::new)
                .consumerMainThread(S2CRaieiPacket::handle).add();
        CHANNEL.messageBuilder(S2CGokuPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CGokuPacket::encode).decoder(S2CGokuPacket::new)
                .consumerMainThread(S2CGokuPacket::handle).add();
        CHANNEL.messageBuilder(S2CChikuraiPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CChikuraiPacket::encode).decoder(S2CChikuraiPacket::new)
                .consumerMainThread(S2CChikuraiPacket::handle).add();
        CHANNEL.messageBuilder(S2CShinkokuPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CShinkokuPacket::encode).decoder(S2CShinkokuPacket::new)
                .consumerMainThread(S2CShinkokuPacket::handle).add();
        CHANNEL.messageBuilder(S2CMagatsuPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CMagatsuPacket::encode).decoder(S2CMagatsuPacket::new)
                .consumerMainThread(S2CMagatsuPacket::handle).add();
        CHANNEL.messageBuilder(S2CJorogumoPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CJorogumoPacket::encode).decoder(S2CJorogumoPacket::new)
                .consumerMainThread(S2CJorogumoPacket::handle).add();
        CHANNEL.messageBuilder(S2CArachneWarnPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CArachneWarnPacket::encode).decoder(S2CArachneWarnPacket::new)
                .consumerMainThread(S2CArachneWarnPacket::handle).add();
        CHANNEL.messageBuilder(S2CMeishiPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CMeishiPacket::encode).decoder(S2CMeishiPacket::new)
                .consumerMainThread(S2CMeishiPacket::handle).add();
        CHANNEL.messageBuilder(C2SJinraiDashPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SJinraiDashPacket::encode).decoder(C2SJinraiDashPacket::new)
                .consumerMainThread(C2SJinraiDashPacket::handle).add();
        CHANNEL.messageBuilder(S2COugiCooldownPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2COugiCooldownPacket::encode).decoder(S2COugiCooldownPacket::new)
                .consumerMainThread(S2COugiCooldownPacket::handle).add();
        CHANNEL.messageBuilder(S2CCoffinPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CCoffinPacket::encode).decoder(S2CCoffinPacket::new)
                .consumerMainThread(S2CCoffinPacket::handle).add();
        CHANNEL.messageBuilder(S2CMizuchiPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CMizuchiPacket::encode).decoder(S2CMizuchiPacket::new)
                .consumerMainThread(S2CMizuchiPacket::handle).add();
        CHANNEL.messageBuilder(S2CMizuchiFangPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CMizuchiFangPacket::encode).decoder(S2CMizuchiFangPacket::new)
                .consumerMainThread(S2CMizuchiFangPacket::handle).add();
        CHANNEL.messageBuilder(S2CMizuchiBreathPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CMizuchiBreathPacket::encode).decoder(S2CMizuchiBreathPacket::new)
                .consumerMainThread(S2CMizuchiBreathPacket::handle).add();
        CHANNEL.messageBuilder(S2CWatatsumiPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CWatatsumiPacket::encode).decoder(S2CWatatsumiPacket::new)
                .consumerMainThread(S2CWatatsumiPacket::handle).add();
        CHANNEL.messageBuilder(S2CMizuchiRainPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CMizuchiRainPacket::encode).decoder(S2CMizuchiRainPacket::new)
                .consumerMainThread(S2CMizuchiRainPacket::handle).add();
        CHANNEL.messageBuilder(S2CMizuchiCradlePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CMizuchiCradlePacket::encode).decoder(S2CMizuchiCradlePacket::new)
                .consumerMainThread(S2CMizuchiCradlePacket::handle).add();
        CHANNEL.messageBuilder(S2CTamaguiPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CTamaguiPacket::encode).decoder(S2CTamaguiPacket::new)
                .consumerMainThread(S2CTamaguiPacket::handle).add();
    }
}
