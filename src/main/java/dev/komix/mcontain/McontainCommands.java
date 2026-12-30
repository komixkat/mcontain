package dev.komix.mcontain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;
import static net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER;

import me.lucko.fabric.api.permissions.v0.Permissions;

public final class McontainCommands {

	private McontainCommands() {
	}

	private static final Predicate<CommandSourceStack> GAMEMASTER = Commands.hasPermission(new PermissionCheck.Require(COMMANDS_GAMEMASTER));


	// These are lists of Fabric Permissions API permission nodes that can be toggled to allow players to execute certain commands.
	// If you ever add new commands, you will need to add their respective permission nodes to these lists or make new ones.

	private static final List<Predicate<CommandSourceStack>> rootCommandPredicateChildren = generatePermissionPredicateList(new String[]{
		"mcontain.gate",
		"mcontain.jail",
		"mcontain.unjail",
		"mcontain.reload",
		"mcontain.status"
	});

	private static final List<Predicate<CommandSourceStack>> gateCommandPredicateChildren = generatePermissionPredicateList(new String[]{
		"mcontain.gate.disable",
		"mcontain.gate.verify",
		"mcontain.gate.unverify"
	});

	private static final List<Predicate<CommandSourceStack>> jailCommandPredicateChildren = generatePermissionPredicateList(new String[]{
		"mcontain.jail.save",
		"mcontain.jail.list",
		"mcontain.jail.clear"
	});

	/*
	 	For each new subcommand you will have to add a `.require(...)` with either `hasPermission(String permission)`
		or `itselfOrChildren(String permission, List children)`, if it has more subcommands, inside, in order for
		Permissions API permissions to work.
	*/

