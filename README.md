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

## Features

- **Full Pumperly site**: route planning, real-time fuel prices, EV charging, stations along the route
- **Home-screen widget**: the cheapest stations near you for your fuel, 2x2 (one station) or 4x2 (three). It refreshes hourly and when you open the app, and never asks for background location: it uses the position the app saved the last time it was open
- **Cheapest nearby**: touch and hold the app icon for a screen with the same three stations
- **Offline**: with no connection the app shows up to three stations from the last lookup, with a button to open each in your map app
- **Widget fuel**: picked on first launch, changed from the widget header or the app icon shortcut
- **Spanish and English**, following the system or the per-app language setting
- **Deep links**: `pumperly.com` links open in the app
- **Dark mode** and pull to refresh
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

## Support this project

**Disclosure.** The hosting links below are affiliate or referral links: if you sign up through them, the maintainer earns a commission at no extra cost to you.

- 20% off your first plan at [Hostinger VPS](https://www.hostinger.com/vps-hosting?REFERRALCODE=ZETQINFOOMAB) (code `ZETQINFOOMAB`): a Linux VPS, ready for Docker, to self-host your own [Pumperly](https://github.com/GeiserX/Pumperly) instance.
- $20 of starter credit at [Railway](https://railway.com?referralCode=QfZlHJ): running a Pumperly instance as a managed service, no server to look after.

Every GeiserX discount and way to help is on [geiserx.github.io/referrals](https://geiserx.github.io/referrals/).

[CashPilot](https://github.com/GeiserX/CashPilot) is a self-hosted dashboard that runs passive-income apps on hardware you already have. What it earns depends on your country, ISP and hardware. Its sign-up links are referral links that also support these projects.

A star on GitHub helps other people find the project. You can also back the work on [GitHub Sponsors](https://github.com/sponsors/geiserx), [Patreon](https://www.patreon.com/geiser) or [Buy Me a Coffee](https://www.buymeacoffee.com/geiser).

## License

[GPL-3.0-or-later](LICENSE). Made by [Sergio Fernandez](https://github.com/GeiserX).
