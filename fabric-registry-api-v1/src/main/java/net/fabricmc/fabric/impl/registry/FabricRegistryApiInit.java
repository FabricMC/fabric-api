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

package net.fabricmc.fabric.impl.registry;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.registry.v1.RegistryAttribute;
import net.fabricmc.fabric.api.registry.v1.RegistryAttributeHolder;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;

public class FabricRegistryApiInit implements ModInitializer {
	public static boolean postBootstrap;

	public static void validateSyncSupport() {
		if (FabricLoader.getInstance().isModLoaded("fabric-registry-sync-v0")) {
			return;
		}

		List<Identifier> registries = new ArrayList<>();

		for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
			RegistryAttributeImpl attributes = RegistryAttributeImpl.getHolder(registry.key());
			// Attributes can still change after the registry itself is frozen.
			attributes.markSyncUnavailable();

			if (attributes.requiresSync()) {
				registries.add(registry.key().identifier());
			}
		}

		if (!registries.isEmpty()) {
			throw new IllegalStateException("The following modified registries require Fabric Registry Sync: " + registries);
		}
	}

	@Override
	public void onInitialize() {
		// Synced in ClientboundSoundPacket.
		RegistryAttributeHolder.get(BuiltInRegistries.SOUND_EVENT)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced with RegistryTagContainer from RegistryTagManager.
		RegistryAttributeHolder.get(BuiltInRegistries.FLUID)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED)
				.addAttribute(RegistryAttribute.SYNCED);

		// MobEffectInstance serialises with raw id.
		RegistryAttributeHolder.get(BuiltInRegistries.MOB_EFFECT)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced in ClientboundSectionBlocksUpdatePacket among other places, a pallet is used when saving.
		RegistryAttributeHolder.get(BuiltInRegistries.BLOCK)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced in ClientboundAddEntityPacket and RegistryTagManager
		RegistryAttributeHolder.get(BuiltInRegistries.ENTITY_TYPE)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced in RegistryTagManager
		RegistryAttributeHolder.get(BuiltInRegistries.ITEM)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced via ByteBufCodecs.registry
		RegistryAttributeHolder.get(BuiltInRegistries.POTION)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED)
				.addAttribute(RegistryAttribute.SYNCED);

		// Doesnt seem to be accessed apart from registering?
		RegistryAttributeHolder.get(BuiltInRegistries.CARVER_TYPE);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.FEATURE_TYPE);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.BLOCK_STATE_PROVIDER_TYPE);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.FOLIAGE_PLACER_TYPE);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.TRUNK_PLACER_TYPE);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.TREE_DECORATOR_TYPE);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.FEATURE_SIZE_TYPE);

		// Synced in ClientboundLevelParticlesPacket
		RegistryAttributeHolder.get(BuiltInRegistries.PARTICLE_TYPE)
				.addAttribute(RegistryAttribute.SYNCED);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.BIOME_SOURCE);

		// Synced. Vanilla uses raw ids in ClientboundBlockEntityDataPacket, and mods use the Vanilla syncing since 1.18
		RegistryAttributeHolder.get(BuiltInRegistries.BLOCK_ENTITY_TYPE)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced via ByteBufCodecs.registry
		RegistryAttributeHolder.get(BuiltInRegistries.CUSTOM_STAT)
				.addAttribute(RegistryAttribute.SYNCED);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.CHUNK_STATUS);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.STRUCTURE_TYPE);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.STRUCTURE_PIECE);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.RULE_TEST_TYPE);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.POS_RULE_TEST);

		RegistryAttributeHolder.get(BuiltInRegistries.STRUCTURE_PROCESSOR);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.STRUCTURE_POOL_ELEMENT);

		//  Uses the raw ID when syncing the command tree to the client
		RegistryAttributeHolder.get(BuiltInRegistries.COMMAND_ARGUMENT_TYPE)
				.addAttribute(RegistryAttribute.SYNCED);

		RegistryAttributeHolder.get(BuiltInRegistries.COMMAND_SUGGESTION_TYPE)
				.addAttribute(RegistryAttribute.SYNCED);

		RegistryAttributeHolder.get(BuiltInRegistries.CONTEXT_KEY_SET)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced in ClientboundOpenScreenPacket
		RegistryAttributeHolder.get(BuiltInRegistries.MENU)
				.addAttribute(RegistryAttribute.SYNCED);

		// Does not seem to be serialised, only queried by id. Not synced
		RegistryAttributeHolder.get(BuiltInRegistries.RECIPE_TYPE);

		// Synced by rawID in 24w03a+
		RegistryAttributeHolder.get(BuiltInRegistries.ATTRIBUTE)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced in ClientboundAwardStatsPacket
		RegistryAttributeHolder.get(BuiltInRegistries.STAT_TYPE)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced by rawID in EntityDataSerializers.VILLAGER_DATA
		RegistryAttributeHolder.get(BuiltInRegistries.VILLAGER_TYPE)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced by rawID in EntityDataSerializers.VILLAGER_DATA
		RegistryAttributeHolder.get(BuiltInRegistries.VILLAGER_PROFESSION)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED)
				.addAttribute(RegistryAttribute.SYNCED);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.POINT_OF_INTEREST_TYPE);

		// Serialised by string, doesnt seem to be synced
		RegistryAttributeHolder.get(BuiltInRegistries.MEMORY_MODULE_TYPE);

		// Doesnt seem to be serialised or synced.
		RegistryAttributeHolder.get(BuiltInRegistries.SENSOR_TYPE);

		// Doesnt seem to be serialised or synced.
		RegistryAttributeHolder.get(BuiltInRegistries.ACTIVITY);

		// Doesnt seem to be serialised or synced.
		RegistryAttributeHolder.get(BuiltInRegistries.LOOT_POOL_ENTRY_TYPE);

		// Doesnt seem to be serialised or synced.
		RegistryAttributeHolder.get(BuiltInRegistries.LOOT_FUNCTION_TYPE);

		// Doesnt seem to be serialised or synced.
		RegistryAttributeHolder.get(BuiltInRegistries.LOOT_CONDITION_TYPE);

		// Synced in TagManager::toPacket/fromPacket -> TagGroup::serialize/deserialize
		RegistryAttributeHolder.get(BuiltInRegistries.GAME_EVENT)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced by rawID in its serialization code.
		RegistryAttributeHolder.get(BuiltInRegistries.NUMBER_FORMAT_TYPE)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced by rawID.
		RegistryAttributeHolder.get(BuiltInRegistries.POSITION_SOURCE_TYPE)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced by rawID.
		RegistryAttributeHolder.get(BuiltInRegistries.DATA_COMPONENT_TYPE)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced by rawID.
		RegistryAttributeHolder.get(BuiltInRegistries.DATA_COMPONENT_PREDICATE_TYPE)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced by rawID.
		RegistryAttributeHolder.get(BuiltInRegistries.MAP_DECORATION_TYPE)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced via ByteBufCodecs.registry
		RegistryAttributeHolder.get(BuiltInRegistries.CONSUME_EFFECT_TYPE)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced via ByteBufCodecs.registryValue
		RegistryAttributeHolder.get(BuiltInRegistries.RECIPE_DISPLAY)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced via ByteBufCodecs.registryValue
		RegistryAttributeHolder.get(BuiltInRegistries.SLOT_DISPLAY)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced via ByteBufCodecs.registryValue
		RegistryAttributeHolder.get(BuiltInRegistries.RECIPE_BOOK_CATEGORY)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced via ByteBufCodecs.registryValue
		RegistryAttributeHolder.get(BuiltInRegistries.POINT_OF_INTEREST_TYPE)
				.addAttribute(RegistryAttribute.SYNCED);

		// Synced via ByteBufCodecs.registryValue
		RegistryAttributeHolder.get(BuiltInRegistries.DEBUG_SUBSCRIPTION)
				.addAttribute(RegistryAttribute.SYNCED);

		// ServerboundSetGameRulePacket switched from resource keys to registry IDs in 26.4.1-rc-4.
		// TODO Remove this once we drop support for versions below 26.4.1-rc-4.
		Version minecraftVersion = FabricLoader.getInstance()
				.getModContainer("minecraft")
				.orElseThrow()
				.getMetadata()
				.getVersion();

		try {
			if (minecraftVersion.compareTo(Version.parse("26.4.1-rc.4")) >= 0) {
				RegistryAttributeHolder.get(BuiltInRegistries.GAME_RULE)
						.addAttribute(RegistryAttribute.SYNCED);
			}
		} catch (VersionParsingException e) {
			throw new RuntimeException("Failed to parse Minecraft version: " + minecraftVersion, e);
		}

		// Required for save integrity
		RegistryAttributeHolder.get(Registries.BIOME)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);

		// Required for save integrity
		RegistryAttributeHolder.get(Registries.ENCHANTMENT)
				.addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
	}
}
