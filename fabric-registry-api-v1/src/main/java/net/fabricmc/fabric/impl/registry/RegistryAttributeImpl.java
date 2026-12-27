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

package net.fabricmc.fabric.impl.registry;

import java.util.EnumSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.VisibleForTesting;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

import net.fabricmc.fabric.api.registry.v1.RegistryAttribute;
import net.fabricmc.fabric.api.registry.v1.RegistryAttributeHolder;
import net.fabricmc.loader.api.FabricLoader;

public final class RegistryAttributeImpl implements RegistryAttributeHolder {
	private static final EnumSet<RegistryAttribute> ALLOWED_CLIENT_ATTRIBUTES = EnumSet.of(RegistryAttribute.MODDED);
	private static final Identifier CLIENT_REGISTRY_ROOT = Identifier.withDefaultNamespace("client_root");

	private static final Map<ResourceKey<?>, RegistryAttributeImpl> HOLDER_MAP = new ConcurrentHashMap<>();

	public static RegistryAttributeImpl getHolder(ResourceKey<?> resourceKey) {
		return HOLDER_MAP.computeIfAbsent(resourceKey, RegistryAttributeImpl::new);
	}

	private final ResourceKey<?> key;
	private final boolean clientRegistry;
	private final EnumSet<RegistryAttribute> attributes = EnumSet.noneOf(RegistryAttribute.class);
	private boolean syncUnavailable;

	private RegistryAttributeImpl(ResourceKey<?> key) {
		this.key = key;
		clientRegistry = key.registry().equals(CLIENT_REGISTRY_ROOT) || key.equals(ResourceKey.createRegistryKey(CLIENT_REGISTRY_ROOT));
	}

	void markSyncUnavailable() {
		syncUnavailable = true;
	}

	boolean requiresSync() {
		return attributes.contains(RegistryAttribute.MODDED) && attributes.contains(RegistryAttribute.SYNCED);
	}

	@Override
	public RegistryAttributeHolder addAttribute(RegistryAttribute attribute) {
		if (clientRegistry && !ALLOWED_CLIENT_ATTRIBUTES.contains(attribute)) {
			throw new IllegalArgumentException("Attribute " + attribute + " is not supported for client registries");
		}

		if (attribute == RegistryAttribute.SAVE_DATA_VALIDATED && !FabricRegistryApiInit.isSyncLoaded()) {
			throw new IllegalStateException("Save validation for " + key.identifier() + " requires Fabric Registry Sync");
		}

		boolean added = attributes.add(attribute);

		if (added && syncUnavailable && requiresSync()) {
			attributes.remove(attribute);
			throw new IllegalStateException("Modified registry " + key.identifier() + " requires Fabric Registry Sync");
		}

		return this;
	}

	@VisibleForTesting
	public void removeAttribute(RegistryAttribute attribute) {
		if (!FabricLoader.getInstance().isDevelopmentEnvironment()) {
			throw new AssertionError();
		}

		attributes.remove(attribute);
	}

	@Override
	public boolean hasAttribute(RegistryAttribute attribute) {
		return attributes.contains(attribute);
	}

	public EnumSet<RegistryAttribute> getAttributes() {
		return attributes;
	}
}
