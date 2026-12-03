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

import java.util.function.Predicate;

import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;

@Mixin(EntityFluidInteraction.class)
class EntityFluidInteractionMixin {
	@ModifyArg(method = "update", at = @At(value = "INVOKE", target = "Ljava/util/List;removeIf(Ljava/util/function/Predicate;)Z"))
	private Predicate<TrackerAccessor> storeRemovedFluids(Predicate<TrackerAccessor> predicate, @Local(argsOnly = true) Entity entity) {
		return tracker -> {
			boolean result = predicate.test(tracker);

			if (result) {
				entity.onExitFluid(tracker.fabric$getFluidType());
			}

			return result;
		};
	}
}
