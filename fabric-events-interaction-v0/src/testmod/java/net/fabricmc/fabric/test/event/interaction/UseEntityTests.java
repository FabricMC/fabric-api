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

package net.fabricmc.fabric.test.event.interaction;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;

public class UseEntityTests implements ModInitializer {
	@Override
	public void onInitialize() {
		// Disallow interactions with toolsmiths
		UseEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
			if (entity instanceof Villager villager && villager.getVillagerData().profession().is(VillagerProfession.TOOLSMITH)) {
				return InteractionResult.FAIL;
			}

			return InteractionResult.PASS;
		});

		UseEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
			if (player instanceof SwingTestPlayer testPlayer) {
				player.setItemInHand(hand, ItemStack.EMPTY);
				return testPlayer.result;
			}

			return InteractionResult.PASS;
		});
	}

	@GameTest
	public void testUseEntitySwing(GameTestHelper helper) {
		Entity target = helper.spawn(EntityTypes.COW, 1, 1, 1);
		SwingAnimation animation = new SwingAnimation(SwingAnimationType.STAB, 8);
		ItemStack stack = new ItemStack(Items.STICK);
		stack.set(DataComponents.INTERACT_ANIMATION, animation);

		SwingTestPlayer player = new SwingTestPlayer(helper.getLevel(), InteractionResult.SUCCESS_SERVER.withoutItem());
		player.setItemInHand(InteractionHand.OFF_HAND, stack);
		player.interact(target);
		helper.assertTrue(player.isSwinging(), "SUCCESS_SERVER should swing the player's hand");
		helper.assertTrue(player.includeSelf, "The server should send the swing to the interacting player");
		helper.assertValueEqual(player.getCurrentSwing().hand(), InteractionHand.OFF_HAND, "Swinging hand");
		helper.assertValueEqual(player.getCurrentSwing().animation(), animation, "Original item's interaction animation");

		SwingTestPlayer predicted = new SwingTestPlayer(helper.getLevel(), InteractionResult.SUCCESS);
		predicted.interact(target);
		helper.assertTrue(predicted.isSwinging(), "SUCCESS should swing for other players");
		helper.assertFalse(predicted.includeSelf, "The client already predicted the swing");

		SwingTestPlayer consuming = new SwingTestPlayer(helper.getLevel(), InteractionResult.CONSUME);
		consuming.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK));
		consuming.interact(target);
		helper.assertTrue(consuming.getOffhandItem().isEmpty(), "The callback should consume the item");
		helper.assertFalse(consuming.isSwinging(), "CONSUME should not swing");
		helper.succeed();
	}

	private static class SwingTestPlayer extends FakePlayer {
		private final InteractionResult result;
		private boolean includeSelf;

		SwingTestPlayer(ServerLevel level, InteractionResult result) {
			super(level, new GameProfile(DEFAULT_UUID, "SwingTest"));
			this.result = result;
		}

		void interact(Entity target) {
			setPos(target.position());
			connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
			connection.handleInteract(new ServerboundInteractPacket(target.getId(), InteractionHand.OFF_HAND, Vec3.ZERO, false));
		}

		@Override
		public boolean swing(InteractionHand hand, SwingAnimation animation, boolean includeSelf) {
			this.includeSelf = includeSelf;
			return super.swing(hand, animation, includeSelf);
		}
	}
}
