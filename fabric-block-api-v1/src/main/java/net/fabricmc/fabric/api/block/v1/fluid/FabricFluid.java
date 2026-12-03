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

import java.util.OptionalDouble;

import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.mixin.block.fluid.LivingEntityAccessor;

/**
 * General-purpose Fabric-provided extensions for {@link Fluid} subclasses.
 *
 * <p>Note: This interface is automatically implemented on all fluids via Mixin and interface injection.
 */
public interface FabricFluid {
	/**
	 * Used to apply fluid movement logic for the entity.
	 * For implementing this method, you can simply call
	 * {@link FabricFluid#travelLikeInWater(LivingEntity, Fluid, Vec3, double, boolean, double)},
	 * {@link FabricFluid#travelLikeInLava(LivingEntity, Fluid, Vec3, double, boolean, double)}
	 * or implement fully custom logic yourself.
	 *
	 * @param entity entity that is moving through a fluid
	 * @param input entity's movement input
	 * @param baseGravity entity's gravity
	 * @param isFalling whatever entity is currently falling or not
	 * @param oldY old y position value
	 */
	default boolean handleEntityTravelInFluid(LivingEntity entity, Vec3 input, double baseGravity, boolean isFalling, double oldY) {
		throw new AssertionError("Implemented in Mixin");
	}

	/**
	 * Provides a custom item entity fluid movement multiplier.
	 * In vanilla, water returns 0.99, while lava returns 0.95.
	 *
	 * @param item item entity checked for
	 * @return an optional multiplier, if empty, it will be skipped and act as if the item was in air
	 */
	default OptionalDouble getItemEntityMovementMultiplier(ItemEntity item) {
		throw new AssertionError("Implemented in Mixin");
	}

	/**
	 * Checks if player can controllably go down faster by sneaking while in fluid.
	 *
	 * @param entity entity that is moving through a fluid
	 */
	default boolean canEntityMoveDown(Entity entity) {
		throw new AssertionError("Implemented in Mixin");
	}

	/**
	 * Checks if entity should drown while submerged in fluid.
	 *
	 * @param entity entity to check against
	 */
	default boolean canEntityDrownInFluid(LivingEntity entity) {
		throw new AssertionError("Implemented in Mixin");
	}

	/**
	 * Checks if boat-like entity should be able to float on this fluid.
	 *
	 * @param entity entity that is moving through a fluid
	 */
	default boolean canSupportBoats(Entity entity) {
		throw new AssertionError("Implemented in Mixin");
	}

	/**
	 * Checks if entity should be able to sprint in this fluid.
	 *
	 * @param entity entity that is moving through a fluid
	 */
	default boolean canEntitySprintInFluid(LivingEntity entity) {
		throw new AssertionError("Implemented in Mixin");
	}

	/**
	 * Called when entity enters a fluid.
	 *
	 * @param entity entity that is entered the fluid
	 */
	default void onEntityFluidEnter(Entity entity) { }

	/**
	 * Called when entity exits a fluid.
	 *
	 * @param entity entity that is entered the fluid
	 */
	default void onEntityFluidExit(Entity entity) { }

	/**
	 * Makes provided entity move like if it was in water, while respecting fluid's custom drag attribute.
	 *
	 * @param entity entity that is moving through a fluid
	 * @param fluid fluid the movement logic is applied for
	 * @param input entity's movement input
	 * @param baseGravity entity's gravity
	 * @param isFalling whatever entity is currently falling or not
	 * @param oldY old y position value
	 */
	static void travelLikeInWater(LivingEntity entity, Fluid fluid, Vec3 input, double baseGravity, boolean isFalling, double oldY) {
		float slowDown = entity.isSprinting() ? 0.9F : fluid.getDrag();
		float speed = 0.02F;
		float waterWalker = (float) entity.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY);

		if (!entity.onGround()) {
			waterWalker *= 0.5F;
		}

