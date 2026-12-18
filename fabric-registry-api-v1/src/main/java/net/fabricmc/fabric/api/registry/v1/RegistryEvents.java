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

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.impl.registry.ListenableRegistry;

/// Events for loading registries and registering entries.
public final class RegistryEvents {
	private RegistryEvents() {
	}

	/// Called before a batch of dynamic registries is loaded from resources.
	/// This can run on the loading executor. It does not run for registries received over the network.
	///
	/// Each view contains only the registries being loaded in that batch.
	///
	/// ```java
	/// RegistryEvents.DYNAMIC_REGISTRY_SETUP.register(view -> {
	///     view.registerEntryAdded(Registries.BIOME, entry -> {
	///         // Handle the biome at entry.key() using entry.value().
	///     });
	/// });
	/// ```
	public static final Event<DynamicRegistrySetup> DYNAMIC_REGISTRY_SETUP = EventFactory.create(DynamicRegistrySetup.class);

	/// Returns the event fired for future additions to the given registry.
	///
	/// To also receive existing entries, use [#onEachEntry].
	///
	/// @param registry the registry to listen to
	/// @param <T> the registry's entry type
	/// @return the entry added event for this registry
	public static <T> Event<EntryAdded<T>> entryAdded(Registry<T> registry) {
		return ListenableRegistry.get(registry).fabric_getAddObjectEvent();
	}

	/// Registers a listener for future entries and immediately calls it for each existing entry.
	/// If the listener registers another entry, it is called recursively for that entry.
	///
	/// @param registry the registry to listen to
	/// @param listener the listener for existing and future entries
	/// @param <T> the registry's entry type
	public static <T> void onEachEntry(Registry<T> registry, EntryAdded<T> listener) {
		entryAdded(registry).register(listener);
		// Snapshot the entries so the listener can register more while iterating.
		registry.listElements().toList().forEach(listener::onEntryAdded);
	}

	/// A listener for [#entryAdded] and [#onEachEntry].
	///
	/// @param <T> the registry's entry type
	@FunctionalInterface
	public interface EntryAdded<T> {
		/// Called with the registered entry.
		void onEntryAdded(Holder.Reference<T> entry);
	}

	/// A listener for [#DYNAMIC_REGISTRY_SETUP].
	@FunctionalInterface
	public interface DynamicRegistrySetup {
		/// Called with a view of the registries about to be loaded.
		void onRegistrySetup(DynamicRegistryView registryView);
	}
}
