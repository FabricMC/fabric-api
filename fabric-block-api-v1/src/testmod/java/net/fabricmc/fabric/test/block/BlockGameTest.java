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

package net.fabricmc.fabric.test.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

public class BlockGameTest {
	private void setupFluidFlowBox(GameTestHelper helper, BlockPos center, LiquidBlock fluidBlock, Block baseBlock) {
		helper.setBlock(center, Blocks.GRASS_BLOCK);

		for (Direction d : Direction.Plane.HORIZONTAL) {
			helper.setBlock(center.relative(d), baseBlock);
			helper.setBlock(center.above().relative(d), Blocks.AIR);
		}

		helper.setBlock(center.above(), fluidBlock);
	}

	private void assertFluidFlowInteraction(GameTestHelper helper, int ticksToDelay, BlockPos center, Block toCheck) {
		helper.runAfterDelay(ticksToDelay, () -> {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				helper.assertBlockPresent(toCheck, center.above().relative(d));
			}

			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40)
	public void flowingTestFluidCreatesIceAbovePackedIce(GameTestHelper helper) {
		BlockPos center = BlockPos.ZERO.above();
		setupFluidFlowBox(helper, center, BlockTest.TEST_LAVA_FLUID_BLOCK, Blocks.PACKED_ICE);
		assertFluidFlowInteraction(helper, 20, center, Blocks.ICE);
	}

	@GameTest(maxTicks = 60)
	public void flowingTestFluidCreatesIceAfterFlowAbovePackedIce(GameTestHelper helper) {
		BlockPos center = BlockPos.ZERO.above();
		setupFluidFlowBox(helper, center, BlockTest.TEST_LAVA_FLUID_BLOCK, Blocks.GRASS_BLOCK);

		helper.runAfterDelay(20, () -> {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				helper.setBlock(center.relative(d), Blocks.PACKED_ICE);
			}
		});

		assertFluidFlowInteraction(helper, 40, center, Blocks.ICE);
	}

	@GameTest(maxTicks = 40)
	public void flowingTestFluidDoesNotFlowAboveMagma(GameTestHelper helper) {
		// Checks returning false with no set block doesn't try to flow again
		BlockPos center = BlockPos.ZERO.above();
		setupFluidFlowBox(helper, center, BlockTest.TEST_LAVA_FLUID_BLOCK, Blocks.MAGMA_BLOCK);
		assertFluidFlowInteraction(helper, 20, center, Blocks.AIR);
	}

	@GameTest(maxTicks = 60)
	public void flowingTestFluidDoesNotEvaporateOnMagmaBlockPlace(GameTestHelper helper) {
		// Specifically checks LiquidBlock#neighborChanged shouldSpreadLiquid call

		BlockPos center = BlockPos.ZERO.above();
		setupFluidFlowBox(helper, center, BlockTest.TEST_LAVA_FLUID_BLOCK, Blocks.GRASS_BLOCK);

		helper.runAfterDelay(10, () -> {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				helper.setBlock(center.relative(d), Blocks.MAGMA_BLOCK);
			}
		});

