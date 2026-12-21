package org.purpurmc.purpur.compat;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Derives rename rules for a plugin automatically from what the server really has:
 * a missing class that exists under the same simple name exactly once (moved package), and a missing
 * method whose descriptor matches exactly one other method of the same class (renamed).
 * Fields are never guessed. Only symbols that would crash anyway are touched.
 */
public final class AutoMapper {
    public record Result(CompatTable table, Set<CompatScanner.Missing> unresolved) {
    }

    private AutoMapper() {
    }

    public static Result derive(Collection<byte[]> classes, JarIndex server, List<String> prefixes, boolean methods) {
        CompatTable t = new CompatTable();
        for (CompatScanner.Missing m : new CompatScanner(server, prefixes).scanClasses(classes)) {
            if (m.kind().equals("class")) {
                List<String> c = server.bySimpleName(m.owner().substring(m.owner().lastIndexOf('/') + 1));
                if (c.size() == 1 && !c.get(0).equals(m.owner())) {
                    t.addClass(m.owner(), c.get(0));
                }
            }
        }
        if (methods) {
            CompatScanner second = new CompatScanner(server, prefixes, t);
            Set<CompatScanner.Missing> missing = second.scanClasses(classes);
            Set<String> used = second.resolvedOk();
            for (CompatScanner.Missing m : missing) {
                if (!m.kind().equals("method") || m.member().startsWith("<")) {
                    continue;
                }
                Set<String> cands = server.methodNamesWithDesc(t.mapClass(m.owner()), t.mapDesc(m.desc()));
                cands.remove(m.member());
                cands.removeIf(n -> used.contains(m.owner() + "." + n + m.desc()));
                if (cands.size() == 1) {
                    t.addMethod(m.owner(), m.member(), m.desc(), cands.iterator().next());
                }
            }
        }
        return new Result(t, new CompatScanner(server, prefixes, t).scanClasses(classes));
    }
}
