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

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.mojang.serialization.Lifecycle;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.registry.v1.FabricRegistry;
import net.fabricmc.fabric.api.registry.v1.RegistryAttribute;
import net.fabricmc.fabric.api.registry.v1.RegistryAttributeHolder;
import net.fabricmc.fabric.api.registry.v1.RegistryEntryAddedCallback;
import net.fabricmc.fabric.impl.registry.FabricRegistryApiInit;
import net.fabricmc.fabric.impl.registry.ListenableRegistry;

@Mixin(MappedRegistry.class)
abstract class MappedRegistryMixin<T> implements WritableRegistry<T>, ListenableRegistry<T>, FabricRegistry {
	// Namespaces used by the vanilla game. "brigadier" is used by command argument type registry.
	// While Realms use "realms" namespace, it is irrelevant for Registry Sync.
	@Unique
	private static final Set<String> VANILLA_NAMESPACES = Set.of("minecraft", "brigadier");

	@Shadow
	@Final
	private Reference2IntMap<T> toId;
	@Shadow
	@Final
	private Map<Identifier, Holder.Reference<T>> byLocation;

	@Shadow
	public abstract ResourceKey<? extends Registry<T>> key();

	@Unique
	private static final Logger FABRIC_LOGGER = LoggerFactory.getLogger(MappedRegistryMixin.class);

	@Unique
	private Event<RegistryEntryAddedCallback<T>> fabric_addObjectEvent;

	@Unique
	// invariant: the sets of keys and values are disjoint (every alias points to a 'deepest' non-alias ID)
	private Map<Identifier, Identifier> aliases = new HashMap<>();

	@Shadow
	@Final
	private ResourceKey<? extends Registry<T>> key;

	@Shadow
	protected abstract void validateWrite();

	@Override
	public Event<RegistryEntryAddedCallback<T>> fabric_getAddObjectEvent() {
		return fabric_addObjectEvent;
	}

	@Inject(method = "<init>(Lnet/minecraft/resources/ResourceKey;Lcom/mojang/serialization/Lifecycle;Z)V", at = @At("RETURN"))
	private void init(ResourceKey<?> key, Lifecycle lifecycle, boolean intrusive, CallbackInfo ci) {
		fabric_addObjectEvent = EventFactory.createArrayBacked(RegistryEntryAddedCallback.class,
			(callbacks) -> (rawId, id, object) -> {
				for (RegistryEntryAddedCallback<T> callback : callbacks) {
					callback.onEntryAdded(rawId, id, object);
				}
			}
		);
	}

	@Unique
	private void onChange(ResourceKey<T> resourceKey) {
		if (!FabricRegistryApiInit.postBootstrap && VANILLA_NAMESPACES.contains(resourceKey.identifier().getNamespace())) {
			return;
		}

		RegistryAttributeHolder holder = RegistryAttributeHolder.get(key());

		if (holder.hasAttribute(RegistryAttribute.MODDED)) {
			return;
		}

		// A temporary registry can share a key with a built-in registry.
		if (FabricRegistryApiInit.postBootstrap) {
			Registry<?> builtIn = BuiltInRegistries.REGISTRY.getValue(key().identifier());

			if (builtIn != null && builtIn != this && builtIn.key().equals(key())) {
				return;
			}
		}

		FABRIC_LOGGER.debug("Registry {} has been marked as modded, holder {} was changed", key().identifier(), resourceKey.identifier());
		holder.addAttribute(RegistryAttribute.MODDED);
	}

	@Inject(method = "register", at = @At("HEAD"))
	private void checkAlias(ResourceKey<T> key, T entry, RegistrationInfo registrationInfo, CallbackInfoReturnable<Holder.Reference<T>> info) {
		Identifier id = key.identifier();
		Identifier target = aliases.get(id);

		if (target != null) {
			validateWrite();
			throw new IllegalArgumentException(
					"Tried registering %s to registry %s, but it is already an alias (for %s)".formatted(id, this.key, target)
			);
		}
	}

	@Inject(method = "register", at = @At("RETURN"))
	private void set(ResourceKey<T> key, T entry, RegistrationInfo arg, CallbackInfoReturnable<Holder.Reference<T>> info) {
		// We need to restore the 1.19 behavior of binding the value to references immediately.
		// Unfrozen registries cannot be interacted with otherwise, because the references would throw when
		// trying to access their values.
		info.getReturnValue().bindValue(entry);

		fabric_addObjectEvent.invoker().onEntryAdded(toId.getInt(entry), key.identifier(), entry);
		onChange(key);
	}

	@Override
	public void addAlias(Identifier old, Identifier newId) {
		Objects.requireNonNull(old, "alias cannot be null");
		Objects.requireNonNull(newId, "aliased id cannot be null");

		if (aliases.containsKey(old)) {
			throw new IllegalArgumentException(
					"Tried adding %s as an alias for %s, but it is already an alias (for %s) in registry %s".formatted(
							old,
							newId,
							aliases.get(old),
							this.key
					)
			);
		}

		if (this.byLocation.containsKey(old)) {
			throw new IllegalArgumentException(
					"Tried adding %s as an alias, but it is already present in registry %s".formatted(
							old,
							this.key
					)
			);
		}

		if (old.equals(aliases.get(newId))) {
			// since an alias corresponds to at most one identifier, this is the only way to create a cycle
			// that doesn't already fall under the first condition
			throw new IllegalArgumentException(
					"Making %1$s an alias of %2$s would create a cycle, as %2$s is already an alias of %1$s (registry %3$s)".formatted(
							old,
							newId,
							this.key
					)
			);
		}

		if (!this.byLocation.containsKey(newId)) {
			FABRIC_LOGGER.warn(
					"Adding {} as an alias for {}, but the latter doesn't exist in registry {}",
					old,
					newId,
					this.key
			);
		}

		validateWrite();

		// recompute alias map to preserve invariant, i.e. make sure all keys point to a non-alias ID
		Identifier deepest = aliases.getOrDefault(newId, newId);

		for (Map.Entry<Identifier, Identifier> entry : aliases.entrySet()) {
			if (old.equals(entry.getValue())) {
				entry.setValue(deepest);
			}
		}

		aliases.put(old, deepest);
		FABRIC_LOGGER.debug("Adding alias {} for {} in registry {}", old, newId, this.key);
	}

	@ModifyVariable(
			method = {
					"get(Lnet/minecraft/resources/Identifier;)Ljava/util/Optional;",
					"getValue(Lnet/minecraft/resources/Identifier;)Ljava/lang/Object;",
					"containsKey(Lnet/minecraft/resources/Identifier;)Z"
			},
			at = @At("HEAD"),
			argsOnly = true
	)
	private Identifier aliasIdentifierParameter(Identifier original) {
		return aliases.getOrDefault(original, original);
	}

	@ModifyVariable(
			method = {
					"getValue(Lnet/minecraft/resources/ResourceKey;)Ljava/lang/Object;",
					"get(Lnet/minecraft/resources/ResourceKey;)Ljava/util/Optional;",
					"getOrCreateHolderOrThrow",
					"containsKey(Lnet/minecraft/resources/ResourceKey;)Z",
					"registrationInfo"
			},
			at = @At("HEAD"),
			argsOnly = true
	)
	private ResourceKey<T> aliasResourceKeyParameter(ResourceKey<T> original) {
		if (original == null) {
			return null;
		}

		Identifier aliased = aliases.get(original.identifier());
		return aliased == null ? original : ResourceKey.create(original.registryKey(), aliased);
	}
}
