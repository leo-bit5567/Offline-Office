"""Generate supplemental exact copyright/permission comment blocks from the pinned source.
Full archive is authoritative; this intentionally includes non-runtime source notices too.
"""

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

from pathlib import Path
import re,sys
if len(sys.argv)!=3: raise SystemExit("usage: extract-harfbuzz-notices.py <verified HarfBuzz src dir> <output text>")
root=Path(sys.argv[1]);out=Path(sys.argv[2])
assert (root/"harfbuzz.cc").is_file()
count=0
with out.open("w",encoding="utf-8") as f:
    f.write("Supplementary verbatim notice blocks from the pinned HarfBuzz source tree. Full source and all notices remain available in exact upstream archive; includes non-runtime source blocks conservatively.\n\n")
    for p in sorted(root.rglob("*")):
        if not p.is_file(): continue
        try: t=p.read_text(encoding="utf-8")
        except UnicodeError: continue
        blocks=[x.group(0) for x in re.finditer(r"/\*.*?\*/",t,re.S) if re.search(r"copyright|permission is hereby granted|licensed under|unicode®|terms of use",x.group(0),re.I)]
        for group in re.finditer(r"(?m)(?:^\s*//[^\n]*\n)+",t):
            if re.search(r"copyright|permission is hereby granted|licensed under|terms of use",group.group(0),re.I):
                blocks.append(group.group(0))
        if blocks:
            f.write(f"===== src/{p.relative_to(root)} =====\n")
            for b in blocks: f.write(b+"\n")
            f.write("\n");count+=1
if count!=350: raise SystemExit("Unexpected source-notice count; refuse staging")
