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

package net.fabricmc.fabric.test.biome;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import net.minecraft.entity.EntityType;
import net.minecraft.registry.RegistryEntryLookup;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.util.Identifier;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.SpawnSettings;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.carver.ConfiguredCarver;
import net.minecraft.world.gen.carver.ConfiguredCarvers;
import net.minecraft.world.gen.feature.PlacedFeature;

import net.fabricmc.fabric.api.biome.v1.data.BiomeModifier;
import net.fabricmc.fabric.api.biome.v1.data.BiomeModifiers;
import net.fabricmc.fabric.api.datagen.v1.FabricDataOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricDynamicRegistryProvider;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions;

public class WorldgenProvider extends FabricDynamicRegistryProvider {
	public WorldgenProvider(FabricDataOutput output, CompletableFuture<RegistryWrapper.WrapperLookup> registriesFuture) {
		super(output, registriesFuture);
	}

	@Override
	protected void configure(RegistryWrapper.WrapperLookup registries, Entries entries) {
		entries.addAll(registries.getWrapperOrThrow(RegistryKeys.BIOME));
		entries.addAll(registries.getWrapperOrThrow(RegistryKeys.PLACED_FEATURE));
		entries.addAll(registries.getWrapperOrThrow(RegistryKeys.CONFIGURED_FEATURE));

		RegistryEntryList<Biome> biomes = RegistryEntryList.of(registries.getWrapperOrThrow(RegistryKeys.BIOME).getOrThrow(TestBiomes.EXAMPLE_BIOME));
		RegistryEntryLookup<PlacedFeature> features = registries.getWrapperOrThrow(RegistryKeys.PLACED_FEATURE);
		RegistryEntryLookup<ConfiguredCarver<?>> carvers = registries.getWrapperOrThrow(RegistryKeys.CONFIGURED_CARVER);
		entries.add(modifierKey("add_features"), BiomeModifiers.addFeatures(biomes,
				RegistryEntryList.of(features.getOrThrow(DataGeneratorEntrypoint.PLACED_COMMON_DESERT_WELL)), GenerationStep.Feature.SURFACE_STRUCTURES));
		entries.add(modifierKey("remove_features"), BiomeModifiers.removeFeatures(biomes,
				RegistryEntryList.of(features.getOrThrow(DataGeneratorEntrypoint.PLACED_COMMON_ORE)), List.of(GenerationStep.Feature.UNDERGROUND_ORES)));
		entries.add(modifierKey("add_spawns"), BiomeModifiers.addSpawns(biomes,
				List.of((new SpawnSettings.SpawnEntry(EntityType.COW, 10, 2, 2)))));
		entries.add(modifierKey("remove_spawns"), BiomeModifiers.removeSpawns(biomes, RegistryEntryList.of(EntityType.ZOMBIE.getRegistryEntry())));
		entries.add(modifierKey("add_carvers"), BiomeModifiers.addCarvers(biomes, RegistryEntryList.of(carvers.getOrThrow(ConfiguredCarvers.CAVE))));
		entries.add(modifierKey("remove_carvers"), BiomeModifiers.removeCarvers(biomes, RegistryEntryList.of(carvers.getOrThrow(ConfiguredCarvers.CANYON))));
		entries.add(modifierKey("none"), BiomeModifiers.none());

		entries.add(modifierKey("disabled"), BiomeModifiers.addSpawns(biomes,
				List.of((new SpawnSettings.SpawnEntry(EntityType.PIG, 10, 1, 1)))), ResourceConditions.alwaysFalse());
	}

	private static RegistryKey<BiomeModifier> modifierKey(String path) {
		return RegistryKey.of(BiomeModifiers.REGISTRY_KEY, Identifier.of(FabricBiomeTest.MOD_ID, path));
	}

	@Override
	public String getName() {
		return "Fabric Biome Testmod";
	}
}
