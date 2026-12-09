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
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.TypeKind;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DynamicConstantDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;

import com.sun.management.HotSpotDiagnosticMXBean;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.fabric.api.event.EventFactory.ExceptionHandling;

/**
 * The invoker factories of {@link net.fabricmc.fabric.api.event.EventFactory#create}, for listener interfaces with a single method.
 * The {@link Mode} is the only definition of how the listener results are combined,
 * every kind of invoker below is generated from it.
 *
 * <p>There are two kinds of invokers, with identical behavior:
 * <ul>
 *     <li>The <b>loop</b> invoker is used right after registration. A class is generated once for each listener
 *     interface and combination, and shared by all events using them. It iterates over the array of listeners, which
 *     can be replaced: an event keeps its loop invoker while listeners are registered, see {@link StableInvoker}.</li>
 *     <li>The <b>unrolled</b> invoker replaces it in the background when there are 2 to {@link #MAX_UNROLLED} listeners.
 *     A class is generated for each event and listener count, that calls every listener from its own call site:
 *     {@code l0.run(args); l1.run(args); ...}. Every call site only ever sees one listener class,
 *     so the JIT can inline it instead of going through a megamorphic interface dispatch.</li>
 * </ul>
 *
 * <p>With a single listener, all combinations are equivalent to calling it directly, so it is used as the invoker,
 * unless its exceptions are handled.
 *
 * <p>Unless exceptions {@linkplain ExceptionHandling#PROPAGATE propagate}, every listener call is wrapped in its own
 * {@code try}/{@code catch (Exception)}, and a listener that throws is skipped as if it had returned the pass value.
 * The handler costs nothing while no listener throws, it is only an entry in the exception table of the method.
 *
 * <p>Generating an unrolled class is far too slow for registration, so {@link #apply} never returns one.
 * {@link ArrayBackedEvent} asks for it separately via {@link #generateUnrolled}, off-thread.
 */
public final class CombinedInvokerFactory<T> implements Function<T[], T> {
	/**
	 * How the results of the listeners are combined, see {@link net.fabricmc.fabric.api.event.EventFactory.Behavior}.
	 */
	public enum Mode {
		VOID,
		SHORT_CIRCUIT,
		ALL_MATCH,
		ANY_MATCH,
		CHAIN
	}

	/**
	 * The most listeners that get an unrolled invoker. Large ones are split into chunk methods, so the JIT still inlines every listener
	 * call, or at least calls each chunk directly. Beyond this, generating and compiling it costs more than it is worth.
	 */
	static final int MAX_UNROLLED = 1024;
	/**
	 * The limits of the JIT that the size of the methods of an unrolled invoker has to respect, read from the JVM the first time
	 * they are needed, so a launcher that changed them with {@code -XX} options is respected. Loading the management classes takes
	 * a while, which is why this is not done when this class is loaded: the first unrolled invoker is generated in the background.
	 *
	 * <p>The JIT does not compile methods with more bytecode than {@link #hugeMethod} ({@code -XX:-DontCompileHugeMethods} removes
	 * the limit). It inlines a hot method only if it has at most {@code FreqInlineSize} bytes of bytecode, 325 by default. The methods
	 * of an unrolled invoker are kept below {@link #inlineBudget}, which leaves some margin, by splitting the listeners into chunk methods.
	 */
	private static final class JitLimits {
		private static final int DEFAULT_HUGE_METHOD = 8000;
		private static final int DEFAULT_FREQ_INLINE_SIZE = 325;
		private static final int INLINE_MARGIN = 25;
		/**
		 * The most bytecode a method can have to be compiled at all.
		 */
		static final int hugeMethod;
		/**
		 * The most bytecode a method of an unrolled invoker should have, for the JIT to inline it.
		 */
		static final int inlineBudget;

		static {
			int huge = DEFAULT_HUGE_METHOD;
			int freq = DEFAULT_FREQ_INLINE_SIZE;

			try {
				HotSpotDiagnosticMXBean jvm = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
				freq = Integer.parseInt(jvm.getVMOption("FreqInlineSize").getValue());

				if (!Boolean.parseBoolean(jvm.getVMOption("DontCompileHugeMethods").getValue())) {
					huge = Integer.MAX_VALUE;
				}
			} catch (Throwable t) {
				// Not HotSpot, or without the management module: assume the defaults.
				LOGGER.debug("Could not read the JIT limits, assuming the defaults", t);
			}

			hugeMethod = huge;
			inlineBudget = Math.max(INLINE_MARGIN, freq - INLINE_MARGIN);
		}
	}

	/**
	 * The name of the chunk methods of an unrolled invoker, followed by the range of listeners they call, like
	 * {@code listeners-0-15}. Not a valid Java identifier, so it cannot clash with the method of the listener interface.
	 */
	private static final String CHUNK_PREFIX = "listeners-";
	/**
	 * The static method of an unrolled invoker that loads every entry of its class data once, see {@link #generateUnrolled}.
	 * Not a valid Java identifier either.
	 */
	private static final String RESOLVE_CONSTANTS = "resolve-constants";
	private static final Logger LOGGER = LoggerFactory.getLogger("fabric-api-base");
	private static final @Nullable Path DUMP_DIR = System.getProperty("fabric.event.dumpInvokers") != null
			? Path.of(System.getProperty("fabric.event.dumpInvokers")) : null;
	private static final AtomicInteger DUMP_COUNTER = new AtomicInteger();
	/**
	 * Loop invoker classes by listener interface, then by combination. Weak on the listener class, through {@link ClassValue}.
	 */
	private static final ClassValue<Map<LoopKey, LoopClass>> LOOP_CLASSES = new ClassValue<>() {
		@Override
		protected Map<LoopKey, LoopClass> computeValue(Class<?> type) {
			return new ConcurrentHashMap<>();
		}
	};

