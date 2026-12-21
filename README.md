# Y-Kernel

Server core for Y-SMP: a private fork of Purpur (Paper) for Minecraft 26.4.

## Build

Requires JDK 25 and git.

```
./gradlew applyAllPatches
./gradlew createMojmapBundlerJar
```

The jar is written to `purpur-server/build/libs`. CI builds every push (see `.github/workflows`).

## Changing the server

Code lives as patches on top of the upstream source. Edit the generated sources, commit inside them,
then run `./gradlew rebuildPatches` and commit the updated patches.

## Y-Compat

`org.purpurmc.purpur.compat` keeps older 26.* plugins working: it tells them the version they were built for,
statically checks their bytecode against the server, and renames moved or renamed server symbols for those plugins only.
Details: `scripts/compat-selftest/HOOKS.md`.

## Compatibility note

Machine-readable identifiers (packages `org.purpurmc`, brand id, `purpur.yml`, `purpur.*` permissions, NBT keys)
keep their upstream names on purpose, so existing plugins and data keep working.
