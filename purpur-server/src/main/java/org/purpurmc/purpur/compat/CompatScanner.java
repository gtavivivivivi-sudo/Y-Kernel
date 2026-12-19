package org.purpurmc.purpur.compat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Collection;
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
 * Static "sandbox" pass: reads plugin bytecode WITHOUT executing it and reports
 * server-side symbols it references that the running server does not have.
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

    public CompatScanner(SymbolResolver resolver, List<String> watchedPrefixes) {
        this.resolver = resolver;
        this.prefixes = watchedPrefixes;
    }

    public Set<Missing> scanJar(Path jar) throws IOException {
        Set<Missing> out = new LinkedHashSet<>();
        try (JarFile jf = new JarFile(jar.toFile())) {
            for (JarEntry e : java.util.Collections.list(jf.entries())) {
                if (e.getName().endsWith(".class")) {
                    try (InputStream in = jf.getInputStream(e)) {
                        scanClass(in.readAllBytes(), out);
                    }
                }
            }
        }
        return out;
    }

    public Set<Missing> scanClasses(Collection<byte[]> classes) {
        Set<Missing> out = new LinkedHashSet<>();
        for (byte[] b : classes) {
            scanClass(b, out);
        }
        return out;
    }

    public void scanClass(byte[] bytes, Set<Missing> out) {
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitTypeInsn(int op, String type) {
                        checkClass(type, out);
                    }

                    @Override
                    public void visitMethodInsn(int op, String owner, String n, String d, boolean itf) {
                        if (watched(owner) && !checkClass(owner, out) && !resolver.hasMethod(owner, n, d)) {
                            out.add(new Missing("method", owner, n, d));
                        }
                    }

                    @Override
                    public void visitFieldInsn(int op, String owner, String n, String d) {
                        if (watched(owner) && !checkClass(owner, out) && !resolver.hasField(owner, n)) {
                            out.add(new Missing("field", owner, n, null));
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
        if (!resolver.hasClass(type)) {
            out.add(new Missing("class", type, null, null));
            return true;
        }
        return false;
    }
}
