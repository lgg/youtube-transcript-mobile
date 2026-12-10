# Implementation pass — 2026-12-10

- A1 FreeTranscriptAPI: [official contract](https://freetranscriptapi.com/docs) verified; experimental adapter and fixture added. Live HTTP retrieval unavailable in research environment; device smoke test pending. No API key, default language preference is English with provider fallback; no explicit language selection in app.
- A2 DataToll: [developer reference](https://datatoll.app/developers) confirms GET REST endpoint (not POST), anonymous quota. OpenAPI inaccessible in research environment; exact response and query schema pending. Not integrated.
- A3 TranscriptFox: free response cap, not integrated.
- A5 DownSub: [official pricing](https://app.downsub.com/) limits API to Pro; excluded.
- Remaining A candidates: not individually verified in this pass; remain open in #13. No speculative adapters.

Chain mode defaults off, one persistent ordered chain; 30s per provider. Current registry has four entries so ten-slot capacity cannot yet be filled. Existing transcript cache is consulted in configured order unless refresh is requested. No direct extraction. Build and live device validation pending.
