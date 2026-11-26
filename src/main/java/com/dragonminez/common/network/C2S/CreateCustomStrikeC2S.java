package com.dragonminez.common.network.C2S;

import com.dragonminez.common.events.DMZEvent;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.CustomStrikeResultS2C;
import com.dragonminez.common.network.S2C.ProgressionSyncS2C;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import com.dragonminez.common.stats.StatsProvider;
import com.dragonminez.common.stats.techniques.CustomStrikeRules;
import com.dragonminez.common.stats.techniques.CustomStrikes;
import com.dragonminez.common.stats.techniques.StrikeAttackData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.network.CustomPayloadEvent;

import java.util.List;
import java.util.Locale;

/**
 * Zenkai: pedido do criador de strikes. O client manda so a receita (nome, golpes, finalizacao, dano e cores); o
 * servidor confere tudo, refaz as contas (CustomStrikes), deixa um addon decidir preco e limite
 * ({@link DMZEvent.CustomStrikeCreateEvent}), cobra o TP e entrega o strike. A resposta volta no
 * {@link CustomStrikeResultS2C}.
 */
public class CreateCustomStrikeC2S {
	private static final int MAX_FIELD_LENGTH = 128;

	private final String name;
	private final String moves;
	private final String finisher;
	private final float damage;
	private final int primaryColor;
	private final int secondaryColor;

	public CreateCustomStrikeC2S(String name, String moves, String finisher, float damage, int primaryColor, int secondaryColor) {
		this.name = name != null ? name : "";
		this.moves = moves != null ? moves : "";
		this.finisher = finisher != null ? finisher : "";
		this.damage = damage;
		this.primaryColor = primaryColor;
		this.secondaryColor = secondaryColor;
	}

	public CreateCustomStrikeC2S(FriendlyByteBuf buf) {
		this.name = buf.readUtf(MAX_FIELD_LENGTH);
		this.moves = buf.readUtf(MAX_FIELD_LENGTH);
		this.finisher = buf.readUtf(MAX_FIELD_LENGTH);
		this.damage = buf.readFloat();
		this.primaryColor = buf.readInt();
		this.secondaryColor = buf.readInt();
	}

	public void toBytes(FriendlyByteBuf buf) {
		buf.writeUtf(clip(this.name), MAX_FIELD_LENGTH);
		buf.writeUtf(clip(this.moves), MAX_FIELD_LENGTH);
		buf.writeUtf(clip(this.finisher), MAX_FIELD_LENGTH);
		buf.writeFloat(this.damage);
		buf.writeInt(this.primaryColor);
		buf.writeInt(this.secondaryColor);
	}

	private static String clip(String value) {
		return value.length() > MAX_FIELD_LENGTH ? value.substring(0, MAX_FIELD_LENGTH) : value;
	}

	public boolean handle(CustomPayloadEvent.Context context) {
		context.enqueueWork(() -> {
			ServerPlayer player = context.getSender();
			if (player == null) return;
			StatsData data = StatsProvider.get(StatsCapability.INSTANCE, player).orElse(null);
			if (data == null || !data.getStatus().isHasCreatedCharacter()) return;
			create(player, data);
		});
		context.setPacketHandled(true);
		return true;
	}

	private void create(ServerPlayer player, StatsData data) {
		// Pedido repetido antes do tempo minimo: ignora, sem resposta (barra spam do pacote).
		if (!CustomStrikeRules.tryRequest(player)) return;
		if (!CustomStrikeRules.enabled()) {
			deny(player, "The strike creator is disabled on this server.");
			return;
		}

		List<CustomStrikes.Move> parsedMoves = CustomStrikes.parseMoves(this.moves);
		int requested = this.moves.isEmpty() ? 0 : this.moves.split(",").length;
		if (parsedMoves.size() < CustomStrikes.MIN_MOVES || parsedMoves.size() != requested) {
			deny(player, "Pick between " + CustomStrikes.MIN_MOVES + " and " + CustomStrikes.MAX_MOVES + " moves.");
			return;
		}
		for (CustomStrikes.Move move : parsedMoves) {
			if (!CustomStrikeRules.isAllowed(move)) {
				deny(player, "The move \"" + move.id() + "\" is not allowed on this server.");
				return;
			}
		}
		CustomStrikes.Finisher parsedFinisher = CustomStrikes.Finisher.byId(this.finisher);
		if (parsedFinisher == null) {
			deny(player, "Pick a finisher.");
			return;
		}
		if (!CustomStrikeRules.isAllowed(parsedFinisher)) {
			deny(player, "The finisher \"" + parsedFinisher.id() + "\" is not allowed on this server.");
			return;
		}
		float maxDamage = CustomStrikeRules.maxDamage();
		if (Float.isNaN(this.damage) || this.damage < CustomStrikes.MIN_DAMAGE - 0.001f || this.damage > maxDamage + 0.001f) {
			deny(player, String.format(Locale.ROOT, "Damage must be between %d%% and %d%%.",
					Math.round(CustomStrikes.MIN_DAMAGE * 100), Math.round(maxDamage * 100)));
			return;
		}
		if (CustomStrikes.sanitizeName(this.name).isEmpty()) {
			deny(player, "Give your strike a name.");
			return;
		}

		StrikeAttackData strike = CustomStrikes.build(player.getGameProfile().getName(), this.name, parsedMoves, parsedFinisher,
				this.damage, this.primaryColor, this.secondaryColor);
		if (data.getTechniques().getUnlockedTechniques().containsKey(strike.getId())) {
			deny(player, "You already have a strike called \"" + strike.getName() + "\".");
			return;
		}

		int owned = CustomStrikes.countOwned(data.getTechniques());
		DMZEvent.CustomStrikeCreateEvent event = new DMZEvent.CustomStrikeCreateEvent(player, data, strike, owned,
				Math.round(strike.getTpCost()), CustomStrikeRules.maxFor(player));
		if (MinecraftForge.EVENT_BUS.post(event)) {
			String reason = event.getDenyMessage();
			deny(player, reason == null || reason.isBlank() ? "You can't create a custom strike right now." : reason);
			return;
		}
		if (owned >= Math.max(0, event.getMaxCustomStrikes())) {
			deny(player, "You already have " + owned + " custom strikes (limit " + Math.max(0, event.getMaxCustomStrikes())
					+ "). Delete one to create another.");
			return;
		}

		int tpCost = Math.max(0, event.getTpCost());
		if (data.getResources().getTrainingPoints() < tpCost) {
			deny(player, "Not enough TP: this strike costs " + tpCost + " TP.");
			return;
		}

		strike.setTpCost(tpCost);
		data.getTechniques().unlockTechnique(strike);
		if (!data.getTechniques().getUnlockedTechniques().containsKey(strike.getId())) {
			deny(player, "Your technique list is full. Delete a technique first.");
			return;
		}
		if (tpCost > 0) data.getResources().removeTrainingPoints(tpCost);
		MinecraftForge.EVENT_BUS.post(new DMZEvent.CustomStrikeCreatedEvent(player, data, strike, tpCost));

		NetworkHandler.sendToTrackingEntityAndSelf(new ProgressionSyncS2C(player), player);
		NetworkHandler.sendToPlayer(new CustomStrikeResultS2C(true, strike.getId(),
				"Strike \"" + strike.getName() + "\" created for " + tpCost + " TP."), player);
	}

	private static void deny(ServerPlayer player, String message) {
		NetworkHandler.sendToPlayer(new CustomStrikeResultS2C(false, "", message), player);
	}
}
