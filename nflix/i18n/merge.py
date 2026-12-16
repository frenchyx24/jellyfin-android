#!/usr/bin/env python3
"""src.json + plugin badge translations -> todo chunks (strings still to translate) and pre-translated pairs."""
import json, re, sys, pathlib, collections
S = pathlib.Path(sys.argv[1]); BADGES = pathlib.Path(sys.argv[2])
src = json.load(open(S / 'src.json'))
exact = dict(src['exact']); patterns = dict(src['patterns'])

pre = {'en': {}, 'es': {}}
fr = json.load(open(BADGES / 'badges.fr.json'))
for lang in ('en', 'es'):
    other = json.load(open(BADGES / f'badges.{lang}.json'))
    for bid, v in fr.items():
        o = other.get(bid)
        if not o: continue
        for k in ('title', 'description'):
            if v.get(k) and o.get(k): pre[lang][v[k]] = o[k]
for v in fr.values():
    for k in ('title', 'description'):
        if v.get(k): exact.setdefault(v[k], 'badges.fr.json')

# Collapse numeric variants: 3+ exact strings differing only by numbers become one pattern.
num = re.compile(r'\d+(?:[  .,]\d+)*')
groups = collections.defaultdict(list)
for s in exact:
    if s in pre['en']: continue
    if num.search(s):
        k = num.sub('{#}', s)
        groups[k].append(s)
for k, members in groups.items():
    if len(members) >= 3:
        i = [0]
        def ph(m):
            i[0] += 1
            return '{%d}' % (i[0] - 1)
        p = re.sub(r'\{#\}', ph, k)
        patterns.setdefault(p, 'numeric:' + members[0])
        for m in members: exact.pop(m, None)

todo = [s for s in exact if s not in pre['en']] + list(patterns)
todo = sorted(set(todo))
json.dump({'exact': sorted(exact), 'patterns': sorted(patterns)}, open(S / 'catalog.json', 'w'), ensure_ascii=False, indent=0)
json.dump(pre, open(S / 'pre.json', 'w'), ensure_ascii=False, indent=0)
CH = 220
chunks = [todo[i:i + CH] for i in range(0, len(todo), CH)]
(S / 'chunks').mkdir(exist_ok=True)
for n, c in enumerate(chunks):
    json.dump(c, open(S / 'chunks' / f'in-{n:02d}.json', 'w'), ensure_ascii=False, indent=1)
print('exact', len(exact), 'patterns', len(patterns), 'pre', len(pre['en']), 'todo', len(todo), 'chunks', len(chunks))
