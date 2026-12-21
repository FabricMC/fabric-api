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

import net.minecraft.core.registries.Registries;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.registry.v1.RegistryAttribute;
import net.fabricmc.fabric.api.registry.v1.RegistryAttributeHolder;
import net.fabricmc.fabric.impl.registry.sync.packet.RegistrySyncPayload;

public class FabricRegistryInit implements ModInitializer {
	private static final int MAX_PACKET_SIZE = Integer.getInteger("fabric.registry.sync.max_packet_size", 128 * 1024 * 1024);

	@Override
	public void onInitialize() {
		PayloadTypeRegistry.serverboundConfiguration().register(SyncCompletePayload.ID, SyncCompletePayload.CODEC);
		PayloadTypeRegistry.clientboundConfiguration().registerLarge(RegistrySyncPayload.ID, RegistrySyncPayload.CODEC, MAX_PACKET_SIZE);

		ServerConfigurationConnectionEvents.BEFORE_CONFIGURE.register(RegistrySyncManager::configureClient);
		ServerConfigurationNetworking.registerGlobalReceiver(SyncCompletePayload.ID, (payload, context) -> {
			context.packetListener().completeTask(RegistrySyncManager.SyncConfigurationTask.KEY);
		});

		RegistryAttributeHolder.get(Registries.FLUID).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.MOB_EFFECT).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.BLOCK).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.ENTITY_TYPE).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.ITEM).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.POTION).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.BLOCK_ENTITY_TYPE).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.ATTRIBUTE).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.VILLAGER_TYPE).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.VILLAGER_PROFESSION).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.DATA_COMPONENT_TYPE).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.MAP_DECORATION_TYPE).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.BIOME).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
		RegistryAttributeHolder.get(Registries.ENCHANTMENT).addAttribute(RegistryAttribute.SAVE_DATA_VALIDATED);
	}
}
