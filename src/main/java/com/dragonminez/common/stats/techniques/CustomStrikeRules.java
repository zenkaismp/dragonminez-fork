package com.dragonminez.common.stats.techniques;

import com.dragonminez.Env;
import com.dragonminez.LogUtil;
import com.dragonminez.Reference;
import com.dragonminez.common.network.NetworkHandler;
import com.dragonminez.common.network.S2C.CustomStrikeRulesS2C;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * Zenkai: as regras do criador de strikes que mudam por servidor (ligado, multiplicador do preco, teto de dano, piso da
 * recarga, limite por jogador e golpes liberados). No servidor quem preenche e um addon (o ZE, pelo yml); o servidor
 * manda uma copia para cada jogador no login e quando o addon chama {@link #syncToAll}, entao a tela mostra o preco e
 * os limites que o servidor cobra. Sem addon, valem os padroes do DMZ.
 */
@Mod.EventBusSubscriber(modid = Reference.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CustomStrikeRules {
	/** Tempo minimo entre dois pedidos de criacao do mesmo jogador, em ticks (o addon pode mudar). */
	public static final int DEFAULT_REQUEST_COOLDOWN_TICKS = 20;

	private static boolean enabled = true;
	private static double tpMultiplier = 1.0;
	private static float maxDamage = CustomStrikes.MAX_DAMAGE;
	private static int minCooldownTicks = CustomStrikes.DEFAULT_MIN_COOLDOWN_TICKS;
	private static int maxPerPlayer = CustomStrikes.DEFAULT_MAX_PER_PLAYER;
	private static Set<String> allowedMoves = Collections.emptySet();
	private static Set<String> allowedFinishers = Collections.emptySet();

	/** Quantas vezes as regras ja mudaram (a tela aberta refaz as contas quando muda). */
	private static int revision;

	// So no servidor.
	private static final int RULES_REQUEST_COOLDOWN_TICKS = 10;
	private static ToIntFunction<ServerPlayer> limitResolver;
	private static int requestCooldownTicks = DEFAULT_REQUEST_COOLDOWN_TICKS;
	private static final Map<UUID, Integer> LAST_REQUEST = new HashMap<>();
	private static final Map<UUID, Integer> LAST_RULES_REQUEST = new HashMap<>();

	// So no client: o limite do proprio jogador, como o servidor mandou (o VIP pode ter mais).
	private static int personalLimit = CustomStrikes.DEFAULT_MAX_PER_PLAYER;

	private CustomStrikeRules() {
	}

	public static boolean enabled() { return enabled; }
	public static double tpMultiplier() { return tpMultiplier; }
	public static float maxDamage() { return maxDamage; }
	public static int minCooldownTicks() { return minCooldownTicks; }
	public static int maxPerPlayer() { return maxPerPlayer; }
	public static Set<String> allowedMoves() { return allowedMoves; }
	public static Set<String> allowedFinishers() { return allowedFinishers; }
	public static int requestCooldownTicks() { return requestCooldownTicks; }
	public static int revision() { return revision; }

	/** Client: quantos strikes criados o jogador local pode ter. */
	public static int personalLimit() { return personalLimit; }

	/** Lista vazia libera todos. */
	public static boolean isAllowed(CustomStrikes.Move move) {
		return move != null && (allowedMoves.isEmpty() || allowedMoves.contains(move.id()));
	}

	public static boolean isAllowed(CustomStrikes.Finisher finisher) {
		return finisher != null && (allowedFinishers.isEmpty() || allowedFinishers.contains(finisher.id()));
	}

	/**
	 * Troca as regras (servidor: o addon, ao ler o yml; client: a copia que chega do servidor). Valor fora da faixa e
	 * corrigido aqui: o teto de dano fica entre {@link CustomStrikes#MIN_DAMAGE} e {@link CustomStrikes#MAX_DAMAGE},
	 * o piso da recarga nunca abaixo do padrao. Golpe ou finalizacao desconhecida na lista e ignorada.
	 */
	public static void apply(boolean enabled, double tpMultiplier, float maxDamage, int minCooldownTicks, int maxPerPlayer,
	                         Collection<String> allowedMoves, Collection<String> allowedFinishers) {
		CustomStrikeRules.enabled = enabled;
		CustomStrikeRules.tpMultiplier = Double.isFinite(tpMultiplier) ? Math.max(0.0, tpMultiplier) : 1.0;
		float cap = Float.isFinite(maxDamage) ? maxDamage : CustomStrikes.MAX_DAMAGE;
		CustomStrikeRules.maxDamage = Math.max(CustomStrikes.MIN_DAMAGE, Math.min(CustomStrikes.MAX_DAMAGE, cap));
		CustomStrikeRules.minCooldownTicks = Math.max(CustomStrikes.DEFAULT_MIN_COOLDOWN_TICKS, minCooldownTicks);
		CustomStrikeRules.maxPerPlayer = Math.max(0, maxPerPlayer);
		CustomStrikeRules.allowedMoves = normalizeMoves(allowedMoves);
		CustomStrikeRules.allowedFinishers = normalizeFinishers(allowedFinishers);
		revision++;
	}

	/** Volta aos padroes do DMZ. */
	public static void reset() {
		apply(true, 1.0, CustomStrikes.MAX_DAMAGE, CustomStrikes.DEFAULT_MIN_COOLDOWN_TICKS, CustomStrikes.DEFAULT_MAX_PER_PLAYER,
				Collections.emptySet(), Collections.emptySet());
		personalLimit = CustomStrikes.DEFAULT_MAX_PER_PLAYER;
	}

	/**
	 * Servidor: limite por jogador decidido pelo addon (o ZE da mais ao VIP). Sem resolvedor, vale
	 * {@link #maxPerPlayer()} para todos.
	 */
	public static void setLimitResolver(ToIntFunction<ServerPlayer> resolver) {
		limitResolver = resolver;
	}

	public static int maxFor(ServerPlayer player) {
		if (limitResolver == null || player == null) return maxPerPlayer;
		try {
			return Math.max(0, limitResolver.applyAsInt(player));
		} catch (RuntimeException e) {
			LogUtil.error(Env.SERVER, "Custom strike limit resolver failed for {}: {}", player.getGameProfile().getName(), e.toString());
			return maxPerPlayer;
		}
	}

	public static void setRequestCooldownTicks(int ticks) {
		requestCooldownTicks = Math.max(0, ticks);
	}

	/** Servidor: false quando o jogador pediu de novo antes do tempo minimo (o pedido e ignorado, calado). */
	public static boolean tryRequest(ServerPlayer player) {
		int now = player.server.getTickCount();
		Integer last = LAST_REQUEST.get(player.getUUID());
		if (last != null && now >= last && now - last < requestCooldownTicks) return false;
		LAST_REQUEST.put(player.getUUID(), now);
		return true;
	}

	/**
	 * Client: a copia que veio do servidor. No mesmo processo do servidor (um jogador, LAN) as regras ja sao as dele;
	 * ai so o limite pessoal muda.
	 */
	public static void applyFromServer(boolean enabled, double tpMultiplier, float maxDamage, int minCooldownTicks, int limit,
	                                   String allowedMoves, String allowedFinishers) {
		if (ServerLifecycleHooks.getCurrentServer() == null) {
			apply(enabled, tpMultiplier, maxDamage, minCooldownTicks, limit, split(allowedMoves), split(allowedFinishers));
		}
		personalLimit = Math.max(0, limit);
		revision++;
	}

	/**
	 * Servidor: o client pediu as regras de novo (a tela do criador abriu). Responde com o limite de agora: no login o
	 * LuckPerms pode nao ter respondido ainda, e o VIP pode ter mudado no meio da sessao.
	 */
	public static void requestSync(ServerPlayer player) {
		int now = player.server.getTickCount();
		Integer last = LAST_RULES_REQUEST.get(player.getUUID());
		if (last != null && now >= last && now - last < RULES_REQUEST_COOLDOWN_TICKS) return;
		LAST_RULES_REQUEST.put(player.getUUID(), now);
		syncTo(player);
	}

	/** Client, ao sair do servidor. */
	public static void resetClient() {
		if (ServerLifecycleHooks.getCurrentServer() == null) reset();
		personalLimit = CustomStrikes.DEFAULT_MAX_PER_PLAYER;
		revision++;
	}

	private static List<String> split(String csv) {
		List<String> out = new ArrayList<>();
		if (csv == null || csv.isBlank()) return out;
		for (String part : csv.split(",")) {
			String key = part.trim();
			if (!key.isEmpty()) out.add(key);
		}
		return out;
	}

	private static Set<String> normalizeMoves(Collection<String> ids) {
		if (ids == null || ids.isEmpty()) return Collections.emptySet();
		Set<String> out = new LinkedHashSet<>();
		for (String id : ids) {
			CustomStrikes.Move move = CustomStrikes.Move.byId(id);
			if (move != null) out.add(move.id());
		}
		return out.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(out);
	}

	private static Set<String> normalizeFinishers(Collection<String> ids) {
		if (ids == null || ids.isEmpty()) return Collections.emptySet();
		Set<String> out = new LinkedHashSet<>();
		for (String id : ids) {
			CustomStrikes.Finisher finisher = CustomStrikes.Finisher.byId(id);
			if (finisher != null) out.add(finisher.id());
		}
		return out.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(out);
	}

	public static CustomStrikeRulesS2C toPacket(ServerPlayer player) {
		return new CustomStrikeRulesS2C(enabled, tpMultiplier, maxDamage, minCooldownTicks, maxFor(player),
				String.join(",", allowedMoves), String.join(",", allowedFinishers));
	}

	public static void syncTo(ServerPlayer player) {
		if (player != null) NetworkHandler.sendToPlayer(toPacket(player), player);
	}

	/** Manda as regras atuais para todo mundo online (o addon chama depois de recarregar o yml). */
	public static void syncToAll(MinecraftServer server) {
		if (server == null) return;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) syncTo(player);
	}

	@SubscribeEvent
	public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) syncTo(player);
	}

	@SubscribeEvent
	public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		LAST_REQUEST.remove(event.getEntity().getUUID());
		LAST_RULES_REQUEST.remove(event.getEntity().getUUID());
	}

	/** Para log e mensagens: "jab, punch". */
	public static String describe(Set<String> ids) {
		return ids.isEmpty() ? "all" : String.join(", ", ids).toLowerCase(Locale.ROOT);
	}
}
