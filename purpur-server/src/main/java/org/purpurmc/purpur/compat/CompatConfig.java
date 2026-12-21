package org.purpurmc.purpur.compat;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Reads {@code <dir>/compat.properties}. All keys are optional. */
public final class CompatConfig {
    public boolean enabled = true;
    /** Derive rename rules automatically for 26.* plugins with unresolved symbols (classes and methods only). */
    public boolean autoMap = true;
    /** Plugins keep seeing the upstream Purpur identity (brand id, "git-Purpur-" version prefix). */
    public boolean legacyIdentity = true;
    public String legacyBrandId = "purpurmc:purpur";
    public String legacyBrandName = "Purpur";
    /** Prefixes of server-side classes that are checked by the scanner (internal names). */
    public List<String> watchedPrefixes = List.of("net/minecraft/", "org/bukkit/", "io/papermc/", "com/mojang/", "org/purpurmc/", "org/spigotmc/");
    /** Lower-case substrings in a plugin's log output that mean "it is running degraded or crashed". */
    public List<String> keywords = List.of("fallback", "unsupported", "not supported", "nosuchmethod", "nosuchfield", "noclassdeffound", "classnotfound", "incompatible");
    /** Always apply the compat layer to these plugins. */
    public Set<String> forced = new HashSet<>();
    /** version.&lt;PluginName&gt;=26.3 overrides what the plugin is told. */
    public Map<String, String> versionOverrides = new HashMap<>();

    public static CompatConfig load(Path dir) {
        CompatConfig c = new CompatConfig();
        Path f = dir.resolve("compat.properties");
        if (!Files.exists(f)) {
            return c;
        }
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(f)) {
            p.load(r);
        } catch (IOException e) {
            return c;
        }
        c.enabled = Boolean.parseBoolean(p.getProperty("enabled", "true"));
        c.autoMap = Boolean.parseBoolean(p.getProperty("auto-map", "true"));
        c.legacyIdentity = Boolean.parseBoolean(p.getProperty("legacy-identity", "true"));
        c.legacyBrandId = p.getProperty("legacy-brand-id", c.legacyBrandId).trim();
        c.legacyBrandName = p.getProperty("legacy-brand-name", c.legacyBrandName).trim();
        c.keywords = list(p.getProperty("keywords"), c.keywords, true);
        c.watchedPrefixes = list(p.getProperty("watched-prefixes"), c.watchedPrefixes, false);
        c.forced.addAll(list(p.getProperty("forced"), List.of(), false));
        for (String key : p.stringPropertyNames()) {
            if (key.startsWith("version.")) {
                c.versionOverrides.put(key.substring("version.".length()), p.getProperty(key).trim());
            }
        }
        return c;
    }

    private static List<String> list(String v, List<String> def, boolean lower) {
        if (v == null || v.isBlank()) {
            return def;
        }
        List<String> out = new ArrayList<>();
        for (String s : v.split(",")) {
            String t = s.trim();
            if (!t.isEmpty()) {
                out.add(lower ? t.toLowerCase(Locale.ROOT) : t);
            }
        }
        return out;
    }
}