	/**
	 * A loop invoker class: its constructor {@code (Object[] listeners, Object pass)},
	 * and the setter of its volatile listener array {@code (Object loop, Object[] listeners)}.
	 */
	private record LoopClass(MethodHandle constructor, MethodHandle setter) { }

	/**
	 * Everything the bytecode of a loop invoker depends on, apart from the listener interface.
	 * Invokers with the same key share their class.
	 */
	private record LoopKey(Mode mode, int threadedParam, PassKind pass, ExceptionHandling exceptions, @Nullable Object constant) { }

	/**
	 * How a short-circuiting invoker compares the results of the listeners with the pass value.
	 */
	private enum PassKind {
		/**
		 * Not short-circuiting.
		 */
		NONE,
		NULL,
		TRUE,
		FALSE,
		/**
		 * By identity with a reference, which a loop invoker stores in a field.
		 */
		STORED,
		/**
		 * By value with an {@code int}, {@code long}, {@code float} or {@code double}, a constant in the bytecode.
		 */
		CONSTANT
	}

	final Class<T> type;
	final Method method;
	private final Mode mode;
	private final @Nullable Object passValue;
	private final int threadedParam;
	private final ExceptionHandling exceptions;
	private final LoopKey loopKey;
	final MethodHandles.Lookup lookup;
	private boolean unrolledBroken;

	private CombinedInvokerFactory(Class<T> type, Method method, Mode mode, @Nullable Object passValue, int threadedParam, ExceptionHandling exceptions, MethodHandles.Lookup lookup) {
		this.type = type;
		this.method = method;
		this.mode = mode;
		this.passValue = passValue;
		this.threadedParam = threadedParam;
		this.exceptions = exceptions;
		boolean constant = comparesPrimitive(mode, method);
		this.loopKey = new LoopKey(mode, threadedParam, constant ? PassKind.CONSTANT : passKind(mode, passValue), exceptions, constant ? passValue : null);
		this.lookup = lookup;
	}

	/**
	 * Whether the results are compared with a pass value of a primitive type other than {@code boolean}.
	 */
	private static boolean comparesPrimitive(Mode mode, Method method) {
		Class<?> ret = method.getReturnType();
		return mode == Mode.SHORT_CIRCUIT && ret.isPrimitive() && ret != boolean.class;
	}

	private static PassKind passKind(Mode mode, @Nullable Object passValue) {
		if (mode != Mode.SHORT_CIRCUIT) return PassKind.NONE;
		if (passValue == null) return PassKind.NULL;
		if (passValue instanceof Boolean b) return b ? PassKind.TRUE : PassKind.FALSE;
		return PassKind.STORED;
	}

	/**
	 * The threaded parameter of {@link Mode#CHAIN}, when it is the only parameter of the return type of the listener method.
	 */
	public static final int INFER_THREADED_PARAM = -2;

	/**
	 * Create the invoker factory of an event.
	 *
	 * @throws IllegalArgumentException if the listener interface or the combination are invalid.
	 */
	public static <T> CombinedInvokerFactory<T> create(Class<T> type, Mode mode, @Nullable Object passValue, int threadedParam) {
		return create(type, mode, passValue, threadedParam, ExceptionHandling.PROPAGATE);
	}

	/**
	 * Create the invoker factory of an event.
	 *
	 * @param exceptions what happens when a listener throws an exception.
	 * @throws IllegalArgumentException if the listener interface or the combination are invalid.
	 */
	public static <T> CombinedInvokerFactory<T> create(Class<T> type, Mode mode, @Nullable Object passValue, int threadedParam, ExceptionHandling exceptions) {
		Objects.requireNonNull(type, "Tried to create an invoker factory for a null listener type!");
		Objects.requireNonNull(exceptions, "Tried to create an invoker factory with a null exception handling!");
		if (!type.isInterface()) throw new IllegalArgumentException(type.getName() + " is not an interface");

		Method found = null;

		for (Method m : type.getMethods()) {
			if (Modifier.isAbstract(m.getModifiers())) {
				if (found != null) throw new IllegalArgumentException(type.getName() + " has more than one abstract method, write the invoker factory by hand");
				found = m;
			}
		}

		if (found == null) throw new IllegalArgumentException(type.getName() + " has no abstract method");
		int param = mode == Mode.CHAIN && threadedParam == INFER_THREADED_PARAM ? inferThreadedParam(type, found) : threadedParam;
		validate(type, found, mode, passValue, param);

		try {
			return new CombinedInvokerFactory<>(type, found, mode, passValue, param, exceptions, MethodHandles.privateLookupIn(type, MethodHandles.lookup()));
		} catch (IllegalAccessException | RuntimeException e) {
			throw new IllegalArgumentException(type.getName() + " is not accessible to Fabric API, for example because its module does not open its package", e);
		}
	}

	/**
	 * The index of the only parameter of the listener method with its return type, which receives the result of the previous listener.
	 *
	 * @throws IllegalArgumentException if there is not exactly one.
	 */
	private static int inferThreadedParam(Class<?> type, Method method) {
		Class<?> ret = method.getReturnType();
		Class<?>[] params = method.getParameterTypes();
		String where = type.getName() + "." + method.getName();
		int found = -1;

		for (int i = 0; i < params.length; i++) {
			if (params[i] != ret) continue;

			if (found >= 0) {
				throw new IllegalArgumentException(where + " has several parameters of its return type " + ret.getName()
						+ ", so CHAIN cannot tell which one receives the result of the previous listener");
			}

			found = i;
		}

		if (ret == void.class || found < 0) {
			throw new IllegalArgumentException(where + " needs a parameter of its return type " + ret.getName() + " for CHAIN");
		}

		return found;
	}

