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

import java.util.EnumSet;

import com.mojang.serialization.Lifecycle;

import net.minecraft.core.DefaultedMappedRegistry;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/// Creates custom registries with the specified attributes.
///
/// This example creates a synced [Registry] of strings and requires Fabric Registry Sync.
///
/// ```java
/// ResourceKey<Registry<String>> key = ResourceKey.createRegistryKey(
///         Identifier.fromNamespaceAndPath("modid", "custom_registry")
/// );
/// Registry<String> registry = FabricRegistryBuilder.create(key)
///         .attribute(RegistryAttribute.SYNCED)
///         .buildAndRegister();
/// ```
///
/// For registries outside the `minecraft` namespace, place tags under
/// `data/<tag namespace>/tags/<registry namespace>/<registry path>/`.
/// For the registry above, use `data/<tag namespace>/tags/modid/custom_registry/`.
///
/// @param <T> The type stored in the registry
/// @param <R> The registry type
public final class FabricRegistryBuilder<T, R extends WritableRegistry<T>> {
	/// Create a new [FabricRegistryBuilder].
	/// The registry has the [RegistryAttribute#MODDED] attribute by default.
	///
	/// @param registry The base registry type such as [net.minecraft.core.MappedRegistry] or [net.minecraft.core.DefaultedRegistry]
	/// @param <T> The type stored in the registry
	/// @param <R> The registry type
	/// @return An instance of FabricRegistryBuilder
	/// @throws IllegalArgumentException if the registry key does not use [Registries#ROOT_REGISTRY_NAME] as its root
	public static <T, R extends WritableRegistry<T>> FabricRegistryBuilder<T, R> from(R registry) {
		return new FabricRegistryBuilder<>(registry);
	}

	/// Create a new [FabricRegistryBuilder] using a [MappedRegistry].
	/// The registry has the [RegistryAttribute#MODDED] attribute by default.
	///
	/// @param key The registry's [ResourceKey]
	/// @param <T> The type stored in the registry
	/// @return An instance of FabricRegistryBuilder
	/// @throws IllegalArgumentException if the registry key does not use [Registries#ROOT_REGISTRY_NAME] as its root
	public static <T> FabricRegistryBuilder<T, MappedRegistry<T>> create(ResourceKey<Registry<T>> key) {
		return from(new MappedRegistry<>(key, Lifecycle.stable(), false));
	}

	/// Create a new [FabricRegistryBuilder] using a [net.minecraft.core.DefaultedRegistry].
	/// The registry has the [RegistryAttribute#MODDED] attribute by default.
	///
	/// @param key The registry's [ResourceKey]
	/// @param defaultId The default registry ID
	/// @param <T> The type stored in the registry
	/// @return An instance of FabricRegistryBuilder
	/// @throws IllegalArgumentException if the registry key does not use [Registries#ROOT_REGISTRY_NAME] as its root
	public static <T> FabricRegistryBuilder<T, DefaultedMappedRegistry<T>> createDefaulted(ResourceKey<Registry<T>> key, Identifier defaultId) {
		return from(new DefaultedMappedRegistry<T>(defaultId.toString(), key, Lifecycle.stable(), false));
	}

	private final R registry;
	private final EnumSet<RegistryAttribute> attributes = EnumSet.noneOf(RegistryAttribute.class);

	private FabricRegistryBuilder(R registry) {
		if (!registry.key().registry().equals(Registries.ROOT_REGISTRY_NAME)) {
			throw new IllegalArgumentException("Registry key must use " + Registries.ROOT_REGISTRY_NAME + " as its root: " + registry.key());
		}

		this.registry = registry;
		attribute(RegistryAttribute.MODDED);
	}

	/// Add a [RegistryAttribute] to the registry.
	///
	/// @param attribute the [RegistryAttribute] to add to the registry
	/// @return the instance of [FabricRegistryBuilder]
	public FabricRegistryBuilder<T, R> attribute(RegistryAttribute attribute) {
		attributes.add(attribute);
		return this;
	}

	/// Applies the attributes to the registry and registers it.
	///
	/// @return the registry instance with the attributes applied
	public R buildAndRegister() {
		final ResourceKey<?> key = registry.key();

		for (RegistryAttribute attribute : attributes) {
			RegistryAttributeHolder.get(key).addAttribute(attribute);
		}

		//noinspection unchecked
		BuiltInRegistries.BUILDER.registry.register((ResourceKey<WritableRegistry<?>>) key, registry, RegistrationInfo.BUILT_IN);

		return registry;
	}
}
