package com.dragonminez.common.stats.techniques;

import com.dragonminez.common.stats.StatsData;
import com.dragonminez.common.config.ConfigManager;
import com.dragonminez.common.config.TechniqueConfig;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.nbt.CompoundTag;

@Getter
@Setter
public class StrikeAttackData extends TechniqueData {
	public static final float LEVEL_MODIFIER_STEP = 0.025f;
	public static final float MAX_MODIFIER_LIMIT = 0.5f;

	private float damageMultiplier;
	private int damageLevel;
	private int cooldownLevel;
	private String animationId;
	private int durationTicks;
	// Zenkai: a receita do strike personalizado (vazia nos strikes do mestre). Ver CustomStrikes.
	private String customMoves = "";
	private String customFinisher = "";
	private int customColorPrimary = CustomStrikes.DEFAULT_PRIMARY_COLOR;
	private int customColorSecondary = CustomStrikes.DEFAULT_SECONDARY_COLOR;

	/** Zenkai: strike feito no criador de strikes (id cstrike_ e receita salva). */
	public boolean isCustomStrike() {
		return CustomStrikes.isCustomId(this.id) && this.customMoves != null && !this.customMoves.isEmpty();
	}

	public void applyConfigDefaults() {
		TechniqueConfig.StrikeAttackConfig cfg = ConfigManager.getTechniqueConfig().getStrikeConfig(this.id);
		this.castTime = Math.max(0, cfg.getCastTimeTicks());
		this.cooldown = Math.max(0, cfg.getCooldownTicks());
	}

	public float getDamageLevelMultiplier() {
		return 1.0f + Math.min(MAX_MODIFIER_LIMIT, Math.max(0, damageLevel) * LEVEL_MODIFIER_STEP);
	}

	public float getReductionLevelMultiplier(int level) {
		return Math.max(1.0f - MAX_MODIFIER_LIMIT, 1.0f - Math.max(0, level) * LEVEL_MODIFIER_STEP);
	}

	public float getActualDamageMultiplier() {
		return this.damageMultiplier * getDamageLevelMultiplier();
	}

	public int getActualCastTime() {
		return Math.max(0, castTime);
	}

	public int getActualCooldown() {
		TechniqueConfig.StrikeAttackConfig cfg = ConfigManager.getTechniqueConfig().getStrikeConfig(this.id);
		int base = Math.max(0, cfg.getCooldownTicks());
		// Zenkai: o strike personalizado tem a recarga dele, feita na criacao; a do techniques.json e a do servidor
		// (CustomStrikeRules) viram o piso.
		if (CustomStrikes.isCustomId(this.id)) base = Math.max(base, Math.max(this.cooldown, CustomStrikeRules.minCooldownTicks()));
		return Math.max(1, Math.round(base * getReductionLevelMultiplier(cooldownLevel)));
	}

	public int getUpgradeXpCost(String statName) {
		TechniqueConfig.StrikeAttackConfig cfg = ConfigManager.getTechniqueConfig().getStrikeConfig(this.id);
		int baseMin = Math.max(0, cfg.getMinXPCost());
		double multiplier = Math.max(0.0, cfg.getXpCostMultiplier());
		int totalUpgrades = Math.max(0, damageLevel) + Math.max(0, cooldownLevel);
		int scaledBase = (int) Math.round(baseMin * multiplier);
		int upgradeExtra = (int) Math.round(totalUpgrades * Math.max(0.0, baseMin * (multiplier - 1.0)));
		int computed = Math.max(0, scaledBase + upgradeExtra);
		int max = cfg.getMaxXPCost();
		if (max >= 0) computed = Math.min(computed, max);
		return Math.max(0, computed);
	}

	public int getXpGainPerHit() {
		TechniqueConfig.StrikeAttackConfig cfg = ConfigManager.getTechniqueConfig().getStrikeConfig(this.id);
		double gain = Math.max(0.0, cfg.getXpGainPerHit() * cfg.getXpGainMultiplier());
		return Math.max(0, (int) Math.round(gain));
	}

	public int getXpGainPerKill() {
		TechniqueConfig.StrikeAttackConfig cfg = ConfigManager.getTechniqueConfig().getStrikeConfig(this.id);
		double gain = Math.max(0.0, cfg.getXpGainPerKill() * cfg.getXpGainMultiplier());
		return Math.max(0, (int) Math.round(gain));
	}

