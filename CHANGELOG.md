# Changelog

## [Unreleased]

## [1.7.1] - 2026-12-30

- fix(plugins): resolve PrestaShop 8/9 canConfigure tab names and unblock Python/Java/LearnPress autorelease
- fix(plugins,sdks): harden webhook env parity, retry storms, SSRF, redirects & release scripts (Waves 3-10)

## [1.7.0] - 2026-12-27

- fix(merchant-api,sdks): close estimate platform-address oracle, add 429 no-store, fix SDK release gates and stale MCP counts
- feat(merchant-api): add discovery, rates, payout estimate/controls, project payment window, SDK/MCP/docs/Elsa parity

## [1.6.3] - 2026-12-08

- test(java-sdk): use flat InvoiceListItem JSON fields in A->B->A cursor cycle test (BUG-1215)
- fix(wave4b1): connect poll recovery, SDK redirect/HTTPS/cursor-cycle guards, release provenance & ops docs (BUG-1180, BUG-1215, BUG-1216, BUG-1226)

## [1.6.2] - 2026-11-28

- fix(java-sdk): reject products[].quantity below 1
- docs(plugins): add 6-language READMEs (EN/zh-CN/ru/es/de/tr) and YouTube walkthrough previews across all 25 Paymos-labs repos

### Fixed
- `invoices().create()` refuses `products[].quantity` below 1 with `IllegalArgumentException` before the request, instead of sending a quantity the server rejects with 400. `Invoice.InvoiceProduct` and the reading of invoices are unchanged.

## [1.6.1] - 2026-11-20

- fix(sdk): allow stamped release versions in PHP SDK tests and apply Java Spotless formatting
- refactor(checkout): remove product images from invoice products

## [1.6.0] - 2026-11-16

- docs(sdk,drupal): document invoice products[] and update OpenAPI snapshot
- feat(sdk): support invoice products in Go, .NET, and Java SDKs (7.3)
- feat(sdk): add products wire conformance fixtures (7.1)

## [1.5.1] - 2026-11-13

- fix(plugins,publicweb): SDK webhook credit recipes, CMS recovery, redirects and CSP logs (audit 2026-11-13)

## [1.5.0] - 2026-11-10

- feat(notifications): rewrite all 71 email and 52 Telegram RU templates, lifecycle series, and R01-R34 audit fixes
- docs(sdk): backfill published mirror changelogs across SDKs and MCP

## [1.4.2] - 2026-11-03

- fix(sdk): resolve preflight lint and conformance vector count for autorelease
- wip: snapshot shared working tree before merging main
- fix(merge): keep both sides for 126 conflicting files (union / semantic JSON merge); Balance.razor keeps ClickToCopy ID column
- wip(refunds): merchant refund plugin work (CMS adapters, PHP SDK, tests) - unverified WIP snapshot

- **403 is no longer reported as an authentication failure.** `PaymosApiException.kind()` returns `"permission"` for 403; 401 keeps `"authentication"`.
- **Base URL must use HTTPS.** Plain HTTP is accepted only against a loopback host, which is what a local integration test points at. The API secret signs every request, so a plaintext base URL put that credential on the wire.
- **`new PaymosClient(apiKey, apiSecret, baseUrl)`** — pointing the SDK at a non-default origin no longer requires supplying a `Transport`, a `Clock` and the full retry/timeout set. The default transport is used.

## [1.4.1] - 2026-11-01

- refactor(invoices): remove the multiple-payment toggle

- **403 is no longer reported as an authentication failure.** `PaymosApiException.kind()` returns `"permission"` for 403; 401 keeps `"authentication"`.
- **Base URL must use HTTPS.** Plain HTTP is accepted only against a loopback host, which is what a local integration test points at. The API secret signs every request, so a plaintext base URL put that credential on the wire.
- **`new PaymosClient(apiKey, apiSecret, baseUrl)`** — pointing the SDK at a non-default origin no longer requires supplying a `Transport`, a `Clock` and the full retry/timeout set. The default transport is used.

## [1.4.0] - 2026-10-29

