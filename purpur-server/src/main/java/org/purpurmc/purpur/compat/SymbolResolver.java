package org.purpurmc.purpur.compat;

/** Answers "does this class/method/field exist on the running server". */
public interface SymbolResolver {
    boolean hasClass(String internalName);

    boolean hasMethod(String owner, String name, String desc);

    boolean hasField(String owner, String name);
}
