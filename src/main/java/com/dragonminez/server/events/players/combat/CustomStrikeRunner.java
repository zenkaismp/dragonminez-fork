package com.dragonminez.server.events.players.combat;

import com.dragonminez.Env;
import com.dragonminez.LogUtil;
import com.dragonminez.common.init.MainEntities;
import com.dragonminez.common.init.MainSounds;
import com.dragonminez.common.init.entities.ki.KiExplosionVisualEntity;
import com.dragonminez.common.init.entities.sagas.DBSagasEntity;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.ImpactBurstVfxS2C;
import com.dragonminez.common.network.S2C.ShockwaveVfxS2C;
import com.dragonminez.common.network.S2C.TriggerAnimationS2C;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import com.dragonminez.common.stats.StatsProvider;
import com.dragonminez.common.stats.techniques.CustomStrikes;
import com.dragonminez.common.stats.techniques.StrikeAttackData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Zenkai: o motor do strike personalizado (criador de strikes). O {@link StrikeAttackHandler} continua cuidando da
 * investida, da trava nos dois, do alvo e do fim com a recarga; aqui roda a linha do tempo da receita: um golpe por vez,
 * cada um com a animacao, o dano, a pose da vitima e o impacto nas cores do jogador, e depois a finalizacao.
 * Fica numa classe separada de proposito: o ZE mira lambdas do StrikeAttackHandler pelo numero
 * ({@code lambda$applyStrikeDamage$40}), e uma lambda nova la dentro mudaria a conta.
 */
final class CustomStrikeRunner {
	private static final int HIT_BURST_TICKS = 7;
	private static final float HIT_BURST_SCALE = 1.4F;
	private static final float HEAVY_BURST_SCALE = 2.4F;
	private static final float FINISHER_BURST_SCALE = 4.2F;
	private static final int FINISHER_BURST_TICKS = 16;
	private static final float SLAM_SHOCKWAVE_SCALE = 5.0F;
	private static final int SLAM_SHOCKWAVE_TICKS = 14;
	/** A mesma forca do empurrao final dos strikes do mestre (StrikeAttackHandler.KNOCKBACK_FORCE). */
	private static final double KNOCK_AWAY_FORCE = 1.8;
	private static final double LAUNCH_UP_SPEED = 1.45;
	private static final double LAUNCH_FORWARD = 0.25;
	private static final double SLAM_DOWN_SPEED = 2.2;
	private static final double SLAM_FORWARD = 0.4;
	private static final double KI_BLAST_FORCE = 1.3;
	private static final float KI_BLAST_SIZE = 4.0F;
	/** O bonus de quando o alvo bate no chao ou na parede, igual ao dos strikes do mestre. */
	private static final double IMPACT_DAMAGE_RATIO = 0.20;
	private static final String HURT_DOWN_ANIM = "base.hurt_down";

	private CustomStrikeRunner() {
	}

	/**
	 * Um tick do strike, contado da trava no alvo (o primeiro e 1). Devolve true quando o golpe acabou; quem chama fecha
	 * com o endStrike de sempre (recarga, destrava e para as animacoes).
	 */
	static boolean tick(ServerPlayer player, LivingEntity target, String techniqueId, int tick, double totalDamage) {
		StrikeAttackData strike = strikeOf(player, techniqueId);
		if (strike == null || !strike.isCustomStrike() || target == null) return true;

		List<CustomStrikes.Move> moves = CustomStrikes.parseMoves(strike.getCustomMoves());
		if (moves.isEmpty()) return true;
		CustomStrikes.Finisher finisher = CustomStrikes.parseFinisher(strike.getCustomFinisher());
		CustomStrikes.Timeline timeline = CustomStrikes.timeline(moves, finisher);

		StrikeAttackHandler.freezeEntity(player);
		if (tick < timeline.finisherHit()) {
			StrikeAttackHandler.freezeEntity(target);
			StrikeAttackHandler.faceStrikeTarget(player, target);
			if (target instanceof ServerPlayer targetPlayer) StrikeAttackHandler.faceEntity(targetPlayer, player);
		}

		for (int i = 0; i < moves.size(); i++) {
			CustomStrikes.Move move = moves.get(i);
			int start = timeline.moveStarts()[i];
			if (tick == start) playClip(player, move.clip());
			if (tick == start + move.hitTick()) {
				hitMove(player, target, strike, move, i, totalDamage * CustomStrikes.moveShare(moves, i));
			}
		}
		if (tick == timeline.finisherStart()) playClip(player, finisher.clip());
		if (tick == timeline.finisherHit()) finish(player, target, strike, finisher, totalDamage);
		return tick >= timeline.endTick();
	}

