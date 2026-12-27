<p align="center">
  <img src="docs/images/banner.svg" alt="Pumperly for Android" width="900"/>
</p>

<h1 align="center">Pumperly for Android</h1>

<p align="center">
  <a href="https://github.com/GeiserX/Pumperly-android/releases"><img src="https://img.shields.io/github/v/release/GeiserX/Pumperly-android?style=flat-square" alt="Release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/GeiserX/Pumperly-android?style=flat-square" alt="License"></a>
</p>

The Android app for [Pumperly](https://github.com/GeiserX/Pumperly), the open-source fuel and EV route planner. It shows [pumperly.com](https://pumperly.com) in a WebView and adds native parts that work without the site: a home-screen widget with the cheapest stations nearby, a "Cheapest nearby" screen, the last known prices when you are offline, and a fuel setting.

<p align="center">
  <img src="docs/images/screenshots/01-web-shell-route.jpg" alt="Route from Madrid to Valencia with stations coloured by price" width="160"/>
  <img src="docs/images/screenshots/02-widget-home.jpg" alt="Cheapest nearby widget on the home screen" width="160"/>
  <img src="docs/images/screenshots/03-offline-cached-list.jpg" alt="Offline screen with the last known stations" width="160"/>
  <img src="docs/images/screenshots/04-fuel-picker-first-run.jpg" alt="Widget fuel picker on first launch" width="160"/>
  <img src="docs/images/screenshots/05-cheapest-nearby.jpg" alt="Cheapest nearby screen" width="160"/>
</p>

## Android testers wanted

**We need your help.** If you find Pumperly useful, please join the Google Play test. Google only lets us publish the app after 12 people have been in the test for 14 days in a row.

1. Join the [testers group](https://groups.google.com/g/geiserx-android-testers) with the Google account you use in the Play Store.
2. Open the [test page](https://play.google.com/apps/testing/com.pumperly.app) with the same account and tap **Become a tester**.
3. Tap **download it on Google Play**, install the app, and keep it installed until the test ends.

More details and help: [issue #94](https://github.com/GeiserX/Pumperly-android/issues/94).

## Features

- **Full Pumperly site**: route planning, real-time fuel prices, EV charging, stations along the route
- **Home-screen widget**: the cheapest stations near you for your fuel, 2x2 (one station) or 4x2 (three). It refreshes hourly and when you open the app, and never asks for background location: it uses the position the app saved the last time it was open
- **Cheapest nearby**: touch and hold the app icon for a screen with the same three stations
- **Offline**: with no connection the app shows up to three stations from the last lookup, with a button to open each in your map app
- **Widget fuel**: picked on first launch, changed from the widget header or the app icon shortcut
- **Spanish and English**, following the system or the per-app language setting
- **Deep links**: `pumperly.com` links open in the app
- **Dark mode**, following the system
- **Pull to refresh** from the top bar; moving or zooming the map never reloads the page
- **Small**: the release APK is about 2 MB, with no Google Play services and no tracking

## Quick start

Download `app-release.apk` from the [latest release](https://github.com/GeiserX/Pumperly-android/releases/latest), open it on the phone and allow installs from that source. Needs Android 8.0 (API 26) or later.

The app is not on Google Play yet. To build it yourself, see [Development](docs/development.md).

## Documentation

- [How it works](docs/how-it-works.md): the WebView shell and what stays native
- [Development](docs/development.md): debug build, signed release build, version properties
- [Privacy policy](PRIVACY.md): what the app sends, stores and asks for

## Related projects

| Project | Description |
|---------|-------------|
| [Pumperly](https://github.com/GeiserX/Pumperly) | Main web app — fuel & EV route planner |
| [pumperly-mcp](https://github.com/GeiserX/pumperly-mcp) | MCP Server for AI assistants |
| [pumperly-ha](https://github.com/GeiserX/pumperly-ha) | Home Assistant integration |
| [n8n-nodes-pumperly](https://github.com/GeiserX/n8n-nodes-pumperly) (archived) | n8n community node |

## Useful tools & discounts

If you want to run your own Pumperly web instance (the app itself always uses pumperly.com), these pair well with it:

- **[Hostinger VPS](https://www.hostinger.com/vps-hosting?REFERRALCODE=ZETQINFOOMAB)** — a Linux VPS to self-host the Pumperly web app; **up to 20% off** your first 12+ month plan (code `ZETQINFOOMAB`).
- **[Railway](https://railway.com?referralCode=QfZlHJ)** — run the Pumperly web app with no server to look after; **$20 credit** when you upgrade to a paid plan.
- **[CashPilot](https://github.com/GeiserX/CashPilot)** — another project by the same author: a self-hosted dashboard that puts idle homelab hardware to work.
- More tools and discounts across GeiserX projects: **[geiserx.github.io/referrals](https://geiserx.github.io/referrals/)**.

<sub>Some links above may be affiliate links — if you use them, the author may earn a small commission at no extra cost to you, which helps keep this project maintained. Direct support: [GitHub Sponsors](https://github.com/sponsors/geiserx) · [Buy Me a Coffee](https://www.buymeacoffee.com/geiser).</sub>

## License

[GPL-3.0-or-later](LICENSE). Made by [Sergio Fernandez](https://github.com/GeiserX).
