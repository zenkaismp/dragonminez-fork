package com.dragonminez.client.gui.character;

import com.dragonminez.client.util.ColorUtils;
import com.dragonminez.common.network.C2S.CreateCustomStrikeC2S;
import com.dragonminez.common.stats.StatsData;
import com.dragonminez.common.stats.techniques.CustomStrikeRules;
import com.dragonminez.common.stats.techniques.CustomStrikes;
import com.dragonminez.common.stats.techniques.StrikeAttackData;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Zenkai: o strike que o jogador esta montando no criador. Os numeros (duracao, recarga, ki e preco) saem de
 * {@link CustomStrikes} com as regras do servidor ({@link CustomStrikeRules}), as mesmas contas que o servidor refaz.
 */
@OnlyIn(Dist.CLIENT)
@Getter
public class StrikeDraft {
	public enum ColorTarget { PRIMARY, SECONDARY }

	private static final CustomStrikes.Move[] DEFAULT_MOVES = {
			CustomStrikes.Move.JAB, CustomStrikes.Move.PUNCH, CustomStrikes.Move.UPPERCUT};
	private static final CustomStrikes.Move[] FILL_ORDER = {
			CustomStrikes.Move.PUNCH, CustomStrikes.Move.JAB, CustomStrikes.Move.GUT_KICK,
			CustomStrikes.Move.LOW_KICK, CustomStrikes.Move.UPPERCUT, CustomStrikes.Move.HEAVY_PUNCH};

	@Setter
	private String name;
	private final List<CustomStrikes.Move> moves = new ArrayList<>();
	private CustomStrikes.Finisher finisher = CustomStrikes.Finisher.KNOCK_AWAY;
	private float damage = CustomStrikes.MIN_DAMAGE;
	private int colorPrimary = CustomStrikes.DEFAULT_PRIMARY_COLOR;
	private int colorSecondary = CustomStrikes.DEFAULT_SECONDARY_COLOR;
	/** Sobe quando a sequencia ou a finalizacao muda (a previa recomeca do inicio). */
	private int sequenceRevision;

	private int durationTicks;
	private int cooldownTicks;
	private int tpCost;
	private float kiCost;

	public static StrikeDraft create() {
		StrikeDraft draft = new StrikeDraft();
		draft.name = Component.translatable("gui.dragonminez.strike_creator.default_name").getString();
		Collections.addAll(draft.moves, DEFAULT_MOVES);
		draft.applyAuraDefaults();
		draft.fitRules();
		draft.recompute();
		return draft;
	}

	/** A cor da borda do impacto puxa a aura do jogador; o miolo fica claro. */
	private void applyAuraDefaults() {
		StatsData stats = TechniqueDraft.localStats();
		if (stats == null) return;
		String auraColor = stats.getCharacter().getAuraColor();
		if (auraColor == null || auraColor.isEmpty()) return;
		colorSecondary = ColorUtils.hexToInt(auraColor) & 0xFFFFFF;
	}

	/** Ajusta o rascunho as regras do servidor (golpe proibido, teto de dano). */
	public void fitRules() {
		for (int i = 0; i < moves.size(); i++) {
			if (!CustomStrikeRules.isAllowed(moves.get(i))) moves.set(i, firstAllowedMove(moves.get(i)));
		}
		if (!CustomStrikeRules.isAllowed(finisher)) finisher = nextFinisher(finisher, 1);
		damage = CustomStrikes.clampDamage(damage);
	}

	public int moveCount() {
		return moves.size();
	}

	public CustomStrikes.Move getMove(int index) {
		return index >= 0 && index < moves.size() ? moves.get(index) : null;
	}

	public void changeMoveCount(int direction) {
		int target = Math.max(CustomStrikes.MIN_MOVES, Math.min(CustomStrikes.MAX_MOVES, moves.size() + direction));
		if (target == moves.size()) return;
		while (moves.size() < target) moves.add(firstAllowedMove(FILL_ORDER[moves.size() % FILL_ORDER.length]));
		while (moves.size() > target) moves.remove(moves.size() - 1);
		sequenceRevision++;
		recompute();
	}

