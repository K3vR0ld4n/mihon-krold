<div align="center">

<a href="https://github.com/K3vR0ld4n/mihon-krold">
    <img src="./.github/assets/logo.png" alt="Mihon Krold logo" title="Mihon Krold logo" width="80"/>
</a>

# Mihon Krold

### Personal fork of [Mihon](https://github.com/mihonapp/mihon) with an on-demand Manga Artwork & Covers Gallery
Read manga, webtoons, and comics on Android — plus explore official volume covers, illustrations, and extra artwork straight from each manga's page.

[![CI](https://img.shields.io/github/actions/workflow/status/K3vR0ld4n/mihon-krold/build.yml?branch=main&label=CI&labelColor=27303D)](https://github.com/K3vR0ld4n/mihon-krold/actions/workflows/build.yml)
[![Latest Release](https://img.shields.io/github/v/release/K3vR0ld4n/mihon-krold?include_prereleases&label=Release&labelColor=06599d&color=043b69)](https://github.com/K3vR0ld4n/mihon-krold/releases)
[![Downloads](https://img.shields.io/github/downloads/K3vR0ld4n/mihon-krold/total?label=Downloads&labelColor=27303D&color=0D1117&logo=github&logoColor=FFFFFF)](https://github.com/K3vR0ld4n/mihon-krold/releases)
[![License: Apache-2.0](https://img.shields.io/github/license/K3vR0ld4n/mihon-krold?labelColor=27303D&color=0877d2)](/LICENSE)

</div>

---

## Download & Install

Get the latest signed APK from the **[Releases page](https://github.com/K3vR0ld4n/mihon-krold/releases)**:

- **`mihon-krold-arm64-v8a-*.apk`** *(recommended, ~35 MB)* — for most modern Android phones.
- **`mihon-krold-*-foss.apk`** *(universal, ~99 MB)* — works on any Android architecture (also used by the built-in app updater).

> **Notes:**
> - Requires **Android 8.0+**.
> - Uses its own package ID (`app.mihon.krold`), so it installs **side-by-side** with official Mihon without conflicts.
> - **100% compatible with official Mihon `.tachibk` backups** — zero database or backup format changes.
> - Built as **FOSS** (no analytics / Firebase telemetry) with built-in update checks pointing to this fork.

---

## What's New in Mihon Krold

Everything from [official Mihon](https://github.com/mihonapp/mihon), plus:

### Integrated On-Demand **Gallery** (`Galería`)
Accessible from a dedicated **Gallery** button right on each manga's info page (loads nothing until you open it):

- **6 configurable sources in tabs:**
  - **Covers (MangaDex)** — volume covers with language filtering (`Original JP`, `All`, `EN`, `ES`).
  - **Danbooru** — official art, covers, magazine scans, or fanart, with smart romaji/alias tag matching.
  - **Yande.re** — high-resolution official scans and illustrations with orientation & `≥ 1500 px` filters.
  - **Pixiv** — automatic Japanese/romaji title search with full original resolution on view/download.
  - **Zerochan** — verified official artwork with on-demand full-resolution viewer & downloads.
  - **Pinterest** — SFW web search for official art, covers, and promotional visuals without login (ads/videos filtered out).
  - Quick web shortcuts to **Google Images**, **Pinterest**, and **Comic Natalie** (for Japanese tokuten / release bonuses).
- **Zero tracker requirement:** resolves alternative titles (romaji, English, Japanese, and author) automatically and caches resolved identities locally for 7 days.
- **Per-source Filters & SFW by default:** compact quick-filter bar + full per-source filter sheet (starts in `SFW` by default, customizable in Gallery Settings), auto-hiding smoothly when scrolling down.
- **Fullscreen Swipe Viewer:** smooth left/right swiping with pinch/double-tap zoom, two-layer zero-flicker HD loading, full-resolution save, share, and **Set as manga cover** (with confirmation dialog).
- **Batch Multi-Select:** long-press any image in the grid to select multiple images and **download** or **share** them together in high quality.
- **Manual Search & Overrides:** clickable chips with alternative titles & author, MangaDex catalog lookup, and smart booru tag/alias autocomplete saved per manga.
- **Customizable Gallery Settings (global):** show/hide any source tab, toggle readable rating badges (`SFW` / `Ecchi` / `NSFW` / `18+`), set default content rating, and optionally add a Danbooru API key (up to 6 server tags) or Pixiv `PHPSESSID` (for R-18).

### Fork Maintenance
- Minimal, isolated diff (`app/src/main/java/mihon/krold/extras/`) to keep upstream merges clean.
- Automated GitHub Actions workflow checking for new official `mihonapp/mihon` releases, running full tests/formatting checks, and building signed FOSS APKs.

---

## Core Mihon Features

* Local reading of content.
* Configurable reader with multiple viewers, reading directions, and settings.
* Tracker support: [MangaBaka](https://mangabaka.org), [MyAnimeList](https://myanimelist.net/), [AniList](https://anilist.co/), [Kitsu](https://kitsu.app/), [MangaUpdates](https://mangaupdates.com), [Shikimori](https://shikimori.one), [Bangumi](https://bgm.tv/), and [Hikka](https://hikka.io/).
* Categories to organize your library, light/dark themes, scheduled updates, and local/cloud `.tachibk` backups.

---

## Credits

This project is a personal fork built on top of **[Mihon](https://github.com/mihonapp/mihon)** (and originally Tachiyomi). Full credit for the core reader goes to the Mihon Open Source Project and all its contributors.

## Disclaimer

This application is an independent fork and has no affiliation with any external image or content providers. It hosts zero content.

## License

<pre>
Copyright © 2015 Javier Tomás
Copyright © 2024 Mihon Open Source Project

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
</pre>
