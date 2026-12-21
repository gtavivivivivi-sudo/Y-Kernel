package org.purpurmc.purpur.compat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rename table "old name -> new name" used by the compat layer.
 *
 * File format (one rule per line, '#' = comment):
 * <pre>
 * class  old/pkg/Name  new/pkg/Name
 * method old/pkg/Name  oldMethod  (Ljava/lang/String;)V  newMethod
 * field  old/pkg/Name  oldField  newField
 * </pre>
 * Method/field rules are looked up by the OLD owner name.
 */
public final class CompatTable {
    private static final Pattern DESC = Pattern.compile("L([^;<]+)(?=[;<])");

    private final Map<String, String> classes = new HashMap<>();
    private final Map<String, String> classesDotted = new HashMap<>();
    private final Map<String, String> methods = new HashMap<>();
    private final Map<String, String> fields = new HashMap<>();
    private final List<String> ruleLines = new ArrayList<>();

    public static CompatTable parse(Iterable<String> lines) {
        CompatTable t = new CompatTable();
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] p = line.split("\\s+");
            t.ruleLines.add(line);
            switch (p[0]) {
                case "class" -> {
                    if (p.length == 3) {
                        t.classes.put(p[1], p[2]);
                        t.classesDotted.put(p[1].replace('/', '.'), p[2].replace('/', '.'));
                    }
                }
                case "method" -> {
                    if (p.length == 5) {
                        t.methods.put(p[1] + '.' + p[2] + p[3], p[4]);
                    }
                }
                case "field" -> {
                    if (p.length == 4) {
                        t.fields.put(p[1] + '.' + p[2], p[3]);
                    }
                }
                default -> { }
            }
        }
        return t;
    }

    public static CompatTable load(Path file) throws IOException {
        if (!Files.exists(file)) {
            return new CompatTable();
        }
        return parse(Files.readAllLines(file));
    }

    public void addClass(String oldName, String newName) {
        classes.put(oldName, newName);
        classesDotted.put(oldName.replace('/', '.'), newName.replace('/', '.'));
        ruleLines.add("class " + oldName + " " + newName);
    }

    public void addMethod(String oldOwner, String name, String desc, String newName) {
        methods.put(oldOwner + '.' + name + desc, newName);
        ruleLines.add("method " + oldOwner + " " + name + " " + desc + " " + newName);
    }

    /** Copies all rules of {@code other} into this table. */
    public void addAll(CompatTable other) {
        classes.putAll(other.classes);
        classesDotted.putAll(other.classesDotted);
        methods.putAll(other.methods);
        fields.putAll(other.fields);
        ruleLines.addAll(other.ruleLines);
    }

    public List<String> toLines() {
        return List.copyOf(ruleLines);
    }

    public boolean isEmpty() {
        return classes.isEmpty() && methods.isEmpty() && fields.isEmpty();
    }

    public String mapClass(String internal) {
        String r = classes.get(internal);
        return r == null ? internal : r;
    }

    /** Internal name or array descriptor. */
    public String mapType(String type) {
        if (type == null) {
            return null;
        }
        return type.startsWith("[") ? mapDesc(type) : mapClass(type);
    }

    public String mapDotted(String name) {
        String r = classesDotted.get(name);
        return r == null ? name : r;
    }

    public String mapMethod(String oldOwner, String name, String desc) {
        String r = methods.get(oldOwner + '.' + name + desc);
        return r == null ? name : r;
    }

    public String mapField(String oldOwner, String name) {
        String r = fields.get(oldOwner + '.' + name);
        return r == null ? name : r;
    }

    /** Works for field/method descriptors and generic signatures. */
    public String mapDesc(String desc) {
        if (desc == null || classes.isEmpty()) {
            return desc;
        }
        Matcher m = DESC.matcher(desc);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement("L" + mapClass(m.group(1))));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
