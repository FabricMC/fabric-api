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

package net.fabricmc.fabric.impl.base.event;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.TypeKind;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.DynamicCallSiteDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.invoke.CallSite;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VolatileCallSite;
import java.lang.reflect.Method;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

/**
 * The invoker of an event created with a {@link net.fabricmc.fabric.api.event.EventFactory#create}, which never changes.
 *
 * <p>{@link #object} is a generated class, whose method is a single {@code invokedynamic} onto a {@link VolatileCallSite}.
 * When the listeners of the event change, only the target of the call site does. The JIT treats the target of
 * a call site as a constant, and inlines it into the code that fires the event, with a dependency that
 * recompiles that code if the target ever changes.
 *
 * <p>The event itself is an instance of {@link StableArrayBackedEvent}, defined again as a hidden class, which holds
 * {@link #object} in a final field and returns it from {@code invoker()}. The JIT trusts final fields of hidden classes,
 * so when the event is stored in a {@code static final} field, {@code invoker()} is folded to the constant stable invoker.
 * That hidden class is defined once, and shared by all events.
 *
 * <p>Public only because the generated classes, which live in the package of the listener interface,
 * call {@link #bootstrap}.
 */
public final class StableInvoker<T> {
	private static final DirectMethodHandleDesc BOOTSTRAP = ConstantDescs.ofCallsiteBootstrap(
			ClassDesc.of(StableInvoker.class.getName()), "bootstrap", ConstantDescs.CD_CallSite);
	private static final String STABLE_EVENT_CLASS_FILE = "StableArrayBackedEvent.class";
	private static final MethodHandle STABLE_EVENT_CONSTRUCTOR = defineStableEventClass();
	private static final MethodHandle LINK;

