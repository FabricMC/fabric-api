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
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.Opcode;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.constant.ConstantDescs;
import java.lang.invoke.CallSite;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleInfo;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VolatileCallSite;
import java.lang.reflect.Method;
import java.util.Arrays;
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
	 *
	 * <p>Written by hand instead of with {@link java.lang.classfile.ClassFile}. Every event creates one of these during startup,
	 * when the ClassFile API is still running in the interpreter and is slow. Only a few names and the descriptor differ
	 * between events, so the rest is precomputed. The method has no branches, so it doesn't need a stack map table.
	 *
	 * <p>Constant pool: 1-15 are shared and live in {@link #INVOKER_CLASS_START}. Then 16 class name, 17 class,
	 * 18 interface name, 19 interface, 20 method name, 21 method descriptor, 22 name and type, 23 invokedynamic.
	 */
	private static byte[] invokerClassFile(Class<?> type, Method method, MethodType methodType) {
		String packagePrefix = type.getPackageName().isEmpty() ? "" : type.getPackageName().replace('.', '/') + "/";
		Class<?>[] params = method.getParameterTypes();
		Class<?> ret = method.getReturnType();
		ClassFileBytes out = new ClassFileBytes(INVOKER_CLASS_START.length + 256);
		out.bytes(INVOKER_CLASS_START);
		out.utf8(packagePrefix + "FabricEvent$Invoker"); // 16
		out.u1(PoolEntry.TAG_CLASS).u2(16); // 17
		out.utf8(type.getName().replace('.', '/')); // 18
		out.u1(PoolEntry.TAG_CLASS).u2(18); // 19
		out.utf8(method.getName()); // 20
		out.utf8(methodType.toMethodDescriptorString()); // 21
		out.u1(PoolEntry.TAG_NAME_AND_TYPE).u2(20).u2(21); // 22
		out.u1(PoolEntry.TAG_INVOKE_DYNAMIC).u2(0).u2(22); // 23: bootstrap method 0

		out.u2(ClassFile.ACC_FINAL | ClassFile.ACC_SUPER | ClassFile.ACC_SYNTHETIC);
		out.u2(17).u2(2); // this, super
		out.u2(1).u2(19); // interfaces
		out.u2(0); // fields
		out.u2(2); // methods
		out.bytes(INVOKER_CONSTRUCTOR);

		// public R method(params) { return indy(params); }
		int paramSlots = 0;

		for (Class<?> param : params) {
			paramSlots += slots(param);
		}

		int codeLength = 2 * params.length + 6;
		out.u2(ClassFile.ACC_PUBLIC).u2(20).u2(21);
		out.u2(1).u2(7).u4(12 + codeLength); // Code attribute
		out.u2(Math.max(paramSlots, ret == void.class ? 0 : slots(ret))).u2(1 + paramSlots);
		out.u4(codeLength);
		int slot = 1;

		for (Class<?> param : params) {
			out.u1(param == long.class ? LLOAD : param == float.class ? FLOAD : param == double.class ? DLOAD : param.isPrimitive() ? ILOAD : ALOAD);
			out.u1(slot); // a method has at most 255 parameter slots
			slot += slots(param);
		}

		out.u1(INVOKEDYNAMIC).u2(23).u2(0);
		out.u1(ret == void.class ? RETURN : ret == long.class ? LRETURN : ret == float.class ? FRETURN : ret == double.class ? DRETURN : ret.isPrimitive() ? IRETURN : ARETURN);
		out.u2(0).u2(0); // exception handlers, attributes

		// BootstrapMethods: StableInvoker.bootstrap, without arguments
		out.u2(1).u2(15).u4(6).u2(1).u2(14).u2(0);
		return out.toByteArray();
	}

	private static final int ALOAD_0 = Opcode.ALOAD_0.bytecode();
	private static final int INVOKESPECIAL = Opcode.INVOKESPECIAL.bytecode();
	private static final int INVOKEDYNAMIC = Opcode.INVOKEDYNAMIC.bytecode();
	private static final int ILOAD = Opcode.ILOAD.bytecode();
	private static final int LLOAD = Opcode.LLOAD.bytecode();
	private static final int FLOAD = Opcode.FLOAD.bytecode();
	private static final int DLOAD = Opcode.DLOAD.bytecode();
	private static final int ALOAD = Opcode.ALOAD.bytecode();
	private static final int RETURN = Opcode.RETURN.bytecode();
	private static final int IRETURN = Opcode.IRETURN.bytecode();
	private static final int LRETURN = Opcode.LRETURN.bytecode();
	private static final int FRETURN = Opcode.FRETURN.bytecode();
	private static final int DRETURN = Opcode.DRETURN.bytecode();
	private static final int ARETURN = Opcode.ARETURN.bytecode();

	/**
	 * Everything in the stable invoker class file up to the end of the shared constant pool entries.
	 */
	private static final byte[] INVOKER_CLASS_START;
	/**
	 * The constructor, {@code public <init>() { super(); }}.
	 */
	private static final byte[] INVOKER_CONSTRUCTOR;

	static {
		MethodType bootstrap = MethodType.methodType(CallSite.class, MethodHandles.Lookup.class, String.class, MethodType.class);
		ClassFileBytes start = new ClassFileBytes(512);
		start.u4(ClassFile.MAGIC_NUMBER).u2(0).u2(ClassFile.JAVA_17_VERSION);
		start.u2(24); // constant pool count
		start.utf8(Object.class.getName().replace('.', '/')); // 1
		start.u1(PoolEntry.TAG_CLASS).u2(1); // 2
		start.utf8(ConstantDescs.INIT_NAME); // 3
		start.utf8(MethodType.methodType(void.class).toMethodDescriptorString()); // 4
		start.u1(PoolEntry.TAG_NAME_AND_TYPE).u2(3).u2(4); // 5
		start.u1(PoolEntry.TAG_METHODREF).u2(2).u2(5); // 6: Object.<init>
		start.utf8(Attributes.NAME_CODE); // 7
		start.utf8(StableInvoker.class.getName().replace('.', '/')); // 8
		start.u1(PoolEntry.TAG_CLASS).u2(8); // 9
		start.utf8("bootstrap"); // 10
		start.utf8(bootstrap.toMethodDescriptorString()); // 11
		start.u1(PoolEntry.TAG_NAME_AND_TYPE).u2(10).u2(11); // 12
		start.u1(PoolEntry.TAG_METHODREF).u2(9).u2(12); // 13: StableInvoker.bootstrap
		start.u1(PoolEntry.TAG_METHOD_HANDLE).u1(MethodHandleInfo.REF_invokeStatic).u2(13); // 14
		start.utf8(Attributes.NAME_BOOTSTRAP_METHODS); // 15
		INVOKER_CLASS_START = start.toByteArray();

		ClassFileBytes constructor = new ClassFileBytes(32);
		constructor.u2(ClassFile.ACC_PUBLIC).u2(3).u2(4); // <init>()V
		constructor.u2(1).u2(7).u4(12 + 5).u2(1).u2(1).u4(5); // Code attribute: max stack 1, max locals 1, 5 bytes
		constructor.u1(ALOAD_0).u1(INVOKESPECIAL).u2(6).u1(RETURN);
		constructor.u2(0).u2(0);
		INVOKER_CONSTRUCTOR = constructor.toByteArray();
	}

	private static int slots(Class<?> type) {
		return type == long.class || type == double.class ? 2 : 1;
	}

	/**
	 * A growable big-endian byte buffer, enough to write a small class file.
	 */
	private static final class ClassFileBytes {
		private byte[] bytes;
		private int length;

		ClassFileBytes(int capacity) {
			bytes = new byte[capacity];
		}

		ClassFileBytes u1(int value) {
			if (length == bytes.length) bytes = Arrays.copyOf(bytes, bytes.length * 2);
			bytes[length++] = (byte) value;
			return this;
		}

		ClassFileBytes u2(int value) {
			return u1(value >>> 8).u1(value);
		}

		ClassFileBytes u4(int value) {
			return u2(value >>> 16).u2(value);
		}

		ClassFileBytes bytes(byte[] values) {
			if (length + values.length > bytes.length) bytes = Arrays.copyOf(bytes, Math.max(bytes.length * 2, length + values.length));
			System.arraycopy(values, 0, bytes, length, values.length);
			length += values.length;
			return this;
		}

		/**
		 * A {@code CONSTANT_Utf8} entry, in the modified UTF-8 of class files.
		 */
		ClassFileBytes utf8(String value) {
			u1(PoolEntry.TAG_UTF8);
			int lengthAt = length;
			u2(0);

			for (int i = 0; i < value.length(); i++) {
				char c = value.charAt(i);

				if (c >= 1 && c < 0x80) {
					u1(c);
				} else if (c < 0x800) {
					u1(0xc0 | (c >> 6)).u1(0x80 | (c & 0x3f));
				} else {
					u1(0xe0 | (c >> 12)).u1(0x80 | ((c >> 6) & 0x3f)).u1(0x80 | (c & 0x3f));
				}
			}

			int utfLength = length - lengthAt - 2;
			bytes[lengthAt] = (byte) (utfLength >>> 8);
			bytes[lengthAt + 1] = (byte) utfLength;
			return this;
		}

		byte[] toByteArray() {
			return Arrays.copyOf(bytes, length);
		}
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