- fix(verification): preserve shared fixtures and support tracked symlinks
- fix(sdk): preserve current refund contracts in TON conformance
- fix(ton): return friendly addresses with existing webhook schema
- feat(sdk-java): add refund create, get and list
- feat: deliver local MCP setup and accumulated platform updates

- **403 is no longer reported as an authentication failure.** `PaymosApiException.kind()` returns `"permission"` for 403; 401 keeps `"authentication"`.
- **Base URL must use HTTPS.** Plain HTTP is accepted only against a loopback host, which is what a local integration test points at. The API secret signs every request, so a plaintext base URL put that credential on the wire.
- **`new PaymosClient(apiKey, apiSecret, baseUrl)`** — pointing the SDK at a non-default origin no longer requires supplying a `Transport`, a `Clock` and the full retry/timeout set. The default transport is used.

## [1.3.2] - 2026-10-26

- fix(java-sdk): repair Maven Central bundle on Maven 3.10

- **403 is no longer reported as an authentication failure.** `PaymosApiException.kind()` returns `"permission"` for 403; 401 keeps `"authentication"`.
- **Base URL must use HTTPS.** Plain HTTP is accepted only against a loopback host, which is what a local integration test points at. The API secret signs every request, so a plaintext base URL put that credential on the wire.
- **`new PaymosClient(apiKey, apiSecret, baseUrl)`** — pointing the SDK at a non-default origin no longer requires supplying a `Transport`, a `Clock` and the full retry/timeout set. The default transport is used.

## [1.3.1] - 2026-10-24

- fix: remediate all 28 platform-wide audit findings (2026-10-23)

- **403 is no longer reported as an authentication failure.** `PaymosApiException.kind()` returns `"permission"` for 403; 401 keeps `"authentication"`.
- **Base URL must use HTTPS.** Plain HTTP is accepted only against a loopback host, which is what a local integration test points at. The API secret signs every request, so a plaintext base URL put that credential on the wire.
- **`new PaymosClient(apiKey, apiSecret, baseUrl)`** — pointing the SDK at a non-default origin no longer requires supplying a `Transport`, a `Clock` and the full retry/timeout set. The default transport is used.

## [1.3.0] - 2026-10-14

- Make the SDK CI tier green
- Verify invoice-late-payment audit fixes on the shared node
- Fix invoice-late-payment audit findings (tasks 4.1-4.8)
- feat(invoices): accept full late payments without reopening invoices
- fix(sdk-conformance): восемь копий контракта разошлись с каноном — 403 снова permission
- fix(sdk): HTTPS обязателен, а 403 перестал притворяться ошибкой ключа

- **403 is no longer reported as an authentication failure.** `PaymosApiException.kind()` returns `"permission"` for 403; 401 keeps `"authentication"`.
- **Base URL must use HTTPS.** Plain HTTP is accepted only against a loopback host, which is what a local integration test points at. The API secret signs every request, so a plaintext base URL put that credential on the wire.
- **`new PaymosClient(apiKey, apiSecret, baseUrl)`** — pointing the SDK at a non-default origin no longer requires supplying a `Transport`, a `Clock` and the full retry/timeout set. The default transport is used.

## [1.2.0] - 2026-08-27

- release: the changelog rot had a cause, and it was not the one I named
- audit: the shipped plugin and SDK docs described a product we stopped shipping
- style(java-sdk): let spotless format the payment-channel test
- docs(sdk): the READMEs say static wallets, not payment channels
- feat(sdk): payment-channel webhooks and the flow in every README
- feat(java-sdk): payment channels, and a feed reader that cannot stop early
- feat(sdk-conformance): declare the payment-channel operations
- docs(api): pin the empty-body signing rule and fix the published POST vector

## [1.1.2] - 2026-08-02

- fix(release): avoid false Central timeout [skip ecosystem release]

## [1.1.1] - 2026-08-02

- fix(java-sdk): support Java 21 serial lint

## [1.1.0] - 2026-08-02

- fix(ecosystem): recover SDK releases
- feat(docs): make the developer surface consumable by LLM agents
- fix: align SDK problem details semantics

## [1.0.1] - 2026-07-12

- fix(sdk): harden Java and Ruby package validation

## [1.0.0]

- Initial official SDK.
