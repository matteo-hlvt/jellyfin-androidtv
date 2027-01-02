# Crackflix TV

This branch builds an independent Android TV client on top of
[Jellyfin Android TV v0.20.3](https://github.com/jellyfin/jellyfin-androidtv/releases/tag/v0.20.3)
(`e5581a4647b6799eba86c294312b0de831eb0e01`). Upstream history, licensing
and notices are retained.

The pages, artwork, sign-in screens and player controls are Crackflix's own.
Accounts, playback, preferences, Live TV, music, photos and books are still
the original client's. Requests for titles the library does not have go to
[Seerr](https://github.com/seerr-team/seerr), always in the name of the
profile that is signed in.

- [How the app differs from the drawings](DESIGN.md)
- [Requests: what they need and what is still open](REQUESTS.md)

## Build and test

Switch to `main` in the fork before building. Use JDK 21, the checked-in
Gradle wrapper, Android SDK Platform 37.0 and Build Tools 36.0.0.
Set `ANDROID_HOME` to the SDK directory or set `sdk.dir` in the ignored
`local.properties`. With current Android command-line tools, run

```sh
sdkmanager "platforms;android-37.0" "build-tools;36.0.0"
./gradlew :app:assembleDebug testDebugUnitTest :crackflix:seerr:test
```

The default output is `app/build/outputs/apk/debug/crackflix-tv-v0.0.0-dev.1-debug.apk`.
The upstream version helper defaults to `0.0.0-dev.1`. Set `-Pjellyfin.version=0.20.3`
to build with the base release version. Keep signing keys, deployment
addresses and credentials outside the repository.

| Variant | Launcher label | Application ID |
| --- | --- | --- |
| Release | CRACKFLIX | `app.crackflix.tv` |
| Debug | CRACKFLIX | `app.crackflix.tv.debug` |

The debug variant is the one in daily use, so it is not debuggable in this
fork. Android starts a debuggable app about two seconds later, because it
unpacks all of its code every time, and never compiles it. Add
`-Pcrackflix.debuggable=true` to attach a debugger or to use `run-as`.

Both variants have the same name and can coexist with the official client. Android class names
keep the upstream namespace. Check the merged manifests and search
resources with `./gradlew :app:processDebugResources :app:processReleaseResources`.
The search provider and suggestion authority must both use the variant's
application ID followed by `.content`.

### Values of your installation

All of them are optional and end up in the APK, so treat a configured APK as
private too. Put them in `~/.gradle/gradle.properties`, pass them with `-P`,
or set environment variables (`CRACKFLIX_SERVER_URL` for the first one).

| Property | Meaning | Without it |
| --- | --- | --- |
| `crackflix.server.url` | Address of the Jellyfin server | The app asks for a server first |
| `crackflix.signin.url` | HTTPS page the QR code opens. `{code}` in it becomes the code of the TV | Only the numeric code is shown |
| `crackflix.update.url` | HTTPS address of the newest APK. The app expects its description at the same address with `.json` behind it | Updates are installed by hand |
| `crackflix.seerr.url` | HTTPS address of Seerr, without a path | No requests |
| `crackflix.seerr.server.id` | Id of the Jellyfin server Seerr is connected to: `Id` in the answer of `/System/Info/Public` | No requests |
| `crackflix.byline` | Short line under the logo on the sign-in screens and on the launcher banner | Nothing |
| `crackflix.seerr.demo` | `true` replaces Seerr by invented titles. Debug builds only; nothing is requested anywhere | Real server |

To look at the request pages without a server:

```sh
./gradlew :app:assembleDebug -Pcrackflix.seerr.demo=true
```

### App updates

With `crackflix.update.url` configured, the app checks when it opens and schedules
a network-connected check every six hours through WorkManager. Android can delay
background work. The app can download and verify the APK in the background when
automatic downloads are enabled. Installation always waits for the user.

The update dialog appears while browsing, after the intro and any open dialog.
“Later” or Back silences that version for six hours. “View update” opens
**Settings → Updates & About** for release notes and manual controls.

### Tests

`testDebugUnitTest :crackflix:seerr:test` runs everything on the JVM, without
a device or a server:

- `:crackflix:ui` draws every page at 1920 × 1080 and drives it with the keys
  of a remote. Pictures are saved in `crackflix/ui/build/screenshots`; the
  names start with the number of the drawing.
- `:crackflix:seerr` tests the client against a made-up Seerr that also plays
  the sign-in gate in front of it.
- `:app` tests the view models, and starts the whole app against a made-up
  Jellyfin server (`app/src/test/kotlin/app/crackflix/tv/app`). Pictures are
  saved in `app/build/screenshots`.

Filter while you work: `./gradlew :app:testDebugUnitTest --tests 'app.crackflix.tv.browse.*'`.

### The intro

The branded video is optional and stays outside Git. A fresh checkout skips
the video. To include it, place the MP4 at the path below before building.

`app/src/main/res/raw/crackflix_intro.mp4` plays when the app opens and before a movie or an
episode ([when exactly](DESIGN.md#intro)). It is version 7 with a quarter of a second of black
and silence in front, and was not encoded again for that. A new version needs 0.4 seconds of
both at its start, because the app uncovers the video and turns its sound on only when the
television really shows it. If more than that has passed by then, the video starts again
(`BlackTime` in `IntroVideo.kt`). The last 0.3 seconds have to be a still picture without sound,
because it already fades away then (`StillTime`). It also has to be shorter than `PlayTime` in
`Intro.kt`.

## Where to make changes

- `:crackflix:ui` holds the design system, the pages, artwork and focus
  behaviour. Pages are stateless: they get a state and report what the user
  does. Sizes are written as in the drawings (`196.px`, `16.textPx`).
- `:crackflix:seerr` is the Seerr client, a Kotlin/JVM library that knows
  nothing of Android or Jellyfin's SDK.
- `:app` connects both to Jellyfin, in `app/src/main/java/app/crackflix/tv`: one
  folder per area with its view model, mapping and route. Navigation, storage
  and everything that needs the Jellyfin session stays here.

Keep changes to the original client small. These files differ today; look at
them first when a merge conflicts:

| File in `app/src/main/java/org/jellyfin/androidtv` | Why |
| --- | --- |
| `di/KoinInitializer.kt` | Loads `crackflixModule` |
| `LogInitializer.kt` | Removes codes, tokens and other secrets from the log |
| `SessionInitializer.kt` | Tells when the app has tried to restore the last session |
| `di/AuthModule.kt` | One sign-in at a time |
| `auth/repository/SessionRepository.kt` | Switching and restoring a session never overlap |
| `di/AppModule.kt` | A device id apart from the official client's before Android 8 |
| `telemetry/TelemetryService.kt` | Crash reports leave out the private values of this installation |
| `integration/LeanbackChannelWorker.kt` | The rows on the home screen can be cleared on signing out |
| `ui/settings/screen/authentication/SettingsAuthenticationScreen.kt`, `ui/settings/screen/authentication/SettingsAuthenticationServerScreen.kt` | Addresses are shown without a user name and password |
| `ui/navigation/Destinations.kt` | Home, search, details and the video player open Crackflix pages, the player with or without the intro |
| `ui/startup/StartupActivity.kt` | Crackflix sign-in screens, and the intro in front of them |
| `ui/browsing/MainActivity.kt` | Opens with the intro while the session is being restored |
| `ui/startup/UserLoginViewModel.kt`, `ui/startup/fragment/UserLoginQuickConnectFragment.kt`, `auth/model/QuickConnectState.kt` | A Quick Connect code is renewed when it expires, and stopping really stops it |
| `ui/playback/PlaybackController.java`, `ui/playback/PlaybackControllerHelper.kt` | A failure to open a stream is reported instead of only logged, late answers for another item are ignored, skipped credits do not stop the clock of the next episode, the audio track stays when the stream is opened again, and a title starts after the intro |
| `ui/playback/VideoManager.java` | A title that loads behind the intro waits for its decoder |
| `util/apiclient/ReportingHelper.kt` | A title that was left during the intro does not count as played, so its position stays |
| `ui/playback/CustomPlaybackOverlayFragment.java` | The end screen stays open after a short interruption |
| `ui/playback/ControllerPlayback.kt` (added) | Lets the new player controls use the original playback controller |
| `integration/dream/DreamViewModel.kt`, `integration/dream/model/DreamContent.kt`, `integration/dream/composable/DreamView.kt`, `integration/dream/composable/DreamHeader.kt`, `integration/dream/composable/DreamContentLibraryShowcase.kt` | The logo in the screensaver bounces around, and the clock has the date |
| `util/profile/deviceProfileReport.kt` | Names this app and its repository in the report |

Also changed:

- Build: `app/build.gradle.kts`, `gradle/libs.versions.toml` and `settings.gradle.kts`.
- The launcher banner and the icon for Android 7 and older. `buildSrc/src/main/kotlin/LauncherArtworkTask.kt`
  draws them during the build, because the banner carries the byline. To look at them, run
  `./gradlew :app:launcherArtwork` and open `app/build/generated/res/launcherArtwork`. An `app_banner.png`
  or `app_icon.png` that upstream changes stays deleted when you merge.
- Resources in `app/src/main/res`: the icon and the logo, the app's names in
  `values/strings.xml`, the colour of the start screen in `values/theme_jellyfin.xml`, the
  names of the preference files in `xml/backup_content.xml` and `xml/backup_rules.xml`, and
  the intro in `raw/crackflix_intro.mp4`.
- The main `README.md` and `assets/icon.svg`.

## Update from upstream

Keep `origin` pointed at your fork. In a fresh clone, add the official remote once with
`git remote add upstream https://github.com/jellyfin/jellyfin-androidtv.git`.

Start with a clean checkout. Choose a stable tag from the official releases
and replace `vX.Y.Z` below. Merge on a temporary branch to preserve history.

```sh
git switch main
git pull --ff-only origin main
tag=vX.Y.Z
git fetch --no-tags upstream "refs/tags/$tag:refs/tags/$tag"
git switch -c "update/$tag"
git merge --no-ff "$tag"
```

Resolve conflicts and finish the merge or use `git merge --abort` to cancel
a conflicted merge. Update the base tag, commit and SDK requirements in this
guide. Rebuild, run the tests above and check both variants' identities.
On a test TV, verify launch alongside Jellyfin, search, sign-in and playback.
After review, commit any follow-up edits and advance only the fork branch.

```sh
git switch main
git merge --ff-only "update/$tag"
git push --no-follow-tags origin main
```