	/** Cor do anel de impacto do strike personalizado (o StrikeAttackHandler pinta o anel de cada acerto com ela). */
	static int impactColor(ServerPlayer player, String techniqueId) {
		StrikeAttackData strike = strikeOf(player, techniqueId);
		return strike != null && strike.isCustomStrike() ? strike.getCustomColorPrimary() : CustomStrikes.DEFAULT_PRIMARY_COLOR;
	}

	private static void hitMove(ServerPlayer player, LivingEntity target, StrikeAttackData strike, CustomStrikes.Move move,
	                            int index, double damage) {
		target.invulnerableTime = 0;
		StrikeAttackHandler.applyStrikeDamage(player, target, damage, strike.getId(), false);
		StrikeAttackHandler.playVictimHurtPose(player, target, move.playerHurtAnim(), move.sagaHurtAnim());

		Vec3 point = impactPoint(player, target, move.impactHeight());
		playSound(player, point, punchSound(index), 1.0F, 0.9F + player.getRandom().nextFloat() * 0.3F);
		float scale = move == CustomStrikes.Move.HEAVY_PUNCH ? HEAVY_BURST_SCALE : HIT_BURST_SCALE;
		NetworkHandler.sendToTrackingEntityAndSelf(new ImpactBurstVfxS2C(point, player.getLookAngle(), scale,
				strike.getCustomColorPrimary(), strike.getCustomColorSecondary(), true, HIT_BURST_TICKS), player);
	}

	private static void finish(ServerPlayer player, LivingEntity target, StrikeAttackData strike, CustomStrikes.Finisher finisher,
	                           double totalDamage) {
		String id = strike.getId();
		int primary = strike.getCustomColorPrimary();
		int secondary = strike.getCustomColorSecondary();
		Vec3 point = impactPoint(player, target, 0.6);
		Vec3 dir = target.position().subtract(player.position());
		dir = dir.lengthSqr() < 1.0E-6 ? player.getLookAngle() : dir.normalize();
		Vec3 flat = new Vec3(dir.x, 0.0, dir.z);
		flat = flat.lengthSqr() < 1.0E-6 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : flat.normalize();

		// A vitima sai da trava no golpe final: o empurrao, o lancamento e o esmagar precisam dela solta.
		StrikeAttackHandler.setStrikeLocked(target, false);
		target.invulnerableTime = 0;
		StrikeAttackHandler.applyStrikeDamage(player, target, totalDamage * CustomStrikes.finisherShare(finisher), id, true);
		StrikeAttackHandler.grantKillXpIfNeeded(player, target, id);

		switch (finisher) {
			case KNOCK_AWAY -> {
				playSound(player, point, MainSounds.CRITICO2.get(), 2.0F, 0.8F);
				burst(player, point, dir, primary, secondary);
				if (!target.isAlive()) return;
				KnockbackHelper.apply(target, dir.scale(KNOCK_AWAY_FORCE));
				StrikeAttackHandler.playStrikeKnockbackAnimation(target);
				MomentumImpactHandler.CollisionImpactType impactType = target.onGround() || dir.y < -0.5
						? MomentumImpactHandler.CollisionImpactType.GROUND
						: MomentumImpactHandler.CollisionImpactType.WALL;
				MomentumImpactHandler.registerStrikeCollisionImpact(player, id, target, impactType, (float) (totalDamage * IMPACT_DAMAGE_RATIO), dir);
			}
			case LAUNCH -> {
				playSound(player, point, MainSounds.CRITICO1.get(), 2.0F, 1.1F);
				burst(player, point, new Vec3(0.0, 1.0, 0.0), primary, secondary);
				if (!target.isAlive()) return;
				KnockbackHelper.apply(target, new Vec3(flat.x * LAUNCH_FORWARD, LAUNCH_UP_SPEED, flat.z * LAUNCH_FORWARD));
				StrikeAttackHandler.playStrikeKnockbackAnimation(target);
			}
			case SLAM -> {
				playSound(player, point, MainSounds.CRITICO1.get(), 2.0F, 0.7F);
				burst(player, point, new Vec3(0.0, -1.0, 0.0), primary, secondary);
				NetworkHandler.sendToTrackingEntityAndSelf(new ShockwaveVfxS2C(target.getX(), target.getY() + 0.1, target.getZ(),
						SLAM_SHOCKWAVE_SCALE, primary, SLAM_SHOCKWAVE_TICKS), player);
				if (!target.isAlive()) return;
				StrikeAttackHandler.playVictimHurtPose(player, target, HURT_DOWN_ANIM, DBSagasEntity.HURT_ANIM_DOWN);
				KnockbackHelper.apply(target, new Vec3(flat.x * SLAM_FORWARD, -SLAM_DOWN_SPEED, flat.z * SLAM_FORWARD));
				MomentumImpactHandler.registerStrikeCollisionImpact(player, id, target, MomentumImpactHandler.CollisionImpactType.GROUND,
						(float) (totalDamage * IMPACT_DAMAGE_RATIO), new Vec3(0.0, -1.0, 0.0));
			}
			case KI_BLAST -> {
				playSound(player, point, MainSounds.KI_EXPLOSION_IMPACT.get(), 2.5F, 1.0F);
				try {
					KiExplosionVisualEntity explosion = new KiExplosionVisualEntity(MainEntities.KI_EXPLOSION_VISUAL.get(), player.level());
					explosion.setPos(point.x, point.y, point.z);
					explosion.setupExplosion(primary, secondary, KI_BLAST_SIZE);
					player.level().addFreshEntity(explosion);
				} catch (Exception e) {
					LogUtil.warn(Env.SERVER, "Custom strike ki blast visual failed: {}", e.toString());
				}
				if (!target.isAlive()) return;
				KnockbackHelper.apply(target, dir.scale(KI_BLAST_FORCE));
				StrikeAttackHandler.playStrikeKnockbackAnimation(target);
			}
		}
	}

