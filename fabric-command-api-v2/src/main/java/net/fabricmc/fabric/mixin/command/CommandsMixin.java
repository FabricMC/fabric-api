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

package net.fabricmc.fabric.mixin.command;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.commands.suggestions.CustomSuggestion;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.impl.command.InternalArgumentBuilderExtension;
import net.fabricmc.fabric.impl.command.InternalRequiredArgumentBuilderExtension;

@Mixin(Commands.class)
abstract class CommandsMixin {
	@Inject(method = "registerVanillaCommands", at = @At("RETURN"))
	private static void fabric_addCommands(CommandDispatcher<CommandSourceStack> dispatcher, Commands.CommandSelection selection, CommandBuildContext buildContext, CallbackInfo ci) {
		CommandRegistrationCallback.EVENT.invoker().register(dispatcher, buildContext, selection);
	}

	@ModifyReturnValue(method = "literal", at = @At("RETURN"))
	private static LiteralArgumentBuilder<CommandSourceStack> setupValidatorsForLiteral(LiteralArgumentBuilder<CommandSourceStack> original) {
		((InternalArgumentBuilderExtension) original).fabric$setRequirementValidator(CommandBoxAccessor::fabric$convertNodePermissionCheck);
		return original;
	}

	@ModifyReturnValue(method = "argument", at = @At("RETURN"))
	private static RequiredArgumentBuilder<CommandSourceStack, ?> setupValidatorsForArgument(RequiredArgumentBuilder<CommandSourceStack, ?> original) {
		((InternalArgumentBuilderExtension) original).fabric$setRequirementValidator(CommandBoxAccessor::fabric$convertNodePermissionCheck);
		((InternalRequiredArgumentBuilderExtension) original).fabric$setSuggestionValidator(CustomSuggestion::castOrThrow);
		return original;
	}

	@Inject(method = "argument", at = @At("HEAD"))
	private static void validateArgumentType(String name, ArgumentType<?> type, CallbackInfoReturnable<RequiredArgumentBuilder<CommandSourceStack, ?>> cir) {
		SerializableArgument.castOrThrow(type);
	}
}
