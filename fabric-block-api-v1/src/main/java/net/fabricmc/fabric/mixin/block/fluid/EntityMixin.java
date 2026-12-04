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

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.level.material.Fluid;

import net.fabricmc.fabric.api.block.v1.fluid.EntityFluidExtension;

@Mixin(Entity.class)
abstract class EntityMixin implements EntityFluidExtension {
	@Shadow
	@Final
	protected EntityFluidInteraction fluidInteraction;

	@Inject(method = "onEnterFluid", at = @At("TAIL"))
	private void onEnterFluidCustom(Holder<Fluid> fluid, CallbackInfo ci) {
		fluid.value().onEntityFluidEnter((Entity) (Object) this);
	}

	@Override
	public boolean isInFluid(TagKey<Fluid> fluid) {
		return this.fluidInteraction.isInFluid(fluid);
	}

	@Override
	public boolean isInFluid(ResourceKey<Fluid> fluid) {
		return this.fluidInteraction.isInFluid(fluid);
	}

	@Override
	public boolean isEyeInFluid(ResourceKey<Fluid> fluid) {
		return this.fluidInteraction.isEyeInFluid(fluid);
	}

	@Override
	public double getFluidHeight(ResourceKey<Fluid> fluid) {
		double height = 0.0;

		for (TrackerAccessor tracker : ((EntityFluidInteractionAccessor) this.fluidInteraction).fabric$getFluidTrackers()) {
			if (tracker.fabric$getHeight() > height && tracker.fabric$getFluidType().is(fluid)) {
				height = tracker.fabric$getHeight();
			}
		}

		return height;
	}
}
