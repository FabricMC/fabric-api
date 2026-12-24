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

package net.fabricmc.fabric.impl.client.registry.sync;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import org.jetbrains.annotations.VisibleForTesting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.impl.registry.sync.BlockStateData;
import net.fabricmc.fabric.impl.registry.sync.RegistrySyncManager;
import net.fabricmc.fabric.impl.registry.sync.RemapException;
import net.fabricmc.fabric.impl.registry.sync.RemappableRegistry;
import net.fabricmc.fabric.impl.registry.sync.packet.RegistrySyncDataPayload;
import net.fabricmc.fabric.impl.registry.sync.packet.RegistrySyncHashPayload;
import net.fabricmc.fabric.impl.registry.sync.packet.RequestFullDataPayload;
import net.fabricmc.fabric.impl.registry.sync.packet.SyncCompletePayload;

public final class ClientRegistrySyncHandler {
	private static final Logger LOGGER = LoggerFactory.getLogger(ClientRegistrySyncHandler.class);

	private ClientRegistrySyncHandler() {
	}

	public static void receiveSyncHashPacket(RegistrySyncHashPayload payload, ClientConfigurationNetworking.Context context) {
		if (!RegistrySyncManager.DEBUG && context.client().isLocalServer()) {
			context.responseSender().sendPacket(SyncCompletePayload.INSTANCE);
			return;
		}

		Map<Identifier, Object2IntMap<Identifier>> localRegistryMap = RegistrySyncManager.createAndPopulateRegistryMap();
		BlockStateData localBlockStateData = BlockStateData.fromRegistry(BuiltInRegistries.BLOCK);
		boolean blockStateDataMismatch = !Arrays.equals(payload.blockStateHash(), RegistrySyncManager.hashObject(BlockStateData.STREAM_CODEC, localBlockStateData));

		if (localRegistryMap == null) {
			// If we were synced with the server, the server shouldn't have sent anything at all... but it did.
			// Request full data for all the registries the server sent
			context.responseSender().sendPacket(new RequestFullDataPayload(payload.registryData().keySet().stream().toList(), blockStateDataMismatch));
			return;
		}

		try {
			checkMissingRegistries(payload);
		} catch (Throwable e) {
			LOGGER.error("Registry remapping failed!", e);
			context.responseSender().disconnect(getComponent(e));
			return;
		}

		// collect the registries where the hash mismatches, then ask the server for full information about those ones
		List<Identifier> mismatchingRegistries = new ArrayList<>();
		payload.registryData().forEach((registryId, registryData) -> {
			Object2IntMap<Identifier> localRegistry = localRegistryMap.get(registryId);

			if (localRegistry == null) {
				// registry should be optional - checked in checkMissingRegistries
				return;
			}

			if (!Arrays.equals(registryData.hash(), RegistrySyncManager.hashObject(RegistrySyncDataPayload::writeRegistryIds, localRegistry))) {
				mismatchingRegistries.add(registryId);
			}
		});

		if (mismatchingRegistries.isEmpty() && !blockStateDataMismatch) {
			// no mismatches - finish the registry sync straight away
			context.responseSender().sendPacket(SyncCompletePayload.INSTANCE);
		} else {
			context.responseSender().sendPacket(new RequestFullDataPayload(mismatchingRegistries, blockStateDataMismatch));
		}
	}

	public static void receiveSyncDataPacket(RegistrySyncDataPayload payload, ClientConfigurationNetworking.Context context) {
		if (!RegistrySyncManager.DEBUG && context.client().isLocalServer()) {
			context.responseSender().sendPacket(SyncCompletePayload.INSTANCE);
			return;
		}

		context.client().execute(() -> {
			try {
				apply(payload);
				context.responseSender().sendPacket(SyncCompletePayload.INSTANCE);
			} catch (Throwable e) {
				LOGGER.error("Registry remapping failed!", e);
				context.responseSender().disconnect(getComponent(e));
				return;
			}
		});
	}

	@VisibleForTesting
	public static void apply(RegistrySyncDataPayload data) throws RemapException {
		// First check that all of the data provided is valid before making any changes
		checkMissingEntries(data);

		for (Map.Entry<Identifier, Object2IntMap<Identifier>> entry : data.registryMap().entrySet()) {
			final Identifier registryId = entry.getKey();

			Registry<?> registry = BuiltInRegistries.REGISTRY.getValue(registryId);

			if (registry == null) {
				// registry should be optional - checked in checkMissingRegistries
				continue;
			}

			if (!(registry instanceof RemappableRegistry remappableRegistry)) {
				throw new RemapException("Registry " + registryId + " is not remappable");
			}

			remappableRegistry.remap(entry.getValue(), RemappableRegistry.RemapMode.REMOTE);
		}
	}

