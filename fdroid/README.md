# F-Droid repo

The Curodav apps as an F-Droid repo, so Droid-ify, F-Droid or Neo Store install and update them. GitHub Pages serves it from the `gh-pages` branch of this repository: https://istorie-petru.github.io/curodav-sdk/ (the page has an "Add to Droid-ify" button, the address and the fingerprint).

- `metadata/<package>.yml` holds each app's name, summary, description and links; `metadata/<package>/en-US/icon.png` its 512 px icon (cut from `brand/out/app-icons.svg`).
- `repo-icon.png` is the repo's own icon, `index.html` the landing page (`@REPO_URL@`, `@FINGERPRINT@` and `@HOST_PATH@` are filled in).
- `tools/fdroid.sh key` makes the repo key once in `~/.curodav-signing/` (`fdroid-repo.jks` and `fdroid-repo.properties`, never in git; back them up, a new key means re-adding the repo on every phone). It signs only the index; the APKs keep their own key.
- `tools/fdroid.sh build` puts the APKs of the two newest published releases (tags `v*`, from `apk/<version>-<date>/`) into `build/fdroid/pages` and runs `fdroid update` (fdroidserver is installed once in `~/.cache/curodav-fdroid/venv`; apksigner comes from the SDK's build-tools).
- `tools/fdroid.sh publish` builds and force-pushes `gh-pages` as a single commit, so APKs never pile up in history. `tools/release.sh publish --yes` runs it after the GitHub release. Never delete `gh-pages`.
