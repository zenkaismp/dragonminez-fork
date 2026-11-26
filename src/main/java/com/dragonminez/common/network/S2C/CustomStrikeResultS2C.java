package com.dragonminez.common.network.S2C;

import com.dragonminez.client.gui.character.StrikeCreatorClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.fml.DistExecutor;

/** Zenkai: resposta do servidor ao criador de strikes (criado ou o motivo da recusa). */
public class CustomStrikeResultS2C {
	private static final int MAX_MESSAGE_LENGTH = 256;

	private final boolean success;
	private final String techniqueId;
	private final String message;

	public CustomStrikeResultS2C(boolean success, String techniqueId, String message) {
		this.success = success;
		this.techniqueId = techniqueId != null ? techniqueId : "";
		String text = message != null ? message : "";
		this.message = text.length() > MAX_MESSAGE_LENGTH ? text.substring(0, MAX_MESSAGE_LENGTH) : text;
	}

	public CustomStrikeResultS2C(FriendlyByteBuf buf) {
		this.success = buf.readBoolean();
		this.techniqueId = buf.readUtf(MAX_MESSAGE_LENGTH);
		this.message = buf.readUtf(MAX_MESSAGE_LENGTH);
	}

	public void encode(FriendlyByteBuf buf) {
		buf.writeBoolean(this.success);
		buf.writeUtf(this.techniqueId, MAX_MESSAGE_LENGTH);
		buf.writeUtf(this.message, MAX_MESSAGE_LENGTH);
	}

	public void handle(CustomPayloadEvent.Context ctx) {
		ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
				() -> () -> StrikeCreatorClient.onResult(this.success, this.techniqueId, this.message)));
		ctx.setPacketHandled(true);
	}
}