	@VisibleForTesting
	public static void checkMissingRegistries(RegistrySyncHashPayload data) throws RemapException {
		ArrayList<Identifier> missingRegistries = new ArrayList<>();
		data.registryData().forEach((registryId, registryData) -> {
			Registry<?> registry = BuiltInRegistries.REGISTRY.getValue(registryId);

			if (registry == null) {
				if (!registryData.attributes().contains(RegistryAttribute.OPTIONAL)) {
					missingRegistries.add(registryId);
				}
			}
		});

		if (!missingRegistries.isEmpty()) {
			// Print out details to the log
			LOGGER.error("Received unknown remote registries from server");

			for (Identifier registryId : missingRegistries) {
				LOGGER.error("Received unknown remote registry ({}) from server", registryId);
			}

			throw new RemapException(missingRegistriesError(missingRegistries));
		}
	}

	@VisibleForTesting
	public static void checkMissingEntries(RegistrySyncDataPayload data) throws RemapException {
		Map<Identifier, Object2IntMap<Identifier>> map = data.registryMap();
		Map<Identifier, List<Identifier>> missingEntries = new HashMap<>();

		for (Identifier registryId : map.keySet()) {
			final Object2IntMap<Identifier> remoteRegistry = map.get(registryId);
			Registry<?> registry = BuiltInRegistries.REGISTRY.getValue(registryId);

			if (registry == null) {
				// registry should be optional - checked in checkMissingRegistries
				continue;
			}

			for (Identifier remoteId : remoteRegistry.keySet()) {
				if (!registry.containsKey(remoteId)) {
					// Found a holder from the server that is missing on the client
					missingEntries.computeIfAbsent(registryId, i -> new ArrayList<>()).add(remoteId);
				}
			}
		}

		if (!missingEntries.isEmpty()) {
			// Print out details to the log
			LOGGER.error("Received unknown remote registry entries from server");

			for (Map.Entry<Identifier, List<Identifier>> entry : missingEntries.entrySet()) {
				for (Identifier identifier : entry.getValue()) {
					LOGGER.error("Registry entry ({}) is missing from local registry ({})", identifier, entry.getKey());
				}
			}

			throw new RemapException(missingEntriesError(missingEntries));
		}

		if (!data.blockStateData().isEmpty()) {
			BlockStateData.fromRegistry(BuiltInRegistries.BLOCK).checkMismatches(BuiltInRegistries.BLOCK, data.blockStateData());
		}
	}

	private static Component missingRegistriesError(List<Identifier> missingRegistries) {
		MutableComponent component = Component.empty();

		final int count = missingRegistries.size();

		if (count == 1) {
			component = component.append(Component.translatable("fabric-registry-sync-v0.unknown-registry.title.singular"));
		} else {
			component = component.append(Component.translatable("fabric-registry-sync-v0.unknown-registry.title.plural", count));
		}

		component = component.append(Component.translatable("fabric-registry-sync-v0.unknown-registry.subtitle.1").withStyle(ChatFormatting.GREEN));
		component = component.append(Component.translatable("fabric-registry-sync-v0.unknown-registry.subtitle.2"));

		final int toDisplay = 4;

		for (int i = 0; i < Math.min(missingRegistries.size(), toDisplay); i++) {
			component = component.append(Component.literal(missingRegistries.get(i).toString()).withStyle(ChatFormatting.YELLOW));
			component = component.append(CommonComponents.NEW_LINE);
		}

		if (missingRegistries.size() > toDisplay) {
			component = component.append(Component.translatable("fabric-registry-sync-v0.unknown-registry.footer", missingRegistries.size() - toDisplay));
		}

		return component;
	}

	private static Component missingEntriesError(Map<Identifier, List<Identifier>> missingEntries) {
		MutableComponent component = Component.empty();

		final int count = missingEntries.values().stream().mapToInt(List::size).sum();

		if (count == 1) {
			component = component.append(Component.translatable("fabric-registry-sync-v0.unknown-remote.title.singular"));
		} else {
			component = component.append(Component.translatable("fabric-registry-sync-v0.unknown-remote.title.plural", count));
		}

		component = component.append(Component.translatable("fabric-registry-sync-v0.unknown-remote.subtitle.1").withStyle(ChatFormatting.GREEN));
		component = component.append(Component.translatable("fabric-registry-sync-v0.unknown-remote.subtitle.2"));

		final int toDisplay = 4;
		// Get the distinct missing namespaces
		final List<String> namespaces = missingEntries.values().stream()
				.flatMap(List::stream)
				.map(Identifier::getNamespace)
				.distinct()
				.sorted()
				.toList();

		for (int i = 0; i < Math.min(namespaces.size(), toDisplay); i++) {
			component = component.append(Component.literal(namespaces.get(i)).withStyle(ChatFormatting.YELLOW));
			component = component.append(CommonComponents.NEW_LINE);
		}

		if (namespaces.size() > toDisplay) {
			component = component.append(Component.translatable("fabric-registry-sync-v0.unknown-remote.footer", namespaces.size() - toDisplay));
		}

		return component;
	}

	private static Component getComponent(Throwable e) {
		if (e instanceof RemapException remapException) {
			final Component component = remapException.getComponent();

			if (component != null) {
				return component;
			}
		} else if (e instanceof CompletionException completionException) {
			return getComponent(completionException.getCause());
		}

		return Component.literal("Registry remapping failed: " + e.getMessage());
	}
}
