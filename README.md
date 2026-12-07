# filex-android

Native Android client for [filex](https://github.com/BRF-Tech/filex), the
self-hosted file manager. Kotlin + Jetpack Compose.

**Status: planning.** This repository currently contains the product vision,
requirements and high-level issues. Application code will be written after the
MVP is decomposed into implementable tasks.

## MVP scope

- Offline pins - keep selected files and folders on the device.
- Two-way folder sync - the filex desktop sync model, on a phone.
- Share links - create, copy and revoke filex share links.
- Push notifications - filex events delivered to the phone.

Explicitly out of scope for the MVP:

- Camera upload.
- End-to-end encrypted folders.
- iOS, web or desktop clients.
- Document editing, Office preview, wiki/sdoc features.

## Planning

The MVP is tracked as epic issues in this repository. The next agent starts
with [#7 Decompose the MVP into implementable tasks](https://github.com/mgarmash/filex-android/issues/7).

| Epic | Area |
| --- | --- |
| [#1](https://github.com/mgarmash/filex-android/issues/1) | Foundation: auth, API client, browsing, transfers |
| [#2](https://github.com/mgarmash/filex-android/issues/2) | Offline pins |
| [#3](https://github.com/mgarmash/filex-android/issues/3) | Two-way sync engine |
| [#4](https://github.com/mgarmash/filex-android/issues/4) | Share links |
| [#5](https://github.com/mgarmash/filex-android/issues/5) | Push notifications |
| [#6](https://github.com/mgarmash/filex-android/issues/6) | Release readiness: CI, signing, QA, distribution |

## Documents

| File | Purpose |
| --- | --- |
| [docs/VISION.md](docs/VISION.md) | Product problem, users, principles, success criteria |
| [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md) | Functional and non-functional requirements, acceptance scenarios, open questions |
| [docs/FILEX-API-NOTES.md](docs/FILEX-API-NOTES.md) | Verified facts about the filex HTTP API and its gaps |
| [AGENTS.md](AGENTS.md) | Rules for planning and implementation agents |

## Related projects

- [BRF-Tech/filex](https://github.com/BRF-Tech/filex) - server, desktop app, CLI. MIT.
- [haiwen/seadroid](https://github.com/haiwen/seadroid) - Seafile Android client, UX reference only. AGPLv3; no code may be copied into this MIT repository.

## License

MIT. See [LICENSE](LICENSE).