	/** Toca a animacao do golpe do zero, mesmo quando o golpe anterior usou a mesma. */
	private static void playClip(ServerPlayer player, String clip) {
		NetworkHandler.sendToTrackingEntityAndSelf(new TriggerAnimationS2C(player.getUUID(),
				TriggerAnimationS2C.AnimationType.KI_ANIMATION_STOP, 0, -1, ""), player);
		NetworkHandler.sendToTrackingEntityAndSelf(new TriggerAnimationS2C(player.getUUID(),
				TriggerAnimationS2C.AnimationType.KI_ANIMATION, 0, -1, clip), player);
	}

	private static void burst(ServerPlayer player, Vec3 point, Vec3 direction, int primary, int secondary) {
		NetworkHandler.sendToTrackingEntityAndSelf(new ImpactBurstVfxS2C(point, direction, FINISHER_BURST_SCALE,
				primary, secondary, true, FINISHER_BURST_TICKS), player);
	}

	private static Vec3 impactPoint(ServerPlayer player, LivingEntity target, double heightRatio) {
		Vec3 center = new Vec3(target.getX(), target.getY() + target.getBbHeight() * heightRatio, target.getZ());
		Vec3 toAttacker = new Vec3(player.getX() - target.getX(), 0.0, player.getZ() - target.getZ());
		if (toAttacker.lengthSqr() > 1.0E-4) center = center.add(toAttacker.normalize().scale(target.getBbWidth() * 0.5));
		return center;
	}

	private static void playSound(ServerPlayer player, Vec3 point, SoundEvent sound, float volume, float pitch) {
		player.level().playSound(null, point.x, point.y, point.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	private static SoundEvent punchSound(int index) {
		SoundEvent[] punches = {
				MainSounds.GOLPE1.get(), MainSounds.GOLPE2.get(), MainSounds.GOLPE3.get(),
				MainSounds.GOLPE4.get(), MainSounds.GOLPE5.get(), MainSounds.GOLPE6.get()
		};
		return punches[Math.floorMod(index, punches.length)];
	}

	private static StrikeAttackData strikeOf(ServerPlayer player, String techniqueId) {
		StatsData stats = StatsProvider.get(StatsCapability.INSTANCE, player).orElse(null);
		if (stats == null) return null;
		return stats.getTechniques().getUnlockedTechniques().get(techniqueId) instanceof StrikeAttackData strike ? strike : null;
	}
}
