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

package net.fabricmc.fabric.impl.biome.modification.data;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.registry.RegistryCodecs;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.carver.ConfiguredCarver;

import net.fabricmc.fabric.api.biome.v1.BiomeModificationContext;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectionContext;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.fabricmc.fabric.api.biome.v1.data.BiomeModifier;

public record AddCarversBiomeModifier(RegistryEntryList<Biome> biomes, GenerationStep.Carver step, RegistryEntryList<ConfiguredCarver<?>> carvers) implements BiomeModifier {
	static final MapCodec<AddCarversBiomeModifier> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			RegistryCodecs.entryList(RegistryKeys.BIOME).fieldOf("biomes").forGetter(AddCarversBiomeModifier::biomes),
			GenerationStep.Carver.CODEC.optionalFieldOf("step", GenerationStep.Carver.AIR).forGetter(AddCarversBiomeModifier::step),
			RegistryCodecs.entryList(RegistryKeys.CONFIGURED_CARVER).fieldOf("carvers").forGetter(AddCarversBiomeModifier::carvers)
	).apply(instance, AddCarversBiomeModifier::new));

	@Override
	public MapCodec<? extends BiomeModifier> codec() {
		return CODEC;
	}

	@Override
	public ModificationPhase getPhase() {
		return ModificationPhase.ADDITIONS;
	}

	@Override
	public boolean matches(BiomeSelectionContext context) {
		return biomes.contains(context.getBiomeRegistryEntry());
	}

	@Override
	public void modify(BiomeSelectionContext selection, BiomeModificationContext context) {
		for (RegistryEntry<ConfiguredCarver<?>> carver : carvers) {
			context.getGenerationSettings().addCarver(step, carver.getKey().orElseThrow());
		}
	}
}
