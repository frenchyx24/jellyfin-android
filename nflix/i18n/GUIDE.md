# Translation task (Nflix phone app, French → English + Spanish)

Nflix is a private Netflix-like streaming app (movies, series, music, books, games) with family
profiles, achievements ("Succès": badges, quests "quêtes", challenges "défis", season pass "passe de
saison", shop, cosmetics, ranks, prestige), a request system called Horus, Mira Connect (the
account/subscription app), Patreon subscriptions (plans Standard, Plus, Pro, Dieu).

Input: `chunks/in-NN.json`, a JSON array of French UI strings.
Output: write `chunks/out-NN.json`, a JSON object: `{ "<French string exactly as given>": {"en": "...", "es": "..."} , ... }`
with one entry for EVERY input string (same keys, byte for byte).

Rules
- Natural UI wording, as Netflix would write it in each language. Short labels stay short (buttons,
  tabs, pills). Keep capitalisation style: an all-caps input gives all-caps output.
- English: US English. Spanish: neutral Spanish, informal "tú" everywhere.
- Keep placeholders exactly: `{0}`, `{1}`… (you may reorder them in the sentence), and keep `%s`,
  `%d`, `\n`, emojis, `·`, `…`, `×`, `%`, leading/trailing spaces and final punctuation.
- French guillemets « » become "…" in English and «…» in Spanish.
- Do NOT translate brand/product names: Nflix, Mira, Mira Connect, Horus, Jellyfin, Patreon,
  Wrapped, Trakt, TMDB, Chromecast, Google Cast, YouTube, Discord, plans "Standard", "Plus", "Pro", "Dieu"
  (Dieu is a plan name: keep "Dieu").
- Strings already in English: return them unchanged for "en" and translate for "es".
- Strings that are not text to translate (codes, single proper names, ids): return them unchanged.
- Achievement/badge flavour titles ("Oiseau de nuit", "Roi du binge"): translate creatively but
  briefly, like a game would.
- Output must be valid JSON (UTF-8, escape quotes and backslashes). No comments, nothing else in the file.
