# Changelog

## 1.0.0 — signing page-navigation fix, 2026-12-24 (same version, rebuilt APK)
- Fix: signing/annotate mode trapped the user on page 1 — the page view consumes all touches in Sign/Draw modes, so swipe paging never reached the pager and there were no page buttons. Added Prev/Next buttons and tap-the-page-indicator go-to-page, usable in every tool mode; the active tool (e.g. Sign) now carries to whichever page you jump to, so any page can be signed.

## 1.0.0 — 2026-12-15
- Initial public source release: on-device PDF viewer/editor, merge/split/extract/rotate/delete pages, compression (1.5 MB scan → ~144 KB), annotate/highlight/redact/text, sign on zoomed page, offline OCR (RU/EN), PDF→JPG, images→PDF, password PDFs, search, RU/EN UI, no internet permission, no ads/telemetry, no Google Play Services requirement.
