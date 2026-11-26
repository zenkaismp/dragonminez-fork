package com.dragonminez.client.gui.character;

import com.dragonminez.Reference;
import com.dragonminez.common.stats.techniques.CustomStrikeRules;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Zenkai: o lado do client do criador de strikes que nao e tela (resposta do servidor e limpeza ao sair). */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = Reference.MOD_ID, value = Dist.CLIENT)
public final class StrikeCreatorClient {
	private StrikeCreatorClient() {
	}

	/** Resposta do servidor ao pedido de criacao. Com a tela aberta, ela mostra; sem tela, vai para o chat. */
	public static void onResult(boolean success, String techniqueId, String message) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen instanceof StrikeDetailsScreen screen) {
			screen.onServerResult(success, message);
			return;
		}
		if (mc.player != null && message != null && !message.isEmpty()) {
			mc.player.displayClientMessage(Component.literal(message).withStyle(success ? ChatFormatting.GREEN : ChatFormatting.RED), false);
		}
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		CustomStrikeRules.resetClient();
	}
}
