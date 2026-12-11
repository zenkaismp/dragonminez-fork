package com.dragonminez.common.stats.techniques;

/**
 * Zenkai, pacote 134 (Leandro, 10/12/2026): a curva das melhorias de tecnica que nao tem teto (dano do ki e do fisico,
 * tamanho, velocidade e perfuracao). Ate o nivel 20 cada nivel rende o passo inteiro, como sempre rendeu. Do 20 pra cima,
 * cada vez que a quantidade de niveis dobra a melhoria ganha mais 1/3 do que os 20 primeiros deram:
 * {@code bonus = passo x 20 x (1 + log2(n / 20) / 3)}. A curva e continua no 20, sem degrau.
 *
 * <p>Ninguem perde nivel: o nivel comprado fica e so passa a valer por aqui. O preco de cada nivel nao muda (a conta do
 * XP tira os niveis do valor guardado pela mesma curva). A recarga, a conjuracao e a duracao ja param no 20 e ficam
 * como estao.</p>
 *
 * <p>Cada nivel de dano acima do 20 tambem cobra +1% de ki em cima do custo normal do golpe ({@link #kiCostFactor}).</p>
 */
public final class TechniqueCurve {

	private TechniqueCurve() {}

	/** Ate aqui o nivel rende o passo inteiro. */
	public static final int LINEAR_LEVELS = 20;
	/** +1% do custo de ki por nivel de dano acima do {@link #LINEAR_LEVELS}. */
	public static final double KI_COST_PER_LEVEL = 0.01;

	/** Os passos que o fork soma por nivel. */
	public static final float KI_DAMAGE_STEP = 0.05f;
	public static final float STRIKE_DAMAGE_STEP = 0.075f;
	public static final float SIZE_STEP = 0.1f;
	public static final float SPEED_STEP = 0.05f;
	public static final int ARMOR_PEN_STEP = 1;

	/**
	 * A marca no NBT da tecnica: o valor guardado ja esta na curva. Sem ela, o valor salvo e o de antes (passo inteiro
	 * por nivel) e o load converte uma vez.
	 */
	public static final String NBT_MARK = "ZkCurve";

	/** O bonus de {@code level} niveis de passo {@code step}. */
	public static double bonus(int level, double step) {
		if (level <= 0) return 0.0;
		if (level <= LINEAR_LEVELS) return step * level;
		double dobras = Math.log((double) level / LINEAR_LEVELS) / Math.log(2.0);
		return step * LINEAR_LEVELS * (1.0 + dobras / 3.0);
	}

	public static float bonusF(int level, float step) {
		return (float) bonus(level, step);
	}

	/** A perfuracao e inteira: a curva arredondada. */
	public static int bonusInt(int level, int step) {
		return (int) Math.round(bonus(level, step));
	}

	/** O bonus de antes, passo inteiro por nivel (o valor salvo sem a {@link #NBT_MARK}). */
	public static double linear(int level, double step) {
		return step * Math.max(0, level);
	}

	/** O que o proximo nivel rende: {@code bonus(n + 1) - bonus(n)}. */
	public static double nextGain(int level, double step) {
		int n = Math.max(0, level);
		return bonus(n + 1, step) - bonus(n, step);
	}

	public static int nextGainInt(int level, int step) {
		int n = Math.max(0, level);
		return bonusInt(n + 1, step) - bonusInt(n, step);
	}

	/**
	 * Um valor salvo com o passo inteiro por nivel, passado pra curva: {@code base = valor - nivel x passo} e
	 * {@code valor = base + bonus(nivel)}. Ate o nivel 20 nao muda nada.
	 */
	public static float convert(float stored, int level, float step) {
		if (level <= LINEAR_LEVELS) return stored;
		return (float) (stored - linear(level, step) + bonus(level, step));
	}

	public static int convertInt(int stored, int level, int step) {
		if (level <= LINEAR_LEVELS) return stored;
		return (int) Math.round(stored - linear(level, step) + bonus(level, step));
	}

	/** O multiplicador do custo de ki: {@code 1 + 0,01 x max(0, nivelDeDano - 20)}. */
	public static double kiCostFactor(int damageLevel) {
		return 1.0 + KI_COST_PER_LEVEL * Math.max(0, damageLevel - LINEAR_LEVELS);
	}
}
