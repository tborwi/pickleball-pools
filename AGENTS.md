# Notes for contributors and AI coding agents

- **Design standard: the USA Pickleball Official Rulebook (current year).** Tournament behaviour must match it;
  `RULES.md` maps every behaviour to its rule number and lists the few local choices. When the rulebook changes,
  update the code, the tests and `RULES.md` together, and cite the rule number in comments.
- Keep it simple: plain Java, no XML layouts, no third-party libraries. The users are volunteer tournament
  directors, often older adults: big text, big buttons, plain words, confirm before anything destructive.
- Tournament rules live in `android/app/src/main/java/org/pickleballpools/core/` and must stay free of Android code.
  Change a rule -> add a check to `CoreTest.java` and run `./test.sh`.
- UI is `app/MainActivity.java`; storage is one JSON file per tournament (`app/Store.java`). New fields need `optX` defaults
  when reading, so older saved tournaments still open.
- Build with `android/build.sh` (Docker) or Android Studio. Bump `versionCode` and `versionName` for every release.
- Never commit signing keys or `keystore.properties`.

## User guide
`docs/index.html` is the user guide, published by GitHub Pages at https://tborwi.github.io/pickleball-pools/ (the app's
**Help** button opens it). Its readers are retired tournament volunteers: short, plain, no jargon. Update it in the same
change as any button name or workflow change.

## Google Play
`play/README.md` holds the release steps, store listing, and the Data safety and App content answers. If a change
collects new data, uses a new permission or adds a service, update `play/README.md` and `docs/privacy.html` with it.
Play builds: `android/build.sh play` (target API must stay within a year of the newest Android).

## Rating services (DUPR)
Rating lookups and result sending go through the server's optional `RATINGS` binding (`app/Ratings.java`, server
"Rating service" section). A club's connection to a rating organization's API is a **separate private worker**, never in
this repo: do not add DUPR (or any rating partner's) API addresses, request formats, keys or partner documents here.

## UI design (1.30.0, 2026-12-25)
Material 3 look, still plain framework views: `MainActivity.palette()` holds the M3 light and dark color roles (the
field comment maps the old names to roles), `shell()` builds the small top app bar (☰ on Home, ← on sub-screens) and a
hand-made navigation drawer (`drawer()`, `fillDrawer()`). Places and app-wide actions (all tournaments, account, backup,
appearance, help, privacy, history) go in the drawer; Home keeps the tournament workflow. Use `primaryButton()` (filled)
for a screen's one main next step, `button()` for the rest, `smallButton()` = text button.
