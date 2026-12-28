# Home stack

The home stack's web apps as phone apps: the dashboard, Calendar, Library, Situation and Tapes each get their own
icon, open full screen in their own colours, and have their own card in Recents. Each is the stack's
own page in a web view, so a change to an app reaches the phone with its next deploy.

- **Where it connects:** the stack's Tailscale address (settings can change it). Sign in once.
- **No autofill bar:** Android's card, address and password suggestions are off for the stack's pages.
- **Read aloud:** Library reads books with the phone's own voices, and carries on with the screen off.
- **When the stack doesn't answer:** a screen says so, and the page is tried again every 30 seconds.
- **Links between apps** open the other app, as you left it.
- **Notifications:** what the stack's apps send (Situation's breaking news) is collected from the dashboard every
  quarter of an hour and whenever an app opens, and shown under the app it opens. Android asks to allow them once.
- **Settings** (long-press any icon): the address, which icons are on the home screen, and updates,
  which come from the dashboard like Capture's.

## Build and release

CI builds every push and pull request, draws the screens (`./gradlew recordRoborazziDebug`, kept
with each run) and, on `main`, releases an APK tagged `v<commit count>`. The Pi signs it before the
dashboard offers it, so there is no signing key here. Install from the dashboard: a copy from GitHub
has a throwaway key and has to be uninstalled before a phone takes the signed one.
