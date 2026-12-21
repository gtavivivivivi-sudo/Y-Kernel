import re, collections
# Summarize "[ant:checkstyle] [ERROR] path:line[:col]: message [Rule]" lines from the gradle log.
pat = re.compile(r"\[ERROR\] (\S+?):(\d+)(?::\d+)?: (.*) \[(\w+)\]\s*$")
by_rule = collections.Counter(); sample = {}
try:
    for ln in open("/tmp/gradle.log", errors="replace"):
        m = pat.search(ln)
        if m:
            by_rule[m.group(4)] += 1
            sample.setdefault(m.group(4), []).append("%s:%s %s" % (m.group(1).rsplit("/", 1)[-1], m.group(2), m.group(3)))
except OSError:
    raise SystemExit(0)
if by_rule:
    lines = ["total=%d" % sum(by_rule.values())]
    for r, n in by_rule.most_common(10):
        lines.append("%s x%d e.g. %s" % (r, n, " | ".join(sample[r][:2])))
    print("::warning title=Checkstyle summary::" + "\n".join(lines).replace("%", "%25").replace("\n", "%0A")[:3800])
