package blcosmetics.diff;

import java.lang.reflect.*;
import java.util.*;

/**
 * Reflection on Badlion's classes, which the harness can't link against: fields and methods by name (searched up the
 * class hierarchy, overloads picked by argument count and assignability), and {@code Unsafe} allocation for objects whose
 * constructors reach the live client. Everything throws unchecked, so a renamed member fails the run loudly.
 */
final class R {
  private R() {}

  static final sun.misc.Unsafe unsafe;

  static {
    try {
      Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
      f.setAccessible(true);
      unsafe = (sun.misc.Unsafe) f.get(null);
    } catch (ReflectiveOperationException e) {
      throw new ExceptionInInitializerError(e);
    }
  }

  /** An instance without running a constructor; every field is zero/null until set. */
  @SuppressWarnings("unchecked")
  static <T> T allocate(Class<T> type) {
    try {
      return (T) unsafe.allocateInstance(type);
    } catch (InstantiationException e) {
      throw new IllegalStateException(e);
    }
  }

  static Field field(Class<?> type, String name) {
    for (Class<?> c = type; c != null; c = c.getSuperclass())
      try {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
      } catch (NoSuchFieldException ignored) {}
    throw new IllegalStateException("no field " + type.getName() + "." + name);
  }

  static Object get(Object target, String name) {
    try {
      return field(target.getClass(), name).get(target);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }

  static Object getStatic(Class<?> type, String name) {
    try {
      return field(type, name).get(null);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Sets a field, final ones too (through Unsafe). */
  static void set(Object target, String name, Object value) {
    put(field(target.getClass(), name), target, value);
  }

  static void setStatic(Class<?> type, String name, Object value) {
    put(field(type, name), null, value);
  }

  @SuppressWarnings("deprecation")
  private static void put(Field f, Object target, Object value) {
    if (target == null) initialize(f.getDeclaringClass()); // else its static initializer would run later and overwrite it
    Object base = target == null ? unsafe.staticFieldBase(f) : target;
    long off = target == null ? unsafe.staticFieldOffset(f) : unsafe.objectFieldOffset(f);
    Class<?> t = f.getType();
    if (t == int.class) unsafe.putInt(base, off, ((Number) value).intValue());
    else if (t == float.class) unsafe.putFloat(base, off, ((Number) value).floatValue());
    else if (t == double.class) unsafe.putDouble(base, off, ((Number) value).doubleValue());
    else if (t == long.class) unsafe.putLong(base, off, ((Number) value).longValue());
    else if (t == boolean.class) unsafe.putBoolean(base, off, (Boolean) value);
    else if (t == short.class) unsafe.putShort(base, off, ((Number) value).shortValue());
    else if (t == byte.class) unsafe.putByte(base, off, ((Number) value).byteValue());
    else if (t == char.class) unsafe.putChar(base, off, (Character) value);
    else unsafe.putObject(base, off, value);
  }

  /** Runs a class's static initializer if it hasn't run. */
  static void initialize(Class<?> c) {
    try {
      Class.forName(c.getName(), true, c.getClassLoader());
    } catch (ClassNotFoundException e) {
      throw new IllegalStateException(e);
    }
  }

  /** A method by name and exact parameter types. */
  static Method method(Class<?> type, String name, Class<?>... params) {
    for (Class<?> c = type; c != null; c = c.getSuperclass())
      try {
        Method m = c.getDeclaredMethod(name, params);
        m.setAccessible(true);
        return m;
      } catch (NoSuchMethodException ignored) {}
    for (Class<?> i : type.getInterfaces())
      try {
        Method m = i.getDeclaredMethod(name, params);
        m.setAccessible(true);
        return m;
      } catch (NoSuchMethodException ignored) {}
    throw new IllegalStateException("no method " + type.getName() + "." + name + Arrays.toString(params));
  }

  static Object invoke(Method m, Object target, Object... args) {
    try {
      return m.invoke(target, args);
    } catch (InvocationTargetException e) {
      Throwable c = e.getCause();
      if (c instanceof RuntimeException r) throw r;
      if (c instanceof Error err) throw err;
      throw new IllegalStateException(c);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Calls the one method of that name whose parameters accept the arguments (boxed primitives match primitives). */
  static Object call(Object target, String name, Object... args) {
    return invoke(find(target.getClass(), name, args), target, args);
  }

  static Object callStatic(Class<?> type, String name, Object... args) {
    return invoke(find(type, name, args), null, args);
  }

  private static Method find(Class<?> type, String name, Object[] args) {
    Method found = null;
    for (Class<?> c = type; c != null; c = c.getSuperclass())
      for (Method m : c.getDeclaredMethods())
        if (m.getName().equals(name) && accepts(m.getParameterTypes(), args)) {
          if (found != null && !Arrays.equals(found.getParameterTypes(), m.getParameterTypes()))
            throw new IllegalStateException("ambiguous " + type.getName() + "." + name);
          if (found == null) found = m;
        }
    if (found == null) throw new IllegalStateException("no method " + type.getName() + "." + name + " for " + args.length + " arguments");
    found.setAccessible(true);
    return found;
  }

  private static boolean accepts(Class<?>[] params, Object[] args) {
    if (params.length != args.length) return false;
    for (int i = 0; i < params.length; i++) {
      Class<?> p = params[i];
      Object a = args[i];
      if (a == null) {
        if (p.isPrimitive()) return false;
        continue;
      }
      if (p.isPrimitive()) p = box(p);
      if (!p.isInstance(a)) return false;
    }
    return true;
  }

  private static Class<?> box(Class<?> p) {
    return p == int.class ? Integer.class : p == float.class ? Float.class : p == double.class ? Double.class
        : p == long.class ? Long.class : p == boolean.class ? Boolean.class : p == short.class ? Short.class
        : p == byte.class ? Byte.class : Character.class;
  }

  static Object construct(Class<?> type, Class<?>[] params, Object... args) {
    try {
      Constructor<?> c = type.getDeclaredConstructor(params);
      c.setAccessible(true);
      return c.newInstance(args);
    } catch (InvocationTargetException e) {
      Throwable c = e.getCause();
      if (c instanceof RuntimeException r) throw r;
      throw new IllegalStateException(c);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  /** An enum constant by name. */
  @SuppressWarnings({"unchecked", "rawtypes"})
  static Object enumValue(Class<?> type, String name) {
    return Enum.valueOf((Class) type, name);
  }
}