	public static void register(McontainMod mod, Object server) {
		CommandDispatcher dispatcher = (CommandDispatcher) Compat.findDispatcher(server);
		if (dispatcher == null) {
			McontainMod.log("dispatcher not found yet, will retry");
			return;
		}
		McontainMod.log("dispatcher found: " + dispatcher.getClass().getName());

		LiteralArgumentBuilder<CommandSourceStack> root = LiteralArgumentBuilder.<CommandSourceStack>literal("mcontain")
				.requires(itselfOrChildren("mcontain", combineLists(rootCommandPredicateChildren, gateCommandPredicateChildren, jailCommandPredicateChildren)));

		LiteralArgumentBuilder<CommandSourceStack> gate = LiteralArgumentBuilder.<CommandSourceStack>literal("gate")
				.requires(itselfOrChildren("mcontain.gate", gateCommandPredicateChildren))
				.executes(ctx -> gateSet(mod, ctx, 16))
				.then(RequiredArgumentBuilder.<CommandSourceStack, Integer>argument("radius", IntegerArgumentType.integer(1, 128))
						.executes(ctx -> gateSet(mod, ctx, IntegerArgumentType.getInteger(ctx, "radius"))));
		gate.then(LiteralArgumentBuilder.<CommandSourceStack>literal("disable")
				.requires(hasPermission("mcontain.gate.disable"))
				.executes(ctx -> gateUnset(mod, ctx)));
		gate.then(LiteralArgumentBuilder.<CommandSourceStack>literal("verify")
				.requires(hasPermission("mcontain.gate.verify"))
				.executes(ctx -> verify(mod, ctx, true, null))
				.then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("player", StringArgumentType.word())
						.executes(ctx -> verify(mod, ctx, true, StringArgumentType.getString(ctx, "player")))));
		gate.then(LiteralArgumentBuilder.<CommandSourceStack>literal("unverify")
				.requires(hasPermission("mcontain.gate.unverify"))
				.executes(ctx -> verify(mod, ctx, false, null))
				.then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("player", StringArgumentType.word())
						.executes(ctx -> verify(mod, ctx, false, StringArgumentType.getString(ctx, "player")))));
		root.then(gate);

		LiteralArgumentBuilder<CommandSourceStack> jail = LiteralArgumentBuilder.<CommandSourceStack>literal("jail")
				.requires(itselfOrChildren("mcontain.jail", jailCommandPredicateChildren));

		jail.then(LiteralArgumentBuilder.<CommandSourceStack>literal("save")
				.requires(hasPermission("mcontain.jail.save"))
				.then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("name", StringArgumentType.word())
						.executes(ctx -> jailSet(mod, ctx, mod.config.default_radius))
						.then(RequiredArgumentBuilder.<CommandSourceStack, Integer>argument("radius", IntegerArgumentType.integer(1, 128))
								.executes(ctx -> jailSet(mod, ctx, IntegerArgumentType.getInteger(ctx, "radius"))))));
		jail.then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("name", StringArgumentType.word())
				.then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("player", StringArgumentType.word())
						.executes(ctx -> jail(mod, ctx, 0))
						.then(RequiredArgumentBuilder.<CommandSourceStack, Integer>argument("minutes", IntegerArgumentType.integer(1, 525600))
								.executes(ctx -> jail(mod, ctx, IntegerArgumentType.getInteger(ctx, "minutes"))))));
		jail.then(LiteralArgumentBuilder.<CommandSourceStack>literal("list")
				.requires(hasPermission("mcontain.jail.list"))
				.executes(ctx -> jailList(mod, ctx)));
		jail.then(LiteralArgumentBuilder.<CommandSourceStack>literal("clear")
				.requires(hasPermission("mcontain.jail.clear"))
				.executes(ctx -> jailClear(mod, ctx)));
		root.then(jail);

		root.then(LiteralArgumentBuilder.<CommandSourceStack>literal("unjail")
				.requires(hasPermission("mcontain.unjail"))
				.then(RequiredArgumentBuilder.<CommandSourceStack, String>argument("player", StringArgumentType.word())
						.executes(ctx -> unjail(mod, ctx))));
		root.then(LiteralArgumentBuilder.<CommandSourceStack>literal("reload")
				.requires(hasPermission("mcontain.reload"))
				.executes(ctx -> reload(mod, ctx)));
		root.then(LiteralArgumentBuilder.<CommandSourceStack>literal("status")
				.requires(hasPermission("mcontain.status"))
				.executes(ctx -> status(mod, ctx)));

		dispatcher.register(root);
	}

	// Helper functions for command registration :)

	private static Predicate<CommandSourceStack> hasPermission(String permission) {
		return source -> Permissions.check(
					source,
					permission,
					GAMEMASTER.test(source)	// Fallback to vanilla permissions
				);
	}

	private static List<Predicate<CommandSourceStack>> generatePermissionPredicateList (String[] nodes) {
		return new ArrayList<String>(List.of (nodes))
		.stream()
		.map(s -> hasPermission(s))
		.collect(Collectors.toList());
	}

	private static Predicate<CommandSourceStack> itselfOrChildren(String permission, List<Predicate<CommandSourceStack>> children) {
		Predicate<CommandSourceStack> self = hasPermission(permission);
		return self.or(source -> children.stream().anyMatch(s -> s.test(source)));
	}

	private static <T> List<T> combineLists(List<T> ... lists) {
		return Stream.of(lists).flatMap(Collection::stream).collect(Collectors.toList());
	}



	private static int gateSet(McontainMod mod, CommandContext<CommandSourceStack> ctx, int radius) {
		mod.config.gate.enabled = true;
		mod.config.gate.radius = radius;
		mod.saveConfig();
		Object source = ctx.getSource();
		Object player = Compat.commandPlayer(source);
		if (player != null) {
			Compat.send(player, "Gate enabled at world spawn with radius " + radius);
		}
		return 1;
	}

	private static int gateUnset(McontainMod mod, CommandContext<CommandSourceStack> ctx) {
		mod.config.gate.enabled = false;
		mod.saveConfig();
		feedback(mod, ctx.getSource(), "Gate disabled. All players restored to survival.");
		return 1;
	}

	private static int verify(McontainMod mod, CommandContext<CommandSourceStack> ctx, boolean add, String targetName) {
		Object source = ctx.getSource();
		Object targetPlayer;
		if (targetName != null) {
			Object server = Compat.invoke(source, "getServer");
			targetPlayer = findPlayer(server, targetName);
			if (targetPlayer == null) {
				feedback(mod, source, "Player not found: " + targetName);
				return -1;
			}
		} else {
			targetPlayer = Compat.commandPlayer(source);
			if (targetPlayer == null) {
				return -1;
			}
		}
		String uuid = Compat.uuidOf(targetPlayer).toLowerCase(Locale.ROOT);
		boolean changed;
		if (add) {
			changed = !mod.config.verified.contains(uuid) && mod.config.verified.add(uuid);
		} else {
			changed = mod.config.verified.remove(uuid);
		}
		if (changed) {
			mod.saveConfig();
		}
		feedback(mod, source, (add ? "Verified " : "Unverified ") + Compat.displayName(targetPlayer));
		return 1;
	}

	private static int jailSet(McontainMod mod, CommandContext<CommandSourceStack> ctx, int radius) {
		Object source = ctx.getSource();
		Object player = Compat.commandPlayer(source);
		if (player == null) {
			McontainMod.log("jail save requires a player");
			return -1;
		}
		String name = StringArgumentType.getString(ctx, "name").toLowerCase(Locale.ROOT);
		McontainConfig.Jail jail = new McontainConfig.Jail();
		jail.x = Compat.xOf(player);
		jail.y = Compat.yOf(player);
		jail.z = Compat.zOf(player);
		jail.radius = radius;
		mod.config.jails.put(name, jail);
		mod.saveConfig();
		Compat.send(player, "Jail '" + name + "' set at " + Math.round(jail.x) + ", "
				+ Math.round(jail.y) + ", " + Math.round(jail.z) + " with radius " + radius);
		return 1;
	}

	private static int jail(McontainMod mod, CommandContext<CommandSourceStack> ctx, int minutes) {
		String jailName = StringArgumentType.getString(ctx, "name").toLowerCase(Locale.ROOT);
		McontainConfig.Jail jail = mod.config.jails.get(jailName);
		if (jail == null) {
			feedback(mod, ctx.getSource(), "No jail named '" + jailName + "'");
			return -1;
		}
		Object server = Compat.invoke(ctx.getSource(), "getServer");
		Object target = findPlayer(server, StringArgumentType.getString(ctx, "player"));
		if (target == null) {
			feedback(mod, ctx.getSource(), "Player not found");
			return -1;
		}
		McontainConfig.Sentence sentence = new McontainConfig.Sentence();
		sentence.jail = jailName;
		sentence.until = minutes > 0 ? System.currentTimeMillis() + minutes * 60_000L : 0L;
		mod.config.jailed.put(Compat.uuidOf(target), sentence);
		mod.saveConfig();
		Object overworld = Compat.overworld(server);
		Compat.setGameMode(target, "ADVENTURE");
		Compat.teleportPlayer(target, overworld, jail.x, jail.y, jail.z);
		Compat.send(target, minutes > 0
				? "You have been jailed in '" + jailName + "' for " + minutes + " minutes."
				: "You have been jailed in '" + jailName + "'.");
		feedback(mod, ctx.getSource(), "Jailed " + Compat.displayName(target) + " in '" + jailName + "'");
		return 1;
	}

	private static int unjail(McontainMod mod, CommandContext<CommandSourceStack> ctx) {
		Object server = Compat.invoke(ctx.getSource(), "getServer");
		Object target = findPlayer(server, StringArgumentType.getString(ctx, "player"));
		boolean removed = target != null && mod.config.jailed.remove(Compat.uuidOf(target)) != null;
		if (removed) {
			if ("ADVENTURE".equals(Compat.currentGameMode(target))) {
				Compat.setGameMode(target, "SURVIVAL");
			}
			Compat.send(target, "You have been unjailed.");
			mod.saveConfig();
		}
		feedback(mod, ctx.getSource(), removed ? "Unjailed " + Compat.displayName(target) + "." : "No current sentence for that player");
		return 1;
	}

	private static int jailList(McontainMod mod, CommandContext<CommandSourceStack> ctx) {
		Object source = ctx.getSource();
		Object player = Compat.commandPlayer(source);
		if (player == null) {
			return -1;
		}
		if (mod.config.jails.isEmpty()) {
			Compat.send(player, "No jail cells defined.");
		} else {
			Compat.send(player, "Cells: " + String.join(", ", mod.config.jails.keySet()));
		}
		if (mod.config.jailed.isEmpty()) {
			Compat.send(player, "No one is currently jailed.");
		} else {
			for (Map.Entry<String, McontainConfig.Sentence> entry : mod.config.jailed.entrySet()) {
				Compat.send(player, entry.getKey() + " is in '" + entry.getValue().jail + "'" + remaining(entry.getValue().until));
			}
		}
		return 1;
	}

	private static int jailClear(McontainMod mod, CommandContext<CommandSourceStack> ctx) {
		Object server = Compat.invoke(ctx.getSource(), "getServer");
		for (Object target : Compat.onlinePlayers(server)) {
			if (mod.config.jailed.remove(Compat.uuidOf(target)) != null) {
				if ("ADVENTURE".equals(Compat.currentGameMode(target))) {
					Compat.setGameMode(target, "SURVIVAL");
				}
				Compat.send(target, "You have been released.");
			}
		}
		mod.config.jailed.clear();
		mod.saveConfig();
		feedback(mod, ctx.getSource(), "All sentences cleared. Cells kept.");
		return 1;
	}

	private static int reload(McontainMod mod, CommandContext<CommandSourceStack> ctx) {
		mod.config = McontainConfig.load(mod.configFile());
		mod.saveConfig();
		feedback(mod, ctx.getSource(), "Config reloaded.");
		return 1;
	}

	private static int status(McontainMod mod, CommandContext<CommandSourceStack> ctx) {
		Object source = ctx.getSource();
		Object player = Compat.commandPlayer(source);
		if (player == null) {
			return -1;
		}
		String gateState = mod.config.gate.enabled
				? "enabled at world spawn, radius " + mod.config.gate.radius
				: "disabled";
		Compat.send(player, "Gate: " + gateState);
		Compat.send(player, "Verified: " + mod.config.verified.size() + ", jailed: " + mod.config.jailed.size());
		return 1;
	}

	private static String remaining(long until) {
		if (until <= 0) {
			return " (permanent)";
		}
		long minutes = Math.max(0, (until - System.currentTimeMillis()) / 60_000L);
		return " (" + minutes + " min left)";
	}

	private static Object findPlayer(Object server, String name) {
		Object playerList = Compat.invoke(server, "getPlayerList");
		Object target = Compat.invoke(playerList, "getPlayerByName", name);
		if (target == null && server != null) {
			for (Object p : Compat.onlinePlayers(server)) {
				if (Compat.nameOf(p).equalsIgnoreCase(name)) {
					return p;
				}
			}
		}
		return target;
	}

	private static void feedback(McontainMod mod, Object source, String message) {
		Object operator = Compat.commandPlayer(source);
		if (operator != null) {
			Compat.send(operator, message);
		} else {
			Object server = Compat.invoke(source, "getServer");
			Compat.broadcast(server, message);
		}
	}
}