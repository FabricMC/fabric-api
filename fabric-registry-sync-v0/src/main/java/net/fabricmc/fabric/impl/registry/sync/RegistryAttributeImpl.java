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

package net.fabricmc.fabric.impl.registry.sync;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.resources.ResourceKey;

import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.api.event.registry.RegistryAttributeHolder;

@SuppressWarnings("deprecation")
public final class RegistryAttributeImpl implements RegistryAttributeHolder {
	private static final Map<ResourceKey<?>, RegistryAttributeHolder> HOLDER_MAP = new ConcurrentHashMap<>();

	public static RegistryAttributeHolder getHolder(ResourceKey<?> resourceKey) {
		return HOLDER_MAP.computeIfAbsent(resourceKey, RegistryAttributeImpl::new);
	}

	public static net.fabricmc.fabric.api.registry.v1.RegistryAttribute unwrap(RegistryAttribute attribute) {
		return net.fabricmc.fabric.api.registry.v1.RegistryAttribute.valueOf(attribute.name());
	}

	private final net.fabricmc.fabric.api.registry.v1.RegistryAttributeHolder delegate;

	private RegistryAttributeImpl(ResourceKey<?> key) {
		delegate = net.fabricmc.fabric.api.registry.v1.RegistryAttributeHolder.get(key);
	}

	@Override
	public RegistryAttributeHolder addAttribute(RegistryAttribute attribute) {
		delegate.addAttribute(unwrap(attribute));
		return this;
	}

	@Override
	public boolean hasAttribute(RegistryAttribute attribute) {
		return delegate.hasAttribute(unwrap(attribute));
	}
}