	public void cycleMove(int index, int direction) {
		if (index < 0 || index >= moves.size()) return;
		CustomStrikes.Move[] values = CustomStrikes.Move.values();
		int current = moves.get(index).ordinal();
		for (int step = 1; step <= values.length; step++) {
			CustomStrikes.Move candidate = values[Math.floorMod(current + direction * step, values.length)];
			if (CustomStrikeRules.isAllowed(candidate)) {
				if (candidate == moves.get(index)) return;
				moves.set(index, candidate);
				sequenceRevision++;
				recompute();
				return;
			}
		}
	}

	public void cycleFinisher(int direction) {
		CustomStrikes.Finisher next = nextFinisher(finisher, direction);
		if (next == finisher) return;
		finisher = next;
		sequenceRevision++;
		recompute();
	}

	public void adjustDamage(boolean increase, boolean coarse) {
		float step = coarse ? 0.25f : CustomStrikes.DAMAGE_STEP;
		damage = CustomStrikes.clampDamage(damage + (increase ? step : -step));
		recompute();
	}

	public int damagePercent() {
		return Math.round(damage * 100.0f);
	}

	public int maxDamagePercent() {
		return Math.round(CustomStrikes.clampDamage(CustomStrikes.MAX_DAMAGE) * 100.0f);
	}

	private static CustomStrikes.Move firstAllowedMove(CustomStrikes.Move preferred) {
		if (CustomStrikeRules.isAllowed(preferred)) return preferred;
		for (CustomStrikes.Move move : CustomStrikes.Move.values()) if (CustomStrikeRules.isAllowed(move)) return move;
		return preferred;
	}

	private static CustomStrikes.Finisher nextFinisher(CustomStrikes.Finisher from, int direction) {
		CustomStrikes.Finisher[] values = CustomStrikes.Finisher.values();
		int dir = direction >= 0 ? 1 : -1;
		for (int step = 1; step <= values.length; step++) {
			CustomStrikes.Finisher candidate = values[Math.floorMod(from.ordinal() + dir * step, values.length)];
			if (CustomStrikeRules.isAllowed(candidate)) return candidate;
		}
		return from;
	}

	public int getColor(ColorTarget target) {
		return target == ColorTarget.PRIMARY ? colorPrimary : colorSecondary;
	}

	public void setColor(ColorTarget target, int color) {
		if (target == ColorTarget.PRIMARY) colorPrimary = color & 0xFFFFFF;
		else colorSecondary = color & 0xFFFFFF;
	}

	public void recompute() {
		StrikeAttackData strike = buildStrike();
		durationTicks = strike.getDurationTicks();
		cooldownTicks = strike.getActualCooldown();
		tpCost = Math.max(0, Math.round(strike.getTpCost()));
		StatsData stats = TechniqueDraft.localStats();
		kiCost = stats == null ? 0.0f : (float) strike.getCalculatedCost(stats);
	}

	public StrikeAttackData buildStrike() {
		return CustomStrikes.build(authorName(), name, moves, finisher, damage, colorPrimary, colorSecondary);
	}

	private static String authorName() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null ? mc.player.getGameProfile().getName() : "";
	}

	/** Nome que o servidor vai gravar (limpo, ou o padrao quando fica vazio). */
	public String resolveName() {
		return buildStrike().getName();
	}

	public boolean hasValidName() {
		return !CustomStrikes.sanitizeName(name).isEmpty();
	}

	public boolean isDuplicateName() {
		StatsData stats = TechniqueDraft.localStats();
		return stats != null && stats.getTechniques().getUnlockedTechniques().containsKey(buildStrike().getId());
	}

	public int ownedCustomStrikes() {
		StatsData stats = TechniqueDraft.localStats();
		return stats == null ? 0 : CustomStrikes.countOwned(stats.getTechniques());
	}

	public boolean atLimit() {
		return ownedCustomStrikes() >= CustomStrikeRules.personalLimit();
	}

	public double availableTrainingPoints() {
		StatsData stats = TechniqueDraft.localStats();
		return stats == null ? 0.0 : stats.getResources().getTrainingPoints();
	}

	public boolean canAfford() {
		return availableTrainingPoints() >= tpCost;
	}

	public CreateCustomStrikeC2S toPacket() {
		return new CreateCustomStrikeC2S(CustomStrikes.sanitizeName(name), CustomStrikes.joinMoves(moves), finisher.id(),
				damage, colorPrimary, colorSecondary);
	}
}