	private static void validate(Class<?> type, Method method, Mode mode, @Nullable Object pass, int threadedParam) {
		Class<?> ret = method.getReturnType();
		Class<?>[] params = method.getParameterTypes();
		String where = type.getName() + "." + method.getName();

		switch (mode) {
			case VOID -> {
				if (ret != void.class) throw new IllegalArgumentException(where + " returns " + ret.getName() + ", but INVOKE_ALL needs void");
			}
			case ALL_MATCH -> {
				if (ret != boolean.class) throw new IllegalArgumentException(where + " returns " + ret.getName() + ", but ALL_TRUE needs boolean");
			}
			case ANY_MATCH -> {
				if (ret != boolean.class) throw new IllegalArgumentException(where + " returns " + ret.getName() + ", but ANY_TRUE needs boolean");
			}
			case CHAIN -> {

				if (ret == void.class || threadedParam < 0 || threadedParam >= params.length || params[threadedParam] != ret) {
					throw new IllegalArgumentException(where + " needs a parameter " + threadedParam + " of its return type " + ret.getName() + " to chain the listeners");
				}
			}
			case SHORT_CIRCUIT -> {
				if (ret == boolean.class) {
					if (!(pass instanceof Boolean)) throw new IllegalArgumentException(useStopOnBehavior(type, method));
				} else if (ret.isPrimitive()) {
					boolean fits = ret == int.class && pass instanceof Integer || ret == long.class && pass instanceof Long
							|| ret == float.class && pass instanceof Float || ret == double.class && pass instanceof Double;

					if (!fits) {
						String passType = pass == null ? "null" : "a " + pass.getClass().getName();
						throw new IllegalArgumentException(where + " returns " + ret.getName() + ", but the pass value is " + passType
								+ ": only int, long, float and double pass values of the same type are supported");
					}
				} else if (pass != null && !ret.isInstance(pass)) {
					throw new IllegalArgumentException(where + " returns " + ret.getName() + ", but the pass value is a " + pass.getClass().getName());
				}
			}
		}
	}

	/**
	 * Warns that {@code invokerUntil} was used for a listener method returning {@code boolean}, which has its own behaviors.
	 * It works, as the same invoker as {@code STOP_ON_FALSE} or {@code STOP_ON_TRUE}, but those say what they do.
	 */
	void warnIfBooleanUntil() {
		if (method.getReturnType() == boolean.class) LOGGER.warn(useStopOnBehavior(type, method));
	}

	private static String useStopOnBehavior(Class<?> type, Method method) {
		return type.getName() + "." + method.getName() + " returns boolean: instead of invokerUntil,"
				+ " use Behavior.STOP_ON_FALSE or Behavior.STOP_ON_TRUE with EventFactory.create or EventFactory.invoker";
	}

	/**
	 * The invoker for the current listeners, available immediately: the single listener itself, or the loop invoker.
	 */
	@Override
	public T apply(T[] listeners) {
		if (listeners.length == 1 && passesSingleListener()) return listeners[0];

		return newLoop(listeners);
	}

	/**
	 * Whether a single listener can be its own invoker. Not when its exceptions are handled, and not when its result is compared
	 * with a {@code float} or {@code double} pass value: {@code -0.0} is equal to {@code 0.0}, and the pass value is returned for it.
	 */
	boolean passesSingleListener() {
		Class<?> ret = method.getReturnType();
		boolean floatingPass = mode == Mode.SHORT_CIRCUIT && (ret == float.class || ret == double.class);
		return exceptions == ExceptionHandling.PROPAGATE && !floatingPass;
	}

	/**
	 * The fewest listeners that get an unrolled invoker.
	 */
	int minUnrolled() {
		return passesSingleListener() ? 2 : 1;
	}

	/**
	 * Whether that many listeners get an unrolled invoker.
	 */
	boolean unrolls(int listeners) {
		return listeners >= minUnrolled() && listeners <= MAX_UNROLLED;
	}

	/**
	 * Called by the generated invokers of events that catch exceptions, when a listener threw one.
	 * Only called from generated bytecode (see {@code callListener}), so it looks unused to the IDE.
	 */
	@SuppressWarnings("unused")
	public static void listenerFailed(Throwable t, Object listener, String event) {
		LOGGER.error("A listener of {} threw an exception, skipping it: {}", event, listener, t);
	}

	/**
	 * A new loop invoker for the given listeners.
	 */
	@SuppressWarnings("unchecked")
	T newLoop(T[] listeners) {
		try {
			return (T) (Object) loopClass().constructor().invokeExact((Object[]) listeners, passValue);
		} catch (Throwable t) {
			throw new IllegalStateException("Could not create the invoker of an event for " + type.getName(), t);
		}
	}

	/**
	 * Replaces the listeners of a loop invoker. Its class does not change, so neither does the code that calls it.
	 */
	void setLoopListeners(T loop, T[] listeners) {
		try {
			loopClass().setter().invokeExact((Object) loop, (Object[]) listeners);
		} catch (Throwable t) {
			throw new IllegalStateException("Could not update the invoker of an event for " + type.getName(), t);
		}
	}

	/**
	 * The loop class of this listener interface and combination. Generated once: events created concurrently must get
	 * the same class, as a loop is later updated through the setter of the cached class.
	 */
	private LoopClass loopClass() {
		return LOOP_CLASSES.get(type).computeIfAbsent(loopKey, key -> {
			try {
				return generateLoopClass();
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException("Could not generate the loop invoker class for " + type.getName(), e);
			}
		});
	}

