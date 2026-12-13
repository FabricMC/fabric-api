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

import java.util.function.Consumer;

import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.fabricmc.fabric.impl.command.InternalRequiredArgumentBuilderExtension;

@Mixin(RequiredArgumentBuilder.class)
class RequiredArgumentBuilderMixin implements InternalRequiredArgumentBuilderExtension {
	@Unique
	private Consumer<SuggestionProvider<?>> suggestionValidator = _ -> { };

	@Inject(method = "suggests", at = @At("HEAD"))
	private void validateSuggestion(SuggestionProvider<?> provider, CallbackInfoReturnable<RequiredArgumentBuilder<?, ?>> cir) {
		this.suggestionValidator.accept(provider);
	}

	@Override
	public void fabric$setSuggestionValidator(Consumer<SuggestionProvider<?>> suggestionValidator) {
		this.suggestionValidator = suggestionValidator;
	}
}
