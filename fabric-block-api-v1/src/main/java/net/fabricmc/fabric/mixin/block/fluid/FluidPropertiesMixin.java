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

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import net.minecraft.world.level.material.Fluid;

import net.fabricmc.fabric.api.block.v1.fluid.FabricFluid;
import net.fabricmc.fabric.impl.block.fluid.FabricFluidPropertiesData;

@Mixin(Fluid.Properties.class)
class FluidPropertiesMixin implements FabricFluid.FabricProperties, FabricFluidPropertiesData.Getter {
	@Unique
	private final FabricFluidPropertiesData fabricData = new FabricFluidPropertiesData();

	@Override
	public Fluid.Properties supportsBoats() {
		this.fabricData.supportBoats = true;
		return (Fluid.Properties) (Object) this;
	}

	@Override
	public Fluid.Properties allowSprintingIn() {
		this.fabricData.canEntitySprintIn = true;
		return (Fluid.Properties) (Object) this;
	}

	@Override
	public Fluid.Properties canDrownIn() {
		this.fabricData.canEntityDrownIn = true;
		return (Fluid.Properties) (Object) this;
	}

	@Override
	public Fluid.Properties allowMovingDown() {
		this.fabricData.canEntityMoveDown = true;
		return (Fluid.Properties) (Object) this;
	}

	@Override
	public Fluid.Properties itemEntityMovementMultiplier(double multiplier) {
		this.fabricData.itemEntityMovementMultiplier = OptionalDouble.of(multiplier);
		return (Fluid.Properties) (Object) this;
	}

	@Override
	public FabricFluidPropertiesData fabric$properties() {
		return this.fabricData;
	}
}
