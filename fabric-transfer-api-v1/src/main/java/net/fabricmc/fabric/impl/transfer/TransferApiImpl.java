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

package net.fabricmc.fabric.impl.transfer;

import java.util.AbstractList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.jetbrains.annotations.VisibleForTesting;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.TextColor;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.WorldlyContainerHolder;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributeHandler;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.EmptyItemFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.FullItemFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedSlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SidedStorageBlockEntity;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.impl.transfer.fluid.EmptyBucketStorage;
import net.fabricmc.fabric.impl.transfer.fluid.WaterPotionStorage;
import net.fabricmc.fabric.impl.transfer.item.BundleContentsStorage;
import net.fabricmc.fabric.impl.transfer.item.ComposterWrapper;
import net.fabricmc.fabric.impl.transfer.item.ItemContainerContentsStorage;
import net.fabricmc.fabric.mixin.transfer.BucketItemAccessor;
import net.fabricmc.fabric.mixin.transfer.CompoundContainerAccessor;

public class TransferApiImpl implements ModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("fabric-transfer-api-v1");
	public static final AtomicLong version = new AtomicLong();
	private static volatile boolean initialized;

	@SuppressWarnings("rawtypes")
	public static final Storage EMPTY_STORAGE = new Storage() {
		@Override
		public boolean supportsInsertion() {
			return false;
		}

		@Override
		public long insert(Object resource, long maxAmount, TransactionContext transaction) {
			return 0;
		}

		@Override
		public boolean supportsExtraction() {
			return false;
		}

		@Override
		public long extract(Object resource, long maxAmount, TransactionContext transaction) {
			return 0;
		}

		@Override
		public Iterator<StorageView> iterator() {
			return Collections.emptyIterator();
		}

		@Override
		public long getVersion() {
			return 0;
		}

		@Override
		public String toString() {
			return "EmptyStorage";
		}
	};

	public static <T> Iterator<T> singletonIterator(T it) {
		return new Iterator<T>() {
			boolean hasNext = true;

			@Override
			public boolean hasNext() {
				return hasNext;
			}

			@Override
			public T next() {
				if (!hasNext) {
					throw new NoSuchElementException();
				}

				hasNext = false;
				return it;
			}
		};
	}

	public static <T> List<SingleSlotStorage<T>> makeListView(SlottedStorage<T> storage) {
		return new AbstractList<>() {
			@Override
			public SingleSlotStorage<T> get(int index) {
				return storage.getSlot(index);
			}

			@Override
			public int size() {
				return storage.getSlotCount();
			}
		};
	}

	public static DataComponentPatch mergePatches(DataComponentPatch base, DataComponentPatch applied) {
		DataComponentPatch.Builder builder = DataComponentPatch.builder();

		writeChangesTo(base, builder);
		writeChangesTo(applied, builder);

		return builder.build();
	}

	private static void writeChangesTo(DataComponentPatch changes, DataComponentPatch.Builder builder) {
		DataComponentPatch.SplitResult split = changes.split();
		builder.set(split.added());
		split.removed().forEach(builder::remove);
	}

	@VisibleForTesting
	public static synchronized void init() {
		if (initialized) return;
		initialized = true;

		// --- Fluid storage ---
		// Initialize vanilla cauldron wrappers
		CauldronFluidContent.registerCauldron(Blocks.CAULDRON, Fluids.EMPTY, FluidConstants.BUCKET, null);
		CauldronFluidContent.registerCauldron(Blocks.WATER_CAULDRON, Fluids.WATER, FluidConstants.BOTTLE, LayeredCauldronBlock.LEVEL);
		CauldronFluidContent.registerCauldron(Blocks.LAVA_CAULDRON, Fluids.LAVA, FluidConstants.BUCKET, null);

		// Support for SidedStorageBlockEntity.
		FluidStorage.SIDED.registerFallback((level, pos, state, blockEntity, direction) -> {
			if (blockEntity instanceof SidedStorageBlockEntity sidedStorageBlockEntity) {
				return sidedStorageBlockEntity.getFluidStorage(direction);
			}

			return null;
		});

		// Register combined fallback
		FluidStorage.ITEM.registerFallback((stack, context) -> FluidStorage.GENERAL_COMBINED_PROVIDER.invoker().find(context));
		// Register empty bucket storage
		FluidStorage.combinedItemApiProvider(Items.BUCKET).register(EmptyBucketStorage::new);
		// Register full bucket storage
		FluidStorage.GENERAL_COMBINED_PROVIDER.register(context -> {
			if (context.getItemVariant().getItem() instanceof BucketItem bucketItem) {
				Fluid bucketFluid = ((BucketItemAccessor) bucketItem).fabric_getContent();

				// Make sure the mapping is bidirectional.
				if (bucketFluid != null && bucketFluid.getBucket().equals(BuiltInRegistries.ITEM.getResourceKey(bucketItem).orElseThrow())) {
					return new FullItemFluidStorage(context, Items.BUCKET, FluidVariant.of(bucketFluid), FluidConstants.BUCKET);
				}
			}

			return null;
		});
		// Register empty bottle storage, only water potion is supported!
		FluidStorage.combinedItemApiProvider(Items.GLASS_BOTTLE).register(context -> {
			return new EmptyItemFluidStorage(context, emptyBottle -> {
				ItemStack newStack = emptyBottle.toStack();
				newStack.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.WATER));
				return ItemVariant.of(Items.POTION, newStack.getComponentsPatch());
			}, Fluids.WATER, FluidConstants.BOTTLE);
		});
		// Register water potion storage
		FluidStorage.combinedItemApiProvider(Items.POTION).register(WaterPotionStorage::find);

		// --- Fluid variant attributes ---
		FluidVariantAttributes.register(Fluids.WATER, new FluidVariantAttributeHandler() {
			@Override
			public int getAssociatedColor(FluidVariant fluidVariant) {
				return TextColor.BLUE.getValue();
			}

			@Override
			public Optional<SoundEvent> getEmptySound(FluidVariant variant) {
				return Optional.of(SoundEvents.BUCKET_EMPTY);
			}
		});
		FluidVariantAttributes.register(Fluids.LAVA, new FluidVariantAttributeHandler() {
			@Override
			public int getAssociatedColor(FluidVariant fluidVariant) {
				return TextColor.RED.getValue();
			}

			@Override
			public Optional<SoundEvent> getFillSound(FluidVariant variant) {
				return Optional.of(SoundEvents.BUCKET_FILL_LAVA);
			}

			@Override
			public Optional<SoundEvent> getEmptySound(FluidVariant variant) {
				return Optional.of(SoundEvents.BUCKET_EMPTY_LAVA);
			}

			@Override
			public int getTemperature(FluidVariant variant) {
				return FluidConstants.LAVA_TEMPERATURE;
			}

			@Override
			public int getViscosity(FluidVariant variant, @Nullable Level level) {
				if (level != null && level.environmentAttributes().getDimensionValue(EnvironmentAttributes.FAST_LAVA)) {
					return FluidConstants.LAVA_VISCOSITY_NETHER;
				} else {
					return FluidConstants.LAVA_VISCOSITY;
				}
			}
		});

		// --- Item storage ---
		// Composter support.
		ItemStorage.SIDED.registerForBlocks((level, pos, state, blockEntity, direction) -> ComposterWrapper.get(level, pos, direction), Blocks.COMPOSTER);

		// Support for SidedStorageBlockEntity.
		ItemStorage.SIDED.registerFallback((level, pos, state, blockEntity, direction) -> {
			if (blockEntity instanceof SidedStorageBlockEntity sidedStorageBlockEntity) {
				return sidedStorageBlockEntity.getItemStorage(direction);
			}

			return null;
		});

		// Register container fallback.
		ItemStorage.SIDED.registerFallback((level, pos, state, blockEntity, direction) -> {
			Container containerToWrap = null;

			if (state.getBlock() instanceof WorldlyContainerHolder provider) {
				WorldlyContainer first = provider.getContainer(state, level, pos);
				WorldlyContainer second = provider.getContainer(state, level, pos);

				// Hopefully we can trust the sided container not to change.
				if (first == second && first != null) {
					return ContainerStorage.of(first, direction);
				}
			}

			if (blockEntity instanceof Container container) {
				if (blockEntity instanceof ChestBlockEntity && state.getBlock() instanceof ChestBlock chestBlock) {
					containerToWrap = ChestBlock.getContainer(chestBlock, state, level, pos, true);

					// For double chests, we need to retrieve a wrapper for each part separately.
					if (containerToWrap instanceof CompoundContainerAccessor accessor) {
						SlottedStorage<ItemVariant> first = ContainerStorage.of(accessor.fabric_getContainer1(), direction);
						SlottedStorage<ItemVariant> second = ContainerStorage.of(accessor.fabric_getContainer2(), direction);

						return new CombinedSlottedStorage<>(List.of(first, second));
					}
				} else {
					containerToWrap = container;
				}
			}

			return containerToWrap != null ? ContainerStorage.of(containerToWrap, direction) : null;
		});

		ItemStorage.ENTITY.registerFallback((entity, direction) ->
				entity instanceof Container container ? ContainerStorage.of(container, direction) : null);

		ItemStorage.ITEM.registerForItems(
				(itemStack, context) -> new ItemContainerContentsStorage(context, 27),
				Items.SHULKER_BOX
		);

		Items.DYED_SHULKER_BOX.forEach(item -> ItemStorage.ITEM.registerForItems(
				(itemStack, context) -> new ItemContainerContentsStorage(context, 27),
				item
		));

		ItemStorage.ITEM.registerForItems(
				(itemStack, context) -> new BundleContentsStorage(context),
				Items.BUNDLE
		);

		Items.DYED_BUNDLE.forEach(item -> ItemStorage.ITEM.registerForItems(
				(itemStack, context) -> new BundleContentsStorage(context),
				item
		));
	}

	@Override
	public void onInitialize() {
		init();
	}
}
