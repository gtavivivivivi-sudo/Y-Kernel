package org.purpurmc.purpur.compat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.Type;

/** Resolver backed by a ClassLoader. Never initializes classes and never runs plugin code. */
public final class ClassLoaderResolver implements SymbolResolver {
    private final ClassLoader loader;
    private final Map<String, Class<?>> cache = new HashMap<>();
    private final Set<String> missing = new HashSet<>();

    public ClassLoaderResolver(ClassLoader loader) {
        this.loader = loader;
    }

    private Class<?> load(String internal) {
        if (missing.contains(internal)) {
            return null;
        }
        Class<?> c = cache.get(internal);
        if (c == null) {
            try {
                c = Class.forName(internal.replace('/', '.'), false, loader);
                cache.put(internal, c);
            } catch (Throwable e) {
                missing.add(internal);
            }
        }
        return c;
    }

    @Override
    public boolean hasClass(String internalName) {
        return load(internalName) != null;
    }

    @Override
    public boolean hasMethod(String owner, String name, String desc) {
        Class<?> c = load(owner);
        if (c == null) {
            return false;
        }
        try {
            if ("<init>".equals(name)) {
                for (Constructor<?> k : c.getDeclaredConstructors()) {
                    if (Type.getConstructorDescriptor(k).equals(desc)) {
                        return true;
                    }
                }
                return false;
            }
            for (Class<?> k : hierarchy(c)) {
                for (Method m : k.getDeclaredMethods()) {
                    if (m.getName().equals(name) && Type.getMethodDescriptor(m).equals(desc)) {
                        return true;
                    }
                }
            }
        } catch (Throwable e) {
            return true; // cannot inspect (linkage problem): do not report a false positive
        }
        return false;
    }

    @Override
    public boolean hasField(String owner, String name) {
        Class<?> c = load(owner);
        if (c == null) {
            return false;
        }
        try {
            for (Class<?> k : hierarchy(c)) {
                for (Field f : k.getDeclaredFields()) {
                    if (f.getName().equals(name)) {
                        return true;
                    }
                }
            }
        } catch (Throwable e) {
            return true;
        }
        return false;
    }

    private static Set<Class<?>> hierarchy(Class<?> c) {
        Set<Class<?>> out = new HashSet<>();
        collect(c, out);
        out.add(Object.class);
        return out;
    }

    private static void collect(Class<?> c, Set<Class<?>> out) {
        if (c == null || !out.add(c)) {
            return;
        }
        collect(c.getSuperclass(), out);
        for (Class<?> i : c.getInterfaces()) {
            collect(i, out);
        }
    }
}
