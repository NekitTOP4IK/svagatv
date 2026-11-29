# Svaga+ in the app: native viewer sign-in and Viewer Hub

## Goal

A ThystTV/SvagaTV user gets everything the Svaga+ browser extension and the
Svaga+ website viewer pages (`/viewer/settings`, `/viewer/social-rating`) offer,
without leaving the app:

- one native Svaga+ viewer sign-in (the same viewer account and viewer JWT the
  extension and site use), offered right after Twitch sign-in;
- native Telegram linking (needed for Tribute subscriptions);
- a native **Viewer Hub** screen: nickname style per channel with live chat
  preview, collectible badge choice, subscriptions and credits, colour slots,
  social-rating boards;
- the remaining extension features (info banners, new-collectible notices).

## Non-goals

- No pairing/device-code flow for Svaga+ (the TV device code in `LoginActivity`
  is only Xtra's Twitch sign-in and stays as is).
- No Twitch-token exchange endpoint: the viewer uses the identical viewer flow
  as the extension (`authorize-url` -> Twitch code -> `POST /api/auth/twitch/viewer`).
- No change to Twitch sign-in, player, playback, or upstream Xtra code paths
  beyond an optional "connect Svaga+" prompt after a successful Twitch sign-in.
- No breaking change to `POST /api/auth/twitch/viewer` or `GET /api/viewer/me`
  (the extension and site depend on them).
- Community presets, suggestions and banner polls are out of the first pass
  (see Decisions).

## Current context

App (`app/src/main/java/com/github/andreyasadchy/xtra/`), uncommitted on `master`
as of 2026-11-22 (33 modified files + new `svagaplus/` package, ~2.9k lines):

- `svagaplus/SvagaPlusApi.kt`: snapshot (ETag), batch badges, badge card,
  social status/rating/vote, aliases, `getViewerMe`, `getTwitchAuthorizeUrl`,
  `linkViewerTwitch`. Default backend `https://svagaplus.com`, overridable.
- `svagaplus/SvagaSocketClient.kt`: `join_channel`/`leave_channel`,
  handles `badge_update`, `social_rating_update`, `badge_grants_updated`.
- `svagaplus/SvagaAuthManager.kt` + `SvagaAuthDialog.kt`: sign-in loads the whole
  website `/viewer-connect` in a WebView, then either catches `?code=` on the
  redirect or scrapes `localStorage.viewer_token`. Fallback: paste a token.
  Token stored in `tokenPrefs()`; 401 on `/viewer/me` clears it.
- Rendering: `ui/view/NamePaintSpan.kt`, `svagaplus/SvagaCssStyleParser.kt`,
  `svagaplus/SvagaFontManager.kt`; badge card `ui/chat/SvagaBadgeCardDialog.kt`;
  vote +/- in `ui/chat/MessageClickedDialog.kt`; settings
  `ui/settings/SvagaSettingsFragment.kt` + `res/xml/svaga_preferences.xml`
  (account, paste token, feature toggles, alias manage/import/export, backend URL).
- Extension parity already reached: badges, styles, fonts, aliases, badge card,
  voting, live socket updates. Missing: info banners
  (`GET /api/extension/banners`, `subscribe_banners`/`extension_banners`),
  unseen collectible grant notices.

Server (`D:\dev\Other projects\SvagaPlus Server`, Flask, separate repo):

- Viewer auth: `GET /api/auth/twitch/authorize-url?redirect_uri&state`
  (`backend/routes/twitch_auth.py:548`), `POST /api/auth/twitch/viewer
  {twitch_code, redirect_uri}` (`:466`) -> viewer JWT (`type=viewer`, 30 days,
  no refresh, no server logout). Redirect URIs must be in
  `TWITCH_ALLOWED_REDIRECT_URIS`; `<backend>/viewer-connect` already is.
- `viewer_jwt_required` in `backend/routes/viewer_colors.py:25`.
- Without `telegram_user_id`, `/api/viewer/channels` and
  `/api/viewer/subscriptions` return empty lists (`viewer_colors.py:248`, `:395`).
- Telegram: `POST /api/extension/link-initiate` (viewer JWT) -> signed 10-min
  token for `t.me/<bot>?start=link_<token>`; unlink via
  `POST /api/extension/viewer/unlink-request` + bot confirmation.
- Viewer Hub endpoints (all viewer JWT unless noted):
  - `GET /api/viewer/me`
  - `GET /api/viewer/subscriptions`, `GET /api/viewer/credits`
  - `GET /api/viewer/channels`; `GET/PUT/DELETE /api/viewer/channel/<ch>/color`
    (PUT 20/h; body `name_color|name_gradient|preset_id|font_preset_id|
    name_effects|clear_color|style_source`, validated in
    `backend/services/viewer_color_mutation.py`)
  - `GET /api/viewer/presets`, `GET /api/viewer/font-presets` (public)
  - `GET /api/viewer/color-slots`, `PUT/DELETE /api/viewer/color-slots/<1..10>` (60/h)
  - `GET /api/viewer/collectible-badges`, `PUT /api/viewer/collectible-badge-selection`,
    `GET .../unseen`, `POST .../<grant_id>/seen`
  - Social boards (public): `GET /api/social/channels`,
    `/api/v3/social/channels/<ch>/periods`, `.../board?period=`,
    `.../board/players/<login>`
- Rate limits are keyed by client IP (`backend/extensions.py`), which mobile
  CGNAT shares between many users.
- `X-SvagaPlus-Client` is parsed only as `ext/x.y.z (chrome|firefox)`
  (`backend/utils/ext_auth_log.py:21`).

## Files likely involved

App:
- `app/src/main/java/com/github/andreyasadchy/xtra/svagaplus/*`
- new `app/src/main/java/com/github/andreyasadchy/xtra/ui/svaga/` (Viewer Hub)
- `app/src/main/java/com/github/andreyasadchy/xtra/ui/settings/SvagaSettingsFragment.kt`
- `app/src/main/java/com/github/andreyasadchy/xtra/ui/login/LoginActivity.kt` (prompt only)
- `app/src/main/java/com/github/andreyasadchy/xtra/ui/chat/MessageClickedDialog.kt` (entry point)
- `app/src/main/res/{layout,xml,navigation,values,values-ru}/*`
- `app/src/test/java/com/github/andreyasadchy/xtra/svagaplus/*`

Server (separate PRs in its own repo):
- `backend/routes/extension.py`, `backend/utils/ext_auth_log.py`,
  `backend/extensions.py`, `backend/routes/viewer_colors.py`, tests.

## Risks

- Chat rendering regressions (style preview shares `NamePaintSpan`/parser).
- Floating chat readability if new overlays/banners appear over video.
- WebView sign-in edge cases: expired Twitch cookies, consent screen, back press.
- Telegram linking when the Telegram app is not installed or the user returns
  without finishing.
- Server rate limits by IP for mobile users.
- The large uncommitted Svaga+ diff on `master` makes review and rollback hard.

Risk level: medium (no player lifecycle change; chat/UI and auth touched).

## Human approval

Required before implementation: yes

Reason: spans two repositories, changes the auth UX, adds a new top-level screen.

## Implementation steps

0. Move the current uncommitted Svaga+ work off `master` onto a feature branch
   and commit it as the baseline (maintainer decision).

0b. Dev tools for the local loop (app PR on `feat/dev-tools`, before step 1).
   Scope for this pass (solo developer): debug-only dev menu, backend presets
   with the staging URL from `local.properties`, token storage per backend,
   Chucker on the Svaga+ client, debug cleartext for `localhost`, the
   environment chip, and the 401/422 fix below. The `dev` build type, stable CI
   key and pre-release channel move to a later optional step 0c.
   - Fix found on 2026-11-23: the server answers 422 (flask-jwt-extended
     `invalid_token_loader`) for a malformed or bad-signature JWT, 401 only for
     a missing/expired one (checked on staging). `SvagaAuthManager` cleared the
     account only on 401, so a dead token kept the app "connected" forever.
     Treat both 401 and 422 from `/api/viewer/me` as a rejected token.
   - Dev menu code lives in `src/debug/`; main code reaches it through a
     reflective `DevTools` facade that falls back to a no-op, so release and the
     baseline-profile build types compile and ship without it.

0c. (Optional, later) Distributable dev builds (app + CI PR).
   - New `dev` build type: `.dev` suffix, R8 like release, signed with a
     stable dev key from GitHub Secrets (never committed). Fix
     `debug-build.yml`, which generates a new keystore per run (APKs from
     different runs cannot update each other).
   - CI on push to `dev` publishes a GitHub pre-release `dev-<run>` with a
     growing `versionCode`; `UpdateUtils` in dev builds accepts pre-releases,
     release builds ignore them. Needs the SvagaTV repo (`origin` is still
     `tzii/ThystTV`; the updater already points at `olesha-entertainment/SvagaTV`).
   - Local loop: Wi-Fi/USB `adb` + `installDebug`; local server via
     `adb reverse tcp:5170 tcp:5170` and backend `http://localhost:5170`
     (Vite proxies `/api`, `/socket.io`, `/cdn` to 5016; that redirect is in the
     default allow-list); debug-only cleartext for `localhost`.
   - Dev menu in a `src/devtools/` source set used only by `debug` and `dev`
     (release gets no-op stubs). Minimum: backend presets (Prod/Staging/Local/
     custom, token per backend), "DEV · <backend>" chip, Svaga+ account tools
     (decoded JWT, break token, paste token, clear Twitch cookies / site
     storage), Chucker with `Authorization` redacted. Later: fixture scenarios
     via OkHttp interceptor, socket event log + injected events, style test
     bench over all server presets, feature flags, cache reset, shareable log.
   - Staging is the default backend for dev builds; confirm its
     `TWITCH_ALLOWED_REDIRECT_URIS` and Twitch console redirect.

1. Native viewer sign-in (app PR, no server change).
   - `SvagaAuthManager.startSignIn()`: generate `state`, call
     `getTwitchAuthorizeUrl(redirect=<backend>/viewer-connect, state)`, verify the
     returned URL's `redirect_uri` and host `id.twitch.tv`.
   - Replace `SvagaAuthDialog`'s website load with the Twitch authorize URL only.
     Intercept the redirect in `shouldOverrideUrlLoading`, check `state` and
     `error`, never render the website, call `linkViewerTwitch`, then `/viewer/me`.
     Drop `localStorage` scraping. The WebView shares Twitch cookies with the
     app's Twitch sign-in, so an already-authorized user usually returns at once.
   - Guard against concurrent sign-ins; one in-flight attempt at a time.
   - After a successful Twitch sign-in, show a one-tap "Connect Svaga+" prompt
     (dismissible, remembered).
   - Any 401 from an authenticated Svaga+ call clears the account and shows a
     "reconnect" action (extension audit 3.8 found this missing there).
   - Send `X-SvagaPlus-Client: android/<versionName>` on every request.
   - Keep paste-token as a hidden/advanced fallback.

2. Telegram linking through the existing bot (app PR, no server change).
   - Linking already works on the website through the existing Telegram bot;
     no new bot or scheme. Users who already linked on the site or via the
     extension skip this step (`/viewer/me` returns `telegram_linked=true`).
   - Chosen (maintainer): when `/viewer/me` says `is_linked=false`, show a red
     "Telegram не привязан" banner (Viewer Hub, account sheet, Svaga+
     settings; never over video). Its button opens the existing WebView dialog
     on `<backend>/viewer-connect`.
   - The site shows its Telegram step only right after its own Twitch code
     exchange (`ViewerConnectPage.tsx` sets `telegramStep` there); with a token
     already in `localStorage` it shows "Войти через Twitch" again, and
     `/viewer/settings` has no link button. So the site runs its own Twitch
     sign-in: shared Twitch cookies + no `force_verify` make Twitch redirect at
     once, landing on the Telegram step. In this mode the app must NOT
     intercept the code (the site exchanges it; avoids the double-exchange race).
   - Enable `javaScriptCanOpenWindowsAutomatically` (the site calls
     `window.open(t.me…)` after an async request); keep forwarding `t.me` to the
     Telegram app. Close the dialog when the app's own `/viewer/me` poll sees
     `is_linked=true`; `/viewer/settings` navigation is a secondary signal.
     Clear the backend origin's WebView storage on logout.
   - Fallback if the site flow changes: the app calls `link-initiate` itself
     and opens the same bot link (bot username from per-backend app config).
   - App: unlink via `unlink-request` with confirmation polling (or the site).
   - Server (independent, optional): single-use link token,
     `hmac.compare_digest` for `X-Bot-Secret`, parse `android/x.y.z`.

3. Viewer Hub screen (app PRs, one per tab, in this order).
   - Shared `SvagaViewerRepository` (Bearer calls, in-memory + disk cache,
     optimistic updates with rollback, rate-limit-aware errors).
   - Entry points: Settings -> Svaga+, the account row, and "My style here" on
     the user's own message in `MessageClickedDialog`.
   - a. Style: channel list from `/viewer/channels`; editor for colour, gradient,
     preset, font preset, effects; live preview rendered with the same
     `NamePaintSpan`/`SvagaCssStyleParser`/`SvagaFontManager` as chat, on both a
     normal chat background and the video-overlay background; respect
     `style_unlocks`, `viewer_colors_enabled`, `color_banned`; explicit Save
     (PUT is 20/h); colour slots load/save.
   - b. Badges: collectible grid, select/clear, rarity tags (reuse badge card).
   - c. Subscriptions: channels, streak/months, active/banned, tier progress,
     credits.
   - d. Social rating: channel picker, periods, board, player detail.
   - Compact and wide (two-pane) layouts; D-pad focus for TV.

4. Extension remainders (app PR).
   - Info banners from `/api/extension/banners` + `subscribe_banners`, shown in
     the Hub/settings, not over video.
   - New collectible notice from `.../unseen` + `badge_grants_updated`, mark seen.

5. Server hardening for mobile (server PR, can go in parallel with 3).
   - Key viewer-JWT endpoint limits by JWT identity instead of IP.
   - Optional `GET /api/viewer/bootstrap` aggregating me/channels/collectibles/
     color-slots to cut round trips on open.

## Verification

Automated checks:

- [ ] `./gradlew assembleDebug`
- [ ] `./gradlew test` (unit tests for auth state handling, redirect/state
      checks, repository parsing, optimistic update rollback)
- [ ] `./gradlew lintDebug` (UI/resources)
- [ ] Server: backend pytest for changed routes

Human QA required for step 1 (native sign-in):

- [ ] Signed in to Twitch in the app, never allowed Svaga+: the sheet shows
      Twitch's "Authorize" page; after it the sheet closes and chat badges load
- [ ] Already allowed before: the sheet closes by itself in a second or two
- [ ] Twitch cookies cleared (dev menu): Twitch asks for login, then it works
- [ ] "Cancel" on the Twitch page: "Sign-in was cancelled", Retry works
- [ ] No network: error text and Retry, no crash; rotate during sign-in
- [ ] After Twitch sign-in on a fresh install: "Connect Svaga+" snackbar once,
      above the bottom bar; not shown again for the same Twitch account
- [ ] Dev menu "Corrupt token" + "Check token": next app start shows
      "Svaga+ session expired · Reconnect"; Settings → Svaga+ says it too
- [ ] Vote in a user card while signed out opens the same sheet
- [ ] Not linked to Telegram: the sheet offers Telegram linking (step 2)
- [ ] Android TV: no snackbar; sign-in reachable from Settings → Svaga+

Human QA required for step 2 (Telegram linking):

- [ ] Sign in with a Twitch account that has no Telegram link: the sheet
      switches to "Link Telegram" / "Later" instead of closing
- [ ] "Link Telegram": the site opens already past its Twitch step (no extra
      "Войти через Twitch" tap) and shows its Telegram step
- [ ] Bot path: Telegram app opens the bot with `start=link_…`; press Start,
      return: the sheet closes with "Telegram linked"; badge/style data loads
- [ ] Telegram Login path (if the site has a login client id): popup opens
      inside the sheet, back closes the popup, success closes the sheet
- [ ] Telegram not installed: "Could not open Telegram" or the t.me page
- [ ] Return without finishing: "I have linked it" says "not linked yet"
- [ ] Settings -> Svaga+: red "Telegram is not linked" banner while connected
      and not linked; gone after linking (also after linking on the website)
- [ ] Sign out, then link again: the site does not reuse the old site token
- [ ] Dark and light app themes: banner and site page readable

Human QA required for the portrait player panel:

- [ ] Portrait live stream: tap video -> panel under video (avatar, name,
      title, game, tags, Following, Notifications when followed, top board);
      it hides with the controls; touching it keeps the controls up
- [ ] Board switches gifts <-> Bits every 6 s and by swipe; one-board channels
      stay on that board; channels with boards off show none
- [ ] Following toggles (unfollow asks); bell toggles and survives reopen
- [ ] "Предназначено для определенной аудитории" shows only on labelled
      streams; tap expands Twitch's own label names in the app language
- [ ] Landscape, minimized, floating chat, VoD/clip: no panel; overlay title
      and channel name come back in landscape
- [ ] Rewards: sheet closes after a successful redemption; a refusal shows
      "Ответ Twitch: <code>"

Human QA required for the Viewer Hub (step 3 first pass):

- [ ] Settings -> Svaga+ -> "Центр зрителя" opens; signed out shows Connect
- [ ] Not linked to Telegram: red banner and empty Style/Subscriptions with
      "Привязать Telegram"; after linking the tabs fill without reopening
- [ ] Style: switch channels; colour picker, hex, palette; gradient stops,
      angle, radial; preset list; outline/glow; fonts render in their face
- [ ] Preview equals chat: after Save the nickname in a live chat on that
      channel looks the same (normal chat and floating chat over video)
- [ ] Locked parts are disabled with "с N-го месяца"; saved-but-locked parts
      show "В чате сейчас не видно"; colour-banned account cannot edit
- [ ] Save 429 shows the 20/hour message; Undo restores; Reset deletes
- [ ] Slots: tap empty saves current, tap filled applies, hold -> overwrite/delete
- [ ] Collection: wear and take off a badge; chat shows it
- [ ] Subscriptions: streak, tenure, renewal, tier progress, gifts
- [ ] Rotate, dark/light theme, phone and tablet widths, back navigation

Human QA required for the player debug panel (debug build):

- [ ] Live, VoD and clip: ⋮ -> "Отладка" opens the panel; values update;
      decoder, FPS, buffer, live offset look plausible; quality switch updates
- [ ] Frame outline and grid follow the picture with pinch zoom and Fill/Stretch
- [ ] Frame step on a paused VoD moves one frame each way
- [ ] Chat tab: transport and "подключён"; disconnect/reconnect chat changes it;
      ROOMSTATE shows the channel's modes
- [ ] Svaga+ tab: badges/profiles counts grow as chat runs; socket "подключён"
- [ ] Drag, collapse, close; minimize/restore and close/reopen the player with
      the panel open: no crash, no leftover overlay
- [ ] Release build: no "Отладка" item

Human QA required for step 0b (dev tools):

- [ ] Upgrade a debug build that is already signed in to Svaga+ on prod: still
      signed in afterwards (legacy storage keys kept)
- [ ] Dev menu: switch Prod → Staging → Prod; each keeps its own account; chat
      badges reload from the selected backend; the chip shows the backend
- [ ] "Corrupt token" then "Check token on server": account is dropped (422)
- [ ] Local preset with `adb reverse tcp:5170 tcp:5170` loads badges over HTTP
- [ ] Chucker lists Svaga+ requests with `Authorization` redacted
- [ ] Release build: no "Developer tools" entry, no chip, no Chucker notification
- [ ] Chip does not cover toolbar actions on phone, tablet and TV; hidden in PiP

Human QA required:

- [ ] Fresh install: Twitch sign-in -> Connect Svaga+ prompt -> connected in one tap
- [ ] Svaga+ sign-in with Twitch cookies expired; with consent screen; back press
- [ ] Telegram linking with Telegram installed and not installed; returning
      without finishing; unlink
- [ ] Expired/revoked viewer JWT -> reconnect prompt, no crash
- [ ] Style change saved in Hub appears in live chat on the same channel
- [ ] Preview matches chat rendering, including floating chat over video
- [ ] Collectible selection shows in chat; new collectible notice
- [ ] Compact phone, landscape, tablet/wide, TV D-pad
- [ ] Live stream, VoD, stream switching, minimize/restore unaffected

Human QA completed:

- [ ] (none yet)

## Progress log

- 2026-11-22: Created plan after surveying the app, the Svaga+ extension and
  server. Decided on the identical viewer flow (no pairing, no token exchange).
- 2026-11-22: Wrote a detailed variant-by-variant design review (tech, mockups,
  pros/cons, trade-offs), kept outside the repo as a private artifact:
  https://claude.ai/artifact/1aqnDH5697cj2HASjejPwh. Not yet approved by the
  maintainer. New findings: `SvagaAuthDialog` lets the site exchange the same
  one-time Twitch code the app intercepts (`shouldOverrideUrlLoading` returns
  `false`), so one exchange fails; `SvagaCssStyleParser` lacks
  `conic-gradient`, which the server accepts.
- 2026-11-23: Maintainer accepted the design review as the base. Telegram
  linking switched to the red banner + site WebView variant. Added section 13
  (testing and dev build) to the review and step 0b here. Open before
  implementation: own GitHub repo for SvagaTV, dev key in Secrets, staging
  Twitch redirect, and the AGENTS.md commit-author rule (still ThystTV's `tzii`).
- 2026-11-23: Solo developer and tester. Repo will be public (GitHub
  `olesha-entertainment/SvagaTV`, matching `UpdateUtils`). Public: source,
  release builds, optional dev pre-releases; all default to prod
  `https://svagaplus.com`. The staging URL never enters git or CI APKs: it
  lives only in `local.properties` (`svaga.stagingUrl`) and reaches
  `BuildConfig` in local builds; the dev-menu "Staging" preset is hidden when
  it is empty. Staging stays open (no nginx gate) for now. If it is ever
  locked: use a secret header/cookie/query gate, not `auth_basic` (it collides
  with `Authorization: Bearer`), return 403 not 401 (the app logs out on 401),
  and keep webhooks, `/api/health` and `/cdn/` open.
- 2026-11-23: Step 0b implemented on `feat/dev-tools`. Local toolchain set up
  (Temurin JDK 21, Android Studio with SDK at `D:\Programms\AndroidSDK`;
  `local.properties` previously pointed at a foreign Linux SDK path). Checks:
  `assembleDebug`, `assembleRelease`, `lintDebug` (0 errors) pass; all 22
  Svaga+ unit tests pass; full `testDebugUnitTest` ran 1471 tests with 2
  failures in `FeaturePortsMigrationTest` (`SQLITE_CANTOPEN` under Robolectric
  on Windows; DB migration code untouched here; not yet re-run on `main` to
  confirm it is pre-existing). Release APK scanned: no `DevToolsActivity`,
  Chucker or staging address. lintDebug also caught 5 NewApi errors in the
  baseline Svaga+ code (API 24 `ConcurrentHashMap.newKeySet`, API 26
  `Instant.parse` on minSdk 23); fixed with `Collections.newSetFromMap` and a
  `java.time`-free `SvagaIsoTime` parser. Human QA for 0b not done yet.
- 2026-11-23: Step 1 implemented on `feat/svaga-signin` (on top of
  `feat/dev-tools`). `SvagaAuthDialog` now loads only the Twitch authorize
  link from `beginSignIn()` (checked by `SvagaOAuth`: https `id.twitch.tv`,
  `response_type=code`, our `redirect_uri` and `state`), catches the
  `<backend>/viewer-connect` redirect in `shouldOverrideUrlLoading` and
  `onPageStarted`, verifies `state`, and exchanges the code once; the site and
  `localStorage` scraping are gone, with error text and Retry. A rejected
  stored token sets a per-backend "reconnect needed" flag. `SvagaConnectPrompt`
  (injected into `MainActivity`, called from `onResume` when no player is open,
  not on TV) shows "Reconnect" or, once per Twitch account, "Connect Svaga+".
  Paste token, backend URL and dev tools moved to an "Advanced" category.
  Checks: `assembleDebug`, `lintDebug` (0 errors), 30 Svaga+ unit tests pass
  (8 new in `SvagaOAuthTest`). `assembleRelease` not re-run for this step.
  Human QA not done. Telegram linking stays for step 2; until then a
  not-linked account gets a toast only.
- 2026-11-23: Work now goes to a local integration branch `dev` (from
  `feat/svaga-signin`); the feature branches stay as history. Step 2
  implemented on `dev`. After a sign-in without Telegram the sheet offers
  "Link Telegram" / "Later". Link mode loads the same server-built authorize
  link but does not catch the redirect, so the site exchanges the code and
  shows its Telegram step at once. The sheet supports `window.open` popups
  (Telegram Login stays inside, `t.me`/`tg:` links go to the Telegram app as
  `tg://resolve?domain=…&start=…`, falling back to https). It closes when the
  app's own `/viewer/me` reports Telegram linked: checked on the site's
  client-side route to `/viewer/settings`, on return from Telegram, every 5 s
  for 3 minutes after the bot opened (stays under the 200/h default limit),
  and with an "I have linked it" button. Settings -> Svaga+ shows a red
  "Telegram is not linked" banner and refreshes the account on resume. Sign
  out clears the backend origin's WebView localStorage (the site's own
  token). Checks: `assembleDebug`, `lintDebug` (0 errors), 35 Svaga+ unit
  tests (5 new in `SvagaTelegramLinksTest`). Human QA not done.

- 2026-11-25: First device install (Poco X6 Pro, Android 16, Wi-Fi adb).
  Maintainer feedback, done: sign-in sheet reworked into a branded "Вход в
  СВАГА+" panel ("Идёт авторизация, подожди пожалуйста") with a gradient
  fake-progress bar (`SvagaFakeProgress`: ease-in to 82% over 2.6 s, then a
  slow creep, quick run to 100% on success); the Twitch page stays hidden
  behind it unless it waits for the viewer. Chat room-mode labels rewritten
  ("Следящие 1д" was followers-only mode: now "Только фолловеры · от 1д").
  Dev menu entry renamed "Dev tools", no summary. Queued (maintainer):
  player debug panel (video stats and image-debug toggles; chat socket,
  ROOMSTATE, Twitch/Svaga+ badges and Svaga+ socket state), an avatar
  button at the top-left of the main toolbar (Twitch sign-in with a
  placeholder avatar when signed out, plus Svaga+), a "see myself on this
  channel" button, and a redesigned channel rewards menu.

- 2026-11-25: Player debug panel (debug builds only, "Отладка" in the
  player ⋮ menu). `PlayerDebugStats` attaches an AnalyticsListener to the
  service-side ExoPlayer where it is built (`PlaybackService` createLocal,
  `ExoPlayerService`), so decoder names, dropped frames, bandwidth, segment
  loads and errors are visible; `DevTools.isAvailable` keeps it off in
  release. Tabs: Video (playback state, live offset, buffer, codec, decoder
  hw/sw, stream vs render FPS, frame counters, audio, network, on-screen
  frame size/zoom/resize mode/pixel density, device), Chat (transport,
  read/write/PubSub link state via `ChatDebugTracker`, last ROOMSTATE with
  meanings, Twitch/7TV badge and emote counts), Svaga+ (backend, account,
  channel snapshot mode/rev/ETag, badges/fonts/viewer profiles, caches,
  socket.io state). Tools: frame outline with size/zoom label, thirds grid
  and centre cross (drawn inside the zoomed frame), frame step for VoD and
  clips, chat reconnect, copy full report. Draggable, collapsible, refreshed
  every 500 ms. Checks: `assembleDebug`, `lintDebug` (0 errors), new
  `PlayerDebugFormattingTest` (5) and Svaga+ tests pass. Not yet exercised on
  the phone (it was locked during the install).

- 2026-11-25: Step 3 first pass on `dev`: Viewer Hub as its own
  `SvagaHubActivity` (reachable from Settings -> Svaga+ -> "Центр зрителя";
  the avatar button will open it too), so neither navigation graph changes.
  Data: `SvagaViewerApi` (shares `SvagaPlusApi.httpClient`), pure
  `SvagaViewerParsers`, `SvagaViewerRepository` (parallel load of channels,
  presets, fonts, slots, collection, subscriptions, credits; 401/422 ->
  reconnect; local update after PUT because the server does not echo
  colours). Tabs: Style (per-channel editor: none/colour/gradient/preset,
  HSV picker + hex + palette, 2-4 stop linear/radial gradient, presets
  rendered with their CSS, outline/glow, fonts rendered in their typeface,
  10 colour slots, explicit Save/Undo/Reset; previews in chat and over
  video via `SvagaStyleCss` -> `SvagaCssStyleParser` -> `NamePaintSpan`, the
  chat path; unlocks, colour ban and streamer-disabled gates with the
  website's wording), Collection (wear / take off, rarity), Subscriptions
  (streak, tenure, renewal, tier progress, scheduled gifts). Social rating
  tab (3d), conic-gradient in the chat parser and a disk cache are still to
  do. Checks: `assembleDebug`, `lintDebug` (0 errors), new
  `SvagaViewerHubTest` (7). Not yet used on the phone (it was locked).

- 2026-11-25: Maintainer feedback on the phone. Fixed: the Style tab now
  always shows which channel is being styled (channel card, "В чате <ch>",
  per-channel save state); adding a gradient colour no longer moves the
  others (new stop goes into the widest gap); Svaga+ drop-shadows are
  converted from CSS px to device px and from CSS blur to Skia radius, so
  glow and outline match the website and extension (7TV paints untouched).
  Lag: the debug build runs from the APK with JIT (debuggable) next to
  LeakCanary on a phone with nearly full RAM; failed font downloads were also
  retried on every chat line (now 10-minute back-off), and the hub kept all
  tabs alive (now only the visible one). Added a local `dev` build type
  (release-like, dev tools, no LeakCanary) for realistic speed. Added the
  account avatar button on the main screens (Twitch avatar or silhouette)
  opening an account sheet (Twitch sign-in/out, Svaga+ connect, Viewer Hub,
  Telegram, settings).

- 2026-11-26: Channel Points and chat events from phone testing. Rewards:
  Twitch's ChannelPointsContext lists rewards the streamer switched off
  (`isEnabled:false`, e.g. all 7 on one big channel), which the sheet showed
  as "unavailable"; they are now hidden like on Twitch, and the rest say why
  (paused, sold out, cooling down). The broadcaster spends nothing
  (`canRedeemRewardsForFree`), so balance shows ∞ instead of 0. Chat:
  redemptions read "Получает награду: **Title** (points-icon 199)" with an
  accent bar in the reward's colour; id-only redemptions (IRC/EventSub
  without PubSub) are labelled from the channel's reward list loaded once
  per chat (anonymous request works). 7TV emote-set changes post "7TV · X
  добавил(а) смайлик [emote] (name)" lines (added/removed/renamed, max 5 per
  update). Avatar badge approved as size S with the cut-out ring.

