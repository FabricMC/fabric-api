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
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.Fluid;

/**
 * Fluid-related Fabric-provided extensions for {@link Entity} subclasses.
 *
 * <p>Note: This interface is automatically implemented on all entities via Mixin and interface injection.
 */
public interface EntityFluidExtension {
	/**
	 * Checks if entity is in a specific fluid type.
	 *
	 * @param type tag representing the fluid type
	 * @return true if entity is in specific fluid, false otherwise
	 */
	default boolean isInFluid(TagKey<Fluid> type) {
		throw new AssertionError("Implemented in Mixin");
	}

	/**
	 * Checks if entity is in a specific fluid.
	 *
	 * @param fluid represents the checked fluid
	 * @return true if entity is in specific fluid, false otherwise
	 */
	default boolean isInFluid(ResourceKey<Fluid> fluid) {
		throw new AssertionError("Implemented in Mixin");
	}

	/**
	 * Checks if entity's eyes are in a specific fluid.
	 *
	 * @param fluid represents the checked fluid
	 * @return true if entity is in specific fluid, false otherwise
	 */
	default boolean isEyeInFluid(ResourceKey<Fluid> fluid) {
		throw new AssertionError("Implemented in Mixin");
	}

	/**
	 * Gets the high of the fluid of specific type the entity currently resides in.
	 *
	 * @param fluid represents the checked fluid
	 * @return the height of fluid entity is in
	 */
	default double getFluidHeight(ResourceKey<Fluid> fluid) {
		throw new AssertionError("Implemented in Mixin");
	}

	/**
	 * Called once entity leaves a fluid.
	 *
	 * @param fluid represents fluid entity just left
	 */
	default void onExitFluid(final Holder<Fluid> fluid) {
		fluid.value().onEntityFluidExit((Entity) this);
	}
}
