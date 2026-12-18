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

package net.fabricmc.fabric.test.registry.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.fabricmc.fabric.api.registry.v1.RegistryEvents;

@SuppressWarnings("deprecation")
public class RegistryEntryAddedCallbackTest {
	@Mock
	private Consumer<Holder.Reference<String>> mockConsumer;

	@Captor
	private ArgumentCaptor<Holder.Reference<String>> captor;

	@BeforeAll
	static void beforeAll() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@BeforeEach
	void beforeEach() {
		MockitoAnnotations.openMocks(this);
	}

	@Test
	void testEntryAddedCallback() {
		ResourceKey<Registry<String>> testRegistryKey = ResourceKey.createRegistryKey(id(UUID.randomUUID().toString()));
		MappedRegistry<String> testRegistry = FabricRegistryBuilder.create(testRegistryKey)
				.buildAndRegister();

		Registry.register(testRegistry, id("before"), "before");
		RegistryEvents.onEachEntry(testRegistry, mockConsumer::accept);

		// Test that the callback can register new entries.
		RegistryEntryAddedCallback.allEntries(testRegistry, s -> {
			if (s.value().equals("before")) {
				Registry.register(testRegistry, id("during"), "during");
			}
		});

		Registry.register(testRegistry, id("after"), "after");

		verify(mockConsumer, times(3)).accept(captor.capture());

		List<String> values = captor.getAllValues()
				.stream()
				.map(Holder.Reference::value)
				.toList();

		assertEquals(List.of("before", "during", "after"), values);
	}

	@Test
	void legacyAndCurrentListenersSharePhases() {
		ResourceKey<Registry<String>> key = ResourceKey.createRegistryKey(id("shared_phases"));
		Registry<String> registry = FabricRegistryBuilder.create(key).buildAndRegister();
		Registry.register(registry, id("existing"), "existing");
		Event<RegistryEntryAddedCallback<String>> legacy = RegistryEntryAddedCallback.event(registry);
		Event<RegistryEvents.EntryAdded<String>> current = RegistryEvents.entryAdded(registry);
		List<String> calls = new ArrayList<>();
		Identifier entryId = id("entry");

		current.register(entry -> {
			assertSame(registry.get(entryId).orElseThrow(), entry);
			calls.add("first");
		});
		legacy.register((rawId, id, entry) -> {
			assertEquals(1, rawId);
			assertEquals(entryId, id);
			assertEquals("value", entry);
			calls.add("second");
		});
		current.register(entry -> calls.add("third"));
		legacy.register(id("early"), (rawId, id, entry) -> calls.add("early"));
		legacy.addPhaseOrdering(id("early"), Event.DEFAULT_PHASE);

		Registry.register(registry, entryId, "value");

		assertSame(legacy, RegistryEntryAddedCallback.event(registry));
		assertEquals(List.of("early", "first", "second", "third"), calls);
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("registry_sync_test_entry_added_test", path);
	}
}
