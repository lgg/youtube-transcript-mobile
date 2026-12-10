# A-tier network-contract follow-up — 2026-12-10

**Latest follow-up:** [final eight-candidate investigation and next-release queue](hosted-provider-final-eight-2026-12-10.md) supersedes the unresolved-eight classification here; 15 additional positive-evidence leads total, of which 14 have a cookie-free transcript response on at least one sample (including one archive-only), and one has successful ordinary UI/API evidence only. No new code is shipped.

Follow-up to [the original 54-candidate screening](hosted-provider-validation.md) and [issue #13](https://github.com/lgg/youtube-transcript-mobile/issues/13). Research only; no provider code, release, or CI change. The Android 1.3.0 shipped inventory remains eight hosted providers (six keyless, two personal-key).

## Method and evidence limits

- Re-examine free web interfaces, published documentation, terms, and normal user-initiated network activity. Inspect request method, URL, public parameter names, HTTP status, response shape and timing metadata. A web form is not automatically a supported API.
- For observed candidate contracts without a known prohibition or access challenge, make bounded direct browser requests with `credentials: omit`, without auth headers, impersonation, token extraction, captcha solving, or bypass. Browser-origin fetch is not proof of native Android compatibility, nor operator permission to distribute a third-party client.
- Short EN sample: `jNQXAC9IVRw`; alternate EN: `aircAruvnKk`; long RU: `-rg9mV6DBl4`. Existing FreeTranscriptAPI reference: 3130 cues, final end 7937.659 seconds. No transcript bodies, session credentials, or signed URLs stored in this report.
- Compare language, video identity when available, count, timing span, and text availability. HTTP 200 alone does not establish completeness. Timeouts reflect the bounded test environment, not a proven permanent outage. Do not retry access challenges, rotate IPs, bypass limits, or infer permission from lack of documentation.
- Provider labels are candidate labels, not proof of independent upstream services. The same source can fail across multiple wrappers. Treat archived/cached and freshly extracted results separately.

## Summary of all 54 A-tier candidates

| Disposition | Count |
|---|---:|
| Already implemented in Android 1.3.0 (3 successful prior probes, 2 experimental HTTP 503) | 5 |
| New cookie-free short-video HTTP successes, long video also returned substantial timed data | 3 |
| New cookie-free short-video HTTP successes, long video failed, timed out or had inconsistent timing | 6 |
| New cookie-free short-video success, long video access challenge | 1 |
| New network routes observed, test responses failed (including metadata 401) | 6 |
| Web request requires Turnstile | 1 |
| Previously identified published API key/plan/length/ASR barriers | 10 |
| Automation/permission restrictions or material ambiguity | 11 |
| Out of scope (file/audio transcription rather than hosted caption extraction) | 1 |
| Parked domain | 1 |
| Browser connectivity failure | 1 |
| Other unresolved: UI/navigation, network stages or no verified transcript endpoint | 8 |
| Total | 54 |

Ten newly demonstrated positive short-video responses are **not ten confirmed production adapters**. Three have substantial long-RU coverage; six have weaker long-video results; one has an access challenge. Only CleanTranscript's documented programmatic interface has been established in this new group. Additional native-device testing and operator/terms review remain necessary. None of these ten is shipped by this research change.

## Highest-priority new candidates

| ID | Candidate | Network contract and evidence | Gate |
|---|---|---|---|
| A17 | [CleanTranscript](https://cleantranscript.com/mcp) | Official keyless GET `https://cleantranscript.com/transcript/{videoId}.txt`; short 200, text/plain 403 chars, 11 lines, timestamped and video ID present. Long RU 200, 138456 chars, 3130 timed lines, final timestamp 2:12:13. Official MCP `get_youtube_transcript` also supports format/pagination; documented MCP 10 unique videos/day/network, 12 calls/min, 7-day cache. Direct-text quota not established; don't assume MCP quota applies. | First implementation candidate; validate actual plain/timed parsing, exact quotas, source metadata, native HTTP, and cache policy. |
| A39 | [TranscriptNote](https://transcriptnote.com/) | Observed GET `https://transcriptnote.com/api/transcript?url={encodedCanonicalUrl}&lang=`; direct no-cookie short 200, matching videoId, 3 grouped segments. Long RU 200, matching ID, 1001 grouped segments, 108783 text chars, last start 7927s. Shape `{videoId,lang,segments:[{start,text}]}`. lang=auto is not a detected language. | Strong technical candidate; confirm timing units/track language/completeness and permitted client use; do not invent duration. [Privacy](https://transcriptnote.com/privacy). |
| A44 | [YouTubeTranscript.co](https://youtubetranscript.co/) | Actual UI POST JSON `{url: canonicalUrl}` to `https://yt-transcript-worker.info-3dproductlab.workers.dev/api/transcript`. No-cookie short 200, 6 cues, matching metadata.id. Long RU 200, 3130 cues, matching ID, final endMs string "7937659". Shape `{metadata:{id,title,author,thumbnail},transcript:[{text,startMs,endMs}]}`; timing values can be numeric strings. | Strong technical candidate, but public REST API described as in development. Confirm permission/limits for worker endpoint and numeric-string validation. [Terms](https://youtubetranscript.co/terms/), [API page](https://youtubetranscript.co/youtube-transcript-api/). |

## Additional cookie-free short-video successes

| ID | Candidate | Observed contract and live result | Gate |
|---|---|---|---|
| A7 | [ScribeCue](https://scribecue.com/) | GET `https://scribecue.com/api/transcript/?v={id}`; direct short 200, 6 cues, en, kind=manual, `meta{id,source,title,author,lengthSec,tracks,embeddable},lang,kind,segments[{s,d,t}]` (sample s=1.2,d=2.16). Long request timed out. | Confirm permitted client use, caption-only behavior and long availability; no paid ASR. [Terms](https://scribecue.com/terms/). |
| A93 | [Chatzam](https://chatzam.com/transcription-youtube) | POST `https://chatzam.com/api/transcript`, JSON `{url,lang}`; direct short lang=en 200, 6 cues start/dur/text, title, thumbnail, lang, langName, isAuto, availableLangs, text. Long lang=ru timed out. | No video ID field in observed result; verify request binding, timing and permitted use. |
| A92 | [EnBref](https://www.enbref.fun/tools/transcription) | GET `https://www.enbref.fun/api/transcript/{id}?src=tool&page_lang=fr`; direct short 200, cached=true, transcript string 259 chars/9 lines, timestamp pattern. Shape cached/channel/title/transcript, language present in UI response but not direct repeat. Long request timed out. | Check timestamp grammar, completeness, actual track language, limits, and permission. |
| A56 | [TubeScribeAI](https://tubescribeai.com/) | GET `https://tubescribeai.com/api/transcript?v={id}`; direct short 200, matching ID, en, 1 grouped cue (1000–16000ms), shape videoId,title,language,source,cues[{index,startMs,endMs,text}],createdAt,updatedAt,textLength,archiveUrl. Source explicitly `youtube-transcript.ai`. Long 200 but cues empty. | Reject empty 200; no independent-upstream assumption (existing provider overlap). [Terms](https://tubescribeai.com/en/terms) prohibit mass scraping and bypass. |
| A19 | [YTTools.pro](https://yttools.pro/transcript-extractor) | GET `https://yttools.pro/api/youtube/transcript?v={id}`; direct short 200 success=true, data.videoId matches, en, 6 segments with text,duration,offset,lang; fullText,availableLanguages. Long 404 success=false. | Published free API docs omit this route; light interactive use only, confirm client permission and quotas. [Terms](https://yttools.pro/terms), [API docs](https://yttools.pro/api-docs). |
| A46 | [Tube Snip](https://tubesnip.com/youtube-subtitle-downloader) | GET `https://tubesnip.com/api/public/captions?id={id}`; direct short 200 ok=true, en, text and 6 cues[{t,text}], first t=1.2s. Long RU 200, text 109780 chars but only 6 cues, final t=17.16s. | **Timing completeness mismatch**: do not report complete timed transcript; verify text completeness and permitted client use. [Terms](https://tubesnip.com/terms). |
| A16 | [TranscriptInk](https://transcriptink.com/) | POST `https://transcriptink.com/api/transcript`, JSON `{url}`; direct short 200 code=0, data contains platform,videoId,videoUrl,title,author,durationSeconds,language,isAutoCaption,wordCount,segments[{start,text}]. Long 422 code=-1, sign-in required to confirm not a bot. | Access barrier: not a reliable anonymous provider. Do not bypass; seek supported access. [Terms](https://transcriptink.com/terms-of-service). |

## Failed routes and anti-bot requirement

| ID | Candidate | Evidence |
|---|---|---|
| A18 | [YTTools.co](https://yttools.co/) | UI GET /api/transcript?url=... returned 422; alternate no-cookie EN request also 422. [Terms](https://yttools.co/terms). |
| A49 | [YTTranscript by Sivaramp](https://yttranscript.sivaramp.com/) | UI GET /api/transcript?url=... 404 success=false; alternate direct EN request also 404. Hosted route exists, successful format not demonstrated. [Terms](https://yttranscript.sivaramp.com/terms). |
| A75 | [TranscriptPicked](https://transcriptpicked.com/en/) | UI GET /api/yt?v=...&hl=... returned 503. UI itself repeated requests; no additional manual retries. [Terms](https://transcriptpicked.com/en/terms/). |
| A84 | [UpTube](https://www.uptube.io/tools/youtube-transcript-extractor) | UI POST /api/tools/transcript body field video, 404 code/error. [Terms](https://www.uptube.io/terms). |
| A61 | [NoteLM](https://notelm.ai/youtube-transcript-generator) | Normal form POST /api/youtube-video-info body {url} returned 401 Unauthorized before caption stage. No authenticated access attempted. [Terms](https://notelm.ai/terms). |
| A90 | [YTSDownloader](https://ytsdownloader.com/ru/youtube-transcript-downloader) | Normal form POST /api/transcript body {url} returned 422 error/retry, upstream did not answer. No extra retry. [Terms](https://ytsdownloader.com/terms). |
| A77 | [YTToTranscript](https://yttotranscript.com/) | Normal web UI returned 200; request includes Turnstile token. No token captured/replayed. Not admitted as keyless native adapter. [Terms](https://yttotranscript.com/terms). |

## Existing published API restrictions (retained; not proof that no web interface exists)

| ID | Candidate | Reason |
|---|---|---|
| A3 | [TranscriptFox](https://www.transcriptfox.com/docs/api) | Free API first 10 minutes only. |
| A5 | [DownSub](https://app.downsub.com/) | Developer API Pro/Lifetime. |
| A8 | [NoteGPT](https://notegpt.io/mcp) | Official MCP requires API key. |
| A28 | [Qoest](https://developers.qoest.com/blog/youtube-transcript-api) | Bearer token and metered API. |
| A32 | [YT to Text](https://yttotext.com/youtube-transcript-api) | Account API token. |
| A53 | [Ssemble](https://www.ssemble.com/docs) | Developer API key/Pro. |
| A60 | [QuickTube](https://quicktube.ai/api-docs) | API key/credits. |
| A63 | [Eden](https://eden.so/help/api/use-the-eden-api/) | API key in Settings. |
| A69 | [GetYouTubeText](https://getyoutubetext.com/docs) | Bearer API key. |
| A97 | [AudioTexta](https://audiotexta.com/ru/features/api) | Paid API key; ASR not caption retrieval. |

No attempt to bypass published API fees or quotas. A public web route could be reconsidered only if the operator allows its use independently of paid API access.

## Terms/permission gates

| ID | Candidate | Reason / source |
|---|---|---|
| A4 | Tactiq | Reported web endpoint exists; [terms](https://tactiq.io/terms-of-service) restrict automated access. No direct probe. |
| A11 | YouTubeToTranscript | [Terms](https://youtubetotranscript.com/terms) explicitly prohibit automated/non-human access. Separate from A12. |
| A21 | YouTubeTranscripts.app | [Terms](https://youtubetranscripts.app/terms) restrict bots/scripts scraping and limit evasion. |
| A31 | LinkToTranscript | [Terms](https://linktotranscript.com/terms) prohibit website automation; dedicated API required. |
| A37 | Y2Transcript | [Terms](https://y2transcript.com/terms-of-service) require human use; automated methods forbidden. |
| A38 | MediaScribe | [Terms](https://mediascribe.app/terms/) restrict reverse engineering/large-scale use; no documented own keyless API; official guide points to other APIs. |
| A79 | Vidleaf | Existing subtitle reading/export free, unlike ASR. [Content rules](https://vidleaf.app/en/content-rules) restrict script/bulk submission; no authorized native contract confirmed. |
| A82 | YouTubeTranscriptHQ | [Terms](https://youtubetranscripthq.com/terms) restrict automated bulk access except authorized interfaces; clarify permitted per-user native client. |
| A83 | YouTubeTranskript | [Terms](https://youtubetranskript.com/terms/) restrict mass automated use, bypass and backend reverse engineering. Normal form exists. |
| A85 | Socibly | [Terms](https://www.socibly.com/es/terms) restrict automated tools/bots. |
| A95 | YouTranscripts | [Fair use](https://www.youtranscripts.com/fair-usage/) excludes free backend/bot/unsupervised scripts. |

These are operational permission gates, not technical claims that no HTTP endpoint exists. Where terms restrict only bulk or harmful use, ordinary personal native-client permission remains ambiguous rather than definitively forbidden.

## Other eight unresolved leads

| ID | Candidate | Follow-up evidence / missing gate |
|---|---|---|
| A6 | [SaveSubs](https://savesubs.com/) | Ordinary subtitle flow completed to /process?url=...; observed /action/extract HTTP 200 and SRT/VTT options. Method/body and no-cookie contract not established. [Terms](https://9xbuddy.site/ru/terms). |
| A14 | [TranscriptYouTube](https://transcriptyoutube.com/) | Form navigates /watch?v=...; no transcript JSON captured, no successful standalone result verified. |
| A25 | [SkipBait](https://www.skipbait.app/tools/youtube-transcript-downloader) | UI POSTs chapters and transcript/languages endpoints, then fetches YouTube timedtext via a temporary signed URL. Not a standalone hosted transcript JSON service in observed flow. No signed URL/token retained or replayed. [Terms](https://www.skipbait.app/terms). |
| A43 | [CopyYouTubeTranscript](https://copyyoutubetranscript.com/) | Public archive/form; attempted form interaction produced no captured transcript fetch. API advertising not a verified contract. [Terms](https://copyyoutubetranscript.com/terms/). |
| A52 | [Brevyd](https://brevyd.com/) | Ordinary UI navigation uses Next.js RSC /transcript?url=...; standalone transcript endpoint not captured. No RSC/internal token replay. [Terms](https://brevyd.com/terms). |
| A64 | [Mediacube](https://mediacube.io/en/app/youtube-transcript-generator) | Normal form submitted, no transcript fetch captured and sign-in link visible; not proof of mandatory sign-in. |
| A71 | [YouTubeTranscriptFree](https://youtubetranscriptfree.com/) | Form produced RSC navigation and site session/config calls only; no standalone transcript result contract captured. |
| A86 | [YouTuTranscript](https://yoututranscript.com/) | Normal form navigated to /transcript/{id}, RSC 200, Copy transcript visible. No standalone transcript JSON route identified. Possible overlap with sister services; independence not proven. [Terms](https://yoututranscript.com/terms). |

## Other dispositions

- A20 [YouTubeTranscript.video](https://youtubetranscript.video/): browser connection failure, indexed landing page exists; not a definitive exclusion.
- A47 [Record to Notes](https://recordtonotes.com/youtube-transcript/): redirected to file/audio transcription service, outside hosted-caption scope.
- A91 [TranVid](https://videotranscript.app/): live browser shows Namecheap domain parking, older search index is stale.
- A1 FreeTranscriptAPI, A2 DataToll, A12 YouTubeToTranscription, A15 TranscribeYouTube, A36 YouTube2Text by Diguardia: already shipped; previous results remain in original matrix. DataToll and YouTube2Text remain experimental.

## Implementation recommendation

1. Prioritize CleanTranscript, then TranscriptNote and YouTubeTranscript.co after permission and native-client compatibility review. The latter two have observed, not documented, contracts.
2. Keep ScribeCue, Chatzam, EnBref, TubeScribeAI, YTTools.pro, Tube Snip as candidates with explicit timing/long-video limitations; require successful representative samples and permission before promotion. TranscriptInk is access-gated on long sample.
3. Validate uncached and cached samples, EN/RU manual/auto tracks, short and long duration, captions absent, malformed/empty responses, cancellation and timeout. Check last cue against expected duration where useful, but don't fabricate timing or reject legitimate silence; validate all cues and expose plain-only results only when completeness is established.
4. Rate-limit per provider and avoid parallel fan-out in the app. No token reuse, no spoofing, no paid-feature or challenge bypass. Do not assume wrappers are independent.
5. The remaining unresolved or permission-gated leads are not disproven. This is a more detailed classification of every original A entry, not an exhaustive live proof of every potential implementation. Keep #13 open. Flow Launcher issue #15 stays scoped to the five adapters already shipped in Android 1.3.0.
