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

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.block.v1.fluid.LivingEntityFluidExtension;
import net.fabricmc.fabric.impl.block.fluid.FluidCheckerUtil;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin extends Entity implements LivingEntityFluidExtension {
	LivingEntityMixin(EntityType<?> type, Level level) {
		super(type, level);
	}

	@WrapWithCondition(method = "travelInFluid", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;travelInLava(Lnet/minecraft/world/phys/Vec3;DZD)V"))
	private boolean travelInCustomFluid(LivingEntity instance, Vec3 vec3, double input, boolean baseGravity, double isFalling) {
		for (TrackerAccessor tracker : ((EntityFluidInteractionAccessor) this.fluidInteraction).fabric$getFluidTrackers()) {
			if (FluidCheckerUtil.canApplyCustomLogic(tracker.fabric$getFluidType()) && this.travelInFluid(tracker.fabric$getFluidType(), vec3, input, baseGravity, isFalling)) {
				return false;
			}
		}

		return true;
	}

	@ModifyExpressionValue(method = "baseTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isEyeInFluid(Lnet/minecraft/tags/TagKey;)Z"))
	private boolean customFluidDrowning(boolean original) {
		if (original) {
			return true;
		}

		for (TrackerAccessor tracker : ((EntityFluidInteractionAccessor) this.fluidInteraction).fabric$getFluidTrackers()) {
			if (FluidCheckerUtil.canApplyCustomLogic(tracker.fabric$getFluidType()) && tracker.fabric$getEyesInside() && this.canDrownInFluid(tracker.fabric$getFluidType())) {
				return true;
			}
		}

		return false;
	}
}
