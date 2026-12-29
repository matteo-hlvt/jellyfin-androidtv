# Crackflix TV

This branch builds an independent Android TV client on top of
[Jellyfin Android TV v0.20.3](https://github.com/jellyfin/jellyfin-androidtv/releases/tag/v0.20.3)
(`e5581a4647b6799eba86c294312b0de831eb0e01`). Upstream history, licensing
and notices are retained. The UI, artwork, sign-in flow and playback are
still Jellyfin's. The project icon in `assets/` is a placeholder.

## Build and test

Switch to `crackflix` in the fork before building. Use JDK 21, the checked-in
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
| Release | Crackflix TV | `app.crackflix.tv` |
| Debug | Crackflix TV Debug | `app.crackflix.tv.debug` |

Both variants can coexist with the official client. Android class names
keep the upstream namespace. Check the merged manifests and search
resources with `./gradlew :app:processDebugResources :app:processReleaseResources`.
The search provider and suggestion authority must both use the variant's
application ID followed by `.content`.

## Where to make changes

- `:app` connects the fork modules to Jellyfin navigation and session state.
  Keep upstream account management and playback here and in the original modules.
- `:crackflix:ui` is an Android library for future Compose TV screens and resources.
- `:crackflix:seerr` is a Kotlin/JVM library for future Seerr integration.
  Keep it independent of Android UI and scope requests to the active user.

The two libraries have no feature implementations or tests yet.

## Update from upstream

Keep `origin` pointed at your fork. In a fresh clone, add the official remote once with
`git remote add upstream https://github.com/jellyfin/jellyfin-androidtv.git`.

Start with a clean checkout. Choose a stable tag from the official releases
and replace `vX.Y.Z` below. Merge on a temporary branch to preserve history.

```sh
git switch crackflix
git pull --ff-only origin crackflix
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
git switch crackflix
git merge --ff-only "update/$tag"
git push --no-follow-tags origin crackflix
```
