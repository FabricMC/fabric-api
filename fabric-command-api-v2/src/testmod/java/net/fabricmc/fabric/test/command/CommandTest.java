/*
 * Copyright (c) 2016, 2017, 2018, 2019 FabricMC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package net.fabricmc.fabric.test.command;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.tree.CommandNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.command.v2.EntitySelectorOptionRegistry;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.mixin.command.CommandBoxAccessor;

public final class CommandTest implements ModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger(CommandTest.class);
	static final Identifier SELECTOR_ID = Identifier.fromNamespaceAndPath("fabric-command-api-v2-testmod", "min_health");
	private static final SimpleCommandExceptionType WRONG_SIDE_SHOULD_BE_INTEGRATED = new SimpleCommandExceptionType(Component.literal("This command was registered incorrectly. Should only be present on an integrated server but was ran on a dedicated server!"));
	private static final SimpleCommandExceptionType WRONG_SIDE_SHOULD_BE_DEDICATED = new SimpleCommandExceptionType(Component.literal("This command was registered incorrectly. Should only be present on an dedicated server but was ran on an integrated server!"));

	@Override
	public void onInitialize() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> {
			// A command that exists on both types of servers
			dispatcher.register(literal("fabric_common_test_command").executes(this::executeCommonCommand));

			if (selection.includeDedicated) {
				// The command here should only be present on a dedicated server
				dispatcher.register(literal("fabric_dedicated_test_command").executes(this::executeDedicatedCommand));
			}

			if (selection.includeIntegrated) {
				// The command here should only be present on an integrated server
				dispatcher.register(literal("fabric_integrated_test_command").executes(this::executeIntegratedCommand));
			}

			try {
				dispatcher.register(literal("failure_due_require").requires(ctx -> false));
				throw new RuntimeException("Failed to validate requirement");
			} catch (UnsupportedOperationException exception) {
				LOGGER.info("Successfully failed a requirement check!", exception);
			}

			try {
				dispatcher.register(literal("failure_due_suggestion").then(argument("fail", StringArgument.word())
						.suggests((_, builder) -> builder.buildFuture())));
				throw new RuntimeException("Failed to suggestion requirement");
			} catch (UnsupportedOperationException exception) {
				LOGGER.info("Successfully failed a suggestion check!", exception);
			}

			try {
				dispatcher.register(literal("failure_due_argument").then(argument("fail", DoubleArgumentType.doubleArg())));
				throw new RuntimeException("Failed to validate argument type");
			} catch (UnsupportedOperationException exception) {
				LOGGER.info("Successfully failed a argument type check!", exception);
			}
		});

		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			// Verify the commands actually exist in the command dispatcher.
			final boolean dedicated = server.isDedicatedServer();
			final CommandBoxAccessor<?> accessor = (CommandBoxAccessor<?>) server.getCommands().suggestionBox();
			final CommandNode<?> rootNode = accessor.fabric_getDispatcher().getRoot();

			// Now we climb the tree
			final CommandNode<?> fabricCommonTestCommand = rootNode.getChild("fabric_common_test_command");
			final CommandNode<?> fabricDedicatedTestCommand = rootNode.getChild("fabric_dedicated_test_command");
			final CommandNode<?> fabricIntegratedTestCommand = rootNode.getChild("fabric_integrated_test_command");

			// Verify the common command exists
			if (fabricCommonTestCommand == null) {
				throw new AssertionError("Expected to find 'fabric_common_test_command' on the server's command dispatcher. But it was not found.");
			}

			if (dedicated) {
				// Verify we don't have the integrated command
				if (fabricIntegratedTestCommand != null) {
					throw new AssertionError("Found 'fabric_integrated_test_command' on the dedicated server's command dispatcher. This should not happen!");
				}

				// Verify we have the dedicated command
				if (fabricDedicatedTestCommand == null) {
					throw new AssertionError("Expected to find 'fabric_dedicated_test_command' on the dedicated server's command dispatcher. But it was not found.");
				}
			} else {
				// Verify we don't have the dedicated command
				if (fabricDedicatedTestCommand != null) {
					throw new AssertionError("Found 'fabric_dedicated_test_command' on the integrated server's command dispatcher. This should not happen!");
				}

				// Verify we have the integrated command
				if (fabricIntegratedTestCommand == null) {
					throw new AssertionError("Expected to find 'fabric_integrated_test_command' on the integrated server's command dispatcher. But it was not found.");
				}
			}

			// Success!
			CommandTest.LOGGER.info("The command tests have passed! Please make sure you execute the three commands for extra safety.");
		});

		EntitySelectorOptionRegistry.registerNonRepeatable(
				SELECTOR_ID,
				Component.literal("Minimum entity health"),
				(parser) -> {
					final float minHealth = parser.getReader().readFloat();

					if (minHealth > 0) {
						parser.addPredicate((entity) -> entity instanceof LivingEntity livingEntity && livingEntity.getHealth() >= minHealth);
					}
				}
		);
	}

	private int executeCommonCommand(CommandContext<CommandSourceStack> context) {
		final CommandSourceStack source = context.getSource();
		source.sendSuccess(() -> Component.literal("Common test command is working."), false);
		source.sendSuccess(() -> Component.literal("Server Is Dedicated: " + source.getServer().isDedicatedServer()), false);

		return 1;
	}

	private int executeDedicatedCommand(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		final CommandSourceStack source = context.getSource();

		if (!source.getServer().isDedicatedServer()) {
			throw WRONG_SIDE_SHOULD_BE_DEDICATED.create();
		}

		source.sendSuccess(() -> Component.literal("Dedicated test command is working."), false);
		source.sendSuccess(() -> Component.literal("Server Is Dedicated: " + source.getServer().isDedicatedServer()), false);

		return 1;
	}

	private int executeIntegratedCommand(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		final CommandSourceStack source = context.getSource();

		if (source.getServer().isDedicatedServer()) {
			throw WRONG_SIDE_SHOULD_BE_INTEGRATED.create();
		}

		source.sendSuccess(() -> Component.literal("Integrated test command is working."), false);
		source.sendSuccess(() -> Component.literal("Server Is Integrated: " + !source.getServer().isDedicatedServer()), false);

		return 1;
	}
}