		if (waterWalker > 0.0F) {
			slowDown += (0.54600006F - slowDown) * waterWalker;
			speed += (entity.getSpeed() - speed) * waterWalker;
		}

		if (entity.hasEffect(MobEffects.DOLPHINS_GRACE)) {
			slowDown = 0.96F;
		}

		entity.moveRelative(speed, input);
		entity.move(MoverType.SELF, entity.getDeltaMovement());
		Vec3 movement = entity.getDeltaMovement();

		if (entity.horizontalCollision && entity.onClimbable()) {
			movement = new Vec3(movement.x, 0.2, movement.z);
		}

		movement = movement.multiply(slowDown, fluid.getDrag(), slowDown);
		entity.setDeltaMovement(entity.getFluidFallingAdjustedMovement(baseGravity, isFalling, movement));
		((LivingEntityAccessor) entity).callJumpOutOfFluid(oldY);
	}

	/**
	 * Makes provided entity move like if it was in lava, while respecting fluid's custom drag attribute.
	 *
	 * @param entity entity that is moving through a fluid
	 * @param fluid fluid the movement logic is applied for
	 * @param input entity's movement input
	 * @param baseGravity entity's gravity
	 * @param isFalling whatever entity is currently falling or not
	 * @param oldY old y position value
	 */
	static void travelLikeInLava(LivingEntity entity, Fluid fluid, Vec3 input, double baseGravity, boolean isFalling, double oldY) {
		entity.moveRelative(0.02F, input);
		entity.move(MoverType.SELF, entity.getDeltaMovement());

		if (entity.isFluidDeepEnoughToSwim(fluid.builtInRegistryHolder().key())) {
			entity.setDeltaMovement(entity.getDeltaMovement().scale(fluid.getDrag()));
		} else {
			entity.setDeltaMovement(entity.getDeltaMovement().multiply(fluid.getDrag(), 0.8F, fluid.getDrag()));
			Vec3 movement = entity.getFluidFallingAdjustedMovement(baseGravity, isFalling, entity.getDeltaMovement());
			entity.setDeltaMovement(movement);
		}

		if (baseGravity != 0.0) {
			entity.addDeltaMovement(0.0, -baseGravity / 4.0, 0.0);
		}

		((LivingEntityAccessor) entity).callJumpOutOfFluid(oldY);
	}

	/**
	 * Fabric-provided extensions for {@link Fluid.Properties}.
	 * This interface is automatically implemented on all fluid properties via Mixin and interface injection.
	 */
	interface FabricProperties {
		/**
		 * Allows boats to float on this fluid.
		 * See {@link FabricFluid#canSupportBoats(Entity)}
		 */
		default Fluid.Properties supportsBoats() {
			throw new AssertionError("Implemented in Mixin");
		}

		/**
		 * Allows entities to sprint in this fluid.
		 * See {@link FabricFluid#canEntitySprintInFluid(LivingEntity)}
		 */
		default Fluid.Properties allowSprintingIn() {
			throw new AssertionError("Implemented in Mixin");
		}

		/**
		 * Allows entities to drown in this fluid.
		 * See {@link FabricFluid#canEntityDrownInFluid(LivingEntity)}
		 */
		default Fluid.Properties canDrownIn() {
			throw new AssertionError("Implemented in Mixin");
		}

		/**
		 * Allows entities to move down in this fluid.
		 * See {@link FabricFluid#canEntityMoveDown(Entity)}
		 */
		default Fluid.Properties allowMovingDown() {
			throw new AssertionError("Implemented in Mixin");
		}

		/**
		 * Sets the item entity fluid movement multiplier.
		 * See {@link FabricFluid#getItemEntityMovementMultiplier(ItemEntity)}
		 */
		default Fluid.Properties itemEntityMovementMultiplier(double multiplier) {
			throw new AssertionError("Implemented in Mixin");
		}
	}
}
