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

package net.fabricmc.fabric.impl.client.gametest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.impl.client.gametest.context.ClientGameTestContextImpl;
import net.fabricmc.fabric.impl.client.gametest.threading.ThreadingImpl;
import net.fabricmc.fabric.impl.client.gametest.util.ClientGameTestImpl;
import net.fabricmc.fabric.impl.client.gametest.util.WindowHooks;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;

public class FabricClientGameTestRunner {
	private static final String ENTRYPOINT_KEY = "fabric-client-gametest";

	public static EntrypointContainer<FabricClientGameTest> currentlyRunningGameTest = null;

	public static void start() {
		// make the game think the window is focused
		((WindowHooks) (Object) Minecraft.getInstance().getWindow()).fabric_focus();

		List<EntrypointContainer<FabricClientGameTest>> gameTests = getTestsToRun();

		ThreadingImpl.runTestThread(() -> {
			ClientGameTestContextImpl context = new ClientGameTestContextImpl();

			for (EntrypointContainer<FabricClientGameTest> gameTest : gameTests) {
				currentlyRunningGameTest = gameTest;

				try {
					ClientGameTestImpl.LOGGER.info("Running client gametest {}", gameTest.getDefinition());
					setupInitialGameTestState(context);
					gameTest.getEntrypoint().runTest(context);
					setupAndCheckFinalGameTestState(context);
				} finally {
					currentlyRunningGameTest = null;
				}
			}
		});
	}

	private static List<EntrypointContainer<FabricClientGameTest>> getTestsToRun() {
		List<EntrypointContainer<FabricClientGameTest>> gameTests = getTestsForMods();
		List<String> args = Arrays.asList(FabricLoader.getInstance().getLaunchArguments(true));
		int index = args.indexOf("--filter");

		if (index == -1) {
			return gameTests;
		}

		if (index + 1 == args.size() || args.get(index + 1).isBlank()) {
			throw new IllegalArgumentException("Expected a regular expression after --filter");
		}

		Pattern filter = Pattern.compile(args.get(index + 1));
		List<EntrypointContainer<FabricClientGameTest>> matches = gameTests.stream()
				.filter(test -> filter.matcher(test.getDefinition()).find())
				.toList();

		if (matches.isEmpty()) {
			throw new IllegalArgumentException("No client gametests matched --filter " + filter);
		}

		return matches;
	}

	private static List<EntrypointContainer<FabricClientGameTest>> getTestsForMods() {
		List<EntrypointContainer<FabricClientGameTest>> gameTests = FabricLoader.getInstance().getEntrypointContainers(ENTRYPOINT_KEY, FabricClientGameTest.class);
		String filter = System.getProperty(TestSystemProperties.MOD_ID_FILTER_PROPERTY);

		if (filter == null) {
			return gameTests;
		}

		List<String> modIds = Arrays.stream(filter.split(","))
				.map(String::trim)
				.filter(modId -> !modId.isEmpty())
				.peek(modId -> {
					if (!FabricLoader.getInstance().isModLoaded(modId)) {
						throw new IllegalArgumentException("Mod ID %s specified in game test filter '%s' is not loaded".formatted(modId, filter));
					}
				}).toList();

		if (modIds.isEmpty()) {
			throw new IllegalArgumentException("No valid mod IDs specified in the client game test filter");
		}

		List<EntrypointContainer<FabricClientGameTest>> filteredGameTests = new ArrayList<>();

		for (EntrypointContainer<FabricClientGameTest> gameTest : gameTests) {
			if (modIds.contains(gameTest.getProvider().getMetadata().getId())) {
				filteredGameTests.add(gameTest);
			}
		}

		if (filteredGameTests.isEmpty()) {
			throw new IllegalArgumentException("No tests found for the specified mod IDs: " + modIds);
		}

		return Collections.unmodifiableList(filteredGameTests);
	}

	private static void setupInitialGameTestState(ClientGameTestContext context) {
		context.restoreDefaultGameOptions();
	}

	private static void setupAndCheckFinalGameTestState(ClientGameTestContextImpl context) {
		context.getInput().clearKeysDown();
		context.runOnClient(client -> ((WindowHooks) (Object) client.getWindow()).fabric_resetSize());
		context.getInput().setCursorPos(context.computeOnClient(client -> client.getWindow().getScreenWidth()) * 0.5, context.computeOnClient(client -> client.getWindow().getScreenHeight()) * 0.5);

		if (ThreadingImpl.isServerRunning) {
			throw new AssertionError("Client gametest %s finished while a server is still running".formatted(currentlyRunningGameTest.getDefinition()));
		}

		context.runOnClient(client -> {
			if (client.level != null) {
				throw new AssertionError("Client gametest %s finished while still connected to a server".formatted(currentlyRunningGameTest.getDefinition()));
			}

			if (!(client.gui.screen() instanceof TitleScreen)) {
				throw new AssertionError("Client gametest %s did not finish on the title screen. Current screen %s".formatted(currentlyRunningGameTest.getDefinition(), client.gui.screen().getClass().getName()));
			}
		});
	}
}
