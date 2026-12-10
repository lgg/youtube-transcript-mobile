# Android 1.4.0 admission pass — 2026-12-10

All 15 positive-evidence candidates from [the research queue](hosted-provider-final-eight-2026-12-10.md) were reconsidered. Ten real adapters implemented, five held. Browser evidence is not Android acceptance; experimental contracts may change. The nine observed public contracts are opt-in for individual user-initiated retrieval; no claim of official developer API or operator endorsement. Honor limits and content authorization; no bulk jobs, credentials, challenge bypass or service impersonation.

| Candidate | Disposition | Evidence |
|---|---|---|
| CleanTranscript | Implemented | [Official direct text endpoint](https://cleantranscript.com/mcp); checked actual # URL header and bracketed timestamps; long RU 3130 cues. |
| TranscriptNote | Implemented experimental | Direct JSON EN and long RU; grouped cues, lang=auto not treated as actual language. |
| YouTubeTranscript.co | Implemented experimental | Public UI POST, no-cookie short and long successes; string millisecond timings supported. [Terms](https://youtubetranscript.co/terms/) limit lawful personal/research use. |
| YouTuTranscript | Implemented experimental | Raw public HTML with ordered lists, timestamp anchors link to exact video. Long 3130 rows. [Draft terms](https://yoututranscript.com/terms) prohibit volume scraping/limit bypass. |
| ScribeCue | Implemented experimental | Public short JSON, long timed out; [terms](https://scribecue.com/terms/) permit limiting automated use; no retries or default activation. |
| Chatzam | Implemented experimental | Short JSON 200, text matches cue concatenation; long timeout. [Public tool](https://chatzam.com/transcription-youtube) advertises free/no account, personal use. Observed lang=en only; no returned video ID. |
| EnBref | Held | [Terms](https://www.enbref.fun/terms) explicitly require Google OAuth and restrict abusive automated requests; prior cached response is not a supported anonymous client contract. |
| TubeScribeAI | Implemented experimental | Short one grouped cue, long empty; reject empty, public archive/upstream overlap. [Terms](https://tubescribeai.com/en/terms) forbid mass scraping. |
| YTTools.pro | Implemented experimental | Short JSON matched fullText exactly after whitespace normalization; long 404. [Terms](https://yttools.pro/terms) forbid harmful scraping and abuse. |
| Tube Snip | Held | Repeat short probe 200: 217 text chars vs 149 cue chars, normalized text does not match cues; long 109780 chars vs six cues. No verified consistent transcript contract. |
| TranscriptYouTube | Implemented experimental | Short raw HTML six rows, long shell zero rows; fail empty. [Public tool](https://transcriptyoutube.com/) documents fair-use limits. |
| YouTubeTranscriptFree | Held | Alternate video UI 286 rows, but exact standalone request and response contract not established. |
| CopyYouTubeTranscript | Implemented archive only | Observed public SRT export for existing archive: 397 cues, no login. Fresh generation failed; no attempt to call private generation route. [Terms](https://copyyoutubetranscript.com/terms/) restrict overwhelming servers. |
| TranscriptInk | Held | Long request sign-in challenge; no bypass. |
| SaveSubs | Held | SRT export works after browser preparation; no verified complete cookie-free native preparation flow. |

Published 1.4.0 contains 18 hosted providers (16 keyless, 2 personal-key); default chain unchanged. Device validation remains #16 and follow-up for this release. No claim that all 18 work on every video. 

## Final verification repair

First Verify compiled debug and release APKs and passed lint; 64 of 65 unit tests passed. The inconsistent-text fixture mutated both cue text and aggregate text, so it accidentally remained internally consistent. Changed it to mutate only the aggregate, with an explicit fixture sanity assertion. Follow-up review also tightened nested partial flags, rejects non-caption markup between list rows, preserves coroutine cancellation, and removes the redundant Kotlin Elvis warning. The corrected commit passed [Verify](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48539721074) and [signed Release](https://github.com/lgg/youtube-transcript-mobile/actions/runs/48540127189); all 65 unit tests, lint and APK assembly passed. No tests were removed or disabled.

Stable APK and SHA-256 published: [android-v1.4.0](https://github.com/lgg/youtube-transcript-mobile/releases/tag/android-v1.4.0). Native live-device provider tests remain outstanding, as do the five blocked candidate contracts; research issue #13 was open at that stage.

## 1.4.2 re-audit (2026-12-10)

- YouTubeTranscriptFree: captured normal public web POST /api/transcript/tracks with videoId and POST /api/transcript with canonical url. Both returned HTTP 200 with code=-2 and error envelope (error_code, error_stage, message, request_id, retryable), not captions; earlier successful browser UI does not establish a reliable native contract. No retry or challenge bypass beyond ordinary explicit sample submission.
- SaveSubs: ordinary Convert flow on the advertised subtitle tool redirected to 9xbuddy.in processing shell. No verified standalone cookie-free subtitle-preparation contract; do not follow a media download flow or construct export tokens. Held.
- EnBref account requirement, TranscriptInk sign-in challenge and Tube Snip aggregate/timing inconsistencies remain blockers, not implementation claims. Tube Snip advertises raw caption downloads as free separately from its credit-based AI transcript generator. No bypass or new admission.
- YouTubeToTranscription short sample rechecked: 200, six cues, aggregate 217 characters, cue text 212 characters; equal after whitespace normalization. Use consistency checks rather than accept partial HTTP 200 results. Other aggregate checks are defensive fixtures, not a claim that DataToll or Diguardia now work live.

## Final disposition — 2026-12-10

Owner requested a definitive decision rather than an indefinitely open research queue. Based on the repeated network-contract investigations above and in [the final eight-candidate report](hosted-provider-final-eight-2026-12-10.md), none of the five remaining candidates meets the admission threshold. The investigation is closed; no speculative adapters or additional release are planned for these candidates.

| Candidate | Final decision | Concrete reason |
|---|---|---|
| SaveSubs | Not planned | SRT export succeeded after browser preparation, but no complete independent native HTTP preparation contract was established; a fresh processing page returned only a shell. |
| EnBref | Not planned | Published account requirement conflicts with the anonymous/keyless admission scope. A cached response is insufficient. |
| Tube Snip | Not planned | Repeated aggregate/cue inconsistency; long sample had only six timed cues despite substantial aggregate text. Completeness not established. |
| YouTubeTranscriptFree | Not planned | Successful ordinary UI on one sample, but subsequent observed request flow returned application errors despite HTTP 200; no reliable standalone successful contract established. |
| TranscriptInk | Not planned | Anonymous short sample succeeded, but long sample returned a sign-in challenge. Supported anonymous coverage not established. |

These decisions reflect available evidence, not proof that the services can never work. No new live probes were necessary for this closure because the previous repeated probes already documented the blockers. Ten of the fifteen additional candidates were implemented in 1.4.0; stable 1.4.3 retains 18 providers (16 keyless, two personal-key). Physical-device acceptance of shipped providers remains separately tracked in #16. Only reconsider a rejected candidate under a new task if materially new evidence establishes an eligible, complete, permitted native contract. No application, version, or CI workflow changes for this research closure.
