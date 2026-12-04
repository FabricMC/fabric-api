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

import java.util.function.Predicate;

import com.mojang.brigadier.CommandDispatcher;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.commands.CommandBox;
import net.minecraft.commands.ParseContext;

@Mixin(CommandBox.class)
public interface CommandBoxAccessor<C extends ParseContext> {
	@Accessor("dispatcher")
	CommandDispatcher<C> fabric_getDispatcher();

	@Invoker("convertNodePermissionCheck")
	static Predicate<?> fabric$convertNodePermissionCheck(Predicate<?> original) {
		throw new AssertionError("mixin");
	}

	@Invoker("runWithParseContext")
	static <T extends @Nullable Object> T fabric$runWithParseContext(ScopedValue.CallableOp<T, RuntimeException> action, ParseContext context) {
		throw new AssertionError("mixin");
	}
}
