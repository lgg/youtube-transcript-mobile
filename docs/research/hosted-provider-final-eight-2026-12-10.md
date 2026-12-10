# Follow-up: eight unresolved A-tier candidates and next-release admission queue — 2026-12-10

This supplements [the original network audit](hosted-provider-network-followup-2026-12-10.md). Research and implementation planning only; no Android code or CI changes. BrowserOS Neo normal user-initiated UI and limited cookie-free HTTP retrieval; not an Android-native acceptance test. No session tokens, signed URLs, transcript bodies, or bypasses stored. Test only material the user is authorized to retrieve; respect operator terms and limits.

## Final pass on the eight remaining technical leads

| ID | Candidate | Actual observed result | Disposition |
|---|---|---|---|
| A6 | [SaveSubs](https://savesubs.com/) | Normal /process?url=... flow reaches /action/extract HTTP 200 and presents per-track SRT/VTT links. Following the actual SRT link with credentials omitted returned 200 application/force-download: short EN 6 cues, 439 chars, end 00:00:18,881; long RU 3130 cues, 233873 chars, end 02:12:17,659. | High-priority multi-step candidate. Fresh cookie-free GET of the processing page returned shell with zero export links; initial preparation method/body and authorization requirements are not yet established. Do not construct opaque URL tokens or assume browser-prepared link retrieval proves native end-to-end operation. Linked [9xbuddy terms](https://9xbuddy.site/ru/terms), dated Nov 19 2026, require authorized content and prohibit overload, bypass and infringing use. |
| A14 | [TranscriptYouTube](https://transcriptyoutube.com/) | Public GET /watch?v=jNQXAC9IVRw, credentials omitted: 200 text/html, six actual caption rows, last start 0:16. DOM structure li.line under .transcript-list, a.timestamp, actual text adjacent. Long RU same route: 200 but zero caption rows, generic title. | Experimental HTML adapter candidate, no browser runtime needed if permitted. No independent JSON contract verified. Reject empty shell; check identity, language, timings, long-video coverage; [privacy](https://transcriptyoutube.com/privacy) states third-party caption service. |
| A25 | [SkipBait](https://www.skipbait.app/tools/youtube-transcript-downloader) | Earlier ordinary web flow POSTs chapters and transcript/languages endpoints, then directly requests a temporary signed YouTube timedtext URL. No standalone third-party caption response found. [Terms](https://www.skipbait.app/terms) restrict reverse engineering and describe ordinary personal use. | Out of current hosted-caption scope. No replay of signed URLs; no direct YouTube extractor. |
| A43 | [CopyYouTubeTranscript](https://copyyoutubetranscript.com/) | Normal new-video form observed /api/transcribe/ HTTP 200 but UI says Failed to fetch transcript. Existing indexed public archive page /transcript/vKdKtxpfvIc/ offers TXT/SRT/VTT. Actual SRT export GET /transcript/vKdKtxpfvIc/download/srt/ with credentials omitted: HTTP 200 text/plain, 397 cues, 28838 chars, final end 00:14:08,159. | Archive-only candidate, useful fallback for cached videos, not proven fresh extraction. [Homepage FAQ](https://copyyoutubetranscript.com/) says developer API is coming; [terms](https://copyyoutubetranscript.com/terms/) allow personal/research/etc. use and prohibit overwhelming servers with automated requests. Confirm permitted archive client use, video identity and cache miss behavior. Do not replay CSRF fields or count archive success as new-video extraction. |
| A52 | [Brevyd](https://brevyd.com/) | Actual /transcript?url=... UI calls /api/summary/public: 422 on short EN, 429 on alternate EN, no transcript rendered. Stopped on rate limit. | No successful caption contract. [Terms](https://brevyd.com/terms) restrict automated access beyond normal use. Hold, no adapter until supported successful interface. |
| A64 | [Mediacube](https://mediacube.io/en/app/youtube-transcript-generator) | Normal form filled and submitted; Get captions button remained disabled, no caption request observed, no result. Page claims free transcript generation; sign-in link visible but no proof that sign-in is mandatory. | Tested, still no usable contract. Do not invent endpoint or infer authorization requirement. Operator/working UI confirmation needed. |
| A71 | [YouTubeTranscriptFree](https://youtubetranscriptfree.com/) | Normal public /youtube-transcript-generator?v=... page makes /api/transcript/tracks and /api/transcript calls (both 200). Short jNQXAC9IVRw UI reports temporary error despite HTTP 200. Alternate EN aircAruvnKk succeeds in ordinary UI with 286 timed rows, last 18:25, copy and TXT export available. Request method/body and success JSON schema not captured; BrowserOS CDP new-document capture unsupported. | Experimental positive UI/network candidate; finish documented/native contract and error envelope validation. No-cookie direct API success not established, do not claim it. |
| A86 | [YouTuTranscript](https://yoututranscript.com/) | Public GET /transcript/{id}, credentials omitted, 200 text/html. Raw HTML (not hydrated UI alone) contains six caption rows for short EN, and 3130 caption rows for long RU, last 2:12:13, canonical ID matches long video, 106654 non-timestamp row chars. Rows are li with timestamp anchor; avoid dependence on generated Tailwind class names. | High-priority HTML candidate. [Terms](https://yoututranscript.com/terms) are draft, prohibit volume scraping and rate-limit circumvention, allow legitimate personal research/accessibility uses. Confirm permitted native-client integration, parse actual visible captions only, no script execution or RSC replay. Related HQ service may share upstream; do not assume independence. |

## Full next-release candidate queue (15 additional positive-evidence leads)

All ten positive-evidence leads from the previous audit are retained, plus five from this pass. This is a mandatory investigation/implementation queue, not a promise that all 15 will qualify. Keep one stable candidate ID each, no fake production adapters or hidden defaults. Existing Android 1.3.0 remains eight providers, six keyless.

| Priority | Candidate | Evidence / remaining admission gate |
|---|---|---|
| 1 | CleanTranscript (A17) | Official keyless direct text API and MCP; long RU 3130 lines. Start with documented direct GET and validate actual limits. |
| 1 | TranscriptNote (A39) | Cookie-free JSON, long RU 1001 grouped segments, last 7927s. Confirm grouping/coverage, permitted client use and language metadata. |
| 1 | YouTubeTranscript.co (A44) | Cookie-free JSON, long RU 3130 segments; worker endpoint seen in UI. Confirm permitted third-party client use/limits; numeric-string ms times. |
| 1 | YouTuTranscript (A86) | Cookie-free public HTML, long RU 3130 rows. Confirm permitted integration, robust structural parser, no scripts or Next internal protocol. |
| 1 | SaveSubs (A6) | Cookie-free public SRT export, long RU 3130 cues. Native preparation stage still unresolved. Confirm permitted complete request flow and source track binding. |
| 2 | ScribeCue (A7) | Short JSON 200, long timeout. [Terms](https://scribecue.com/terms/) allow limiting automated use; confirm supported client, no paid ASR. |
| 2 | Chatzam (A93) | Short JSON 200, long timeout, no returned video ID observed. Verify binding, language and permitted use. |
| 2 | EnBref (A92) | Short cached text 200, long timeout. Verify timestamp syntax, uncached coverage, language metadata, operator permission. |
| 2 | TubeScribeAI (A56) | Short grouped cues 200, long empty 200. Reject empty responses; known upstream overlap with YouTube Transcript AI. [Terms](https://tubescribeai.com/en/terms) prohibit mass scraping/bypass. |
| 2 | YTTools.pro (A19) | Short JSON 200, long 404. [Terms](https://yttools.pro/terms) prohibit abuse and harmful scraping/reverse engineering; published API docs omit transcript. Confirm supported access. |
| 2 | Tube Snip (A46) | Short JSON 200, long large text but only six timed cues. Only return plain transcript if completeness can be verified; otherwise fail/fallback. [Terms](https://tubesnip.com/terms) require authorized content and forbid bulk automation. |
| 2 | TranscriptYouTube (A14) | Short public HTML six rows, long shell zero rows. Reject empty HTML; permission and fresh/long coverage. |
| 2 | YouTubeTranscriptFree (A71) | Alternate EN actual UI 286 timed rows and API HTTP 200; short failed. Finish exact contract and cookie-free native probe. |
| 3 | CopyYouTubeTranscript (A43) | Verified archived SRT export, failed fresh video; add only with clearly marked archive-only behavior and confirmed permitted use. |
| 3 | TranscriptInk (A16) | Short JSON 200, long 422 requires sign-in to confirm not a bot. No bypass; add only if supported anonymous contract allows ordinary permitted retrieval. |

Potential upper bound if every candidate qualifies: 23 hosted providers (8 current + 15 new), 21 keyless. This is not a forecast of the actual release count. Five strong long-video candidates, eight other positive short/medium candidates, one challenged candidate (TranscriptInk), and one archive-only candidate (CopyYouTubeTranscript). Fourteen new candidates returned transcript content via cookie-free HTTP on at least one sample (10 previous + A6/A14/A86/A43); A71 is only proven in ordinary web UI with associated API success, not cookie-free direct.

## Updated all-54 disposition accounting

- 5 shipped A-tier adapters (existing mobile release).
- 15 additional positive-evidence candidates (including archive-only and browser-only above).
- 7 observed routes with failed responses and no successful transcript (previous six plus Brevyd).
- 1 Turnstile-dependent.
- 10 published API barriers.
- 11 permission gates.
- 2 out of current hosted-caption scope (Record to Notes and SkipBait).
- 1 parked domain, 1 connectivity failure.
- 1 tested without identifiable working caption endpoint (Mediacube).

Mutually exclusive total: 5 + 15 + 7 + 1 + 10 + 11 + 2 + 1 + 1 + 1 = 54. This is a classification of all candidates based on present evidence, not proof that every rejected or blocked service can never be integrated.

## Release implementation gates

- Implement every qualifying candidate from the 15-entry queue in shared provider architecture, including standalone HTTP JSON/plain-text, public HTML and multi-step SRT where allowed. Experimental/cache-only options clearly distinguished, not default until representative validation. No raw WebView, browser dependencies or local extraction needed for approved native contracts.
- Keep existing profiles, maximum ten distinct hosted sources per chain, no hidden retries or concurrent attempts. Check actual provider identity, language where available, full text coverage and real timings. Reject empty/known truncated or inconsistent results even on HTTP 200; don't make up language, end times or independent upstream sources.
- Fresh/cached, manual/auto EN/RU, short/medium/long, unavailable/no-caption, wrong ID, malformed response, 429, cancellation and timeout fixtures plus actual device smoke. Honor rate limits, privacy and content authorization. No CAPTCHA, login, signed-link or paid-feature bypass.
- No arbitrary target count as a reason to admit a bad adapter. Every held candidate must get explicit reason and next required evidence. Preserve current release and signing. Complete code before authorized final CI; this research commit does not start CI.
