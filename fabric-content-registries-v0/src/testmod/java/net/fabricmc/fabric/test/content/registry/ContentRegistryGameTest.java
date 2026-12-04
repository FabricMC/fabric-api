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

package net.fabricmc.fabric.test.content.registry;

import java.util.function.BiConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

public class ContentRegistryGameTest {
	private void smelt(GameTestHelper helper, ItemStack fuelStack, BiConsumer<AbstractFurnaceBlockEntity, HopperBlockEntity> callback) {
		// Create a furnace to simulate smelting in
		// A blast furnace will smelt twice as fast, so it is used here
		var furnacePos = new BlockPos(0, 1, 0);
		BlockState furnaceState = Blocks.BLAST_FURNACE.defaultBlockState();

		helper.setBlock(furnacePos, furnaceState);
		AbstractFurnaceBlockEntity furnace = helper.getBlockEntity(furnacePos, AbstractFurnaceBlockEntity.class);

		// Create a hopper that attempts to insert fuel into the furnace
		BlockPos hopperPos = furnacePos.east();
		BlockState hopperState = Blocks.HOPPER.defaultBlockState()
				.setValue(HopperBlock.FACING, helper.getTestRotation().rotate(Direction.WEST));

		helper.setBlock(hopperPos, hopperState);
		HopperBlockEntity hopper = helper.getBlockEntity(hopperPos, HopperBlockEntity.class);

		// Insert the fuel into the hopper, which transfers it into the furnace
		hopper.setItem(0, fuelStack.copy());

		// Insert the item that should be smelted into the furnace
		// Smelting a single item takes 200 fuel time
		furnace.setItem(0, new ItemStack(Items.RAW_IRON, 1));

		helper.runAfterDelay(105, () -> callback.accept(furnace, hopper));
	}

	private void smeltCompleted(GameTestHelper helper, ItemStack fuelStack) {
		smelt(helper, fuelStack, (furnace, hopper) -> {
			helper.assertTrue(hopper.isEmpty(), Component.literal("fuel hopper should have been emptied"));

			helper.assertTrue(furnace.getItem(0).isEmpty(), Component.literal("furnace input slot should have been emptied"));
			helper.assertTrue(furnace.getItem(0).isEmpty(), Component.literal("furnace fuel slot should have been emptied"));
			helper.assertTrue(ItemStack.matches(furnace.getItem(2), new ItemStack(Items.IRON_INGOT, 1)), Component.literal("one iron ingot should have been smelted and placed into the furnace output slot"));

			helper.succeed();
		});
	}

	private void smeltFailed(GameTestHelper helper, ItemStack fuelStack) {
		smelt(helper, fuelStack, (furnace, hopper) -> {
			helper.assertTrue(ItemStack.matches(hopper.getItem(0), fuelStack), Component.literal("fuel hopper should not have been emptied"));

			helper.assertTrue(ItemStack.matches(furnace.getItem(0), new ItemStack(Items.RAW_IRON, 1)), Component.literal("furnace input slot should not have been emptied"));
			helper.assertTrue(furnace.getItem(1).isEmpty(), Component.literal("furnace fuel slot should not have been filled"));
			helper.assertTrue(furnace.getItem(2).isEmpty(), Component.literal("furnace output slot should not have been filled"));

			helper.succeed();
		});
	}

	@GameTest(maxTicks = 110)
	public void testSmeltingFuelIncludedByItem(GameTestHelper helper) {
		// Item with 50 fuel time x4 = 200 fuel time
		smeltCompleted(helper, new ItemStack(ContentRegistryTest.SMELTING_FUEL_INCLUDED_BY_ITEM, 4));
	}

	@GameTest(maxTicks = 110)
	public void testSmeltingFuelIncludedByTag(GameTestHelper helper) {
		// Item in tag with 100 fuel time x2 = 200 fuel time
		smeltCompleted(helper, new ItemStack(ContentRegistryTest.SMELTING_FUEL_INCLUDED_BY_TAG, 2));
	}

	@GameTest(maxTicks = 110)
	public void testSmeltingFuelExcludedByTag(GameTestHelper helper) {
		// Item is in both the smelting fuels tag and the excluded smithing fuels tag
		smeltFailed(helper, new ItemStack(ContentRegistryTest.SMELTING_FUEL_EXCLUDED_BY_TAG));
	}

	@GameTest(maxTicks = 110)
	public void testSmeltingFuelExcludedByVanillaTag(GameTestHelper helper) {
		// Item is in both the smelting fuel tag and vanilla's excluded non-flammable wood tag
		smeltFailed(helper, new ItemStack(ContentRegistryTest.SMELTING_FUEL_EXCLUDED_BY_VANILLA_TAG));
	}

	@GameTest
	public void testOxidizableBlocksRegistry(GameTestHelper helper) {
		// Test de-oxidation. (the registry does not make the blocks oxidize.)
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		BlockPos pos = new BlockPos(0, 1, 0);
		helper.setBlock(pos, Blocks.DIAMOND_ORE);
		ItemStack axe = new ItemStack(Items.NETHERITE_AXE);
		player.setItemInHand(InteractionHand.MAIN_HAND, axe);
		helper.useBlock(pos, player);
		helper.assertBlockPresent(Blocks.GOLD_ORE, pos);
		helper.assertValueEqual(axe.getDamageValue(), 1, Component.literal("axe damage"));
		helper.useBlock(pos, player);
		helper.assertBlockPresent(Blocks.IRON_ORE, pos);
		helper.useBlock(pos, player);
		helper.assertBlockPresent(Blocks.COPPER_ORE, pos);
		helper.succeed();
	}

	@GameTest
	public void testWaxableBlocksRegistry(GameTestHelper helper) {
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		BlockPos pos = new BlockPos(0, 1, 0);
		helper.setBlock(pos, Blocks.DIAMOND_ORE);
		ItemStack honeycomb = new ItemStack(Items.HONEYCOMB, 64);
		player.setItemInHand(InteractionHand.MAIN_HAND, honeycomb);
		helper.useBlock(pos, player);
		helper.assertBlockPresent(Blocks.DEEPSLATE_DIAMOND_ORE, pos);
		helper.assertValueEqual(honeycomb.getCount(), 63, Component.literal("honeycomb count"));
		ItemStack axe = new ItemStack(Items.NETHERITE_AXE);
		player.setItemInHand(InteractionHand.MAIN_HAND, axe);
		helper.useBlock(pos, player);
		helper.assertBlockPresent(Blocks.DIAMOND_ORE, pos);
		helper.assertValueEqual(axe.getDamageValue(), 1, Component.literal("axe damage"));
		helper.succeed();
	}
}
