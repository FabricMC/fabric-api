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

package net.fabricmc.fabric.impl.client.rendering.hud;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.joml.Matrix3x2fStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

public class HudElementRegistryTest {
	private final List<String> drawnLayers = new ArrayList<>();

	@SuppressWarnings("MisorderedAssertEqualsArguments")
	@Test
	void assertVanillaIds() {
		// Make sure HudElementRegistryImpl.VANILLA_ELEMENT_IDS is correct and in sync with VanillaHudElements
		Assertions.assertEquals(Arrays.stream(VanillaHudElements.class.getDeclaredFields()).map(f -> {
			try {
				return f.get(null);
			} catch (IllegalAccessException e) {
				throw new RuntimeException("Failed to access VanillaHudElements field: " + f.getName(), e);
			}
		}).toList(), HudElementRegistryImpl.VANILLA_ELEMENT_IDS);
	}

	@Test
	void addLayer() {
		HudElementRegistry.addLast(testIdentifier("layer1"), testElement("layer1"));
		HudElementRegistry.addLast(testIdentifier("layer2"), testElement("layer2"));
		HudElementRegistry.addLast(testIdentifier("layer3"), testElement("layer3"));

		assertOrder(List.of("layer1", "layer2", "layer3"));
	}

	@Test
	void addBefore() {
		HudElementRegistry.addLast(testIdentifier("layer1"), testElement("layer1"));
		HudElementRegistry.addLast(testIdentifier("layer2"), testElement("layer2"));

		HudElementRegistry.attachElementBefore(testIdentifier("layer1"), testIdentifier("before1"), testElement("before1"));

		assertOrder(List.of("before1", "layer1", "layer2"));
	}

	@Test
	void addAfter() {
		HudElementRegistry.addLast(testIdentifier("layer1"), testElement("layer1"));
		HudElementRegistry.addLast(testIdentifier("layer2"), testElement("layer2"));

		HudElementRegistry.attachElementAfter(testIdentifier("layer1"), testIdentifier("after1"), testElement("after1"));

		assertOrder(List.of("layer1", "after1", "layer2"));
	}

	@Test
	void removeLayer() {
		HudElementRegistry.addLast(testIdentifier("layer1"), testElement("layer1"));
		HudElementRegistry.addLast(testIdentifier("layer2"), testElement("layer2"));
		HudElementRegistry.addLast(testIdentifier("layer3"), testElement("layer3"));
		HudElementRegistry.addLast(testIdentifier("layer4"), testElement("layer4"));

		HudElementRegistry.removeElement(testIdentifier("layer2"));
		HudElementRegistry.removeElement(testIdentifier("layer4"));

		assertOrder(List.of("layer1", "layer3"));
	}

	@Test
	void replaceLayer() {
		HudElementRegistry.addLast(testIdentifier("layer1"), testElement("layer1"));
		HudElementRegistry.addLast(testIdentifier("layer2"), testElement("layer2"));
		HudElementRegistry.addLast(testIdentifier("layer3"), testElement("layer3"));

		HudElementRegistry.replaceElement(testIdentifier("layer2"), layer -> testElement("replaced"));

		assertOrder(List.of("layer1", "replaced", "layer3"));
	}

	@Test
	void replaceVanillaLayer() {
		HudElementRegistry.replaceElement(VanillaHudElements.CHAT, layer -> testElement("replaced"));

		assertOrder(List.of("replaced"));
	}

	@Test
	void validateUnique() {
		HudElementRegistry.addLast(testIdentifier("layer1"), testElement("layer1"));
		HudElementRegistry.addLast(testIdentifier("layer2"), testElement("layer2"));
		HudElementRegistry.addLast(testIdentifier("layer3"), testElement("layer3"));

		Assertions.assertDoesNotThrow(() -> HudElementRegistryImpl.validateUnique(testIdentifier("layer4")));
		Assertions.assertThrows(IllegalArgumentException.class, () -> HudElementRegistryImpl.validateUnique(testIdentifier("layer2")));
	}

	@Test
	void findLayer() {
		HudElementRegistry.addLast(testIdentifier("layer1"), testElement("layer1"));
		HudElementRegistry.addLast(testIdentifier("layer2"), testElement("layer2"));
		HudElementRegistry.addLast(testIdentifier("layer3"), testElement("layer3"));

		Assertions.assertTrue(HudElementRegistryImpl.findLayer(testIdentifier("layer2"), (layer, iterator) -> {
			iterator.add(HudLayer.ofElement(testIdentifier("found"), testElement("found")));
			return true;
		}));

		assertOrder(List.of("layer1", "layer2", "found", "layer3"));
	}

	@Test
	void visitLayers() {
		HudElementRegistry.addLast(testIdentifier("layer1"), testElement("layer1"));
		HudElementRegistry.addLast(testIdentifier("layer2"), testElement("layer2"));
		HudElementRegistry.addLast(testIdentifier("layer3"), testElement("layer3"));

		Assertions.assertTrue(HudElementRegistryImpl.visitLayers((layer, iterator) -> {
			// Skip vanilla layers
			if ("minecraft".equals(layer.id().getNamespace())) {
				return false;
			}

			String path = layer.id().getPath();
			String name = "visited" + path.substring(path.length() - 1);
			iterator.add(HudLayer.ofElement(testIdentifier(name), testElement(name)));
			return true;
		}));

		assertOrder(List.of("layer1", "visited1", "layer2", "visited2", "layer3", "visited3"));
	}

