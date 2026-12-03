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

package net.fabricmc.fabric.api.block.v1.fluid;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;

/**
 * Fluid-related Fabric-provided extensions for {@link LivingEntity} subclasses.
 *
 * <p>Note: This interface is automatically implemented on all living entities via Mixin and interface injection.
 */
public interface LivingEntityFluidExtension {
	/**
	 * Used to apply fluid movement logic for the entity.
	 * For implementing this method, you should look into how vanilla handles,
	 * movement in fluids at {@link LivingEntity#travelInWater(Vec3, double, boolean, double)}
	 * and {@link LivingEntity#travelInLava(Vec3, double, boolean, double)}.
	 *
	 * @param fluid a holder representing a fluid entity travels in
	 * @param input entity's movement input
	 * @param baseGravity entity's gravity
	 * @param isFalling whatever entity is currently falling or not
	 * @param oldY old y position value
	 */
	default boolean travelInFluid(Holder<Fluid> fluid, final Vec3 input, final double baseGravity, final boolean isFalling, final double oldY) {
		return fluid.value().handleEntityTravelInFluid((LivingEntity) this, input, baseGravity, isFalling, oldY);
	}

	/**
	 * Checks if entity should drown while submerged in fluid.
	 *
	 * @param fluid fluid to check against
	 */
	default boolean canDrownInFluid(Holder<Fluid> fluid) {
		return fluid.value().canEntityDrownInFluid((LivingEntity) this);
	}

	/**
	 * Checks if entity should be able to sprint in this fluid.
	 *
	 * @param fluid fluid to check against
	 */
	default boolean canSprintInFluid(Holder<Fluid> fluid) {
		return fluid.value().canEntitySprintInFluid((LivingEntity) this);
	}

	/**
	 * Checks if fluid is deep enough for entity to swim in.
	 *
	 * @param fluid fluid to check against
	 */
	default boolean isFluidDeepEnoughToSwim(ResourceKey<Fluid> fluid) {
		return ((LivingEntity) this).getFluidHeight(fluid) > ((LivingEntity) this).getFluidJumpThreshold();
	}
}
