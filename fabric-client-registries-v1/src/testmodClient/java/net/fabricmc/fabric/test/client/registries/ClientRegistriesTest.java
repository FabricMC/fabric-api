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

package net.fabricmc.fabric.test.client.registries;

import java.util.Objects;

import com.mojang.serialization.MapCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import net.fabricmc.api.ClientModInitializer;

public class ClientRegistriesTest implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger(ClientRegistriesTest.class);
	@Override
	public void onInitializeClient() {
		// TODO: this could be made a little less primitive
		Registry.register(BuiltInClientRegistries.SPRITE_SOURCE_TYPE, Identifier.parse("fabric:todo"), TodoSpriteSource.CODEC);
		LOGGER.info("{}", Objects.requireNonNull(BuiltInClientRegistries.SPRITE_SOURCE_TYPE.getValue(Identifier.parse("fabric:todo"))));
	}

	private static class TodoSpriteSource implements SpriteSource {
		static final TodoSpriteSource INSTANCE = new TodoSpriteSource();
		static final MapCodec<TodoSpriteSource> CODEC = MapCodec.unit(INSTANCE);
		@Override
		public void run(ResourceManager resourceManager, Output output) {

		}

		@Override
		public MapCodec<TodoSpriteSource> codec() {
			return CODEC;
		}
	}
}
