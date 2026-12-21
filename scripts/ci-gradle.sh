#!/usr/bin/env bash
# CI helper: runs gradle and, on failure, copies the reason into GitHub annotations.
./gradlew "$@" -Pchannel="${CHANNEL:-EXPERIMENTAL}" --stacktrace 2>&1 | tee /tmp/gradle.log
code=${PIPESTATUS[0]}
if [ "$code" -ne 0 ]; then
  {
    grep -A14 -m1 "What went wrong" /tmp/gradle.log
    grep -E "error:|\.java:[0-9]+|checkstyle|FAILED|cannot find symbol|package .* does not exist" /tmp/gradle.log | head -16
  } | cut -c1-300 | sed 's/%/%25/g' | sed ':a;N;$!ba;s/\n/%0A/g' | cut -c1-3800 \
    | while IFS= read -r l; do echo "::error title=Gradle $*::$l"; done
fi
[ "$code" -ne 0 ] && python3 scripts/ci-checkstyle-summary.py
exit "$code"
