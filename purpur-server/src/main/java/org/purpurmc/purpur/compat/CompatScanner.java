package org.purpurmc.purpur.compat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Static "sandbox" pass: reads plugin bytecode WITHOUT executing it and reports server-side symbols
 * it references that the running server does not have. An optional {@code view} table is applied
 * before checking ("would it resolve after these renames?"); results always use the plugin's own names.
 */
public final class CompatScanner {
    public record Missing(String kind, String owner, String member, String desc) {
        @Override
        public String toString() {
            return kind + " " + owner + (member == null ? "" : "." + member + (desc == null ? "" : desc));
        }
    }

    private final SymbolResolver resolver;
    private final List<String> prefixes;
    private final CompatTable view;
    private final Set<String> resolvedOk = new HashSet<>();

    public CompatScanner(SymbolResolver resolver, List<String> watchedPrefixes) {
        this(resolver, watchedPrefixes, null);
    }

    public CompatScanner(SymbolResolver resolver, List<String> watchedPrefixes, CompatTable view) {
        this.resolver = resolver;
        this.prefixes = watchedPrefixes;
        this.view = view;
    }

    /** Keys "owner.name+desc" of method references that DID resolve (plugin's own names). */
    public Set<String> resolvedOk() {
        return resolvedOk;
    }

    public Set<Missing> scanJar(Path jar) throws IOException {
        Set<Missing> out = new LinkedHashSet<>();
        for (byte[] b : readClasses(jar)) {
            scanClass(b, out);
        }
        return out;
    }

    public static List<byte[]> readClasses(Path jar) throws IOException {
        List<byte[]> all = new ArrayList<>();
        try (JarFile jf = new JarFile(jar.toFile())) {
            for (JarEntry e : java.util.Collections.list(jf.entries())) {
                if (e.getName().endsWith(".class") && !e.getName().startsWith("META-INF/")) {
                    try (InputStream in = jf.getInputStream(e)) {
                        all.add(in.readAllBytes());
                    }
                }
            }
        }
        return all;
    }

    public Set<Missing> scanClasses(Collection<byte[]> classes) {
        Set<Missing> out = new LinkedHashSet<>();
        for (byte[] b : classes) {
            scanClass(b, out);
        }
        return out;
    }

    public void scanClass(byte[] bytes, Set<Missing> out) {
        new ClassReader(JarIndex.downgrade(bytes.clone())).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitTypeInsn(int op, String type) {
                        checkClass(type, out);
                    }

                    @Override
                    public void visitMethodInsn(int op, String owner, String n, String d, boolean itf) {
                        if (!watched(owner) || checkClass(owner, out)) {
                            return;
                        }
                        String o = view == null ? owner : view.mapClass(owner);
                        String nn = view == null ? n : view.mapMethod(owner, n, d);
                        String dd = view == null ? d : view.mapDesc(d);
                        if (resolver.hasMethod(o, nn, dd)) {
                            resolvedOk.add(owner + "." + n + d);
                        } else {
                            out.add(new Missing("method", owner, n, d));
                        }
                    }

                    @Override
                    public void visitFieldInsn(int op, String owner, String n, String d) {
                        if (!watched(owner) || checkClass(owner, out)) {
                            return;
                        }
                        String o = view == null ? owner : view.mapClass(owner);
                        String nn = view == null ? n : view.mapField(owner, n);
                        if (!resolver.hasField(o, nn)) {
                            out.add(new Missing("field", owner, n, d));
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }

    private boolean watched(String owner) {
        if (owner.startsWith("[")) {
            return false;
        }
        for (String p : prefixes) {
            if (owner.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    /** @return true if the class itself is missing (already recorded). */
    private boolean checkClass(String type, Set<Missing> out) {
        if (!watched(type)) {
            return false;
        }
        String t = view == null ? type : view.mapClass(type);
        if (!resolver.hasClass(t)) {
            out.add(new Missing("class", type, null, null));
            return true;
        }
        return false;
    }
}
