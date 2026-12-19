#!/usr/bin/env bash
# Usage: ASM_JAR=/path/to/asm-9.x.jar ./run.sh   (needs a JDK)
set -e
cd "$(dirname "$0")/../.."
ASM_JAR="${ASM_JAR:-/usr/share/java/asm.jar}"
OUT="$(mktemp -d)"
javac -cp "$ASM_JAR" -d "$OUT" purpur-server/src/main/java/org/purpurmc/purpur/compat/*.java scripts/compat-selftest/CompatSelfTest.java
java -cp "$OUT:$ASM_JAR" CompatSelfTest