		helper.runAfterDelay(20, () -> {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				helper.setBlock(center.above().relative(d, 2), Blocks.AIR);
			}
		});

		// Since our handler doesn't set the block to air or anything, the fluid still exists above the magma but will not flow.
		// We are specifically checking that flow is prevented into the new air blocks.
		helper.runAfterDelay(39, () -> {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				helper.assertBlockPresent(Blocks.AIR, center.above().relative(d, 2));
			}
		});

		assertFluidFlowInteraction(helper, 40, center, BlockTest.TEST_LAVA_FLUID_BLOCK);
	}

	@GameTest(maxTicks = 60)
	public void flowingTestFluidDoesNotEvaporateAboveMagmaOnLiquidBlockPlace(GameTestHelper helper) {
		// Specifically checks LiquidBlock#onPlace shouldSpreadLiquid call

		BlockPos center = BlockPos.ZERO.above();

		helper.setBlock(center, Blocks.MAGMA_BLOCK);

		for (Direction d : Direction.Plane.HORIZONTAL) {
			helper.setBlock(center.above().relative(d), Blocks.AIR);
		}

		helper.setBlock(center.above(), BlockTest.TEST_LAVA_FLUID_BLOCK);

		// Since our handler doesn't set the block to air or anything, the fluid still exists above the magma but will not flow.
		// We are specifically checking that flow is prevented into the existing air blocks.
		helper.runAfterDelay(10, () -> {
			helper.assertBlockPresent(BlockTest.TEST_LAVA_FLUID_BLOCK, center.above());

			for (Direction d : Direction.Plane.HORIZONTAL) {
				helper.assertBlockPresent(Blocks.AIR, center.above().relative(d, 1));
			}

			helper.succeed();
		});
	}

	@GameTest(maxTicks = 60)
	public void flowingTestFluidReplacesWaterWithBlackStone(GameTestHelper helper) {
		// Specifically checks that inject into LavaFluid#spreadTo works, as TestLavaLikeFluid extends LavaFluid
		BlockPos center = BlockPos.ZERO.above();
		setupFluidFlowBox(helper, center, BlockTest.TEST_LAVA_FLUID_BLOCK, Blocks.WATER);
		assertFluidFlowInteraction(helper, 40, center.below(), Blocks.BLACKSTONE);
	}

	// Double check vanilla behavior
	@GameTest(maxTicks = 100)
	public void flowingLavaReplacesWaterWithStone(GameTestHelper helper) {
		BlockPos center = BlockPos.ZERO.above();
		setupFluidFlowBox(helper, center, ((LiquidBlock) Blocks.LAVA), Blocks.WATER);
		assertFluidFlowInteraction(helper, 80, center.below(), Blocks.STONE);
	}

	@GameTest(maxTicks = 40)
	public void flowingWaterReplacesLavaSourceWithObsidian(GameTestHelper helper) {
		BlockPos center = BlockPos.ZERO.above();
		setupFluidFlowBox(helper, center, ((LiquidBlock) Blocks.WATER), Blocks.LAVA);
		assertFluidFlowInteraction(helper, 20, center.below(), Blocks.OBSIDIAN);
	}

	@GameTest(maxTicks = 120)
	public void flowingWaterReplacesFlowingLavaWithCobblestone(GameTestHelper helper) {
		BlockPos center = BlockPos.ZERO.above();
		setupFluidFlowBox(helper, center, ((LiquidBlock) Blocks.WATER), Blocks.AIR);

		helper.setBlock(center, Blocks.GRASS_BLOCK);

		for (Direction d : Direction.Plane.HORIZONTAL) {
			helper.setBlock(center.above().relative(d), Blocks.AIR);
			helper.setBlock(center.above().relative(d, 2), Blocks.AIR);
			helper.setBlock(center.above().relative(d, 3), Blocks.LAVA);
		}

		helper.runAfterDelay(100, () -> {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				helper.assertBlockPresent(Blocks.COBBLESTONE, center.above().relative(d, 2));
			}

			helper.succeed();
		});
	}

	@GameTest(maxTicks = 120)
	public void flowingLavaAboveSoulSoilAndNextToBlueIceCreatesBasalt(GameTestHelper helper) {
		BlockPos center = BlockPos.ZERO.above();
		setupFluidFlowBox(helper, center, ((LiquidBlock) Blocks.LAVA), Blocks.SOUL_SOIL);

		for (Direction d : Direction.Plane.HORIZONTAL) {
			helper.setBlock(center.above().relative(d, 2), Blocks.BLUE_ICE);
		}

		assertFluidFlowInteraction(helper, 100, center, Blocks.BASALT);
	}

	@GameTest(maxTicks = 120)
	public void flowingWaterNextToBlueIceCreatesBrittleIce(GameTestHelper helper) {
		BlockPos center = BlockPos.ZERO.above();
		setupFluidFlowBox(helper, center, ((LiquidBlock) Blocks.WATER), Blocks.GRASS_BLOCK);

		for (Direction d : Direction.Plane.HORIZONTAL) {
			helper.setBlock(center.above().relative(d, 2), Blocks.BLUE_ICE);
		}

		assertFluidFlowInteraction(helper, 100, center, Blocks.BRITTLE_ICE);
	}

	private void setupFluidTestBoxAndEntities(GameTestHelper helper, Block block, boolean jump) {
		BlockState state = block.defaultBlockState();
		BlockState wall = Blocks.GLASS.defaultBlockState();

		int fluidHeight = jump ? 4 : 8;

		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(x, 0, z, wall);
				BlockState inner = x == 0 || x == 8 || z == 0 || z == 8 ? wall : state;

				for (int y = 1; y < fluidHeight; y++) {
					helper.setBlock(x, y, z, inner);
				}
			}
		}

		helper.spawn(EntityTypes.ACACIA_BOAT, 2, 5, 2);
		Mannequin mannequin = helper.spawn(EntityTypes.MANNEQUIN, 4, 5, 4);
		Villager villager = helper.spawn(EntityTypes.VILLAGER, 5, 5, 4);
		helper.spawn(EntityTypes.ARMOR_STAND, 7, 1, 7);

		if (jump) {
			helper.onEachTick(() -> {
				mannequin.setJumping(true);
				villager.setJumping(true);
			});
		} else {
			villager.removeFreeWill();
		}
	}

	@GameTest(maxTicks = 110)
	public void entityFloatInWater(GameTestHelper helper) {
		setupFluidTestBoxAndEntities(helper, Blocks.WATER, true);

		var box = new AABB(0, 4, 0, 8, 6, 8);

		helper.runAtTickTime(100, () -> {
			helper.assertEntityPresent(EntityTypes.ACACIA_BOAT, box);
			helper.assertEntityPresent(EntityTypes.MANNEQUIN, box);
			helper.assertEntityPresent(EntityTypes.VILLAGER, box);
			helper.assertEntityNotPresent(EntityTypes.ARMOR_STAND, box);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 800)
	public void entityDrownsInWater(GameTestHelper helper) {
		setupFluidTestBoxAndEntities(helper, Blocks.WATER, false);

		helper.runAtTickTime(700, () -> {
			helper.assertEntityNotPresent(EntityTypes.MANNEQUIN);
			helper.assertEntityNotPresent(EntityTypes.VILLAGER);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 800)
	public void entityDrownsInWaterLike(GameTestHelper helper) {
		setupFluidTestBoxAndEntities(helper, BlockTest.WATER_LIKE_FLUID_BLOCK, false);

		helper.runAtTickTime(700, () -> {
			helper.assertEntityNotPresent(EntityTypes.MANNEQUIN);
			helper.assertEntityNotPresent(EntityTypes.VILLAGER);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 800)
	public void entityDrownsInCustom(GameTestHelper helper) {
		setupFluidTestBoxAndEntities(helper, BlockTest.TEST_PLAIN_FLUID_BLOCK, false);

		helper.runAtTickTime(700, () -> {
			helper.assertEntityPresent(EntityTypes.MANNEQUIN);
			helper.assertEntityPresent(EntityTypes.VILLAGER);
			helper.succeed();
		});
	}

	private void setupPushAndMove(GameTestHelper helper, Block block) {
		BlockState state = block.defaultBlockState();
		BlockState wall = Blocks.GLASS.defaultBlockState();

		helper.setBlock(0, 1, 4, wall);
		helper.setBlock(0, 2, 4, wall);

		for (int x = 1; x < 8; x++) {
			helper.setBlock(x, 1, 4, state.setValue(LiquidBlock.LEVEL, 8 - x));
			helper.setBlock(x, 0, 4, wall);
			helper.setBlock(x, 1, 5, wall);
			helper.setBlock(x, 1, 3, wall);
			helper.setBlock(x, 2, 5, wall);
			helper.setBlock(x, 2, 3, wall);
		}

		helper.setBlock(1, 1, 4, state.setValue(LiquidBlock.LEVEL, 0));

		helper.setBlock(8, 1, 4, wall);
		helper.setBlock(8, 2, 4, wall);

		helper.spawn(EntityTypes.MANNEQUIN, 4, 1, 4);
	}

	@GameTest(maxTicks = 110)
	public void entityPushingAndMovementInWater(GameTestHelper helper) {
		setupPushAndMove(helper, Blocks.WATER);
		helper.runAtTickTime(100, () -> {
			helper.assertEntityPresent(EntityTypes.MANNEQUIN, 7, 1, 4);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 110)
	public void entityPushingAndMovementInWaterLike(GameTestHelper helper) {
		setupPushAndMove(helper, BlockTest.WATER_LIKE_FLUID_BLOCK);
		helper.runAtTickTime(100, () -> {
			helper.assertEntityPresent(EntityTypes.MANNEQUIN, 7, 1, 4);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 110)
	public void entityPushingAndMovementInCustom(GameTestHelper helper) {
		setupPushAndMove(helper, BlockTest.TEST_PLAIN_FLUID_BLOCK);
		helper.runAtTickTime(100, () -> {
			helper.assertEntityPresent(EntityTypes.MANNEQUIN, new BlockPos(1, 1, 4), 1f);
			helper.succeed();
		});
	}
}
