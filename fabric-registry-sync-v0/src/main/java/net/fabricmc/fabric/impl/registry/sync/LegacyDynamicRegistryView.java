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

package net.fabricmc.fabric.impl.registry.sync;

import java.util.Optional;
import java.util.stream.Stream;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;

import net.fabricmc.fabric.api.event.registry.DynamicRegistryView;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;

@SuppressWarnings("deprecation")
public record LegacyDynamicRegistryView(net.fabricmc.fabric.api.registry.v1.DynamicRegistryView delegate) implements DynamicRegistryView {
	@Override
	public RegistryAccess asRegistryAccess() {
		return delegate.asRegistryAccess();
	}

	@Override
	public Stream<Registry<?>> stream() {
		return delegate.stream();
	}

	@Override
	public <T> Optional<Registry<T>> getOptional(ResourceKey<? extends Registry<? extends T>> registryRef) {
		return delegate.getOptional(registryRef);
	}

	@Override
	public <T> void registerEntryAdded(ResourceKey<? extends Registry<? extends T>> registryRef, RegistryEntryAddedCallback<T> callback) {
		delegate.<T>getOptional(registryRef).ifPresent(registry -> RegistryEntryAddedCallback.event(registry).register(callback));
	}
}
