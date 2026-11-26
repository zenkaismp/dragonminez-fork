package com.dragonminez.common.stats.techniques;

import com.dragonminez.common.init.entities.sagas.DBSagasEntity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Zenkai: o strike personalizado (criador de strikes). Aqui ficam o catalogo de golpes e de finalizacoes, a linha do
 * tempo do golpe e as contas de dano, recarga e preco. A tela, a previa e o servidor usam este mesmo arquivo, entao a
 * previa mostra o golpe que o servidor roda e o preco que ele cobra. O client so manda a receita
 * ({@code CreateCustomStrikeC2S}); o servidor refaz tudo daqui.
 */
public final class CustomStrikes {
	/** Prefixo do id: separa o golpe criado dos strikes do mestre (wolf_fang, meteor...) em qualquer lugar. */
	public static final String ID_PREFIX = "cstrike_";
	/** Entrada do techniques.json que vale para todo strike criado (piso da recarga, XP, custo de ki). */
	public static final String CONFIG_KEY = "custom";

	public static final int MIN_MOVES = 2;
	public static final int MAX_MOVES = 6;
	public static final float MIN_DAMAGE = 1.0f;
	public static final float MAX_DAMAGE = 2.0f;
	public static final float DAMAGE_STEP = 0.05f;
	public static final int MAX_NAME_LENGTH = 24;
	/** Piso padrao da recarga: a do Wolf Fang, a menor dos strikes do mestre. */
	public static final int DEFAULT_MIN_COOLDOWN_TICKS = 140;
	/** Quantos strikes criados cada jogador pode ter quando nenhum addon decide (o ZE decide pelo yml). */
	public static final int DEFAULT_MAX_PER_PLAYER = 3;
	/** Parte do dano que fica na finalizacao; o resto se divide entre os golpes pelo peso de cada um. */
	public static final double FINISHER_SHARE = 0.35;
	public static final int DEFAULT_PRIMARY_COLOR = 0xFFF3D6;
	public static final int DEFAULT_SECONDARY_COLOR = 0xFFB230;

	private static final int BASE_TP = 2000;
	private static final int TP_PER_FULL_DAMAGE = 4000;
	private static final int TP_PER_MOVE = 150;
	private static final int BASE_COOLDOWN_TICKS = 140;
	private static final int COOLDOWN_PER_FULL_DAMAGE = 160;
	private static final double COOLDOWN_PER_EXTRA_TICK = 1.5;

	/** Um golpe da sequencia. Os tempos sao em ticks, contados do inicio do golpe. */
	public enum Move {
		JAB("jab", "combat.one_handed_punch_left", 7, 3, 0.8f, 0.82, "base.hurt_right", DBSagasEntity.HURT_ANIM_RIGHT),
		PUNCH("punch", "combat.one_handed_punch_right", 8, 3, 1.0f, 0.82, "base.hurt_left", DBSagasEntity.HURT_ANIM_LEFT),
		UPPERCUT("uppercut", "combat.one_handed_uppercut_right", 9, 4, 1.2f, 0.75, "base.hurt_top", DBSagasEntity.HURT_ANIM_TOP),
		LOW_KICK("low_kick", "combat.lowkick_right", 8, 4, 0.9f, 0.3, "base.hurt_down", DBSagasEntity.HURT_ANIM_DOWN),
		GUT_KICK("gut_kick", "combat.gutkick_right", 8, 4, 1.1f, 0.55, "base.hurt_top2", DBSagasEntity.HURT_ANIM_TOP2),
		HEAVY_PUNCH("heavy_punch", "combat.black_flash", 10, 4, 1.4f, 0.8, "base.hurt_right", DBSagasEntity.HURT_ANIM_RIGHT);

		private final String id;
		private final String clip;
		private final int length;
		private final int hitTick;
		private final float weight;
		private final double impactHeight;
		private final String playerHurtAnim;
		private final String sagaHurtAnim;

		Move(String id, String clip, int length, int hitTick, float weight, double impactHeight, String playerHurtAnim, String sagaHurtAnim) {
			this.id = id;
			this.clip = clip;
			this.length = length;
			this.hitTick = hitTick;
			this.weight = weight;
			this.impactHeight = impactHeight;
			this.playerHurtAnim = playerHurtAnim;
			this.sagaHurtAnim = sagaHurtAnim;
		}

		public String id() { return id; }
		public String clip() { return clip; }
		public int length() { return length; }
		public int hitTick() { return hitTick; }
		public float weight() { return weight; }
		public double impactHeight() { return impactHeight; }
		public String playerHurtAnim() { return playerHurtAnim; }
		public String sagaHurtAnim() { return sagaHurtAnim; }
		public String translationKey() { return "gui.dragonminez.strike_creator.move." + id; }

		public static Move byId(String id) {
			if (id == null) return null;
			String key = id.trim().toLowerCase(Locale.ROOT);
			for (Move move : values()) if (move.id.equals(key)) return move;
			return null;
		}
	}

