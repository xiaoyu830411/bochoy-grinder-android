# Frozen Android porting baseline

- Initial baseline frozen on: 2026-12-12
- Current synchronized baseline confirmed on: 2026-12-17
- iOS product version: 1.0 (7), TestFlight 1.0-beta.1
- iOS source: read-only reference project (not included in this repository)
- Current synchronized iOS commit: `53a372380283eb29d94252a58a8a8a792273472b`
- Original iOS implementation baseline commit: `f6176f78093040a07261eb409d8606747e9ac0ba`
- CRYSTAL protocol source: archived at `docs/reference/CRYSTAL_PROTOCOL.md`; original source project not included
- Protocol source commit: `c6328687b8365ceca633c82d264014b1c28214a3`

The current synchronized baseline includes the implemented ADR 0015–0019 changes from the `feat/prototype-ble-acceptance` branch. Later iOS commits are not part of this Android synchronization batch and require separate authorization.

The copied iOS decisions, domain glossary, ADRs, project configuration, and UI test sources are reference evidence only. They are not Android runtime inputs. When the older protocol document and the frozen iOS implementation differ, the frozen iOS behavior and its ADRs take precedence for this port.

## Screenshot availability

The earlier read-only inventory observed temporary `bochoy-ui-*.png` reference screenshots. Those files were no longer present when the archive step ran on 2026-12-12, so no screenshots were copied. `screenshots/` intentionally contains only its README. Do not claim that an image baseline was archived or visually compared until genuine reference images are available.

The archived UI test sources and frozen implementation remain the executable/navigation baseline. Android screenshots may be generated later, but they are not substitutes for iOS reference screenshots.
