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

package net.fabricmc.fabric.mixin.registry;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.BuiltinRegistryBuilder;

import net.fabricmc.fabric.impl.registry.FabricRegistryApiInit;

@Mixin(BuiltInRegistries.class)
class BuiltInRegistriesMixin {
	@Unique
	private static boolean hasInitialised;

	@Redirect(method = "bootStrap", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/registries/BuiltinRegistryBuilder;bootStrap()V"))
	private static void delayRegistryFreeze(BuiltinRegistryBuilder builder) {
		if (!hasInitialised) {
			hasInitialised = true;
			builder.createContents();

			for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
				((MappedRegistry<?>) registry).bindAllTagsToEmpty();
			}
		} else {
			FabricRegistryApiInit.validateSyncSupport();
			builder.freeze();
			BuiltinRegistryBuilder.validate(builder.registry);
		}
	}
}
