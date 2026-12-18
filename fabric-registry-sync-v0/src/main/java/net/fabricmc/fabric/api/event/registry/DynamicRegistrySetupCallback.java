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

package net.fabricmc.fabric.api.event.registry;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.impl.registry.sync.LegacyDynamicRegistryView;
import net.fabricmc.fabric.impl.registry.sync.LegacyRegistryEvent;

/**
 * This event gets triggered before a dynamic registry is being loaded.
 * Therefore, this is the ideal place to register callbacks to dynamic registries.
 * For example, the following code is used to register a callback that gets triggered for any registered Biome:
 *
 * <pre>
 * {@code
 * DynamicRegistrySetupCallback.EVENT.register(registryView -> {
 *     registryView.registerEntryAdded(Registries.BIOME, (rawId, id, object) -> {
 *         // Do something
 *     });
 * });
 * }
 * </pre>
 *
 * @see DynamicRegistryView
 * @see net.minecraft.server.RegistryLayer
 *
 * @deprecated Use {@link net.fabricmc.fabric.api.registry.v1.DynamicRegistrySetupCallback} instead.
 */
@Deprecated
@FunctionalInterface
public interface DynamicRegistrySetupCallback extends net.fabricmc.fabric.api.registry.v1.DynamicRegistrySetupCallback {
	void onRegistrySetup(DynamicRegistryView registryView);

	@Override
	default void onRegistrySetup(net.fabricmc.fabric.api.registry.v1.DynamicRegistryView registryView) {
		onRegistrySetup(new LegacyDynamicRegistryView(registryView));
	}

	Event<DynamicRegistrySetupCallback> EVENT = new LegacyRegistryEvent<>(
			net.fabricmc.fabric.api.registry.v1.DynamicRegistrySetupCallback.EVENT,
			invoker -> invoker::onRegistrySetup
	);
}
