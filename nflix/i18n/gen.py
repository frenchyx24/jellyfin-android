#!/usr/bin/env python3
"""Builds the French source catalog (exact strings + patterns) from Kotlin and C# sources.
Usage: gen.py out.json <kotlin dir> [--cs <dir>...]"""
import json, re, sys, pathlib

out_path = sys.argv[1]
args = sys.argv[2:]
kt_dirs, cs_dirs, mode = [], [], 'kt'
for a in args:
    if a == '--cs': mode = 'cs'; continue
    (kt_dirs if mode == 'kt' else cs_dirs).append(pathlib.Path(a))

ACC = re.compile(r"[àâäçéèêëîïôöûùüÿœÀÂÇÉÈÊÎÔÛŒ]")
FRW = re.compile(r"\b(le|la|les|de|des|du|un|une|vos|votre|ton|ta|tes|pour|est|pas|aucun|aucune|et|en|sur|avec|dans|ce|cette|il|elle|ou|plus|à|au|aux|mon|ma|mes|son|sa|ses|nous|vous|tu|je|qui|que|quoi|ne|se|sont|été|être|avoir|par|chez|lors|depuis|jour|jours|heure|heures|minutes|épisode|épisodes|films|séries|saison|saisons)\b", re.I)
NOISE = re.compile(r"^[a-z0-9_.\-/:{}?=&%#@*+\[\]]+$|^https?:|^/|^[A-Za-z]+(\.[A-Za-z]+)+$|^[a-z]+[A-Z]\w*$|^[A-Z][a-z]+(?:[A-Z][a-z0-9]+)+$")
SKIP_CTX = re.compile(r"(Log\.\w|Timber\.\w|logger\.|_logger\.|Log(Information|Warning|Error|Debug)\(|println|Regex\(|toRegex|optString|optInt|getString\(|\bkey\s*=|SerialName|JsonPropertyName|Route\(|Http(Get|Post|Put|Delete)\(|\[Route|addQueryParameter|header\()")

def french(s):
    if not re.search(r"[A-Za-zÀ-ÿ]", s): return False
    if NOISE.match(s): return False
    if ACC.search(s) or FRW.search(s): return True
    # Capitalised single words / short labels without accents ("Films", "Ajouter un profil" caught above)
    if re.fullmatch(r"[A-Z][a-z]+( [a-z]+)*[ .!?:…]*", s) and len(s) >= 3: return True
    return False

def unescape(s):
    return re.sub(r'\\(u[0-9a-fA-F]{4}|.)', lambda m: chr(int(m.group(1)[1:], 16)) if m.group(1)[0] == 'u' and len(m.group(1)) == 5 else {'n': '\n', 't': '\t', '"': '"', '\\': '\\', '$': '$', "'": "'", 'r': ''}.get(m.group(1), m.group(1)), s)

def kt_template(s):
    """'$a épisodes ${b.c}' -> ('{0} épisodes {1}', n). Returns None if braces unbalanced."""
    out, n, i = [], 0, 0
    while i < len(s):
        c = s[i]
        if c == '\\' and i + 1 < len(s):
            out.append(s[i:i + 2]); i += 2; continue
        if c == '$' and i + 1 < len(s) and s[i + 1] == '{':
            depth, j = 1, i + 2
            while j < len(s) and depth:
                depth += {'{': 1, '}': -1}.get(s[j], 0); j += 1
            if depth: return None
            out.append('{%d}' % n); n += 1; i = j; continue
        if c == '$' and i + 1 < len(s) and (s[i + 1].isalpha() or s[i + 1] == '_'):
            j = i + 1
            while j < len(s) and (s[j].isalnum() or s[j] == '_'): j += 1
            out.append('{%d}' % n); n += 1; i = j; continue
        out.append(c); i += 1
    return ''.join(out), n

def cs_template(s):
    out, n, i = [], 0, 0
    while i < len(s):
        if s.startswith('{{', i): out.append('{'); i += 2; continue
        if s.startswith('}}', i): out.append('}'); i += 2; continue
        if s[i] == '{':
            depth, j = 1, i + 1
            while j < len(s) and depth:
                depth += {'{': 1, '}': -1}.get(s[j], 0); j += 1
            out.append('{%d}' % n); n += 1; i = j; continue
        out.append(s[i]); i += 1
    return ''.join(out), n

exact, patterns = {}, {}
def add(text, src, n_ph):
    # Server-side "{n}"-style tokens replaced at runtime are placeholders too.
    k = [n_ph]
    def named(m):
        k[0] += 1
        return '{%d}' % (k[0] - 1)
    text = re.sub(r"\{[A-Za-z_]\w*\}", named, text)
    n_ph = k[0]
    if not french(re.sub(r"\{\d+\}", "", text)): return
    if n_ph:
        letters = re.sub(r"\{\d+\}|[^A-Za-zÀ-ÿ]", "", text)
        if len(letters) < 3: return
        patterns.setdefault(text, src)
    else:
        exact.setdefault(text, src)

KT_LIT = re.compile(r'"((?:[^"\\\n]|\\.)*)"')
for d in kt_dirs:
    for f in sorted(d.rglob('*.kt')):
        if '/test/' in str(f): continue
        for n, line in enumerate(f.read_text(encoding='utf-8').splitlines(), 1):
            st = line.strip()
            if st.startswith(('//', '*', '/*', 'import ', 'package ')): continue
            for m in KT_LIT.finditer(line):
                if SKIP_CTX.search(line[:m.start()][-70:]): continue
                raw = m.group(1)
                t = kt_template(raw)
                if t is None: continue
                text, nph = t
                add(unescape(text), f'{f.name}:{n}', nph)

CS_LIT = re.compile(r'(\$?)@?"((?:[^"\\\n]|\\.|"")*)"')
for d in cs_dirs:
    for f in sorted(d.rglob('*.cs')):
        if '/obj/' in str(f) or '/bin/' in str(f) or 'Tests' in str(f): continue
        for n, line in enumerate(f.read_text(encoding='utf-8').splitlines(), 1):
            st = line.strip()
            if st.startswith(('//', '///', '*', '/*', 'using ', 'namespace ')): continue
            for m in CS_LIT.finditer(line):
                if SKIP_CTX.search(line[:m.start()][-70:]): continue
                raw = unescape(m.group(2).replace('""', '"'))
                text, nph = cs_template(raw) if m.group(1) else (raw, 0)
                add(text, f'{f.name}:{n}', nph)

json.dump({'exact': exact, 'patterns': patterns}, open(out_path, 'w'), ensure_ascii=False, indent=0)
print('exact', len(exact), 'patterns', len(patterns))
