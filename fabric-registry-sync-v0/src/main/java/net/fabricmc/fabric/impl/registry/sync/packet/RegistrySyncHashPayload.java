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

package net.fabricmc.fabric.impl.registry.sync.packet;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;

import io.netty.buffer.ByteBuf;

import net.minecraft.core.Registry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.api.event.registry.RegistryAttributeHolder;
import net.fabricmc.fabric.impl.registry.sync.RegistryAttributeImpl;

public record RegistrySyncHashPayload(
		Map<Identifier, RegistryData> registryData,
		byte[] blockStateHash
) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<RegistrySyncHashPayload> ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("fabric", "registry/sync_hash"));
	private static final StreamCodec<ByteBuf, byte[]> SHA256_CODEC = ByteBufCodecs.fixedSizeByteArray(32);
	public static final StreamCodec<ByteBuf, RegistrySyncHashPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.map(LinkedHashMap::new, Identifier.STREAM_CODEC, RegistryData.STREAM_CODEC), RegistrySyncHashPayload::registryData,
			SHA256_CODEC, RegistrySyncHashPayload::blockStateHash,
			RegistrySyncHashPayload::new
	);

	public static RegistrySyncHashPayload createFromHashes(Map<Identifier, byte[]> registryHashes, byte[] blockStateHash) {
		return new RegistrySyncHashPayload(getRegistryDataMap(registryHashes), blockStateHash);
	}

	private static Map<Identifier, RegistryData> getRegistryDataMap(Map<Identifier, byte[]> registryHashes) {
		Map<Identifier, RegistryData> registryData = new LinkedHashMap<>();
		registryHashes.forEach((regId, hash) -> {
			ResourceKey<Registry<Object>> registryKey = ResourceKey.createRegistryKey(regId);
			RegistryAttributeImpl holder = (RegistryAttributeImpl) RegistryAttributeHolder.get(registryKey);
			EnumSet<RegistryAttribute> attributes = holder.getAttributes();
			registryData.put(regId, new RegistryData(attributes, hash));
		});
		return registryData;
	}

	@Override
	public Type<RegistrySyncHashPayload> type() {
		return ID;
	}

	public record RegistryData(
			EnumSet<RegistryAttribute> attributes,
			byte[] hash
	) {
		private static final StreamCodec<ByteBuf, EnumSet<RegistryAttribute>> ATTRIBUTES_CODEC = StreamCodec.of(RegistryData::encodeRegistryAttributes, RegistryData::decodeRegistryAttributes);
		static final StreamCodec<ByteBuf, RegistryData> STREAM_CODEC = StreamCodec.composite(
				ATTRIBUTES_CODEC, RegistryData::attributes,
				SHA256_CODEC, RegistryData::hash,
				RegistryData::new
		);

		private static void encodeRegistryAttributes(ByteBuf output, EnumSet<RegistryAttribute> attributes) {
			byte encoded = 0;

			// Only send the optional marker.
			if (attributes.contains(RegistryAttribute.OPTIONAL)) {
				encoded |= 0x1;
			}

			output.writeByte(encoded);
		}

		private static EnumSet<RegistryAttribute> decodeRegistryAttributes(ByteBuf input) {
			byte encoded = input.readByte();
			EnumSet<RegistryAttribute> attributes = EnumSet.noneOf(RegistryAttribute.class);

			if ((encoded & 0x1) != 0) {
				attributes.add(RegistryAttribute.OPTIONAL);
			}

			return attributes;
		}
	}
}
