# Changelog

## 1.4.0

- Kundli Facts supports complete divisional charts with `include=varga_charts` and
  `vargas=D9,D10`. Set the optional `reference` to `lagna`, `moon`, `sun`, or
  `karakamsha`. Requests that omit the new option retain the existing default.

## 1.3.0 (2026-11-29)

Aspect strength in degrees, dignity in every divisional chart, and charts from the Moon, the Sun or the Karakamsha.
Nothing changes for code written against 1.2.0.

- `chart().divisional` and `chart().navamsa` take `reference`: `lagna` (default), `moon` (Chandra kundli), `sun`
  (Surya kundli) or `karakamsha` (the Atmakaraka's navamsa sign; with D1 the Karakamsha chakra, with D9 the
  Swamsha chakra), for example `.reference("moon")`. Houses are counted from that sign.
- PDF reports: every North-Indian chart in the Brihad Kundli marks each planet with `*` retrograde, `^` combust,
  `□` vargottama, `↑` exalted and `↓` debilitated, with a one-line legend under the chart in the report language
  (all 10 languages). The flags come from the API report data (`combust`, `vargottama`, `dignity`).

Results from the API (server side, so every SDK version gets them):

- Corrected: in `/v1/chart/astro-details`, `birth_panchang.vara` (with `vara_index` and `vara_lord`) is now the Vedic
  weekday, which runs from sunrise to sunrise. A birth after midnight and before sunrise now gets the previous day's
  vara. New `civil_vara` and `civil_vara_index` keep the calendar weekday; `sunrise_local` and `ishtakaal` (ghati,
  pal, vipal and decimal `ghatikas`, time from that sunrise to birth) are added.
- Corrected: Shadbala Drik Bala and the drishti part of Bhava Bala now use the aspect strength by degrees (sphuta
  drishti, Brihat Parashara Hora Shastra 26 and 27.19, 27.29) instead of counting by house; `shadbala_version` is
  `v3_bphs`. Shadbala totals of a chart can move by up to about half a rupa.
- Corrected: `avakhada.tatva` is the element of the janma rashi (Agni, Prithvi, Vayu, Jal), as shown in the
  avakhada chakra. It came from a per-nakshatra table before.
- Corrected: sidereal positions use the true ayanamsa (mean ayanamsa plus nutation), as Swiss Ephemeris' sidereal
  mode does. Every sidereal longitude moves by up to about 17 arc-seconds; `ayanamsa_value` changes by the same
  amount, dasha dates by about a day, sankranti times by a few minutes.
- `/v1/chart/divisional/{varga}` returns the chart symbols for each planet: `is_retro` (Rahu and Ketu always),
  `is_combust` (as `/v1/chart/combustion`) and `is_vargottama` (same sign in D1 and D9). With `dignity` this is
  everything a chart needs to mark vakri, ast, vargottama, uchcha and neecha.
- `chart().aspects` returns `planet_aspects`: for each graha (Sun to Saturn) and every other planet, Rahu and Ketu
  included, the `angle` in degrees and the sphuta drishti strength as `virupa` (0 to 60) and `strength_pct`,
  with the special aspects of Mars, Jupiter and Saturn (Brihat Parashara Hora Shastra, chapter 26).
- `chart().divisional` returns `dignity` for each planet (exalted, debilitated, own_sign, friend, neutral, enemy;
  in a varga it is judged by sign alone, for D1 it matches `chart().dignity`), and `reference`, `reference_sign`,
  `lagna_house` for the chart. With `reference=karakamsha` it also returns `atmakaraka`.

## 1.2.0 (2026-11-28)

More control over the Western time-lord methods. Nothing changes for code written against 1.1.0.

- `western().firdaria` takes `diurnal`. Night births follow their own Firdaria order (Moon, Saturn, Jupiter, Mars,
  Sun, Venus, Mercury, then the nodes), so pass `.diurnal(false)` for a night birth. Without it the day order is
  used, as before. `includeAllMajors` lists every major period of the life.
- `western().zodiacalReleasing()` fortune and spirit take `includeAllL1` to list every Level 1 period. Spirit also takes
  `fortuneSign`, so `is_angular` is counted from the Lot of Fortune.

