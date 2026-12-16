#!/usr/bin/env python3
"""Validates chunks/out-NN.json against in-NN.json. Prints per-chunk status."""
import json, re, sys, pathlib
S = pathlib.Path(sys.argv[1])
PH = re.compile(r'\{\d+\}|%[sd]')
bad_total = 0
for inp in sorted((S / 'chunks').glob('in-*.json')):
    n = inp.stem[3:]
    out = S / 'chunks' / f'out-{n}.json'
    src = json.load(open(inp))
    if not out.exists():
        print(n, 'MISSING'); bad_total += 1; continue
    try:
        d = json.load(open(out))
    except Exception as e:
        print(n, 'INVALID JSON', str(e)[:80]); bad_total += 1; continue
    miss = [s for s in src if s not in d or not isinstance(d[s], dict) or not d[s].get('en') or not d[s].get('es')]
    ph = [s for s in src if s in d and isinstance(d[s], dict) and any(sorted(PH.findall(s)) != sorted(PH.findall(d[s].get(l, ''))) for l in ('en', 'es'))]
    print(n, 'ok' if not miss and not ph else 'BAD', 'missing', len(miss), 'placeholders', len(ph), (miss + ph)[:3])
    bad_total += bool(miss or ph)
print('bad chunks', bad_total)
