# Home stack

The home stack's web apps as phone apps: Library, Tapes, Calendar and Situation each get their own
icon, open full screen in their own colours, and have their own card in Recents. Each is the stack's
own page in a web view, so a change to an app reaches the phone with its next deploy.

- **Where it connects:** the stack's Tailscale address (settings can change it). Sign in once.
- **No autofill bar:** Android's card, address and password suggestions are off for the stack's pages.
- **When the stack doesn't answer:** a screen says so, and the page is tried again every 30 seconds.
- **Settings** (long-press any icon): the address, which icons are on the home screen, the dashboard
  (deploys, status, power), and updates, which come from the dashboard like Capture's.

## Build and release

CI builds every push and pull request, draws the screens (`./gradlew recordRoborazziDebug`, kept
with each run) and, on `main`, releases a signed APK tagged `v<commit count>`. Releases need the
signing key in the repo's secrets, the same key as Capture's:

```sh
base64 -i ~/.android-signing/doc-scanner-release.p12 | gh secret set SIGNING_KEYSTORE -R ego-alt/home-stack-app
gh secret set SIGNING_PASSWORD -R ego-alt/home-stack-app < ~/.android-signing/doc-scanner-release.password
```
