import os, re

root = "src/main/java"
assets = "src/main/resources/assets"
refs = {}
for dp, _, fs in os.walk(root):
    for f in fs:
        if not f.endswith(".java"):
            continue
        p = os.path.join(dp, f)
        txt = open(p, encoding="utf-8", errors="ignore").read()
        # Requiem.id("...") / RequiemCore.id("...")
        for m in re.finditer(r'Requiem(?:Core)?\.id\(\s*"([^"]+)"', txt):
            refs.setdefault(("requiem", m.group(1)), set()).add(p)
        # fromNamespaceAndPath("ns", "path")
        for m in re.finditer(r'fromNamespaceAndPath\(\s*"([^"]+)"\s*,\s*"([^"]+)"', txt):
            ns, path = m.groups()
            refs.setdefault((ns, path), set()).add(p)
        # new ResourceLocation("ns", "path")
        for m in re.finditer(r'new ResourceLocation\(\s*"([^"]+)"\s*,\s*"([^"]+)"', txt):
            ns, path = m.groups()
            refs.setdefault((ns, path), set()).add(p)

missing = []
for (ns, path), files in sorted(refs.items()):
    if ns not in ("requiem", "yourmodid"):
        continue
    # determine resource type by path
    if path.startswith(("textures/", "block/", "item/", "models/", "other/")):
        cand = os.path.join(assets, ns, path)
        if not os.path.exists(cand):
            # try with .png for textures
            cand2 = cand + ".png"
            if os.path.exists(cand2):
                continue
            missing.append((ns, path, sorted(files)))

print("requiem/yourmodid refs:", len([1 for (ns, _) in refs if ns in ("requiem", "yourmodid")]))
print("missing:", len(missing))
for ns, path, files in missing:
    print("MISSING", ns, path)
    for f in files:
        print("   ", f)