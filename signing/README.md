# Development Debug Keystore

`dev-debug.keystore` is a publicly documented, **development-only** PKCS12 signing key used for local and GitHub Actions CI dogfood builds of Kerf.

- Store password: `kerfdev`
- Key password: `kerfdev`
- Alias: `kerfdev`
- Subject: `CN=Kerf Dev Debug, OU=Dev, O=Kerf, C=BD`

Committing this non-production key ensures every dogfood APK upgrades cleanly in place on test devices without wiping DataStore preferences or Auto-Sorter Undo history.

**Never** commit production release keystores to this repository. Official public and F-Droid releases must use a separate offline release signing key (or F-Droid's reproducible build signing).