	@Test
	void updateActiveLayers() {
		DeltaTracker deltaTracker = mock(DeltaTracker.class);
		HudElement activeElement = mock(HudElement.class);
		HudElement removedElement = mock(HudElement.class);
		HudElementRegistry.addFirst(testIdentifier("active"), activeElement);
		HudElementRegistry.addLast(testIdentifier("removed"), removedElement);
		HudElementRegistry.removeElement(testIdentifier("removed"));

		HudElementRegistryImpl.update(deltaTracker);

		verify(activeElement).update(deltaTracker);
		verify(removedElement, never()).update(deltaTracker);
	}

	@Test
	void updateReplacementBeforeExtraction() {
		DeltaTracker deltaTracker = mock(DeltaTracker.class);
		HudElement original = mock(HudElement.class);
		List<HudElement> replacements = new ArrayList<>();
		HudElementRegistry.addLast(testIdentifier("replacement"), original);
		HudElementRegistry.replaceElement(testIdentifier("replacement"), element -> {
			HudElement replacement = new HudElement() {
				private boolean updated;

				@Override
				public void update(DeltaTracker tracker) {
					Assertions.assertSame(deltaTracker, tracker);
					updated = true;
				}

				@Override
				public void extractRenderState(GuiGraphicsExtractor graphics) {
					Assertions.assertTrue(updated);
					drawnLayers.add("updated");
				}
			};
			replacements.add(replacement);
			return replacement;
		});

		// replacer should not be evaluated eagerly
		assertEquals(0, replacements.size());

		HudElementRegistryImpl.update(deltaTracker);
		assertOrder(List.of("updated"));
		assertEquals(1, replacements.size());
		verify(original, never()).update(deltaTracker);
	}

	@Test
	void dynamicReplacer() {
		DeltaTracker deltaTracker = mock(DeltaTracker.class);
		HudElement original = mock(HudElement.class);
		boolean[] hidden = { false };
		List<HudElement> replacements = new ArrayList<>();

		HudElementRegistry.addLast(testIdentifier("dynamic"), original);
		HudElementRegistry.replaceElement(testIdentifier("dynamic"), _ -> {
			HudElement replacement = hidden[0] ? _ -> drawnLayers.add("hidden") : _ -> drawnLayers.add("visible");
			replacements.add(replacement);
			return replacement;
		});

		assertEquals(0, replacements.size());

		HudElementRegistryImpl.update(deltaTracker);
		assertOrder(List.of("visible"));
		assertEquals(1, replacements.size());

		hidden[0] = true;
		HudElementRegistryImpl.update(deltaTracker);
		assertOrder(List.of("hidden"));
		assertEquals(2, replacements.size());
	}

	@Test
	void chainedDynamicReplacer() {
		DeltaTracker deltaTracker = mock(DeltaTracker.class);
		HudElement original = mock(HudElement.class);
		boolean[] hidden = { false };
		List<HudElement> firstReplacements = new ArrayList<>();
		List<HudElement> secondReplacements = new ArrayList<>();

		HudElementRegistry.addLast(testIdentifier("chained"), original);
		HudElementRegistry.replaceElement(testIdentifier("chained"), _ -> {
			HudElement replacement = hidden[0] ? _ -> drawnLayers.add("first-hidden") : _ -> drawnLayers.add("first-visible");
			firstReplacements.add(replacement);
			return replacement;
		});
		HudElementRegistry.replaceElement(testIdentifier("chained"), element -> {
			HudElement replacement = graphics -> {
				element.extractRenderState(graphics);
				drawnLayers.add("second");
			};
			secondReplacements.add(replacement);
			return replacement;
		});

		HudElementRegistryImpl.update(deltaTracker);
		assertOrder(List.of("first-visible", "second"));
		assertEquals(1, firstReplacements.size());
		assertEquals(1, secondReplacements.size());

		hidden[0] = true;
		HudElementRegistryImpl.update(deltaTracker);
		assertOrder(List.of("first-hidden", "second"));
		assertEquals(2, firstReplacements.size());
		assertEquals(2, secondReplacements.size());
	}

	@Test
	void cachedVanillaElementUsesCurrentExtraction() {
		HudLayer layer = HudLayer.ofVanilla(VanillaHudElements.CHAT);
		HudElement first = layer.element(testElement("first"));
		first.extractRenderState(null);
		HudElement second = layer.element(testElement("second"));
		second.extractRenderState(null);

		Assertions.assertSame(first, second);
		assertEquals(List.of("first", "second"), drawnLayers);
	}

	private HudElement testElement(String name) {
		return graphics -> drawnLayers.add(name);
	}

	private Identifier testIdentifier(String name) {
		return Identifier.fromNamespaceAndPath("test", name);
	}

	private void assertOrder(List<String> expectedLayers) {
		GuiGraphicsExtractor graphics = mock(GuiGraphicsExtractor.class);
		Matrix3x2fStack matrixStack = mock(Matrix3x2fStack.class);

		when(graphics.pose()).thenReturn(matrixStack);

		drawnLayers.clear();

		for (Identifier id : HudElementRegistryImpl.VANILLA_ELEMENT_IDS) {
			HudElementRegistryImpl.ROOT_ELEMENTS.get(id).extractRenderState(
					graphics,
					_ -> { });
		}

		assertEquals(expectedLayers, drawnLayers);
	}

	@AfterEach
	void cleanUpLayers() {
		HudElementRegistryImpl.visitLayers((layer, iterator) -> {
			if (!"minecraft".equals(layer.id().getNamespace())) {
				iterator.remove();
			}

			return true;
		});
	}
}