	public boolean canUpgradeStat(String statName) {
		return "damage".equals(statName) || "cooldown".equals(statName);
	}

	public StrikeAttackData() { super(); }

	@Override
	public TechniqueType getType() { return TechniqueType.STRIKE_ATTACK; }

	@Override
	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putString("Id", this.id);
		tag.putString("Name", this.name);
		tag.putString("Author", this.author);
		tag.putInt("Experience", this.experience);
		tag.putDouble("BaseCost", this.baseCost);
		tag.putFloat("TpCost", this.tpCost);
		tag.putFloat("DamageMultiplier", this.damageMultiplier);
		tag.putInt("DamageLevel", this.damageLevel);
		tag.putInt("CooldownLevel", this.cooldownLevel);
		tag.putBoolean(TechniqueCurve.NBT_MARK, true);
		tag.putString("AnimationId", this.animationId != null ? this.animationId : "");
		tag.putInt("DurationTicks", this.durationTicks);
		tag.putInt("CastTime", this.castTime);
		tag.putInt("Cooldown", this.cooldown);
		if (isCustomStrike()) {
			tag.putString("CustomMoves", this.customMoves);
			tag.putString("CustomFinisher", this.customFinisher != null ? this.customFinisher : "");
			tag.putInt("CustomColorPrimary", this.customColorPrimary);
			tag.putInt("CustomColorSecondary", this.customColorSecondary);
		}
		return tag;
	}

	@Override
	public void load(CompoundTag tag) {
		this.id = tag.getString("Id");
		this.name = tag.getString("Name");
		this.author = tag.getString("Author");
		this.experience = tag.getInt("Experience");
		this.baseCost = tag.getDouble("BaseCost");
		this.tpCost = tag.contains("TpCost") ? tag.getFloat("TpCost") : 0;
		this.damageMultiplier = tag.getFloat("DamageMultiplier");
		this.damageLevel = tag.getInt("DamageLevel");
		this.cooldownLevel = tag.getInt("CooldownLevel");
		// Zenkai, pacote 134: o multiplicador do golpe fisico soma +0,075 a cada compra e nao e refeito a partir do molde.
		// Salvo antes da curva, passa pra ela uma vez por personagem (base = valor - nivel x 0,075; valor = base + curva);
		// o save grava a marca. Vale pro personagem guardado no slot quando ele entra (o slot carrega por aqui).
		if (!tag.getBoolean(TechniqueCurve.NBT_MARK))
			this.damageMultiplier = TechniqueCurve.convert(this.damageMultiplier, this.damageLevel, TechniqueCurve.STRIKE_DAMAGE_STEP);
		this.animationId = tag.getString("AnimationId");
		this.durationTicks = tag.contains("DurationTicks") ? tag.getInt("DurationTicks") : 60;
		if (this.durationTicks <= 0) this.durationTicks = 60;
		this.castTime = tag.getInt("CastTime");
		this.cooldown = tag.getInt("Cooldown");
		this.customMoves = tag.contains("CustomMoves") ? tag.getString("CustomMoves") : "";
		this.customFinisher = tag.contains("CustomFinisher") ? tag.getString("CustomFinisher") : "";
		this.customColorPrimary = tag.contains("CustomColorPrimary") ? tag.getInt("CustomColorPrimary") : CustomStrikes.DEFAULT_PRIMARY_COLOR;
		this.customColorSecondary = tag.contains("CustomColorSecondary") ? tag.getInt("CustomColorSecondary") : CustomStrikes.DEFAULT_SECONDARY_COLOR;
	}

	@Override
	public double getCalculatedCost(StatsData statsData) {
		TechniqueConfig.StrikeAttackConfig cfg = ConfigManager.getTechniqueConfig().getStrikeConfig(this.id);
		double baseDamage = statsData.getStrikeDamageNoForms() * getActualDamageMultiplier() * Math.max(0.0, cfg.getDamageMultiplier());
		double costMult = Math.max(0.0, cfg.getKiCostMultiplier());
		// Zenkai: a finalizacao de explosao de ki do strike personalizado gasta mais ki.
		if (isCustomStrike()) costMult *= CustomStrikes.parseFinisher(this.customFinisher).kiFactor();
		// Zenkai, pacote 134: cada nivel de dano acima do 20 cobra +1% de ki, depois do piso de 5
		return Math.max(5.0, (baseDamage * 0.35 * costMult) / 2) * TechniqueCurve.kiCostFactor(this.damageLevel);
	}
}