- 2026-11-26: Maintainer feedback batch (not built yet, built together later):
  rewards sheet closes itself after a successful redemption; refusals show
  Twitch's own code ("Ответ Twitch: …") to diagnose "Twitch rejected"; no
  badges next to the streamer name in the player. Portrait player redesign
  agreed from the official Twitch app screenshots: by default video + pinned
  message + chat only; tapping the video shows Twitch-like controls over it
  (collapse, content-classification label "Предназначено для …", share,
  clip, sleep timer, settings; live dot + uptime + viewers; refresh, info)
  and a streamer panel under it (avatar, name, title, game, tags, Follow,
  Notifications if Twitch allows it, top gifters/Bits leaderboard switching
  by itself or by swipe). Paid buttons (Subscribe, Gift, Bits) are left out.
  The chat bar keeps the points block and rounded message box.
  Content-classification label (maintainer screenshots of twitch.tv): a
  dropdown over the video, collapsed "Предназначено для определенной
  аудитории ⌄"; expanded adds "Может содержать: <labels>" and "Управляйте
  предпочтениями по материалам в настройках" (link to Twitch's content
  preferences). Labels change and are added by Twitch, so they always come
  from the API: `Stream.contentClassificationLabels { id localizedName }`
  with an `Accept-Language` header so names arrive in the app language;
  shown only when the stream has labels. Style rule: rectangles with 3-6px
  corners, no pills, everywhere in the new UI.