	/**
	 * Generates the unrolled invoker. Slow, must not be called from registration.
	 * Not thread-safe: only called from the single upgrade thread.
	 *
	 * @return the invoker, or {@code null} if the one from {@link #apply} should be kept.
	 */
	@SuppressWarnings("unchecked")
	@Nullable
	T generateUnrolled(T[] listeners) {
		int n = listeners.length;
		if (n < minUnrolled() || n > MAX_UNROLLED || unrolledBroken) return null;

		try {
			byte[] bytes = generateUnrolledBytes(n);

			if (bytes == null) {
				return null; // would never be compiled, the loop is faster
			}

			if (DUMP_DIR != null) {
				dump(bytes, "Unrolled" + n);
			}

			// The listeners (and the pass value) are the class data of the hidden class, an immutable list, and the generated code
			// loads them as dynamic constants. They are true constants for the JIT, which knows the exact class of every listener.
			Object[] data = Arrays.copyOf(listeners, n + (storesPass() ? 1 : 0), Object[].class);

			if (storesPass()) {
				data[n] = passValue;
			}

			MethodHandles.Lookup hidden = lookup.defineHiddenClassWithClassData(bytes, List.of(data), true);

			// Each listener is a dynamic constant, resolved the first time it is loaded, which costs a bootstrap method call.
			// Resolve them all here, on the background thread, rather than the first time the event is fired.
			hidden.findStatic(hidden.lookupClass(), RESOLVE_CONSTANTS, MethodType.methodType(void.class)).invokeExact();

			return (T) hidden.findConstructor(hidden.lookupClass(), MethodType.methodType(void.class)).invoke();
		} catch (Throwable t) {
			LOGGER.warn("Could not generate an unrolled invoker for {}, keeping the loop", type.getName(), t);
			unrolledBroken = true;
			return null;
		}
	}

	/**
	 * The bytecode size of every method of a generated class, by name.
	 */
	private static Map<String, Integer> methodSizes(byte[] bytes) {
		Map<String, Integer> sizes = new HashMap<>();

		for (MethodModel m : ClassFile.of().parse(bytes).methods()) {
			m.findAttribute(Attributes.code()).ifPresent(code -> sizes.put(m.methodName().stringValue(), code.codeLength()));
		}

		return sizes;
	}

	private static int largestChunk(byte[] bytes) {
		return methodSizes(bytes).entrySet().stream().filter(e -> e.getKey().startsWith(CHUNK_PREFIX)).mapToInt(Map.Entry::getValue).max().orElse(0);
	}

	// ---- Class generation ----

	private boolean storesPass() {
		return mode == Mode.SHORT_CIRCUIT && passValue != null && !method.getReturnType().isPrimitive();
	}

	private ClassDesc listenerDesc() {
		return type.describeConstable().orElseThrow();
	}

	private MethodTypeDesc methodDesc() {
		return MethodType.methodType(method.getReturnType(), method.getParameterTypes()).describeConstable().orElseThrow();
	}

