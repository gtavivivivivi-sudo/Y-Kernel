package org.purpurmc.purpur.compat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Works out, from the jar alone, which 26.* version(s) a plugin was built for: its api-version plus
 * version-specific packages/dirs such as {@code v26_3} or {@code adapter-26.3}. No per-plugin config.
 */
public record PluginProfile(String apiVersion, SortedSet<Integer> minors) {
    private static final Pattern MARK = Pattern.compile("(?:^|[/_.-])v?26[_.](\\d+)(?=[/_.]|$)");
    private static final Pattern API = Pattern.compile("(?m)^api-version:\\s*['\"]?([0-9][0-9.]*)");

    public static PluginProfile detect(Path jar) throws IOException {
        String api = null;
        SortedSet<Integer> minors = new TreeSet<>();
        try (JarFile jf = new JarFile(jar.toFile())) {
            for (JarEntry e : Collections.list(jf.entries())) {
                String n = e.getName();
                if (n.equals("plugin.yml") || n.equals("paper-plugin.yml")) {
                    try (InputStream in = jf.getInputStream(e)) {
                        Matcher m = API.matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                        if (m.find() && api == null) {
                            api = m.group(1);
                        }
                    }
                } else if (!n.startsWith("META-INF/")) {
                    Matcher m = MARK.matcher(n);
                    while (m.find()) {
                        minors.add(Integer.parseInt(m.group(1)));
                    }
                }
            }
        }
        return new PluginProfile(api, minors);
    }

    /**
     * The 26.x version this plugin should be told, or null when it is not a 26.* plugin or already
     * supports {@code real} (then nothing is changed for it).
     */
    public String target(String real) {
        List<String> cands = new ArrayList<>();
        for (int m : minors) {
            cands.add("26." + m);
        }
        if (apiVersion != null && apiVersion.startsWith("26.")) {
            cands.add(apiVersion);
        }
        String best = null;
        for (String c : cands) {
            int cmp = CompatService.compare(c, real);
            if (cmp == 0) {
                return null;
            }
            if (cmp < 0 && (best == null || CompatService.compare(c, best) > 0)) {
                best = c;
            }
        }
        return best;
    }
}
