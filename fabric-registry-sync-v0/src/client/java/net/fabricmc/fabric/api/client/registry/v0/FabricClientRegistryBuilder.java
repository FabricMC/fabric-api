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

package net.fabricmc.fabric.api.client.registry.v0;

import net.minecraft.core.DefaultedMappedRegistry;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.impl.registry.sync.RegistryAttributeImpl;

/// Used to create custom client registries, with specified registry attributes.
///
/// See the following example for creating a [Registry] of String objects.
///
/// ```java
///  ResourceKey<Registry<String>> key = ResourceKey.createRegistryKey(
///          ClientRegistries.ROOT_REGISTRY_NAME,
///          Identifier.fromNamespaceAndPath("modid", "custom_registry")
///  );
///  Registry<String> registry = FabricClientRegistryBuilder.create(key)
///          .buildAndRegister();
///  Registry.register(registry, Identifier.fromNamespaceAndPath("modid", "example"), "example");
/// ```
///
/// Registry keys must use [net.minecraft.client.core.registries.ClientRegistries#ROOT_REGISTRY_NAME] as their root.
///
/// @param <T> The type stored in the Registry
/// @param <R> The registry type
/// @deprecated Use [net.fabricmc.fabric.api.client.registry.v1.FabricClientRegistryBuilder] instead.
@Deprecated
public final class FabricClientRegistryBuilder<T, R extends WritableRegistry<T>> {
	/// Create a new [FabricClientRegistryBuilder], the registry has the [RegistryAttribute#MODDED] attribute by default.
	///
	/// @param registry The base registry type such as [net.minecraft.core.MappedRegistry] or [net.minecraft.core.DefaultedRegistry]
	/// @param <T> The type stored in the Registry
	/// @param <R> The registry type
	/// @return An instance of FabricClientRegistryBuilder
	/// @throws IllegalArgumentException if the registry key does not use the client registry root
	public static <T, R extends WritableRegistry<T>> FabricClientRegistryBuilder<T, R> from(R registry) {
		return new FabricClientRegistryBuilder<>(net.fabricmc.fabric.api.client.registry.v1.FabricClientRegistryBuilder.from(registry));
	}

	/// Create a new [FabricClientRegistryBuilder] using a [MappedRegistry], the registry has the [RegistryAttribute#MODDED] attribute by default.
	///
	/// @param key The registry's [ResourceKey]
	/// @param <T> The type stored in the Registry
	/// @return An instance of FabricClientRegistryBuilder
	/// @throws IllegalArgumentException if the registry key does not use the client registry root
	public static <T> FabricClientRegistryBuilder<T, MappedRegistry<T>> create(ResourceKey<Registry<T>> key) {
		return new FabricClientRegistryBuilder<>(net.fabricmc.fabric.api.client.registry.v1.FabricClientRegistryBuilder.create(key));
	}

	/// Create a new [FabricClientRegistryBuilder] using a [net.minecraft.core.DefaultedRegistry], the registry has the [RegistryAttribute#MODDED] attribute by default.
	///
	/// @param key The registry's [ResourceKey]
	/// @param defaultId The default registry id
	/// @param <T> The type stored in the Registry
	/// @return An instance of FabricClientRegistryBuilder
	/// @throws IllegalArgumentException if the registry key does not use the client registry root
	public static <T> FabricClientRegistryBuilder<T, DefaultedMappedRegistry<T>> createDefaulted(ResourceKey<Registry<T>> key, Identifier defaultId) {
		return new FabricClientRegistryBuilder<>(net.fabricmc.fabric.api.client.registry.v1.FabricClientRegistryBuilder.createDefaulted(key, defaultId));
	}

	private final net.fabricmc.fabric.api.client.registry.v1.FabricClientRegistryBuilder<T, R> delegate;

	private FabricClientRegistryBuilder(net.fabricmc.fabric.api.client.registry.v1.FabricClientRegistryBuilder<T, R> delegate) {
		this.delegate = delegate;
	}

	/// Add a [RegistryAttribute] to the registry.
	///
	/// Client registries only support [RegistryAttribute#MODDED].
	///
	/// @param attribute the [RegistryAttribute] to add to the registry
	/// @return the instance of [FabricClientRegistryBuilder]
	public FabricClientRegistryBuilder<T, R> attribute(RegistryAttribute attribute) {
		delegate.attribute(RegistryAttributeImpl.unwrap(attribute));
		return this;
	}

	/// Applies the attributes to the registry and registers it.
	/// @return the registry instance with the attributes applied
	/// @throws IllegalArgumentException if an attribute other than [RegistryAttribute#MODDED] was added
	public R buildAndRegister() {
		return delegate.buildAndRegister();
	}
}