- 2026-11-27: Portrait live controls follow Twitch (counts bottom start,
  actions bottom end, clip on top; `PlayerLiveRewindControls`). Pause shows on
  livestreams by default (`player_pause` now defaults on). Account sheet: the
  Twitch avatar/name opens the viewer's own channel. Server image presets
  (`background: url(...avif) ... text`, 7TV-paint style) were dropped by the
  CSS parser, together with their glow and outline; they now parse to an
  image paint drawn by `SvagaImageNameSpan` (image clipped to the glyphs over
  the drop-shadows, no background masking) in chat, the hub editor and
  previews, plus an `AvifDecoder` for Coil on Android 12+. Not verified on a
  device yet: whether animated AVIF animates there or shows its first frame.
  Repeating gradients with px stops (striped presets) still spread evenly.

## Decisions

- Decision: use the same viewer OAuth flow as the extension, with only the
  Twitch authorize page in the app WebView and redirect `<backend>/viewer-connect`.
  Reason: maintainer wants identical viewer auth; no server auth change; the
  redirect is already allow-listed; shared Twitch cookies make it near one-tap.
  Alternatives considered: Twitch-token exchange via `oauth2/validate`
  (rejected: new trust surface), viewer pairing like the timer (rejected: not
  needed), Custom Tab + App Link redirect (possible later; needs
  `assetlinks.json` on the backend domain).
- Decision: Telegram linking goes through the bot deep link, not Telegram Login
  OIDC in a WebView.
  Reason: native Telegram app handoff, no third-party login page in WebView.
- Decision: community presets, suggestions and polls are deferred.
  Reason: lower value; the site keeps them; revisit natively after the Hub.

## Final PR summary draft

Summary:
Tests:
Human QA:
Risks:
