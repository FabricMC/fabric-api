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

import java.util.function.Function;

import net.minecraft.resources.Identifier;

import net.fabricmc.fabric.api.event.Event;

public final class LegacyRegistryEvent<T, L> extends Event<L> {
	private final Event<T> delegate;
	private final Function<L, T> adaptListener;
	private final Function<T, L> adaptInvoker;

	public LegacyRegistryEvent(Event<T> delegate, Function<L, T> adaptListener, Function<T, L> adaptInvoker) {
		this.delegate = delegate;
		this.adaptListener = adaptListener;
		this.adaptInvoker = adaptInvoker;
	}

	@Override
	public L invoker() {
		return adaptInvoker.apply(delegate.invoker());
	}

	@Override
	public void register(L listener) {
		delegate.register(adaptListener.apply(listener));
	}

	@Override
	public void register(Identifier phase, L listener) {
		delegate.register(phase, adaptListener.apply(listener));
	}

	@Override
	public void addPhaseOrdering(Identifier firstPhase, Identifier secondPhase) {
		delegate.addPhaseOrdering(firstPhase, secondPhase);
	}
}