Results from the API (server side, so every SDK version gets them):

- Zodiacal Releasing follows Valens: each sign has its own period (Capricorn 27 years, Aquarius 30), years are
  360 days, `is_lb_peak` marks a period that begins with the Loosing of the Bond and `is_angular` is counted from
  Fortune. New fields `start_utc`, `end_utc` and `fortune_sign`.
- Firdaria sub-periods run in descending Chaldean order, and night births follow Abu Ma'shar's order.
- Muhurta `warnings` is always a list, `[]` when there are none.
- `muhurta().panchakaRahita` returns `dosha_type` ("Panchaka" in the requested language) while Panchaka applies.

## 1.1.0 (2026-11-28)

New methods, on the blocking and the async client, each with its own parameter class. Nothing changes for code
written against 1.0.0, and there is no new dependency.

- `dasha().ashtottari(...)`: the full Ashtottari dasha (108-year cycle of 8 lords) with the balance at birth and
  whether the chart meets the classical conditions. Options `depth` (1-3), `scheme` (`28` default or `27`) and
  `antarStart` (`maha_lord` default or `next_lord`). 10 credits.
- `dasha().ashtottariCurrent(...)`: the Ashtottari mahadasha and antardasha running now, or at `at`. Same options.
  10 credits.
- `chart().arudhaPadas(...)`: the twelve arudha padas (A1 to A12, with AL and UL) and how each was counted. Options
  `exception` (`parashari` default or `none`), `scorpioLord` (`mars` or `ketu`) and `aquariusLord` (`saturn` or
  `rahu`). 10 credits.
- `chart().upapada(...)`: the Upapada Lagna with its lord, the planets in it and the planets that aspect it. Same
  options as `arudhaPadas`. 10 credits.
- `chart().argala(...)`: argala and its obstruction on every house, or on one `house`. Options `includeEighth`,
  `nodeReversal` (`ketu` default, `rahu_ketu` or `none`) and `vipareetaMinMalefics` (default 3). 10 credits.
- `muhurta().vahan(...)`: score a moment for buying a vehicle or its first use. 20 credits.
- `muhurta().bhoomiPujan(...)`: score a moment for ground-breaking or laying a foundation. 20 credits.
- `muhurta().upanayan(...)`: score a moment for the sacred thread ceremony. 20 credits.
- `muhurta().annaprashan(...)`: score a moment for a child's first solid food. Optional `birthDate` and `sex` add a
  note on the child's age. 20 credits.
- `muhurta().vidyarambh(...)`: score a moment for a child's first letters. Optional `birthDate` adds an age note.
  20 credits.
- `muhurta().karnavedha(...)`: score a moment for ear piercing. Optional `birthDate` adds an age note. 20 credits.

**Changes to existing methods** (all optional, nothing to change in your code)

- `muhurta().bestTime(...)` takes the purposes `vyapar`, `yatra`, `vahan` and `bhoomi_pujan`, next to `general`,
  `vivah`, `graha_pravesh` and `naamkaran`, and `MuhurtaBestTimeParams` has a new `direction` option (N, NE, E,
  SE, S, SW, W, NW) for `yatra`.
- `MuhurtaYatraParams` has a `direction` option. When you leave it out, the API no longer assumes travel to the East:
  there is then no direction check.
- Every muhurta score now has `prohibited_by` in its `result`: the classical prohibitions that apply, as English ids
  such as `Bhadra`, `GuruShukraAsta` or `AdhikaMasa`. When the list is not empty, `grade` is `inauspicious` and
  `is_acceptable` is false. `bestTime` never returns a window under a prohibition, so it can return fewer windows
  than `topN`.
- `upanayan`, `annaprashan`, `vidyarambh` and `karnavedha` also return `result.notes`: information such as the
  child's age by tradition or a festival on that day. Notes never change the score.

## 1.0.0 (2026-11-27)

This is the first stable release, of `lifeastroapi-java` and `lifeastroapi-spring-boot-starter`. From 1.0.0 on, a
change that needs a code change on your side only comes with a new major version. There is no new dependency.

- **Clear error for a reply that is not JSON.** Such a reply did not come from the API: a proxy,
  firewall or CDN in between answered, usually with an HTML page. It now throws the exception of
  its HTTP status with code `non_json_response`; the message gives the status and the start of the
  body.
