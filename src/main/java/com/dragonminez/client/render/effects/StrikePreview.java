package com.dragonminez.client.render.effects;

import com.dragonminez.Env;
import com.dragonminez.LogUtil;
import com.dragonminez.Reference;
import com.dragonminez.client.animation.IPlayerAnimatable;
import com.dragonminez.client.animation.KiAnimations;
import com.dragonminez.common.init.entities.ki.AbstractKiProjectile;
import com.dragonminez.common.stats.StatsCapability;
import com.dragonminez.common.stats.StatsData;
import com.dragonminez.common.stats.StatsProvider;
import com.dragonminez.common.stats.techniques.CustomStrikes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * Zenkai: a previa do criador de strikes. O jogador local faz a sequencia montada no lugar, na mesma linha do tempo
 * que o servidor roda ({@link CustomStrikes#timeline}), e cada golpe acende o impacto nas cores escolhidas num alvo
 * imaginario a frente. Depois de um respiro, repete. A camera e a do criador de ki (TechniquePreviewCamera).
 */
@Mod.EventBusSubscriber(modid = Reference.MOD_ID, value = Dist.CLIENT)
public final class StrikePreview {
	private static final int REST_TICKS = 20;
	private static final double TARGET_DISTANCE = 1.4;
	// Os mesmos tamanhos do servidor (StrikeAttackHandler e CustomStrikeRunner).
	private static final float HIT_SHOCKWAVE_SCALE = 1.8F;
	private static final int HIT_SHOCKWAVE_TICKS = 7;
	private static final float FINAL_SHOCKWAVE_SCALE = 4.5F;
	private static final int FINAL_SHOCKWAVE_TICKS = 13;
	private static final float HIT_BURST_SCALE = 1.4F;
	private static final float HEAVY_BURST_SCALE = 2.4F;
	private static final int HIT_BURST_TICKS = 7;
	private static final float FINISHER_BURST_SCALE = 4.2F;
	private static final int FINISHER_BURST_TICKS = 16;
	private static final float SLAM_SHOCKWAVE_SCALE = 5.0F;
	private static final int SLAM_SHOCKWAVE_TICKS = 14;
	private static final float KI_BLAST_BURST_SCALE = 6.0F;
	private static final int KI_BLAST_BURST_TICKS = 20;

	private static boolean active;
	private static List<CustomStrikes.Move> moves = List.of();
	private static CustomStrikes.Finisher finisher = CustomStrikes.Finisher.KNOCK_AWAY;
	private static CustomStrikes.Timeline timeline;
	private static int colorPrimary = CustomStrikes.DEFAULT_PRIMARY_COLOR;
	private static int colorSecondary = CustomStrikes.DEFAULT_SECONDARY_COLOR;
	private static int revision;
	private static int tick;
	private static boolean clipPlaying;

	private static boolean poseOverridden;
	private static float savedXRot;
	private static float savedXRotO;
	private static float savedBodyRot;
	private static float savedBodyRotO;
	private static float savedHeadRot;
	private static float savedHeadRotO;

	private StrikePreview() {
	}

	public static boolean isActive() {
		return active;
	}

	/** Mostra ou atualiza a previa. Sequencia nova (outra revisao) recomeca do inicio; so cor nova, segue de onde esta. */
	public static void show(List<CustomStrikes.Move> newMoves, CustomStrikes.Finisher newFinisher, int primary, int secondary,
	                        int newRevision) {
		boolean restart = !active || newRevision != revision;
		moves = List.copyOf(newMoves);
		finisher = newFinisher;
		colorPrimary = primary & 0xFFFFFF;
		colorSecondary = secondary & 0xFFFFFF;
		revision = newRevision;
		timeline = CustomStrikes.timeline(moves, finisher);
		active = true;
		if (restart) {
			tick = 0;
			stopClip();
		}
	}

	public static void hide() {
		if (!active) return;
		stopClip();
		active = false;
		tick = 0;
	}

	public static double frameDistance(LocalPlayer player) {
		return 4.2 * AbstractKiProjectile.ownerScaleOf(player);
	}

	public static double frameHeight(LocalPlayer player) {
		return player.getBbHeight() * 0.6;
	}

	public static double frameLead(LocalPlayer player) {
		return TARGET_DISTANCE * 0.5 * AbstractKiProjectile.ownerScaleOf(player);
	}

	public static void tick() {
		if (!active || timeline == null) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null) {
			hide();
			return;
		}
		try {
			advance(player);
		} catch (RuntimeException e) {
			LogUtil.error(Env.CLIENT, "Strike preview stopped: {}", e.toString());
			stopClip();
			active = false;
		}
	}

	private static void advance(LocalPlayer player) {
		tick++;
		int end = timeline.endTick();
		if (tick > end + REST_TICKS) tick = 1;
		if (tick > end) {
			if (tick == end + 1) stopClip();
			return;
		}
		int[] starts = timeline.moveStarts();
		for (int i = 0; i < starts.length && i < moves.size(); i++) {
			CustomStrikes.Move move = moves.get(i);
			if (tick == starts[i]) playClip(player, move.clip());
			if (tick == starts[i] + move.hitTick()) moveImpact(player, move);
		}
		if (tick == timeline.finisherStart()) playClip(player, finisher.clip());
		if (tick == timeline.finisherHit()) finisherImpact(player);
	}

	private static void moveImpact(LocalPlayer player, CustomStrikes.Move move) {
		float scale = AbstractKiProjectile.ownerScaleOf(player);
		Vec3 point = targetPoint(player, move.impactHeight());
		Vec3 dir = forward(player);
		float burst = move == CustomStrikes.Move.HEAVY_PUNCH ? HEAVY_BURST_SCALE : HIT_BURST_SCALE;
		ShockwaveEffect.spawn(point.x, point.y, point.z, HIT_SHOCKWAVE_SCALE * scale, colorPrimary, HIT_SHOCKWAVE_TICKS);
		ImpactBurstEffect.spawn(point.x, point.y, point.z, (float) dir.x, 0.0F, (float) dir.z, burst * scale,
				colorPrimary, colorSecondary, true, HIT_BURST_TICKS);
	}

	private static void finisherImpact(LocalPlayer player) {
		float scale = AbstractKiProjectile.ownerScaleOf(player);
		Vec3 point = targetPoint(player, 0.6);
		Vec3 dir = forward(player);
		ShockwaveEffect.spawn(point.x, point.y, point.z, FINAL_SHOCKWAVE_SCALE * scale, colorPrimary, FINAL_SHOCKWAVE_TICKS);
		switch (finisher) {
			case KNOCK_AWAY -> ImpactBurstEffect.spawn(point.x, point.y, point.z, (float) dir.x, 0.0F, (float) dir.z,
					FINISHER_BURST_SCALE * scale, colorPrimary, colorSecondary, true, FINISHER_BURST_TICKS);
			case LAUNCH -> ImpactBurstEffect.spawn(point.x, point.y, point.z, 0.0F, 1.0F, 0.0F,
					FINISHER_BURST_SCALE * scale, colorPrimary, colorSecondary, true, FINISHER_BURST_TICKS);
			case SLAM -> {
				ImpactBurstEffect.spawn(point.x, point.y, point.z, 0.0F, -1.0F, 0.0F,
						FINISHER_BURST_SCALE * scale, colorPrimary, colorSecondary, true, FINISHER_BURST_TICKS);
				Vec3 ground = targetPoint(player, 0.0);
				ShockwaveEffect.spawn(ground.x, player.getY() + 0.1, ground.z, SLAM_SHOCKWAVE_SCALE * scale, colorPrimary, SLAM_SHOCKWAVE_TICKS);
			}
			case KI_BLAST -> {
				ImpactBurstEffect.spawn(point.x, point.y, point.z, (float) dir.x, 0.0F, (float) dir.z,
						FINISHER_BURST_SCALE * scale, colorPrimary, colorSecondary, true, FINISHER_BURST_TICKS);
				ImpactBurstEffect.spawn(point.x, point.y, point.z, 0.0F, 0.0F, 0.0F,
						KI_BLAST_BURST_SCALE * scale, colorSecondary, colorPrimary, true, KI_BLAST_BURST_TICKS);
			}
		}
	}

	private static Vec3 forward(LocalPlayer player) {
		return Vec3.directionFromRotation(0.0F, player.getYRot());
	}

	/** Ponto do alvo imaginario: a frente do jogador, na altura do golpe (fracao da altura do corpo). */
	private static Vec3 targetPoint(LocalPlayer player, double heightRatio) {
		float scale = AbstractKiProjectile.ownerScaleOf(player);
		return player.position().add(forward(player).scale(TARGET_DISTANCE * scale))
				.add(0.0, player.getBbHeight() * heightRatio, 0.0);
	}

	/** Do zero, mesmo quando o golpe anterior usou a mesma animacao. */
	private static void playClip(LocalPlayer player, String clip) {
		if (!(player instanceof IPlayerAnimatable animatable)) return;
		animatable.dragonminez$stopKiAnimation();
		animatable.dragonminez$playKiAnimation(KiAnimations.resolve(clip), false);
		clipPlaying = true;
	}

	private static void stopClip() {
		if (!clipPlaying) return;
		clipPlaying = false;
		LocalPlayer player = Minecraft.getInstance().player;
		if (!(player instanceof IPlayerAnimatable animatable)) return;
		StatsData stats = StatsProvider.get(StatsCapability.INSTANCE, player).resolve().orElse(null);
		if (stats != null && stats.getTechniques().isTechniqueCharging()) return;
		animatable.dragonminez$stopKiAnimation();
	}

	@SubscribeEvent
	public static void onRenderLevelStage(RenderLevelStageEvent event) {
		if (!active) return;
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) return;
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) overridePose(player);
		else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) restorePose(player);
	}

	@SubscribeEvent
	public static void onRenderTick(TickEvent.RenderTickEvent event) {
		if (event.phase != TickEvent.Phase.END || !poseOverridden) return;
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) restorePose(player);
		else poseOverridden = false;
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		hide();
	}

	/** O boneco olha reto para a frente enquanto a previa roda (a camera fica livre). */
	private static void overridePose(LocalPlayer player) {
		if (poseOverridden) return;
		savedXRot = player.getXRot();
		savedXRotO = player.xRotO;
		savedBodyRot = player.yBodyRot;
		savedBodyRotO = player.yBodyRotO;
		savedHeadRot = player.yHeadRot;
		savedHeadRotO = player.yHeadRotO;
		float yaw = player.getYRot();
		player.setXRot(0.0F);
		player.xRotO = 0.0F;
		player.yBodyRot = yaw;
		player.yBodyRotO = yaw;
		player.yHeadRot = yaw;
		player.yHeadRotO = yaw;
		poseOverridden = true;
	}

	private static void restorePose(LocalPlayer player) {
		if (!poseOverridden) return;
		player.setXRot(savedXRot);
		player.xRotO = savedXRotO;
		player.yBodyRot = savedBodyRot;
		player.yBodyRotO = savedBodyRotO;
		player.yHeadRot = savedHeadRot;
		player.yHeadRotO = savedHeadRotO;
		poseOverridden = false;
	}
}
