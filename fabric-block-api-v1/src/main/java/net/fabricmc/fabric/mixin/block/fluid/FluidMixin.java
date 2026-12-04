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

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.Holder;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidIds;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.WaterFluid;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.block.v1.fluid.FabricFluid;
import net.fabricmc.fabric.impl.block.fluid.FabricFluidPropertiesData;

@Mixin(Fluid.class)
class FluidMixin implements FabricFluid {
	@Unique
	private static final OptionalDouble WATER_ITEM_MOVEMENT_MULTIPLIER = OptionalDouble.of(0.99);
	@Unique
	private static final OptionalDouble LAVA_ITEM_MOVEMENT_MULTIPLIER = OptionalDouble.of(0.95);

	@Shadow
	@Final
	private Holder.Reference<Fluid> builtInRegistryHolder;

	@Unique
	private boolean canEntityMoveDown;
	@Unique
	private boolean canEntityDrownIn;
	@Unique
	private boolean supportBoats;
	@Unique
	private boolean canEntitySprintIn;
	@Unique
	private OptionalDouble itemEntityMovementMultiplier;

	@Inject(method = "<init>", at = @At("TAIL"))
	private void copyProperties(Fluid.Properties properties, CallbackInfo ci) {
		FabricFluidPropertiesData fabricProperties = ((FabricFluidPropertiesData.Getter) properties).fabric$properties();

		this.canEntityDrownIn = fabricProperties.canEntityDrownIn;
		this.canEntityMoveDown = fabricProperties.canEntityMoveDown;
		this.supportBoats = fabricProperties.supportBoats;
		this.canEntitySprintIn = fabricProperties.canEntitySprintIn;
		this.itemEntityMovementMultiplier = fabricProperties.itemEntityMovementMultiplier;
	}

	@Override
	public boolean handleEntityTravelInFluid(LivingEntity entity, Vec3 input, double baseGravity, boolean isFalling, double oldY) {
		if ((Object) this == Fluids.WATER) {
			((LivingEntityAccessor) entity).callTravelInWater(input, baseGravity, isFalling, oldY);
		} else if ((Object) this == Fluids.LAVA) {
			((LivingEntityAccessor) entity).callTravelInLava(input, baseGravity, isFalling, oldY);
		} else if ((Object) this instanceof WaterFluid) {
			FabricFluid.travelLikeInWater(entity, (Fluid) (Object) this, input, baseGravity, isFalling, oldY);
		} else {
			FabricFluid.travelLikeInLava(entity, (Fluid) (Object) this, input, baseGravity, isFalling, oldY);
		}

		return true;
	}

	@Override
	public OptionalDouble getItemEntityMovementMultiplier(ItemEntity item) {
		if ((Object) this == Fluids.WATER) {
			return WATER_ITEM_MOVEMENT_MULTIPLIER;
		} else if ((Object) this == Fluids.LAVA) {
			return LAVA_ITEM_MOVEMENT_MULTIPLIER;
		}

		return this.itemEntityMovementMultiplier;
	}

	@Override
	public boolean canEntityMoveDown(Entity entity) {
		return this.builtInRegistryHolder.is(FluidTags.WATER) || this.canEntityMoveDown;
	}

	@Override
	public boolean canEntityDrownInFluid(LivingEntity entity) {
		return this.builtInRegistryHolder.is(FluidTags.WATER) || this.canEntityDrownIn;
	}

	@Override
	public boolean canSupportBoats(Entity entity) {
		return this.builtInRegistryHolder.is(FluidTags.WATER) || this.supportBoats;
	}

	@Override
	public boolean canEntitySprintInFluid(LivingEntity entity) {
		return (this.builtInRegistryHolder.is(FluidIds.WATER) || this.canEntitySprintIn) && entity.isEyeInFluid(this.builtInRegistryHolder.key());
	}
}
