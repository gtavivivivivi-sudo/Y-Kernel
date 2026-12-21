import sys, glob, collections
import xml.etree.ElementTree as ET
files = glob.glob("purpur-server/build/reports/checkstyle/*.xml")
if not files:
    sys.exit(0)
by_rule = collections.Counter(); sample = {}
for f in ET.parse(files[0]).getroot().iter("file"):
    for e in f.iter("error"):
        r = e.get("source", "?").rsplit(".", 1)[-1]
        by_rule[r] += 1
        sample.setdefault(r, []).append("%s:%s %s" % (f.get("name").rsplit("/", 1)[-1], e.get("line"), e.get("message")))
lines = ["total=%d" % sum(by_rule.values())]
for r, n in by_rule.most_common(8):
    lines.append("%s x%d, e.g. %s" % (r, n, " | ".join(sample[r][:2])))
msg = "\n".join(lines).replace("%", "%25").replace("\n", "%0A")[:3800]
print("::warning title=Checkstyle summary::" + msg)
