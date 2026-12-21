# Y-Compat: where the module plugs into the server

The classes in `org.purpurmc.purpur.compat` are additions only. They are NOT wired in yet,
because the plugin loader and `Bukkit` version methods live in Paper sources that only exist
after `./gradlew applyAllPatches`. Wire these three points there, then `./gradlew rebuildPatches`:

1. Plugin loader, when a plugin is created (after plugin.yml is read):
   `compat.register(classLoader, name, apiVersion);`
   `compat.prescan(name, jarPath, new ClassLoaderResolver(serverClassLoader));`
   `pluginLogger.addHandler(compat.watcher(name));`
2. Plugin class loader, right before `defineClass`:
   `bytes = compat.transform(pluginName, bytes);`
3. Version getters (`Bukkit.getMinecraftVersion`, `getBukkitVersion`, `getVersion`, `ServerBuildInfo`):
   `return compat.versionFor(realValue);`

4. Identity (so plugins that look for "Purpur" keep working while the server shows Y-Kernel):
   `ServerBuildInfo.brandId()` -> `Key.key(compat.brandIdFor(real.asString()))`
   `CraftServer.getVersion()/getBukkitVersion()` -> `compat.versionStringFor(real, brandName)`
   The server name itself is already "Y-Kernel (Purpur Fork)" (contains "Purpur"); `isBrandCompatible` accepts
   the Paper, Purpur and Y-Kernel ids.

Files in `<server>/y-kernel/compat/`:
- `compat.properties` - `enabled`, `legacy-identity`, `legacy-brand-id`, `legacy-brand-name`, `keywords`, `forced`, `version.GrimAC=26.3`
- `legacy.map` - rename table (see CompatTable javadoc)
- `compat-state.properties` - plugins marked automatically; delete a line to reset

Run the self test: `ASM_JAR=/path/to/asm.jar scripts/compat-selftest/run.sh` (needs a JDK).