- README: the `non_json_response` error, and for the Spring Boot starter what Spring reports when
  `LIFEASTRO_API_KEY` is not set at startup.

**Changes that may need a code change**

- A 200 reply with a body that is not JSON now throws instead of returning the text.
  Before: the call returned the body as a text `JsonNode`.
  Now: `catch (LifeAstroException e) { if ("non_json_response".equals(e.code())) { /* ... */ } }`
- `numerology().full(...)` requires `dob`, on the blocking and the async client. The API always
  required it. `NumerologyFullParams.builder().build()` throws `IllegalStateException` when `dob`
  is not set.
  Before: `client.numerology().full(NumerologyFullParams.builder().name("Arjun Mehta").build());`
  Now: `client.numerology().full(NumerologyFullParams.builder().dob("1990-01-15").name("Arjun Mehta").build());`
- The `numerology().full()` overload without arguments is gone, on both clients. Pass the
  parameters as in the line above.

## 0.3.0 (2026-11-22)

If you are on 0.1.0 (the last version on Maven Central before this one), this is what you get by
upgrading. The changes listed under 0.2.0 below are part of it too. There is no new dependency. No code change is
needed, unless your code compares `HouseSystem.WHOLE_SIGN.value()` to the text `whole-sign`: it is now `whole_sign`.

- **Your app can now make PDF reports.** Give the SDK the report you got from `client.reports()`
  and it returns a PDF, or the same report as an HTML page. This happens on your machine: the API
  sends the report data only, and nothing is sent back to LifeAstroAPI to make the PDF.
  - All 12 report endpoints, in all 10 languages, looking the same as in the Node.js SDK.
  - Your company name, logo, colours, footer line and watermark, through `Branding`. Names and
    footer text print as you write them, and a blank field counts as not set.
  - Any CSS hex, named, rgb or hsl colour. One too pale to read on paper prints darker in the same
    hue.
  - The watermark is behind the content of every page, also when you print without backgrounds, and
    long text prints smaller to fit.
  - If a field of the report that should be a list holds something else, or a list has a null in
    it, you still get the PDF.
  - The Brihad kundli also has page numbers, your company name at the top of every page, a table of
    contents with the real page of each section, and bookmarks in the report's language. It prints
    in your colours, or in its saffron design without them, at full size, with short sections
    sharing a page.
  - `PdfOptions` work on the reports as well as on your own HTML: each margin, paper size,
    landscape, printing without backgrounds, your own running header and footer, and more time for
    a long report.
  - `ReportHtml` makes the HTML and needs nothing installed. `ReportHtml.A4_PRINT` gives the page
    size and margins if you print it from a web view.
  - `ReportPdf` makes the PDF with Chrome, Chromium or Microsoft Edge, which it finds by itself,
    or with a Gotenberg service you run. Create one and share it between threads.
    `pdf.async()` returns `CompletableFuture`, and cancelling stops the print.
  - It works in Spring Boot: add one `ReportPdf` bean (see the README). The starter never starts a
    browser by itself.
- `HouseSystem.WHOLE_SIGN` sends `whole_sign` (0.1.0: `whole-sign`). The API accepts both, and `fromValue` takes both.
- Punjabi is now a complete language, in the API's texts and in the PDF reports: `Lang.PA.isComplete()` returns `true`.

## 0.2.0 (2026-11-15)

Tagged only; these changes are on Maven Central from 0.3.0.

