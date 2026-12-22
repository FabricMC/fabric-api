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

import java.util.function.Function;

import net.minecraft.resources.Identifier;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;

public interface HudLayer {
	Identifier id();

	/// Returns the (possibly cached) HUD element for this layer using the given vanilla element.
	HudElement element(HudElement vanillaElement);

	/// Re-evaluates and returns this layer's HUD element.
	default HudElement refresh(HudElement vanillaElement) {
		return element(vanillaElement);
	}

	boolean isRemoved();

	static HudLayer ofVanilla(Identifier id) {
		return of(id, Function.identity(), false);
	}

	static HudLayer ofElement(Identifier id, HudElement element) {
		return of(id, $ -> element, false);
	}

	static HudLayer of(Identifier id, Function<HudElement, HudElement> operator, boolean isRemoved) {
		return new HudLayer() {
			private HudElement vanillaElement = graphics -> { };
			private HudElement element;

			@Override
			public Identifier id() {
				return id;
			}

			@Override
			public HudElement element(HudElement vanillaElement) {
				this.vanillaElement = vanillaElement;

				if (element == null) {
					element = computeElement();
				}

				return element;
			}

			@Override
			public HudElement refresh(HudElement vanillaElement) {
				this.vanillaElement = vanillaElement;
				element = computeElement();
				return element;
			}

			@Override
			public boolean isRemoved() {
				return isRemoved;
			}

			private HudElement computeElement() {
				return operator.apply(graphics -> this.vanillaElement.extractRenderState(graphics));
			}
		};
	}
}
