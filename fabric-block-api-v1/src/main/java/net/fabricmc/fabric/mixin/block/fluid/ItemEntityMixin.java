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

package net.fabricmc.fabric.mixin.block.fluid;

import java.util.OptionalDouble;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;

import net.fabricmc.fabric.impl.block.fluid.FluidCheckerUtil;

@Mixin(ItemEntity.class)
abstract class ItemEntityMixin extends Entity {
	@Shadow
	protected abstract void setFluidMovement(double multiplier);

	ItemEntityMixin(EntityType<?> type, Level level) {
		super(type, level);
	}

	@WrapWithCondition(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/item/ItemEntity;applyGravity()V"))
	private boolean handleFluidMovement(ItemEntity instance) {
		OptionalDouble multiplier = OptionalDouble.empty();

		for (TrackerAccessor tracker : ((EntityFluidInteractionAccessor) this.fluidInteraction).fabric$getFluidTrackers()) {
			if (FluidCheckerUtil.canApplyCustomLogic(tracker.fabric$getFluidType()) && this.getFluidHeight(tracker.fabric$getFluidType().unwrapKey().orElseThrow()) > 0.1F) {
				OptionalDouble possible = tracker.fabric$getFluidType().value().getItemEntityMovementMultiplier(instance);

				if (possible.isPresent() && multiplier.orElse(Double.POSITIVE_INFINITY) > possible.getAsDouble()) {
					multiplier = possible;
				}
			}
		}

		if (multiplier.isPresent()) {
			this.setFluidMovement(multiplier.getAsDouble());
			return false;
		}

		return true;
	}
}
