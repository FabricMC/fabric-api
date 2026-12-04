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

package net.fabricmc.fabric.mixin.block.client.fluid;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;

import net.fabricmc.fabric.impl.block.fluid.FluidCheckerUtil;
import net.fabricmc.fabric.mixin.block.fluid.EntityAccessor;
import net.fabricmc.fabric.mixin.block.fluid.EntityFluidInteractionAccessor;
import net.fabricmc.fabric.mixin.block.fluid.TrackerAccessor;

@Mixin(Hud.class)
class HudMixin {
	@ModifyExpressionValue(method = "extractAirBubbles", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isEyeInFluid(Lnet/minecraft/tags/TagKey;)Z"))
	private boolean popTheBubbleForCustomFluids(boolean original, @Local(argsOnly = true) Player player) {
		if (original) {
			return true;
		}

		for (TrackerAccessor tracker : ((EntityFluidInteractionAccessor) ((EntityAccessor) player).fabric$getFluidInteraction()).fabric$getFluidTrackers()) {
			if (FluidCheckerUtil.canApplyCustomLogic(tracker.fabric$getFluidType()) && tracker.fabric$getEyesInside() && player.canDrownInFluid(tracker.fabric$getFluidType())) {
				return true;
			}
		}

		return false;
	}
}