	static {
		try {
			LINK = MethodHandles.lookup().findVirtual(StableInvoker.class, "link", MethodType.methodType(MethodHandle.class));
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	/**
	 * The generated invoker, implementing the listener interface.
	 */
	final T object;
	/**
	 * Volatile so a listener registered on one thread is seen by all others, same as the volatile invoker field in
	 * {@link net.fabricmc.fabric.api.event.Event}. {@link java.lang.invoke.MutableCallSite#syncAll} is only a store fence.
	 */
	private final VolatileCallSite site;
	/**
	 * The listener method with the receiver as its first parameter. Looked up when the first listener is registered.
	 */
	private @Nullable MethodHandle virtual;
	/**
	 * Call site target while there are no listeners.
	 */
	private final MethodHandle empty;

	/**
	 * The invoker the call site targets, or {@code null} while it targets {@link #empty}.
	 */
	private @Nullable T current;
	private final CombinedInvokerFactory<T> factory;
	/**
	 * Reused for every registration, so registering only swaps its listener array instead of retargeting the call site.
	 */
	private @Nullable T loop;
	/**
	 * Whether the call site targets {@link #lazyLoop}, which creates {@link #loop} the first time the event fires.
	 */
	private boolean lazy;
	private T @Nullable [] pendingListeners;
	private @Nullable MethodHandle lazyLoop;
	/**
	 * How often the call site was retargeted. Each retarget deoptimizes the code that fires the event. For tests.
	 */
	int retargets;

	private StableInvoker(T object, VolatileCallSite site, MethodHandle empty, CombinedInvokerFactory<T> factory) {
		this.object = object;
		this.site = site;
		this.empty = empty;
		this.factory = factory;
	}

	/**
	 * Creates an event whose {@code invoker()} returns a stable invoker, which calls the invokers of the factory.
	 */
	@SuppressWarnings("unchecked")
	static <T> ArrayBackedEvent<T> createEvent(Class<? super T> type, CombinedInvokerFactory<T> factory) {
		Method method = factory.method;
		MethodType methodType = MethodType.methodType(method.getReturnType(), method.getParameterTypes());

		try {
			byte[] bytes = invokerClassFile(type, method, methodType);
			VolatileCallSite site = new VolatileCallSite(methodType);
			MethodHandles.Lookup hidden = factory.lookup.defineHiddenClassWithClassData(bytes, site, true);
			T object = (T) hidden.findConstructor(hidden.lookupClass(), MethodType.methodType(void.class)).invoke();
			StableInvoker<T> stable = new StableInvoker<>(object, site, factory.emptyTarget(), factory);
			return (ArrayBackedEvent<T>) STABLE_EVENT_CONSTRUCTOR.invoke(type, factory, stable, object);
		} catch (Throwable t) {
			throw new IllegalStateException("Could not create the invoker of an event for " + type.getName(), t);
		}
	}

	/**
	 * Points the call site at an invoker for the given listeners.
	 *
	 * <p>Retargeting throws away any compiled code that inlined the old target. To avoid doing that on every registration,
	 * events with two or more listeners use the loop invoker, and registering just swaps its listener array.
	 * The call site is only retargeted again when the unrolled invoker is {@linkplain #install installed}.
	 */
	synchronized void update(T[] listeners, CombinedInvokerFactory<T> factory) {
		switch (listeners.length) {
			case 0 -> {
				if (current != null || retargets == 0) {
					target(empty, null);
				}
			}
			case 1 -> {
				if (factory.passesSingleListener()) {
					target(listeners[0]);
				} else {
					targetLoop(listeners, factory);
				}
			}
			default -> targetLoop(listeners, factory);
		}
	}

	private void targetLoop(T[] listeners, CombinedInvokerFactory<T> factory) {
		if (loop != null) {
			factory.setLoopListeners(loop, listeners);
			target(loop);
			return;
		}

		// Generating the loop class is expensive, and most events get their unrolled invoker before they ever fire,
		// so don't create the loop invoker until the event actually fires.
		pendingListeners = listeners;

		if (!lazy) {
			if (lazyLoop == null) {
				// (args) -> link().invokeExact(args)
				lazyLoop = MethodHandles.foldArguments(MethodHandles.exactInvoker(site.type()), LINK.bindTo(this));
			}

			target(lazyLoop, null);
			lazy = true;
			pendingListeners = listeners;
		}
	}

	/**
	 * Called by {@link #lazyLoop} when the event fires. Creates the loop invoker and retargets the call site to it.
	 *
	 * @return the new target, to call in place of {@link #lazyLoop}.
	 */
	synchronized MethodHandle link() {
		if (lazy) {
			loop = factory.newLoop(pendingListeners);
			target(loop);
		}

		return site.getTarget();
	}

	/**
	 * Points the call site at the unrolled invoker.
	 */
	synchronized void install(T unrolled) {
		target(unrolled);
	}

	/**
	 * The invoker the call site currently targets, or the stable invoker itself for an event without listeners.
	 */
	T current() {
		return current != null ? current : object;
	}

	private void target(T invoker) {
		if (invoker != current || lazy) {
			if (virtual == null) {
				try {
					virtual = factory.lookup.findVirtual(factory.type, factory.method.getName(), site.type());
				} catch (ReflectiveOperationException e) {
					throw new IllegalStateException("Could not find the listener method of " + factory.type.getName(), e);
				}
			}

			target(virtual.bindTo(invoker), invoker);
		}
	}

	private void target(MethodHandle target, @Nullable T invoker) {
		site.setTarget(target);
		current = invoker;
		lazy = false;
		pendingListeners = null;
		retargets++;
	}

	/**
	 * Bootstrap method for the {@code invokedynamic} in the generated invokers. The call site is the class's class data.
	 */
	public static CallSite bootstrap(MethodHandles.Lookup lookup, String name, MethodType type) throws IllegalAccessException {
		return MethodHandles.classData(lookup, "_", CallSite.class);
	}

	/**
	 * Builds the stable invoker class: it implements the listener interface, and its method just passes all arguments
	 * to an {@code invokedynamic} on the call site.
	 */
	private static byte[] invokerClassFile(Class<?> type, Method method, MethodType methodType) {
		MethodTypeDesc desc = methodType.describeConstable().orElseThrow();

		return ClassFile.of().build(ClassDesc.of(type.getPackageName(), "FabricEvent$Invoker"), cb -> {
			cb.withFlags(ClassFile.ACC_FINAL | ClassFile.ACC_SYNTHETIC);
			cb.withInterfaceSymbols(type.describeConstable().orElseThrow());

			cb.withMethodBody(ConstantDescs.INIT_NAME, ConstantDescs.MTD_void, ClassFile.ACC_PUBLIC, code -> {
				code.aload(0);
				code.invokespecial(ConstantDescs.CD_Object, ConstantDescs.INIT_NAME, ConstantDescs.MTD_void);
				code.return_();
			});

			cb.withMethodBody(method.getName(), desc, ClassFile.ACC_PUBLIC, code -> {
				CombinedInvokerFactory.loadParams(code, method.getParameterTypes());
				code.invokedynamic(DynamicCallSiteDesc.of(BOOTSTRAP, method.getName(), desc));
				code.return_(TypeKind.from(method.getReturnType()));
			});
		});
	}

	/**
	 * Defines {@link StableArrayBackedEvent} again as a hidden class, so the JIT trusts its final field.
	 */
	private static MethodHandle defineStableEventClass() {
		// Found by file name, since a class literal would also load the template as a normal class.
		try (InputStream in = StableInvoker.class.getResourceAsStream(STABLE_EVENT_CLASS_FILE)) {
			if (in == null) throw new IllegalStateException("Could not find " + STABLE_EVENT_CLASS_FILE);

			MethodHandles.Lookup hidden = MethodHandles.lookup().defineHiddenClass(in.readAllBytes(), true);
			return hidden.findConstructor(hidden.lookupClass(), MethodType.methodType(void.class, Class.class, Function.class, StableInvoker.class, Object.class));
		} catch (IOException | ReflectiveOperationException e) {
			throw new IllegalStateException("Could not define the class of events with a stable invoker", e);
		}
	}
}
