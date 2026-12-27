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

package net.fabricmc.fabric.test.registry;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mojang.serialization.Lifecycle;
import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.sounds.SoundEvent;

import net.fabricmc.fabric.api.registry.v1.FabricRegistryBuilder;
import net.fabricmc.fabric.api.registry.v1.RegistryAttribute;
import net.fabricmc.fabric.api.registry.v1.RegistryAttributeHolder;
import net.fabricmc.fabric.impl.registry.FabricRegistryApiInit;
import net.fabricmc.loader.api.FabricLoader;

public class StandaloneRegistryTest {
	@Test
	void rejectDynamicRegistrySaveValidation() {
		RegistryAttributeHolder holder = RegistryAttributeHolder.get(Registries.DAMAGE_TYPE);
		assertThrows(IllegalStateException.class, () -> holder.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED));
		assertFalse(holder.hasAttribute(RegistryAttribute.SAVE_DATA_VALIDATED));
	}

	@Test
	void freezeWithoutRegistrySync() {
		assertFalse(FabricLoader.getInstance().isModLoaded("fabric-registry-sync-v0"));
		assertFalse(FabricLoader.getInstance().isModLoaded("fabric-networking-api-v1"));
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		new FabricRegistryApiInit().onInitialize();

		Identifier id = Identifier.fromNamespaceAndPath("test", "standalone");
		Registry<SoundEvent> copy = new MappedRegistry<>(Registries.SOUND_EVENT, Lifecycle.stable(), false);
		Registry.register(copy, id, SoundEvent.createVariableRangeEvent(id));
		assertFalse(RegistryAttributeHolder.get(BuiltInRegistries.SOUND_EVENT).hasAttribute(RegistryAttribute.MODDED));

		ResourceKey<Registry<String>> key = ResourceKey.createRegistryKey(id);
		Registry<String> registry = FabricRegistryBuilder.create(key).buildAndRegister();
		Registry.register(registry, id, "example");
		BuiltInRegistries.bootStrap();

		RegistryAttributeHolder holder = RegistryAttributeHolder.get(registry);
		assertThrows(IllegalStateException.class, () -> holder.addAttribute(RegistryAttribute.SYNCED));
		assertFalse(holder.hasAttribute(RegistryAttribute.SYNCED));
		assertThrows(IllegalStateException.class, () -> holder.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED));
	}
}
