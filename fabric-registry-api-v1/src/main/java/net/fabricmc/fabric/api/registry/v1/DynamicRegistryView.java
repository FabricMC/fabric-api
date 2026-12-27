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

package net.fabricmc.fabric.api.registry.v1;

import java.util.Optional;
import java.util.stream.Stream;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;

/// A view of the registries being loaded, passed to [RegistryEvents#DYNAMIC_REGISTRY_SETUP].
///
/// @apiNote Each registry layer has its own view. For example, the
/// [net.minecraft.server.RegistryLayer#DIMENSIONS] layer does not include the biome registry.
@ApiStatus.NonExtendable
public interface DynamicRegistryView {
	/// @return a [RegistryAccess] instance representing the registry view
	RegistryAccess asRegistryAccess();

	/// @return the stream of registries that are currently being loaded
	Stream<Registry<?>> stream();

	/// Returns the registry identified by the resource key. This returns an empty optional if
	/// the key does not refer to a registry, or if the current combined registry layer being loaded
	/// does not contain the registry.
	///
	/// @param registryRef the key of the registry to get
	/// @return the registry, or [Optional#empty()] if the registry is not currently being loaded
	<T> Optional<Registry<T>> getOptional(ResourceKey<? extends Registry<? extends T>> registryRef);

	/// Registers a [RegistryEvents.EntryAdded] if the registry is present in this view.
	///
	/// @param registryRef the resource key of the registry to register the event to
	/// @param callback the callback of the event
	default <T> void registerEntryAdded(ResourceKey<? extends Registry<? extends T>> registryRef, RegistryEvents.EntryAdded<T> callback) {
		this.<T>getOptional(registryRef).ifPresent(registry -> RegistryEvents.entryAdded(registry).register(callback));
	}
}
