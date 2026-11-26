package com.dragonminez.common.network.S2C;

import com.dragonminez.common.stats.techniques.CustomStrikeRules;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.event.network.CustomPayloadEvent;

/**
 * Zenkai: as regras do criador de strikes deste servidor (ver {@link CustomStrikeRules}), para a tela mostrar o preco,
 * o teto de dano, a recarga, o limite e os golpes liberados que o servidor cobra.
 */
public class CustomStrikeRulesS2C {
	private static final int MAX_LIST_LENGTH = 256;

	private final boolean enabled;
	private final double tpMultiplier;
	private final float maxDamage;
	private final int minCooldownTicks;
	private final int maxPerPlayer;
	private final String allowedMoves;
	private final String allowedFinishers;

	public CustomStrikeRulesS2C(boolean enabled, double tpMultiplier, float maxDamage, int minCooldownTicks, int maxPerPlayer,
	                            String allowedMoves, String allowedFinishers) {
		this.enabled = enabled;
		this.tpMultiplier = tpMultiplier;
		this.maxDamage = maxDamage;
		this.minCooldownTicks = minCooldownTicks;
		this.maxPerPlayer = maxPerPlayer;
		this.allowedMoves = clip(allowedMoves);
		this.allowedFinishers = clip(allowedFinishers);
	}

	public CustomStrikeRulesS2C(FriendlyByteBuf buf) {
		this.enabled = buf.readBoolean();
		this.tpMultiplier = buf.readDouble();
		this.maxDamage = buf.readFloat();
		this.minCooldownTicks = buf.readVarInt();
		this.maxPerPlayer = buf.readVarInt();
		this.allowedMoves = buf.readUtf(MAX_LIST_LENGTH);
		this.allowedFinishers = buf.readUtf(MAX_LIST_LENGTH);
	}

	private static String clip(String value) {
		if (value == null) return "";
		return value.length() > MAX_LIST_LENGTH ? value.substring(0, MAX_LIST_LENGTH) : value;
	}

	public void encode(FriendlyByteBuf buf) {
		buf.writeBoolean(this.enabled);
		buf.writeDouble(this.tpMultiplier);
		buf.writeFloat(this.maxDamage);
		buf.writeVarInt(this.minCooldownTicks);
		buf.writeVarInt(this.maxPerPlayer);
		buf.writeUtf(this.allowedMoves, MAX_LIST_LENGTH);
		buf.writeUtf(this.allowedFinishers, MAX_LIST_LENGTH);
	}

	public void handle(CustomPayloadEvent.Context ctx) {
		ctx.enqueueWork(() -> CustomStrikeRules.applyFromServer(this.enabled, this.tpMultiplier, this.maxDamage,
				this.minCooldownTicks, this.maxPerPlayer, this.allowedMoves, this.allowedFinishers));
		ctx.setPacketHandled(true);
	}
}
