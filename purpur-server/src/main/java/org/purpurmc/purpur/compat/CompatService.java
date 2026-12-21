package org.purpurmc.purpur.compat;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * Y-Kernel compat bridge for older 26.x plugins.
 * <ol>
 *   <li>{@link #versionFor} - an old 26.x plugin is told the version it was built for.</li>
 *   <li>{@link #prescan} - static dry run of the plugin jar; unresolved symbols mark it "needs compat".</li>
 *   <li>{@link #watcher} - log handler; "fallback"/crash keywords mark it "needs compat" too (effective after restart).</li>
 *   <li>{@link #transform} - for marked plugins ONLY, class bytes are rewritten with the rename table.</li>
 * </ol>
 */
public final class CompatService {
    public record PluginInfo(String name, String apiVersion) {
    }

    private static final Logger LOG = Logger.getLogger("Y-Compat");

    private final Path dir;
    private final CompatConfig cfg;
    private final CompatTable table;
    private final Properties state = new Properties();
    private final Map<ClassLoader, PluginInfo> loaders = Collections.synchronizedMap(new WeakHashMap<>());

    public CompatService(Path dir) throws IOException {
        this.dir = dir;
        Files.createDirectories(dir);
        this.cfg = CompatConfig.load(dir);
        this.table = CompatTable.load(dir.resolve("legacy.map"));
        Path s = dir.resolve("compat-state.properties");
        if (Files.exists(s)) {
            try (Reader r = Files.newBufferedReader(s)) {
                state.load(r);
            }
        }
    }

    public CompatConfig config() {
        return cfg;
    }

    public void register(ClassLoader loader, String name, String apiVersion) {
        loaders.put(loader, new PluginInfo(name, apiVersion));
    }

    // ---- 1. version spoof -------------------------------------------------------------------------

    /** Version string for whoever is calling right now (a registered plugin, or the real one). */
    public String versionFor(String realVersion) {
        PluginInfo p = callerPlugin();
        return p == null ? realVersion : versionFor(p, realVersion);
    }

    public String versionFor(PluginInfo p, String realVersion) {
        if (!cfg.enabled) {
            return realVersion;
        }
        String override = cfg.versionOverrides.get(p.name());
        if (override != null) {
            return override;
        }
        return eligible(p.apiVersion(), realVersion) ? p.apiVersion() : realVersion;
    }

    /** True for 26.* plugins whose api-version is older than the running server. */
    public static boolean eligible(String apiVersion, String realVersion) {
        return apiVersion != null && apiVersion.startsWith("26.") && compare(apiVersion, realVersion) < 0;
    }

    static int compare(String a, String b) {
        int[] x = parts(a);
        int[] y = parts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int xi = i < x.length ? x[i] : 0;
            int yi = i < y.length ? y[i] : 0;
            if (xi != yi) {
                return Integer.compare(xi, yi);
            }
        }
        return 0;
    }

    private static int[] parts(String v) {
        String core = v.split("[^0-9.]", 2)[0];
        String[] s = core.split("\\.");
        int[] r = new int[s.length];
        for (int i = 0; i < s.length; i++) {
            r[i] = s[i].isEmpty() ? 0 : Integer.parseInt(s[i]);
        }
        return r;
    }

    public PluginInfo callerPlugin() {
        return StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).walk(
            s -> s.map(f -> loaders.get(f.getDeclaringClass().getClassLoader())).filter(Objects::nonNull).findFirst().orElse(null));
    }

    // ---- identity hook ----------------------------------------------------------------------------

    /** Brand id for the caller: plugins get the upstream Purpur id, the server itself keeps its own. */
    public String brandIdFor(String realBrandId) {
        return cfg.enabled && cfg.legacyIdentity && callerPlugin() != null ? cfg.legacyBrandId : realBrandId;
    }

    /** Version string for the caller: for plugins the server brand is shown as "Purpur" (git-Purpur-NNN (MC: x)). */
    public String versionStringFor(String realVersion, String realBrandName) {
        if (cfg.enabled && cfg.legacyIdentity && realBrandName != null && !realBrandName.isEmpty() && callerPlugin() != null) {
            return realVersion.replace(realBrandName, cfg.legacyBrandName);
        }
        return realVersion;
    }

    // ---- 2. static dry run ------------------------------------------------------------------------

    public Set<CompatScanner.Missing> prescan(String plugin, Path jar, SymbolResolver resolver) throws IOException {
        Set<CompatScanner.Missing> missing = new CompatScanner(resolver, cfg.watchedPrefixes).scanJar(jar);
        if (!missing.isEmpty()) {
            markNeeds(plugin, "scan: " + missing.size() + " unresolved symbols, e.g. " + missing.iterator().next());
        }
        return missing;
    }

    // ---- 3. runtime watcher -----------------------------------------------------------------------

    public Handler watcher(String plugin) {
        return new Handler() {
            @Override
            public void publish(LogRecord r) {
                StringBuilder sb = new StringBuilder(String.valueOf(r.getMessage()));
                if (r.getThrown() != null) {
                    sb.append(' ').append(r.getThrown());
                }
                String text = sb.toString().toLowerCase(Locale.ROOT);
                for (String k : cfg.keywords) {
                    if (text.contains(k)) {
                        markNeeds(plugin, "log: '" + k + "'");
                        return;
                    }
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
    }

    // ---- 4. compat layer --------------------------------------------------------------------------

    public boolean needsCompat(String plugin) {
        return cfg.enabled && (cfg.forced.contains(plugin) || state.containsKey(plugin));
    }

    public byte[] transform(String plugin, byte[] classBytes) {
        return needsCompat(plugin) ? CompatRewriter.rewrite(classBytes, table) : classBytes;
    }

    public synchronized void markNeeds(String plugin, String reason) {
        if (state.containsKey(plugin)) {
            return;
        }
        state.setProperty(plugin, reason);
        LOG.warning("[Y-Compat] " + plugin + " marked for compat layer (" + reason + "); applies on next start");
        try (Writer w = Files.newBufferedWriter(dir.resolve("compat-state.properties"))) {
            state.store(w, "Plugins that get the Y-Compat layer. Delete a line to reset.");
        } catch (IOException e) {
            LOG.warning("[Y-Compat] could not save state: " + e);
        }
    }
}