	/** A finalizacao: o ultimo golpe, que leva {@link #FINISHER_SHARE} do dano (vezes o fator dela). */
	public enum Finisher {
		KNOCK_AWAY("knock_away", "combat.black_flash", 14, 4, 1.0f, 1.0f, 0),
		LAUNCH("launch", "combat.one_handed_uppercut_right", 14, 4, 1.1f, 1.0f, 300),
		SLAM("slam", "combat.two_handed_slam", 14, 5, 1.0f, 1.0f, 300),
		KI_BLAST("ki_blast", "ki.kikohu_fire", 16, 6, 1.3f, 1.5f, 600);

		private final String id;
		private final String clip;
		private final int length;
		private final int hitTick;
		private final float damageFactor;
		private final float kiFactor;
		private final int tpCost;

		Finisher(String id, String clip, int length, int hitTick, float damageFactor, float kiFactor, int tpCost) {
			this.id = id;
			this.clip = clip;
			this.length = length;
			this.hitTick = hitTick;
			this.damageFactor = damageFactor;
			this.kiFactor = kiFactor;
			this.tpCost = tpCost;
		}

		public String id() { return id; }
		public String clip() { return clip; }
		public int length() { return length; }
		public int hitTick() { return hitTick; }
		public float damageFactor() { return damageFactor; }
		public float kiFactor() { return kiFactor; }
		public int tpCost() { return tpCost; }
		public String translationKey() { return "gui.dragonminez.strike_creator.finisher." + id; }

		public static Finisher byId(String id) {
			if (id == null) return null;
			String key = id.trim().toLowerCase(Locale.ROOT);
			for (Finisher finisher : values()) if (finisher.id.equals(key)) return finisher;
			return null;
		}
	}

	/** Em que tick (contado da trava no alvo) comeca cada golpe, quando a finalizacao bate e quando o golpe acaba. */
	public record Timeline(int[] moveStarts, int finisherStart, int finisherHit, int endTick) {
	}

	private CustomStrikes() {
	}

	public static boolean isCustomId(String techniqueId) {
		return techniqueId != null && techniqueId.startsWith(ID_PREFIX);
	}

	public static String makeId(String author, String name) {
		return ID_PREFIX + TechniqueData.generateId(author, name);
	}

	/** Le a sequencia salva ("jab,punch,uppercut"). Golpe desconhecido sai; passa de {@link #MAX_MOVES}, corta. */
	public static List<Move> parseMoves(String csv) {
		if (csv == null || csv.isEmpty()) return Collections.emptyList();
		List<Move> moves = new ArrayList<>();
		for (String part : csv.split(",")) {
			Move move = Move.byId(part);
			if (move != null) moves.add(move);
			if (moves.size() >= MAX_MOVES) break;
		}
		return moves;
	}

	public static String joinMoves(List<Move> moves) {
		StringBuilder out = new StringBuilder();
		for (Move move : moves) {
			if (out.length() > 0) out.append(',');
			out.append(move.id());
		}
		return out.toString();
	}

	/** Finalizacao salva; desconhecida vira a de empurrar. */
	public static Finisher parseFinisher(String id) {
		Finisher finisher = Finisher.byId(id);
		return finisher != null ? finisher : Finisher.KNOCK_AWAY;
	}

	public static Timeline timeline(List<Move> moves, Finisher finisher) {
		int[] starts = new int[moves.size()];
		int tick = 1;
		for (int i = 0; i < moves.size(); i++) {
			starts[i] = tick;
			tick += moves.get(i).length();
		}
		return new Timeline(starts, tick, tick + finisher.hitTick(), tick + finisher.length());
	}

	public static int durationTicks(List<Move> moves, Finisher finisher) {
		return timeline(moves, finisher).endTick();
	}

	/** O golpe mais curto possivel: a base da conta da recarga. */
	public static int shortestDurationTicks() {
		int shortestMove = Integer.MAX_VALUE;
		for (Move move : Move.values()) shortestMove = Math.min(shortestMove, move.length());
		int shortestFinisher = Integer.MAX_VALUE;
		for (Finisher finisher : Finisher.values()) shortestFinisher = Math.min(shortestFinisher, finisher.length());
		return 1 + shortestMove * MIN_MOVES + shortestFinisher;
	}

	/** Dano na faixa permitida (teto do servidor incluso, {@link CustomStrikeRules#maxDamage()}), no passo de 5%. */
	public static float clampDamage(float damage) {
		if (Float.isNaN(damage)) damage = MIN_DAMAGE;
		float max = Math.max(MIN_DAMAGE, Math.min(MAX_DAMAGE, CustomStrikeRules.maxDamage()));
		float stepped = Math.round(Math.max(MIN_DAMAGE, Math.min(max, damage)) / DAMAGE_STEP) * DAMAGE_STEP;
		if (stepped > max + 1.0e-4f) stepped = (float) Math.floor(max / DAMAGE_STEP + 1.0e-4) * DAMAGE_STEP;
		return Math.max(MIN_DAMAGE, stepped);
	}

