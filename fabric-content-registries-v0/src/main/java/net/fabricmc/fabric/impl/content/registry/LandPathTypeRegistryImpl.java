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

package net.fabricmc.fabric.impl.content.registry;

import java.util.IdentityHashMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.world.level.block.Block;

import net.fabricmc.fabric.api.registry.LandPathTypeRegistry.PathTypeProvider;

public final class LandPathTypeRegistryImpl {
	private static final Logger LOGGER = LoggerFactory.getLogger(LandPathTypeRegistryImpl.class);
	private static final Map<Block, PathTypeProvider> PATH_TYPES = new IdentityHashMap<>();

	private LandPathTypeRegistryImpl() {
	}

	public static void register(Block block, PathTypeProvider provider) {
		PathTypeProvider old = PATH_TYPES.put(block, provider);

		if (old != null) {
			LOGGER.debug("Replaced PathType provider for the block {}", block);
		}
	}

	@Nullable
	public static PathTypeProvider getPathTypeProvider(Block block) {
		return PATH_TYPES.get(block);
	}

	public static boolean isEmpty() {
		return PATH_TYPES.isEmpty();
	}
}
