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

package net.fabricmc.fabric.api.registry.fluid;

import java.util.Collection;
import java.util.Collections;
import java.util.Objects;

import net.minecraft.resources.ResourceKey;

import org.jspecify.annotations.Nullable;

import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.level.material.Fluid;

import net.fabricmc.fabric.impl.content.registry.fluid.EntityFluidInteractionRegistryImpl;

/**
 * A registry for fluid tags, that should be tracked by {@link Entity}'s {@link EntityFluidInteraction}.
 */
public final class EntityFluidInteractionRegistry {
	private EntityFluidInteractionRegistry() {
	}

	/**
	 * Registers a tracked fluid tag.
	 *
	 * @param fluid a key representing a fluid type that should be tracked.
	 * @param behavior an instance defining the behavior of the fluid
	 */
	public static void register(ResourceKey<Fluid> fluid, FluidBehavior behavior) {
		Objects.requireNonNull(fluid, "fluid can't be null!");
		Objects.requireNonNull(behavior, "behavior can't be null!");

		EntityFluidInteractionRegistryImpl.register(fluid, behavior);
	}

	/**
	 * Returns the custom registered fluid behavior.
	 *
	 * @param fluid  a key representing a fluid type
	 * @return connected fluid behavior instance or null if not set
	 */
	@Nullable
	public static FluidBehavior getFluidBehavior(ResourceKey<Fluid> fluid) {
		Objects.requireNonNull(fluid, "fluid can't be null!");

		return EntityFluidInteractionRegistryImpl.getFluidBehavior(fluid);
	}

	/**
	 * Returns a collection of registered fluid tags with custom behavior.
	 *
	 * @return a collection of fluid tags
	 */
	public static Collection<ResourceKey<Fluid>> getCustomInteractableFluids() {
		return Collections.unmodifiableCollection(EntityFluidInteractionRegistryImpl.getTrackedFluids());
	}
}
