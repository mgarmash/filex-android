# Localization

The app UI is fully localized. `values/strings.xml` is the English source of
truth; every `values-<locale>/strings.xml` is a complete mirror of its string
and plural keys. `app/src/test/java/io/github/mgarmash/filex/StringResourcesMirrorTest.kt`
runs on the JVM, scans every locale resource directory present and fails the
build when a key is missing or extra.

## Add a language

1. Copy `app/src/main/res/values/strings.xml` to a new directory for the
   Android locale qualifier, for example `values-tr/strings.xml` or
   `values-pt-rBR/strings.xml`. Android's BCP 47 `values-b+...` form is also
   recognized by the mirroring test.
2. Translate every `<string>` value and every plural `<item>`. Keep resource
   names unchanged, keep numbered placeholders such as `%1$s` exactly as in
   English, and keep Android escapes (`\'` for an apostrophe, `\n` for a line
   break). Do not translate the product name, server URLs or constants such as
   `FILEX_SECRET_KEY`.
3. Use the target language's CLDR plural categories, not the categories of the
   language you copied. `other` is mandatory. Current examples:
   - English (`en`): `one`, `other`
   - Russian (`ru`): `one`, `few`, `many`, `other`
   - Turkish (`tr`): `one`, `other` — Turkish does not pluralize the noun after
     a numeral, so the two texts are often intentionally identical.
   Add the new locale's expected quantity set in `StringResourcesMirrorTest`.
4. Add the locale to `app/src/main/res/xml/locales_config.xml`; this is what
   Android 13+ shows in the system per-app language settings.
5. Add the language to `AppLanguage` in
   `app/src/main/java/io/github/mgarmash/filex/ui/settings/AppLanguage.kt` and
   add its `language_*` display string to every pack. Use the language's own
   endonym (English, Русский, Türkçe) so a user can recognize it in any UI
   language.
6. Run the focused check:
   `scripts/gradlew-locked :app:testDebugUnitTest --tests io.github.mgarmash.filex.StringResourcesMirrorTest`
   then the normal acceptance commands for the app.
7. Before review, manually check the language in the in-app Settings picker and
   in Android system per-app language settings. Spot-check onboarding, Files,
   Favorites, Transfers, share creation and Settings at the largest font scale;
   translations are often longer than English.

## Terminology

Check upstream filex before inventing vocabulary. The useful sources are
`packages/core/src/locales/<locale>.ts`, `web/src/locales/<locale>.json` and
the bilingual desktop strings in `desktop/src/main.ts` in BRF-Tech/filex.
Server and client should use the same words for shared concepts.

The Turkish pack currently follows this glossary:

| English | Turkish |
| --- | --- |
| sync / syncing | eşitleme / eşitleniyor (verb: eşitle) |
| offline | çevrimdışı |
| online only | yalnızca çevrimiçi |
| storage (filex mount/volume) | depo |
| storage (device capacity) | depolama |
| share link | paylaşım bağlantısı |
| transfer | aktarım |
| download / upload | indirme / yükleme |
| favorite / starred item | yıldızlı öğe; the list is Yıldızlılar |
| offline sync | çevrimdışı eşitleme |
| conflict copy | çakışma kopyası |
| server trash | sunucu çöp kutusu |
| PIN protecting a share link | PIN (uppercase) |

Machine translation is acceptable for the first draft of a pack, but the PR
must say what needs native-speaker review. Pay particular attention to tone
(formal versus informal imperatives), grammatical suffixes after placeholders
and proper nouns, plural forms, and product terminology.
