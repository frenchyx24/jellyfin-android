# Nflix phone — display language (FR source, EN/ES)

The UI is written in French. `org.jellyfin.mobile.nflix.i18n.Text` (imported instead of Material's
`Text` in every Nflix screen), notifications and `tr()` translate each displayed text through
`app/src/main/assets/i18n/<lang>.json` (`exact` map + `patterns` with `{0}` placeholders). Texts from
the server plugins (succès, quêtes, défis, boutique, messages) are in the same catalogs.

Update after adding French texts:
1. `python3 gen.py <work>/src.json app/src/main/java/org/jellyfin/mobile/nflix --cs <plugin dirs…>`
2. `python3 merge.py <work> <AchievementBadges>/Pages/translations` → `<work>/chunks/in-NN.json`
3. Translate the chunks following `GUIDE.md` (`out-NN.json`), check with `python3 check.py <work>`.
4. Merge into the assets keeping existing entries (only new keys are needed).