	/**
	 * Recarga em ticks: sobe com o dano e com o tempo que o alvo fica preso. Nunca abaixo da do Wolf Fang nem do piso do
	 * servidor ({@link CustomStrikeRules#minCooldownTicks()}).
	 */
	public static int cooldownTicks(float damage, int durationTicks) {
		double extraDamage = Math.max(0.0, clampDamage(damage) - MIN_DAMAGE);
		double extraTicks = Math.max(0, durationTicks - shortestDurationTicks());
		long cooldown = Math.round(BASE_COOLDOWN_TICKS + COOLDOWN_PER_FULL_DAMAGE * extraDamage + COOLDOWN_PER_EXTRA_TICK * extraTicks);
		return (int) Math.max(Math.max(DEFAULT_MIN_COOLDOWN_TICKS, CustomStrikeRules.minCooldownTicks()), cooldown);
	}

	/** Preco base em TP, antes do multiplicador do servidor. */
	public static int tpCost(float damage, List<Move> moves, Finisher finisher) {
		double extraDamage = Math.max(0.0, clampDamage(damage) - MIN_DAMAGE);
		long cost = Math.round(BASE_TP + TP_PER_FULL_DAMAGE * extraDamage + TP_PER_MOVE * (double) moves.size() + finisher.tpCost());
		return (int) Math.max(0, cost);
	}

	/** Preco que o servidor cobra: o base vezes {@link CustomStrikeRules#tpMultiplier()} (o yml do ZE). */
	public static int finalTpCost(float damage, List<Move> moves, Finisher finisher) {
		long cost = Math.round(tpCost(damage, moves, finisher) * CustomStrikeRules.tpMultiplier());
		return (int) Math.max(0, Math.min(Integer.MAX_VALUE, cost));
	}

	/** Parte do dano total que o golpe {@code index} da sequencia causa. */
	public static double moveShare(List<Move> moves, int index) {
		float totalWeight = 0.0f;
		for (Move move : moves) totalWeight += move.weight();
		if (totalWeight <= 0.0f || index < 0 || index >= moves.size()) return 0.0;
		return (1.0 - FINISHER_SHARE) * moves.get(index).weight() / totalWeight;
	}

	public static double finisherShare(Finisher finisher) {
		return FINISHER_SHARE * finisher.damageFactor();
	}

	/** Nome que o jogador pode dar: letras, numeros, espaco e - _ ' ! ?, ate {@link #MAX_NAME_LENGTH} caracteres. */
	public static String sanitizeName(String raw) {
		if (raw == null) return "";
		StringBuilder out = new StringBuilder();
		boolean pendingSpace = false;
		for (int i = 0; i < raw.length() && out.length() < MAX_NAME_LENGTH; i++) {
			char c = raw.charAt(i);
			if (Character.isWhitespace(c)) {
				if (out.length() > 0) pendingSpace = true;
				continue;
			}
			if (!Character.isLetterOrDigit(c) && "-_'!?".indexOf(c) < 0) continue;
			if (pendingSpace) {
				out.append(' ');
				pendingSpace = false;
				if (out.length() >= MAX_NAME_LENGTH) break;
			}
			out.append(c);
		}
		return out.toString().trim();
	}

	/** Monta o strike pronto a partir da receita (sem cobrar nada): id, numeros, receita e o preco do servidor. */
	public static StrikeAttackData build(String author, String name, List<Move> moves, Finisher finisher,
	                                     float damage, int primaryColor, int secondaryColor) {
		StrikeAttackData data = new StrikeAttackData();
		String safeName = sanitizeName(name);
		if (safeName.isEmpty()) safeName = "Custom Strike";
		float safeDamage = clampDamage(damage);
		int duration = durationTicks(moves, finisher);
		data.setName(safeName);
		data.setAuthor(author);
		data.setId(makeId(author, safeName));
		data.setDamageMultiplier(safeDamage);
		data.setDurationTicks(duration);
		data.setCastTime(0);
		data.setCooldown(cooldownTicks(safeDamage, duration));
		data.setAnimationId("");
		data.setCustomMoves(joinMoves(moves));
		data.setCustomFinisher(finisher.id());
		data.setCustomColorPrimary(primaryColor & 0xFFFFFF);
		data.setCustomColorSecondary(secondaryColor & 0xFFFFFF);
		data.setTpCost(finalTpCost(safeDamage, moves, finisher));
		return data;
	}

	/** Quantos strikes criados o jogador ja tem. */
	public static int countOwned(Techniques techniques) {
		int count = 0;
		for (TechniqueData technique : techniques.getUnlockedTechniques().values()) {
			if (technique instanceof StrikeAttackData strike && strike.isCustomStrike()) count++;
		}
		return count;
	}
}