- New `prashna().kpHorary(PrashnaKpHoraryParams.builder().number(23).lat(...).lon(...).tz(...).date(...).time(...).build())`
  (and on the async client): the KP horary chart for a number from 1 to 249, cast for the moment
  and place of judgement. Returns the horary ascendant (the first degree of that number's part),
  the 12 Placidus cusps with star, sub and sub-sub lords and significators, the planets with KP
  lords and houses, planet significators, the KP 4-step chain and the ruling planets. Uses the
  Krishnamurti ayanamsa unless `ayanamsa` is set. 30 credits. Same method as the Node.js SDK 0.13.0.
- `chart().kpSublord(...)` now also returns the KP ruling planets (`ruling_planets`), and
  `chart().kpHouseSignificator(...)` returns each cusp's significator planets, the houses every
  planet signifies and the 4-step chain (new fields from the API; nothing removed).
- `ChartKpSublordParams.planet` and `ChartKpHouseSignificatorParams.cusp` are no longer required
  by `build()`. The API never read them: it always returns every planet and all 12 cusps. Code
  that sets them keeps working.
- Parameter docs refreshed from the API reference (for example `month` on the monthly horoscope is
  `YYYY-MM`).
- 323 methods (322 endpoints).

## 0.1.0 (2026-11-15)

First release of the official Java SDK.

- `com.lifeastroapi:lifeastroapi-java`: the `LifeAstro` client for Java 17 and later, built with
  `LifeAstro.builder().apiKey(...).baseUrl(...).timeout(...).maxRetries(...).onResponse(...).build()`.
  The API key falls back to the `LIFEASTRO_API_KEY` environment variable. Immutable, thread-safe
  and `AutoCloseable`.
- 322 methods in 23 resource groups (`client.panchang().basic(...)`, `client.chart().planets(...)`,
  `client.western().natal().chart(...)`, ...): one method per endpoint, generated from the same
  manifest as the Node.js SDK 0.10.0, with the Node method names. One exception: Node's
  `dasha.char` is `dasha().chara()` (`char` is a Java keyword).
- A parameter class with a builder per method (`PanchangBasicParams.builder()...build()`), with
  the required values checked in `build()`, `java.time` overloads, `BirthInput` and `Place`
  value types, and the Node SDK's wire names: unprefixed `date` / `time` / `tz` / `lat` / `lon` for
  a chart, `birth.*` for the natal chart of transit-style methods, `boy.*` / `girl.*` for kundli
  matching, `personA.*` / `personB.*` for Western pairs. Moment methods send today's date in the
  given `tz` when `date` is left out. Parameter objects have value equality.
- `lang` on every Vedic method whose response carries names or text, sent as `lang` and `locale`;
  `enum Lang { EN, HI, MR, GU, BN, TE, TA, KN, ML, PA }`. `Ayanamsa` and `HouseSystem` enums.
- Responses as Jackson `JsonNode`, or mapped to your class with the `Class<T>` overload of every
  method. `{ data, meta }` envelopes are unwrapped; `raw(true)` returns the body as received.
- `client.async()`: the same methods returning `CompletableFuture`, with scheduled (non-blocking)
  retry waits and cancellation.
- Unchecked exceptions with `status()`, `code()`, `requestId()` and `body()`:
  `BadRequestException`, `AuthenticationException`, `PaymentRequiredException`,
  `PermissionException`, `NotFoundException`, `RateLimitException` (`retryAfter()`),
  `ServerException`, `LifeAstroConnectionException` and `LifeAstroTimeoutException`, all extending
  `LifeAstroException`.
- Automatic retries with exponential backoff on 408, 425, 429, 500, 502, 503, 504, network errors
  and timeouts, honouring `Retry-After`; per-call `RequestOptions` (timeout, raw body, hook).
- `onResponse` hook (client-level and per call) with a `ResponseInfo` record: status, path,
  request id, credits remaining, rate limit (`RateLimit` with `resetAt` as an `Instant`), cache
  and language. Same behaviour as the Node.js SDK 0.10.0.
- `client.request(path, query, ...)` to call any `/v1/*` endpoint directly.
- Dependencies: the JDK's `java.net.http.HttpClient` and `jackson-databind` (2.21.4, as Spring
  Boot 3.5 manages it). gzip responses are decoded.
- `com.lifeastroapi:lifeastroapi-spring-boot-starter`: Spring Boot 3 auto-configuration of a
  `LifeAstro` bean from `lifeastroapi.api-key`, `lifeastroapi.base-url`, `lifeastroapi.timeout` and
  `lifeastroapi.max-retries` (with IDE metadata); backs off for your own bean, uses the
  application's `ObjectMapper`, applies `LifeAstroBuilderCustomizer` beans,
  `lifeastroapi.enabled=false` to turn it off.
- README: plain Java, Spring Boot and Hibernate / JPA usage.
