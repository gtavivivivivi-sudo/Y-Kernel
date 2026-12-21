"""Removes upstream website links from the applied (generated) server sources. Run after applyAllPatches."""
import pathlib, re, sys

ROOT = pathlib.Path("purpur-server/src")
EDITS = [
    ("net/minecraft/server/Main.java",
     "For instructions on how to install the non-headless JRE, see https://docs.papermc.io/misc/java-install",
     "Install a non-headless JRE to use the server GUI."),
    ("net/minecraft/server/gui/MinecraftServerGui.java",
     'String onboardingLink = "https://docs.papermc.io/paper/next-steps";',
     'String onboardingLink = "";'),
    ("net/minecraft/server/dedicated/DedicatedServer.java",
     "FOR MORE INFORMATION, SEE https://madelinemiller.dev/blog/root-minecraft-server/",
     "RUN THE SERVER AS A NORMAL USER INSTEAD."),
    ("net/minecraft/server/MinecraftServer.java",
     "View this and more helpful information here: https://docs.papermc.io/paper/next-steps",
     "Welcome to Y-Kernel."),
    ("net/minecraft/server/MinecraftServer.java",
     "It's recommended you read our 'Getting Started' documentation for guidance.",
     "Have a good time."),
]
PURE_URL = re.compile(r'"https?://[^"\s]*(?:papermc\.io|purpurmc\.org)[^"\s]*"')

done = 0
for suffix, old, new in EDITS:
    hits = [p for p in ROOT.rglob("*.java") if p.as_posix().endswith(suffix)]
    if not hits:
        print(f"::warning title=strip links::file not found: {suffix}")
        continue
    for p in hits:
        s = p.read_text()
        if old in s:
            p.write_text(s.replace(old, new)); done += 1
        else:
            print(f"::warning title=strip links::text not found in {suffix}: {old[:50]}")

# pure URL string literals (e.g. proxy docs link) in the files we touch
for suffix in sorted({e[0] for e in EDITS}):
    for p in ROOT.rglob("*.java"):
        if p.as_posix().endswith(suffix):
            s = p.read_text(); n, c = PURE_URL.subn('""', s)
            if c:
                p.write_text(n); done += c
print(f"::notice title=strip links::{done} edits applied")
