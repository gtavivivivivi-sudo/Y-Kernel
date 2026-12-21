package org.purpurmc.purpur.compat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * Symbol index of the server built from jar files (declarations only, no class loading, so it works
 * even when the running JDK is older or newer than the class files). Supertypes outside the index
 * that belong to the JDK are checked by reflection.
 */
public final class JarIndex implements SymbolResolver {
    private record Info(String sup, List<String> ifs, Set<String> methods, Set<String> fields) {
    }

    private final Map<String, Info> idx = new HashMap<>();
    private final Map<String, List<String>> bySimple = new HashMap<>();

    /** Indexes every jar under libraries/, versions/ and cache/ of a server directory. */
    public static JarIndex discover(Path serverDir) throws IOException {
        JarIndex ix = new JarIndex();
        for (String sub : new String[] {"libraries", "versions", "cache"}) {
            Path root = serverDir.resolve(sub);
            if (Files.isDirectory(root)) {
                try (Stream<Path> s = Files.walk(root)) {
                    for (Path p : (Iterable<Path>) s.filter(f -> f.toString().endsWith(".jar"))::iterator) {
                        ix.addJar(p);
                    }
                }
            }
        }
        return ix;
    }

    public int size() {
        return idx.size();
    }

    public void addJar(Path jar) throws IOException {
        try (JarFile jf = new JarFile(jar.toFile())) {
            for (JarEntry e : Collections.list(jf.entries())) {
                String n = e.getName();
                if (!n.endsWith(".class") || n.startsWith("META-INF/") || n.equals("module-info.class")) {
                    continue;
                }
                try (InputStream in = jf.getInputStream(e)) {
                    addClass(in.readAllBytes());
                }
            }
        }
    }

    public void addClass(byte[] bytes) {
        ClassReader r = new ClassReader(downgrade(bytes));
        Set<String> methods = new HashSet<>();
        Set<String> fields = new HashSet<>();
        r.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int a, String n, String d, String s, String[] x) {
                methods.add(n + d);
                return null;
            }

            @Override
            public FieldVisitor visitField(int a, String n, String d, String s, Object v) {
                fields.add(n);
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        String name = r.getClassName();
        idx.put(name, new Info(r.getSuperName(), Arrays.asList(r.getInterfaces()), methods, fields));
        bySimple.computeIfAbsent(name.substring(name.lastIndexOf('/') + 1), k -> new ArrayList<>()).add(name);
    }

    /** ASM can lag behind the newest class file version; we only read declarations, so lowering it is safe. */
    static byte[] downgrade(byte[] b) {
        if (b.length > 7 && (b[7] & 0xff) > 65) {
            b[6] = 0;
            b[7] = 65;
        }
        return b;
    }

    public List<String> bySimpleName(String simple) {
        return bySimple.getOrDefault(simple, List.of());
    }

    /** Names of methods with exactly this descriptor anywhere in the owner's hierarchy. */
    public Set<String> methodNamesWithDesc(String owner, String desc) {
        Set<String> out = new HashSet<>();
        collectNames(owner, desc, out, new HashSet<>());
        return out;
    }

    private void collectNames(String c, String desc, Set<String> out, Set<String> seen) {
        Info k = c == null ? null : idx.get(c);
        if (k == null || !seen.add(c)) {
            return;
        }
        for (String m : k.methods()) {
            if (m.endsWith(desc) && m.length() - desc.length() > 0 && m.indexOf('(') == m.length() - desc.length()
                && !m.startsWith("<")) {
                out.add(m.substring(0, m.length() - desc.length()));
            }
        }
        collectNames(k.sup(), desc, out, seen);
        for (String i : k.ifs()) {
            collectNames(i, desc, out, seen);
        }
    }

    @Override
    public boolean hasClass(String n) {
        return idx.containsKey(n);
    }

    @Override
    public boolean hasMethod(String owner, String name, String desc) {
        return has(owner, k -> k.methods().contains(name + desc), c -> jdkMethod(c, name, desc), new HashSet<>());
    }

    @Override
    public boolean hasField(String owner, String name) {
        return has(owner, k -> k.fields().contains(name), c -> jdkField(c, name), new HashSet<>());
    }

    private boolean has(String owner, Predicate<Info> p, Predicate<Class<?>> jdk, Set<String> seen) {
        if (owner == null || !seen.add(owner)) {
            return false;
        }
        Info k = idx.get(owner);
        if (k == null) {
            Class<?> c = jdkClass(owner);
            return c != null && jdk.test(c);
        }
        if (p.test(k)) {
            return true;
        }
        if (has(k.sup(), p, jdk, seen)) {
            return true;
        }
        for (String i : k.ifs()) {
            if (has(i, p, jdk, seen)) {
                return true;
            }
        }
        return false;
    }

    private static Class<?> jdkClass(String internal) {
        if (!(internal.startsWith("java/") || internal.startsWith("javax/") || internal.startsWith("jdk/") || internal.startsWith("sun/"))) {
            return null;
        }
        try {
            return Class.forName(internal.replace('/', '.'), false, null);
        } catch (Throwable e) {
            return null;
        }
    }

    private static boolean jdkMethod(Class<?> c, String name, String desc) {
        try {
            for (Class<?> k : jdkHierarchy(c)) {
                if ("<init>".equals(name)) {
                    for (var ctor : k.getDeclaredConstructors()) {
                        if (Type.getConstructorDescriptor(ctor).equals(desc)) {
                            return true;
                        }
                    }
                } else {
                    for (var m : k.getDeclaredMethods()) {
                        if (m.getName().equals(name) && Type.getMethodDescriptor(m).equals(desc)) {
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable e) {
            return true;
        }
        return false;
    }

    private static boolean jdkField(Class<?> c, String name) {
        try {
            for (Class<?> k : jdkHierarchy(c)) {
                for (var f : k.getDeclaredFields()) {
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

    private static Set<Class<?>> jdkHierarchy(Class<?> c) {
        Set<Class<?>> out = new HashSet<>();
        collectJdk(c, out);
        out.add(Object.class);
        return out;
    }

    private static void collectJdk(Class<?> c, Set<Class<?>> out) {
        if (c == null || !out.add(c)) {
            return;
        }
        collectJdk(c.getSuperclass(), out);
        for (Class<?> i : c.getInterfaces()) {
            collectJdk(i, out);
        }
    }
}
