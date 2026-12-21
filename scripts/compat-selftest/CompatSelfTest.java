import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.purpurmc.purpur.compat.ClassLoaderResolver;
import org.purpurmc.purpur.compat.CompatScanner;
import org.purpurmc.purpur.compat.CompatService;

/** Self test: no server needed. Simulates an old plugin that calls renamed server API. */
public class CompatSelfTest {
    public static class ServerUtil { // "new" server class
        public static int newName() {
            return 42;
        }
    }

    public static class TestHolder {
        public static CompatService service;
    }

    public static class Probe implements Supplier<String> { // loaded inside the "plugin" loader
        @Override
        public String get() {
            return TestHolder.service.versionFor("26.4");
        }
    }

    public static class IdentityProbe implements Supplier<String> {
        @Override
        public String get() {
            return TestHolder.service.brandIdFor("ykernel:ykernel") + "|"
                + TestHolder.service.versionStringFor("git-Y-Kernel (Purpur Fork)-2667 (MC: 26.4)", "Y-Kernel (Purpur Fork)");
        }
    }

    static class PluginLoader extends ClassLoader {
        PluginLoader(ClassLoader parent) {
            super(parent);
        }

        Class<?> define(String name, byte[] b) {
            return defineClass(name, b, 0, b.length);
        }
    }

    static int failures = 0;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) {
            failures++;
        }
    }

    /** class fake/plugin/Main { static int run() { return old/api/Util.oldName(); } } */
    static byte[] fakePluginClass() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "fake/plugin/Main", null, "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "run", "()I", null, null);
        mv.visitCode();
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "old/api/Util", "oldName", "()I", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("ycompat");
        Files.writeString(dir.resolve("legacy.map"),
            "class old/api/Util CompatSelfTest$ServerUtil\nmethod old/api/Util oldName ()I newName\n");
        CompatService svc = new CompatService(dir);
        TestHolder.service = svc;
        ClassLoader app = CompatSelfTest.class.getClassLoader();
        CompatScanner scanner = new CompatScanner(new ClassLoaderResolver(app), List.of("old/api/", "CompatSelfTest"));

        // 1. static dry run finds the missing symbol
        byte[] original = fakePluginClass();
        Set<CompatScanner.Missing> missing = scanner.scanClasses(List.of(original));
        check("scan reports old/api/Util as missing: " + missing, missing.size() == 1);

        // 2. not marked yet -> bytes untouched
        check("plugin not marked yet, bytes unchanged", svc.transform("FakePlugin", original) == original);

        // 3. marking (prescan result) enables the layer
        svc.markNeeds("FakePlugin", "scan: test");
        byte[] rewritten = svc.transform("FakePlugin", original);
        check("after marking, bytes are rewritten", rewritten != original);
        check("rewritten plugin has no unresolved symbols", scanner.scanClasses(List.of(rewritten)).isEmpty());

        // 4. the rewritten plugin actually runs against the new server class
        PluginLoader pl = new PluginLoader(app);
        Class<?> main = pl.define("fake.plugin.Main", rewritten);
        Object result = main.getMethod("run").invoke(null);
        check("rewritten plugin calls renamed API and gets 42 (got " + result + ")", Integer.valueOf(42).equals(result));

        // 5. other plugins are not touched
        check("unmarked plugin keeps original bytes", svc.transform("OtherPlugin", original) == original);

        // 6. version spoof only for the old 26.x plugin's own code
        var probeBytes = CompatSelfTest.class.getResourceAsStream("CompatSelfTest$Probe.class").readAllBytes();
        Class<?> probe = pl.define("CompatSelfTest$Probe", probeBytes);
        svc.register(pl, "FakePlugin", "26.1");
        @SuppressWarnings("unchecked")
        Supplier<String> inPlugin = (Supplier<String>) probe.getDeclaredConstructor().newInstance();
        check("old 26.1 plugin is told 26.1 (got " + inPlugin.get() + ")", "26.1".equals(inPlugin.get()));
        check("server itself still sees real 26.4", "26.4".equals(svc.versionFor("26.4")));
        check("eligible: 26.1 vs 26.4", CompatService.eligible("26.1", "26.4.1"));
        check("not eligible: 1.21 plugin", !CompatService.eligible("1.21", "26.4"));
        check("not eligible: same version", !CompatService.eligible("26.4", "26.4"));

        // 6b. identity hook: plugins see legacy Purpur identity, the server sees its own
        Class<?> idProbe = pl.define("CompatSelfTest$IdentityProbe",
            CompatSelfTest.class.getResourceAsStream("CompatSelfTest$IdentityProbe.class").readAllBytes());
        @SuppressWarnings("unchecked")
        Supplier<String> idInPlugin = (Supplier<String>) idProbe.getDeclaredConstructor().newInstance();
        check("plugin sees legacy brand id + git-Purpur version (got " + idInPlugin.get() + ")",
            "purpurmc:purpur|git-Purpur-2667 (MC: 26.4)".equals(idInPlugin.get()));
        check("server keeps its own brand id", "ykernel:ykernel".equals(svc.brandIdFor("ykernel:ykernel")));
        check("server keeps its own version string",
            "git-Y-Kernel (Purpur Fork)-2667 (MC: 26.4)".equals(svc.versionStringFor("git-Y-Kernel (Purpur Fork)-2667 (MC: 26.4)", "Y-Kernel (Purpur Fork)")));

        // 7. log watcher marks a plugin that logs 'fallback'
        Logger lg = Logger.getAnonymousLogger();
        lg.addHandler(svc.watcher("GrimLike"));
        lg.info("Server version unknown, using fallback packet mapping");
        check("log 'fallback' marks plugin", svc.needsCompat("GrimLike"));
        Logger lg2 = Logger.getAnonymousLogger();
        lg2.addHandler(svc.watcher("Crashy"));
        lg2.log(java.util.logging.Level.SEVERE, "enable failed", new NoSuchMethodError("x"));
        check("NoSuchMethodError marks plugin", svc.needsCompat("Crashy"));
        lg2.setUseParentHandlers(false);

        System.out.println(failures == 0 ? "ALL OK" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