	private static final MethodTypeDesc CONSTRUCTOR_DESC = MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_Object.arrayType(), ConstantDescs.CD_Object);
	private static final ClassDesc CD_EXCEPTION = ClassDesc.of("java.lang.Exception");
	private static final ClassDesc CD_THROWABLE = ClassDesc.of("java.lang.Throwable");
	private static final ClassDesc CD_SELF = ClassDesc.of(CombinedInvokerFactory.class.getName());
	private static final MethodTypeDesc LISTENER_FAILED_DESC = MethodTypeDesc.of(ConstantDescs.CD_void, CD_THROWABLE, ConstantDescs.CD_Object, ConstantDescs.CD_String);
	private static final MethodTypeDesc ADD_SUPPRESSED_DESC = MethodTypeDesc.of(ConstantDescs.CD_void, CD_THROWABLE);

	/**
	 * What the combination does without listeners, as a constant method handle for the call site of a stable invoker.
	 */
	MethodHandle emptyTarget() {
		MethodType methodType = MethodType.methodType(method.getReturnType(), method.getParameterTypes());
		Class<?> returnClass = methodType.returnType();

		return switch (mode) {
			case VOID -> MethodHandles.empty(methodType);
			case ALL_MATCH -> MethodHandles.dropArguments(MethodHandles.constant(boolean.class, true), 0, methodType.parameterList());
			case ANY_MATCH -> MethodHandles.dropArguments(MethodHandles.constant(boolean.class, false), 0, methodType.parameterList());
			case SHORT_CIRCUIT -> MethodHandles.dropArguments(MethodHandles.constant(returnClass, passValue), 0, methodType.parameterList());
			case CHAIN -> MethodHandles.permuteArguments(MethodHandles.identity(returnClass), methodType, threadedParam);
		};
	}

	private LoopClass generateLoopClass() throws ReflectiveOperationException {
		ClassDesc self = ClassDesc.of(type.getPackageName(), "FabricEvent$Loop");
		ClassDesc listener = listenerDesc();
		ClassDesc array = listener.arrayType();
		ClassDesc returnDesc = method.getReturnType().describeConstable().orElseThrow();
		boolean storePass = storesPass();

		byte[] bytes = ClassFile.of().build(self, cb -> {
			cb.withFlags(ClassFile.ACC_FINAL | ClassFile.ACC_SYNTHETIC);
			cb.withInterfaceSymbols(listener);
			// Volatile and not final: registering listeners replaces the array, without changing the invoker.
			cb.withField("l", array, ClassFile.ACC_PRIVATE | ClassFile.ACC_VOLATILE);

			if (storePass) {
				cb.withField("pass", returnDesc, ClassFile.ACC_PRIVATE | ClassFile.ACC_FINAL);
			}

			cb.withMethodBody(ConstantDescs.INIT_NAME, CONSTRUCTOR_DESC, ClassFile.ACC_PUBLIC, code -> {
				code.aload(0);
				code.invokespecial(ConstantDescs.CD_Object, ConstantDescs.INIT_NAME, ConstantDescs.MTD_void);
				code.aload(0);
				code.aload(1);
				code.checkcast(array);
				code.putfield(self, "l", array);

				if (storePass) {
					code.aload(0);
					code.aload(2);
					code.checkcast(returnDesc);
					code.putfield(self, "pass", returnDesc);
				}

				code.return_();
			});

			cb.withMethodBody(method.getName(), methodDesc(), ClassFile.ACC_PUBLIC, code -> {
				int arraySlot = code.allocateLocal(TypeKind.REFERENCE);
				int indexSlot = code.allocateLocal(TypeKind.INT);
				int accSlot = accumulatorSlot(code);
				Pending pending = localPending(code);
				List<Consumer<CodeBuilder>> handlers = new ArrayList<>();
				Label top = code.newLabel();
				Label end = code.newLabel();
				Label early = code.newLabel();

				code.aload(0);
				code.getfield(self, "l", array);
				code.astore(arraySlot);
				code.loadConstant(0);
				code.istore(indexSlot);
				startAccumulator(code, accSlot);

				code.labelBinding(top);
				code.iload(indexSlot);
				code.aload(arraySlot);
				code.arraylength();
				code.if_icmpge(end);

				callListener(code, c -> {
					c.aload(arraySlot);
					c.iload(indexSlot);
					c.aaload();
				}, c -> combineResult(c, self, returnDesc, early, -1, accSlot), pending, handlers);

				code.iinc(indexSlot, 1);
				code.goto_(top);

				code.labelBinding(end);
				emitReturn(code, self, returnDesc, accSlot, pending, early, -1);
				emitHandlers(code, handlers);
			});
		});

		if (DUMP_DIR != null) {
			dump(bytes, "Loop");
		}

		MethodHandles.Lookup hidden = lookup.defineHiddenClass(bytes, true);
		MethodHandle constructor = hidden.findConstructor(hidden.lookupClass(), MethodType.methodType(void.class, Object[].class, Object.class))
				.asType(MethodType.methodType(Object.class, Object[].class, Object.class));
		MethodHandle setter = hidden.findSetter(hidden.lookupClass(), "l", type.arrayType())
				.asType(MethodType.methodType(void.class, Object.class, Object[].class));
		return new LoopClass(constructor, setter);
	}

	/**
	 * Generates the class of an unrolled invoker for {@code n} listeners. If its method would be too large for the JIT to inline it,
	 * the listeners are split into chunk methods that are small enough, called in order by the method of the listener interface.
	 *
	 * @return the class, or {@code null} if a method would still be too large to be compiled at all.
	 */
	private byte @Nullable [] generateUnrolledBytes(int n) {
		byte[] bytes = generateUnrolledBytes(n, n);
		int size = methodSizes(bytes).get(method.getName());

		int budget = JitLimits.inlineBudget;

		if (size > budget) {
			int chunk = (int) Math.max(1, (long) budget * n / size);
			bytes = generateUnrolledBytes(n, chunk);

			while (chunk > 1 && largestChunk(bytes) > budget) {
				chunk--;
				bytes = generateUnrolledBytes(n, chunk);
			}
		}

		for (int methodSize : methodSizes(bytes).values()) {
			if (methodSize > JitLimits.hugeMethod) return null;
		}

		return bytes;
	}

	/**
	 * Generates the class of an unrolled invoker for {@code n} listeners, in chunks of {@code chunk} listeners if it is less than {@code n}.
	 * It has no state: listener {@code i} is the class data entry {@code i}, the pass value is the entry {@code n}.
	 */
	private byte[] generateUnrolledBytes(int n, int chunk) {
		ClassDesc self = ClassDesc.of(type.getPackageName(), "FabricEvent$Unrolled" + n);
		ClassDesc listener = listenerDesc();
		boolean sharedPending = exceptions == ExceptionHandling.ADD_SUPPRESSED;
		// Without a result, the chunks pass the exception to rethrow along instead of sharing an array, see chunkDesc.
		boolean threadedPending = sharedPending && mode == Mode.VOID;

		return ClassFile.of().build(self, cb -> {
			cb.withFlags(ClassFile.ACC_FINAL | ClassFile.ACC_SYNTHETIC);
			cb.withInterfaceSymbols(listener);

			cb.withMethodBody(ConstantDescs.INIT_NAME, ConstantDescs.MTD_void, ClassFile.ACC_PUBLIC, code -> {
				code.aload(0);
				code.invokespecial(ConstantDescs.CD_Object, ConstantDescs.INIT_NAME, ConstantDescs.MTD_void);
				code.return_();
			});

			cb.withMethodBody(RESOLVE_CONSTANTS, ConstantDescs.MTD_void, ClassFile.ACC_STATIC, code -> {
				for (int i = 0; i < n; i++) {
					code.ldc(classDataConstant(listener, i));
					code.pop();
				}

				if (storesPass()) {
					code.ldc(classDataConstant(method.getReturnType().describeConstable().orElseThrow(), n));
					code.pop();
				}

				code.return_();
			});

			if (chunk >= n) {
				cb.withMethodBody(method.getName(), methodDesc(), ClassFile.ACC_PUBLIC, code -> {
					emitUnrolledBody(code, self, n, listenerLoads(listener, 0, n), true, localPending(code), true, false);
				});
				return;
			}

			// Each chunk calls its listeners and combines their results like the whole invoker would,
			// so the method of the listener interface combines the results of the chunks in the same way.
			List<String> chunks = new ArrayList<>();

			// As few chunks as the chunk size allows, with sizes that differ by at most one listener.
			int chunkCount = (n + chunk - 1) / chunk;

			for (int i = 0; i < chunkCount; i++) {
				int start = i * n / chunkCount;
				int end = (i + 1) * n / chunkCount;
				String name = CHUNK_PREFIX + start + "-" + (end - 1);
				chunks.add(name);

				cb.withMethodBody(name, chunkDesc(), ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC, code -> {
					// The parameter after those of the listener method, which only ADD_SUPPRESSED chunks have.
					int last = sharedPending ? code.parameterSlot(method.getParameterCount()) : -1;

					if (threadedPending) {
						// The exception to rethrow so far is the last parameter, and is returned.
						emitUnrolledBody(code, self, n, listenerLoads(listener, start, end), true, new Pending(last, false), false, true);
					} else {
						// The exception to rethrow is shared by all chunks, through an array passed as the last parameter.
						Pending pending = sharedPending ? new Pending(last, true) : null;
						emitUnrolledBody(code, self, n, listenerLoads(listener, start, end), true, pending, false, false);
					}
				});
			}

			cb.withMethodBody(method.getName(), methodDesc(), ClassFile.ACC_PUBLIC, code -> {
				Pending pending = null;

				if (threadedPending) {
					pending = localPending(code);
				} else if (sharedPending) {
					int slot = code.allocateLocal(TypeKind.REFERENCE);
					code.iconst_1();
					code.anewarray(CD_EXCEPTION);
					code.astore(slot);
					pending = new Pending(slot, true);
				}

				Pending shared = pending;
				List<Consumer<CodeBuilder>> calls = new ArrayList<>();

				for (String name : chunks) {
					calls.add(c -> {
						loadParams(c);
						if (shared != null) c.aload(shared.slot());
						c.invokestatic(self, name, chunkDesc());
						if (threadedPending) c.astore(shared.slot());
					});
				}

				emitUnrolledBody(code, self, n, calls, false, pending, true, false);
			});
		});
	}

	/**
	 * The descriptor of the chunk methods of an unrolled invoker: static, like the method of the listener interface.
	 * For {@link ExceptionHandling#ADD_SUPPRESSED}, the chunks also need the exception to rethrow so far. Without a result
	 * ({@link Mode#VOID}), it is an additional last parameter, which they return. Otherwise, it is the only element of an array,
	 * shared by all chunks, as the last parameter: that array is not allocated when the JIT inlines every chunk, but it is
	 * when it does not, so it is only used when the chunks return something else.
	 */
	private MethodTypeDesc chunkDesc() {
		MethodTypeDesc desc = methodDesc();

		if (exceptions != ExceptionHandling.ADD_SUPPRESSED) return desc;
		if (mode == Mode.VOID) return desc.insertParameterTypes(desc.parameterCount(), CD_EXCEPTION).changeReturnType(CD_EXCEPTION);
		return desc.insertParameterTypes(desc.parameterCount(), CD_EXCEPTION.arrayType());
	}

	/**
	 * Pushes listener {@code i} of an unrolled invoker, for {@code from <= i < to}.
	 */
	private static List<Consumer<CodeBuilder>> listenerLoads(ClassDesc listener, int from, int to) {
		List<Consumer<CodeBuilder>> loads = new ArrayList<>(to - from);

		for (int i = from; i < to; i++) {
			int index = i;
			loads.add(c -> c.ldc(classDataConstant(listener, index)));
		}

		return loads;
	}

	/**
	 * Emits the body of a method of an unrolled invoker: calls each of {@code calls} in order, and combines their results.
	 *
	 * @param calls     with {@code listeners}, each pushes a listener, which is then called with the arguments.
	 *                  Otherwise, each calls a chunk method and leaves its result on the stack.
	 * @param pending   where the exception to rethrow is kept, for {@link ExceptionHandling#ADD_SUPPRESSED}.
	 * @param rethrow   whether the pending exception is thrown before returning, which only the method of the listener interface does.
	 * @param returnPending whether the pending exception is returned instead, by the chunks of a {@link Mode#VOID} invoker.
	 */
	private void emitUnrolledBody(CodeBuilder code, ClassDesc self, int n, List<Consumer<CodeBuilder>> calls, boolean listeners, @Nullable Pending pending,
			boolean rethrow, boolean returnPending) {
		ClassDesc returnDesc = method.getReturnType().describeConstable().orElseThrow();
		int accSlot = listeners ? accumulatorSlot(code) : -1;
		List<Consumer<CodeBuilder>> handlers = new ArrayList<>();
		Label done = code.newLabel();
		startAccumulator(code, accSlot);

		for (Consumer<CodeBuilder> call : calls) {
			Consumer<CodeBuilder> onResult = c -> combineResult(c, self, returnDesc, done, n, accSlot);

			if (listeners) {
				callListener(code, call, onResult, pending, handlers);
			} else {
				call.accept(code);
				onResult.accept(code);
			}
		}

		if (returnPending) {
			pending.load(code);
			code.areturn();
		} else {
			emitReturn(code, self, returnDesc, accSlot, rethrow ? pending : null, done, n);
		}

		emitHandlers(code, handlers);
	}

	/**
	 * Emits the end of an invoker method: pushes the combined result and returns it, after throwing the pending exception, if any.
	 *
	 * @param early     where short-circuiting invokers jumped with their result.
	 * @param passIndex the class data index of the pass value in an unrolled invoker, or -1 in a loop invoker.
	 */
	private void emitReturn(CodeBuilder code, ClassDesc self, ClassDesc returnDesc, int accSlot, @Nullable Pending pending, Label early, int passIndex) {
		TypeKind kind = TypeKind.from(method.getReturnType());

		switch (mode) {
			case VOID -> { }
			case ALL_MATCH, ANY_MATCH -> {
				if (accSlot >= 0) code.iload(accSlot);
			}
			case CHAIN -> code.loadLocal(kind, code.parameterSlot(threadedParam));
			case SHORT_CIRCUIT -> {
				// Every listener returned the pass value.
				pushPass(code, self, returnDesc, passIndex);
				code.labelBinding(early);
			}
		}

		rethrowPending(code, pending);
		code.return_(kind);
	}

	/**
	 * The local of the result so far of {@link Mode#ALL_MATCH} and {@link Mode#ANY_MATCH}, or -1 if it stays on the operand stack.
	 * A thrown exception clears the operand stack, so it needs a local when exceptions are caught.
	 */
	private int accumulatorSlot(CodeBuilder code) {
		return exceptions != ExceptionHandling.PROPAGATE && (mode == Mode.ALL_MATCH || mode == Mode.ANY_MATCH) ? code.allocateLocal(TypeKind.INT) : -1;
	}

	/**
	 * Where an {@link ExceptionHandling#ADD_SUPPRESSED} invoker keeps the exception to rethrow: a local,
	 * or the only element of an array shared by the chunk methods of an unrolled invoker.
	 */
	private record Pending(int slot, boolean array) {
		void load(CodeBuilder code) {
			code.aload(slot);

			if (array) {
				code.iconst_0();
				code.aaload();
			}
		}

		/**
		 * Stores the exception on the stack.
		 */
		void store(CodeBuilder code) {
			if (array) {
				code.aload(slot);
				code.swap();
				code.iconst_0();
				code.swap();
				code.aastore();
			} else {
				code.astore(slot);
			}
		}
	}

	/**
	 * A local for the exception to rethrow, initialized to {@code null}, or {@code null} unless exceptions are {@link ExceptionHandling#ADD_SUPPRESSED}.
	 */
	private @Nullable Pending localPending(CodeBuilder code) {
		if (exceptions != ExceptionHandling.ADD_SUPPRESSED) return null;

		int slot = code.allocateLocal(TypeKind.REFERENCE);
		code.aconst_null();
		code.astore(slot);
		return new Pending(slot, false);
	}

	/**
	 * Before a return: throws the pending exception, if any. The result to return stays on the stack.
	 */
	private static void rethrowPending(CodeBuilder code, @Nullable Pending pending) {
		if (pending == null) return;

		Label none = code.newLabel();
		pending.load(code);
		code.ifnull(none);
		pending.load(code);
		code.athrow();
		code.labelBinding(none);
	}

	private void startAccumulator(CodeBuilder code, int accSlot) {
		if (mode == Mode.ALL_MATCH || mode == Mode.ANY_MATCH) {
			code.loadConstant(mode == Mode.ALL_MATCH ? 1 : 0);
			if (accSlot >= 0) code.istore(accSlot);
		}
	}

	/**
	 * Calls a listener: pushes it with {@code loadListener}, then all arguments, invokes it,
	 * and combines its result with {@code onResult}, which must leave the operand stack as it was before the call.
	 *
	 * <p>Unless exceptions propagate, the exception of a listener that throws is handled, and execution continues after {@code onResult}.
	 * The handler is added to {@code handlers}, to be emitted after the end of the method by {@link #emitHandlers}:
	 * the code of the listeners stays in one straight line, without jumps over the handlers.
	 */
	private void callListener(CodeBuilder code, Consumer<CodeBuilder> loadListener, Consumer<CodeBuilder> onResult, @Nullable Pending pending, List<Consumer<CodeBuilder>> handlers) {
		if (exceptions == ExceptionHandling.PROPAGATE) {
			loadListener.accept(code);
			loadParams(code);
			code.invokeinterface(listenerDesc(), method.getName(), methodDesc());
			onResult.accept(code);
			return;
		}

		Label start = code.newLabel();
		Label end = code.newLabel();
		Label handler = code.newLabel();
		Label next = code.newLabel();

		code.labelBinding(start);
		loadListener.accept(code);
		loadParams(code);
		code.invokeinterface(listenerDesc(), method.getName(), methodDesc());
		code.labelBinding(end);
		onResult.accept(code);
		code.labelBinding(next);
		code.exceptionCatch(start, end, handler, CD_EXCEPTION);

		handlers.add(c -> {
			// The exception is on the stack.
			c.labelBinding(handler);

			switch (exceptions) {
				case PROPAGATE -> throw new AssertionError();
				case SUPPRESS -> c.pop();
				case SUPPRESS_AND_LOG -> {
					loadListener.accept(c);
					c.loadConstant(type.getName());
					c.invokestatic(CD_SELF, "listenerFailed", LISTENER_FAILED_DESC);
				}
				case ADD_SUPPRESSED -> {
					// if (pending == null) pending = e; else if (pending != e) pending.addSuppressed(e);
					// The same instance can be thrown twice, for example the preallocated exceptions of the JIT,
					// and suppressing an exception in itself is an IllegalArgumentException.
					Label notFirst = c.newLabel();
					Label same = c.newLabel();
					pending.load(c);
					c.ifnonnull(notFirst);
					pending.store(c);
					c.goto_(next);
					c.labelBinding(notFirst);
					c.dup();
					pending.load(c);
					c.if_acmpeq(same);
					pending.load(c);
					c.swap();
					c.invokevirtual(CD_THROWABLE, "addSuppressed", ADD_SUPPRESSED_DESC);
					c.goto_(next);
					c.labelBinding(same);
					c.pop();
				}
			}

			c.goto_(next);
		});
	}

	/**
	 * Emits the exception handlers collected by {@link #callListener}. Only reached through the exception table.
	 */
	private static void emitHandlers(CodeBuilder code, List<Consumer<CodeBuilder>> handlers) {
		for (Consumer<CodeBuilder> handler : handlers) {
			handler.accept(code);
		}
	}

	/**
	 * Combines the result of a listener, on the stack, with the result so far.
	 *
	 * @param early     where a short-circuiting invoker jumps with the result to return.
	 * @param passIndex the class data index of the pass value in an unrolled invoker, or -1 in a loop invoker.
	 * @param accSlot   the local of the result so far of {@link Mode#ALL_MATCH} and {@link Mode#ANY_MATCH}, or -1 if it is on the stack.
	 */
	private void combineResult(CodeBuilder code, ClassDesc self, ClassDesc returnDesc, Label early, int passIndex, int accSlot) {
		switch (mode) {
			case VOID -> { }
			case ALL_MATCH, ANY_MATCH -> {
				if (accSlot >= 0) code.iload(accSlot);

				if (mode == Mode.ALL_MATCH) {
					code.iand();
				} else {
					code.ior();
				}

				if (accSlot >= 0) code.istore(accSlot);
			}
			case CHAIN -> code.storeLocal(TypeKind.from(method.getReturnType()), code.parameterSlot(threadedParam));
			case SHORT_CIRCUIT -> {
				// long and double take two stack slots
				boolean wide = method.getReturnType() == long.class || method.getReturnType() == double.class;

				if (wide) {
					code.dup2();
				} else {
					code.dup();
				}

				branchIfNotPass(code, self, returnDesc, early, passIndex);

				if (wide) {
					code.pop2();
				} else {
					code.pop();
				}
			}
		}
	}

	/**
	 * With the result of a listener on the stack (twice), jumps to {@code target} with one copy if it is not the pass value.
	 * Falls through with one copy left on the stack otherwise.
	 *
	 * @param passIndex the class data index of the pass value in an unrolled invoker, or -1 in a loop invoker, where it is a field.
	 */
	private void branchIfNotPass(CodeBuilder code, ClassDesc self, ClassDesc returnDesc, Label target, int passIndex) {
		Class<?> ret = method.getReturnType();

		if (ret == boolean.class) {
			if ((Boolean) passValue) {
				code.ifeq(target);
			} else {
				code.ifne(target);
			}
		} else if (ret == int.class) {
			code.loadConstant((Integer) passValue);
			code.if_icmpne(target);
		} else if (ret == long.class) {
			code.loadConstant((Long) passValue);
			code.lcmp();
			code.ifne(target);
		} else if (ret == float.class) {
			// Like !=: NaN is not equal to anything, fcmpl gives -1.
			code.loadConstant((Float) passValue);
			code.fcmpl();
			code.ifne(target);
		} else if (ret == double.class) {
			code.loadConstant((Double) passValue);
			code.dcmpl();
			code.ifne(target);
		} else if (passValue == null) {
			code.ifnonnull(target);
		} else {
			loadPassReference(code, self, returnDesc, passIndex);
			code.if_acmpne(target);
		}
	}

	private void pushPass(CodeBuilder code, ClassDesc self, ClassDesc returnDesc, int passIndex) {
		if (method.getReturnType() == boolean.class) {
			code.loadConstant((Boolean) passValue ? 1 : 0);
		} else if (comparesPrimitive(mode, method)) {
			code.loadConstant((ConstantDesc) passValue);
		} else if (passValue == null) {
			code.aconst_null();
		} else {
			loadPassReference(code, self, returnDesc, passIndex);
		}
	}

	private void loadPassReference(CodeBuilder code, ClassDesc self, ClassDesc returnDesc, int passIndex) {
		if (passIndex >= 0) {
			code.ldc(classDataConstant(returnDesc, passIndex));
		} else {
			code.aload(0);
			code.getfield(self, "pass", returnDesc);
		}
	}

	/**
	 * The entry {@code index} of the class data of the hidden class, as a dynamic constant.
	 * One per listener: loading the whole list once and calling {@code get} makes every listener call larger,
	 * so less of a large invoker gets inlined.
	 */
	private static DynamicConstantDesc<?> classDataConstant(ClassDesc type, int index) {
		return DynamicConstantDesc.ofNamed(ConstantDescs.BSM_CLASS_DATA_AT, ConstantDescs.DEFAULT_NAME, type, index);
	}

	private void loadParams(CodeBuilder code) {
		loadParams(code, method.getParameterTypes());
	}

	/**
	 * Loads the parameters of an instance method with the given parameter types onto the stack.
	 */
	static void loadParams(CodeBuilder code, Class<?>[] params) {
		for (int i = 0; i < params.length; i++) {
			code.loadLocal(TypeKind.from(params[i]), code.parameterSlot(i));
		}
	}

	/**
	 * Debug aid: writes every generated class to {@code <dir>/<package>/FabricEvent$<kind>_<counter>.class},
	 * so it can be inspected with {@code javap -c -p}. Enabled with {@code -Dfabric.event.dumpInvokers=<dir>}.
	 */
	private void dump(byte[] bytes, String kind) {
		try {
			Path dir = DUMP_DIR.resolve(type.getPackageName().replace('.', '/'));
			Files.createDirectories(dir);
			Files.write(dir.resolve("FabricEvent$" + kind + "_" + DUMP_COUNTER.getAndIncrement() + ".class"), bytes);
		} catch (IOException e) {
			LOGGER.warn("Could not dump generated event invoker for {}", type.getName(), e);
		}
	}
}
