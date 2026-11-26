package com.dragonminez.common.network.C2S;

import com.dragonminez.common.stats.techniques.CustomStrikeRules;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.network.CustomPayloadEvent;

/** Zenkai: a tela do criador de strikes abriu e pede as regras de agora (o limite do VIP pode ter mudado). */
public class RequestCustomStrikeRulesC2S {
	public RequestCustomStrikeRulesC2S() {
	}

	public RequestCustomStrikeRulesC2S(FriendlyByteBuf buf) {
	}

	public void toBytes(FriendlyByteBuf buf) {
	}

	public void handle(CustomPayloadEvent.Context context) {
		context.enqueueWork(() -> {
			ServerPlayer player = context.getSender();
			if (player != null) CustomStrikeRules.requestSync(player);
		});
		context.setPacketHandled(true);
	}
}
