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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.Property;

public final class BlockStateData {
	private static final Logger LOGGER = LoggerFactory.getLogger(BlockStateData.class);

	public static final StreamCodec<ByteBuf, BlockStateData> STREAM_CODEC = StreamCodec.composite(
			PropertyRef.STREAM_CODEC.apply(ByteBufCodecs.list()), data -> data.properties,
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.<ByteBuf, Integer, IntList>collection(IntArrayList::new, 256)).apply(ByteBufCodecs.list()), data -> data.blockProperties,
			BlockStateData::new
	);
	public static final BlockStateData EMPTY = new BlockStateData(List.of(), List.of());

	private final List<PropertyRef> properties;
	private final List<IntList> blockProperties;

	private BlockStateData(List<PropertyRef> properties, List<IntList> blockProperties) {
		this.properties = properties;
		this.blockProperties = blockProperties;
	}

	public static BlockStateData fromRegistry(Registry<Block> registry) {
		// sort the blocks in order of registry key, so that a reordering doesn't affect the block state data hash
		List<Block> sortedBlocks = registry.stream().sorted(Comparator.comparing(registry::getKey)).toList();

		List<PropertyRef> properties = new ArrayList<>();
		Object2IntMap<PropertyRef> propertyIds = new Object2IntOpenHashMap<>();
		List<IntList> blockProperties = new ArrayList<>();

		for (Block block : sortedBlocks) {
			IntList propertiesOfBlock = new IntArrayList();

			for (Property<?> property : block.getStateDefinition().getProperties()) {
				int propertyId = propertyIds.computeIfAbsent(PropertyRef.fromProperty(property), (PropertyRef ref) -> {
					properties.add(ref);
					return propertyIds.size();
				});
				propertiesOfBlock.add(propertyId);
			}

			blockProperties.add(propertiesOfBlock);
		}

		return new BlockStateData(properties, blockProperties);
	}

	public boolean isEmpty() {
		return blockProperties.isEmpty();
	}

	public void checkMismatches(Registry<Block> registry, BlockStateData remoteData) throws RemapException {
		if (blockProperties.size() != remoteData.blockProperties.size()) {
			// This shouldn't happen. The block registry is checked for mismatches beforehand.
			// Can only happen if the server illegally doesn't notify of a block registry mismatch,
			// or illegally sends the wrong number of block states.
			throw new RemapException("Server sent wrong number of blocks in block state list");
		}

		List<Identifier> sortedBlocks = registry.keySet().stream().sorted().toList();

		if (sortedBlocks.size() != blockProperties.size()) {
			// This *really* shouldn't happen. This BlockStateData was created from the block registry
			throw new IllegalStateException("BlockStateData has wrong number of blocks");
		}

		List<NamesMismatch> namesMismatches = new ArrayList<>();
		List<ValuesMismatch> valuesMismatches = new ArrayList<>();

		for (int i = 0; i < sortedBlocks.size(); i++) {
			Identifier blockId = sortedBlocks.get(i);
			IntList localPropertyIds = blockProperties.get(i);
			IntList remotePropertyIds = remoteData.blockProperties.get(i);

			List<PropertyRef> localProperties = new ArrayList<>();
			List<String> localPropertyNames = new ArrayList<>();

			for (int j = 0; j < localPropertyIds.size(); j++) {
				PropertyRef property = properties.get(localPropertyIds.getInt(j));
				localProperties.add(property);
				localPropertyNames.add(property.name);
			}

			List<PropertyRef> remoteProperties = new ArrayList<>();
			List<String> remotePropertyNames = new ArrayList<>();

			for (int j = 0; j < remotePropertyIds.size(); j++) {
				PropertyRef property = remoteData.properties.get(remotePropertyIds.getInt(j));
				remoteProperties.add(property);
				remotePropertyNames.add(property.name);
			}

			if (!localPropertyNames.equals(remotePropertyNames)) {
				namesMismatches.add(new NamesMismatch(blockId, localPropertyNames, remotePropertyNames));
			} else {
				for (int j = 0; j < localProperties.size(); j++) {
					List<String> localValues = localProperties.get(j).validValues;
					List<String> remoteValues = remoteProperties.get(j).validValues;

					if (!localValues.equals(remoteValues)) {
						valuesMismatches.add(new ValuesMismatch(blockId, localProperties.get(j).name, localValues, remoteValues));
					}
				}
			}
		}

		// Print out details to the log
		if (!namesMismatches.isEmpty()) {
			LOGGER.error("Received block state property mismatches from the server");

			for (NamesMismatch mismatch : namesMismatches) {
				LOGGER.error("Block ({}) has properties {} on the client but {} on the server", mismatch.blockId, mismatch.localNames, mismatch.remoteNames);
			}
		}

		if (!valuesMismatches.isEmpty()) {
			LOGGER.error("Received block state property value mismatches from the server");

			for (ValuesMismatch mismatch : valuesMismatches) {
				LOGGER.error("Property ({}) of block ({}) has values {} on the client but {} on the server", mismatch.propertyName, mismatch.blockId, mismatch.localValues, mismatch.remoteValues);
			}
		}

		if (!namesMismatches.isEmpty()) {
			throw new RemapException(namesMismatchError(namesMismatches));
		}

		if (!valuesMismatches.isEmpty()) {
			throw new RemapException(valuesMismatchError(valuesMismatches));
		}
	}

	private static Component namesMismatchError(List<NamesMismatch> namesMismatches) {
		Set<String> namespacesSet = new LinkedHashSet<>();

		for (NamesMismatch mismatch : namesMismatches) {
			namespacesSet.add(mismatch.blockId.getNamespace());
		}

		List<String> namespaces = new ArrayList<>(namespacesSet);

		MutableComponent component = Component.empty();

		final int count = namesMismatches.size();

		if (count == 1) {
			component = component.append(Component.translatable("fabric-registry-sync-v0.block-state-property-names-mismatch.title.singular"));
		} else {
			component = component.append(Component.translatable("fabric-registry-sync-v0.block-state-property-names-mismatch.title.plural", count));
		}

		component = component.append(Component.translatable("fabric-registry-sync-v0.block-state-property-names-mismatch.subtitle.1").withStyle(ChatFormatting.GREEN));
		component = component.append(Component.translatable("fabric-registry-sync-v0.block-state-property-names-mismatch.subtitle.2"));

		final int toDisplay = 4;

		for (int i = 0; i < Math.min(namespaces.size(), toDisplay); i++) {
			component = component.append(Component.literal(namespaces.get(i)).withStyle(ChatFormatting.YELLOW));
			component = component.append(CommonComponents.NEW_LINE);
		}

		if (namespaces.size() > toDisplay) {
			component = component.append(Component.translatable("fabric-registry-sync-v0.block-state-property-names-mismatch.footer", namespaces.size() - toDisplay));
		}

		return component;
	}

	private static Component valuesMismatchError(List<ValuesMismatch> valuesMismatches) {
		Set<String> namespacesSet = new LinkedHashSet<>();

		for (ValuesMismatch mismatch : valuesMismatches) {
			namespacesSet.add(mismatch.blockId.getNamespace());
		}

		List<String> namespaces = new ArrayList<>(namespacesSet);

		MutableComponent component = Component.empty();

		final int count = valuesMismatches.size();

		if (count == 1) {
			component = component.append(Component.translatable("fabric-registry-sync-v0.block-state-property-values-mismatch.title.singular"));
		} else {
			component = component.append(Component.translatable("fabric-registry-sync-v0.block-state-property-values-mismatch.title.plural", count));
		}

		component = component.append(Component.translatable("fabric-registry-sync-v0.block-state-property-values-mismatch.subtitle.1").withStyle(ChatFormatting.GREEN));
		component = component.append(Component.translatable("fabric-registry-sync-v0.block-state-property-values-mismatch.subtitle.2"));

		final int toDisplay = 4;

		for (int i = 0; i < Math.min(namespaces.size(), toDisplay); i++) {
			// TODO
			component = component.append(Component.literal(namespaces.get(i)).withStyle(ChatFormatting.YELLOW));
			component = component.append(CommonComponents.NEW_LINE);
		}

		if (namespaces.size() > toDisplay) {
			component = component.append(Component.translatable("fabric-registry-sync-v0.block-state-property-values-mismatch.footer", namespaces.size() - toDisplay));
		}

		return component;
	}

	private record PropertyRef(String name, List<String> validValues) {
		static StreamCodec<ByteBuf, PropertyRef> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.stringUtf8(256), PropertyRef::name,
				ByteBufCodecs.stringUtf8(256).apply(ByteBufCodecs.list(256)), PropertyRef::validValues,
				PropertyRef::new
		);

		static <T extends Comparable<T>> PropertyRef fromProperty(Property<T> property) {
			List<T> validValues = property.getPossibleValues();
			List<String> validValueNames = new ArrayList<>(validValues.size());

			for (T value : validValues) {
				validValueNames.add(property.getName(value));
			}

			return new PropertyRef(property.getName(), validValueNames);
		}
	}

	private record NamesMismatch(Identifier blockId, List<String> localNames, List<String> remoteNames) {
	}

	private record ValuesMismatch(Identifier blockId, String propertyName, List<String> localValues, List<String> remoteValues) {
	}
}
