// Golden fixtures for the PDF tests (lifeastroapi-java/src/test/resources/com/lifeastroapi/pdf/).
//
// Renders with the Node SDK's TypeScript SOURCE and records, for com.lifeastroapi.pdf:
//   cases.json    inputs + SHA-256 of the HTML: every render call of the Node SDK's own PDF tests,
//                 the website's example responses in all 10 locales and with branding, edge cases
//   text.json     humanize / esc / cleanNarrative of the strings in those inputs
//   numbers.json  String(n), toFixed and rounding, the JavaScript number semantics the templates rely on
//   chart.json    the North Indian chart for every house and every number of planets in it
//   brihad.json   running header/footer, table of contents, section tagging
//   colors.json   colour reading and math, for every accepted and refused form
//   options.json  printOptionsCss and mergeMargin
//   lists.json    every list of those inputs replaced by a value that is not a list: SHA-256 of the HTML
//   nulls.json    every list of those inputs with a null or another wrong item inside it: SHA-256 of the HTML
//   outline.json  addPdfOutline, byte for byte
// Only hashes of the HTML are kept, to keep the fixtures small. The full 432-case comparison with
// complete reports is PdfDeepParityTest, against ../LifeAstroAPI/pdf_work.
//
//   node tool/pdf-goldens.mjs
//
// Environment: LIFEASTRO_NODE_SDK, LIFEASTRO_EXAMPLES. Needs the Node SDK's dev dependencies.
import { createRequire } from "node:module";
import { createHash } from "node:crypto";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const NODE_SDK = resolve(process.env.LIFEASTRO_NODE_SDK ?? join(ROOT, "..", "lifeastroapi-node"));
const EXAMPLES = resolve(
  process.env.LIFEASTRO_EXAMPLES ??
    join(ROOT, "..", "LifeAstroAPI", "LifeAstroApiWebsite", "lib", "generated", "examples.json"),
);
const OUT = join(ROOT, "lifeastroapi-java", "src", "test", "resources", "com", "lifeastroapi", "pdf");
const PDF_DIR = join(NODE_SDK, "src", "pdf");
const esbuild = createRequire(join(NODE_SDK, "package.json"))("esbuild");
const chr = String.fromCodePoint;

const RENDERERS = ["KundliLite", "KundliDetailed", "KundliBrihad", "MatchMaking", "DashaAnalysis",
  "Numerology", "SadeSati", "Varshaphal", "Horoscope", "MangalDosha"];
const LOCALES = ["en", "hi", "mr", "te", "ta", "kn", "ml", "gu", "bn", "pa"];
const BRANDING = {
  companyName: "Acme Astro",
  logoUrl: "https://cdn.example/acme/logo.png",
  primaryColor: "#6b21a8",
  secondaryColor: "#9333ea",
  footerText: "Acme Astro · confidential",
  watermarkText: "SAMPLE",
};

async function load(contents, resolveDir, plugins = []) {
  const built = await esbuild.build({
    stdin: { contents, resolveDir, loader: "ts" },
    bundle: true,
    write: false,
    format: "esm",
    platform: "node",
    plugins,
    logLevel: "error",
  });
  return import("data:text/javascript;base64," + Buffer.from(built.outputFiles[0].text).toString("base64"));
}

// 1. The Node tests' render calls, recorded while the tests run against a stubbed vitest.
globalThis.__pdfCalls = [];
const stubs = {
  name: "pdf-goldens",
  setup(build) {
    build.onResolve({ filter: /^vitest$/ }, () => ({ path: "vitest", namespace: "stub" }));
    build.onLoad({ filter: /.*/, namespace: "stub" }, () => ({
      contents: `
const chain = new Proxy(function () {}, { get: () => chain, apply: () => chain });
const run = (fn) => { try { const r = fn?.(); if (r && typeof r.catch === "function") r.catch(() => {}); } catch {} };
export const describe = (_n, fn) => run(fn);
export const it = (_n, fn) => run(fn);
it.each = () => () => {};
export const test = it;
export const expect = () => chain;
export const vi = chain;
export const beforeAll = () => {}, afterAll = () => {}, beforeEach = () => {}, afterEach = () => {};`,
      loader: "js",
    }));
    build.onResolve({ filter: /src\/pdf\/index\.js$/ }, () => ({ path: "recorder", namespace: "rec" }));
    build.onLoad({ filter: /.*/, namespace: "rec" }, () => ({
      contents: `import * as real from "./index.ts";
export * from "./index.ts";
const rec = (name, fn) => (...args) => {
  globalThis.__pdfCalls.push({ fn: name, args: JSON.parse(JSON.stringify(args.map((a) => a ?? null))) });
  return fn(...args);
};
${RENDERERS.map((n) => `export const render${n}Html = rec("${n}", real.render${n}Html);`).join("\n")}`,
      loader: "js",
      resolveDir: PDF_DIR,
    }));
  },
};
process.on("unhandledRejection", () => {}); // the tests' htmlToPdf cases reject without Puppeteer
for (const test of ["pdf.test.ts", "pdf-south-locales.test.ts"]) {
  await load(readFileSync(join(NODE_SDK, "test", test), "utf8"), join(NODE_SDK, "test"), [stubs]);
}
await new Promise((r) => setTimeout(r, 50)); // let async test bodies settle
const recorded = globalThis.__pdfCalls;

const pdf = await load(
  `export * from "./html.ts";
export { addPdfOutline } from "./outline.ts";
export { brihadHeaderTemplate, brihadFooterTemplate, buildBrihadToc, tagBrihadSectionsForToc } from "./templates/kundliBrihadSections.ts";
export { northIndianChartSvg } from "./templates/northIndianChart.ts";
export { TOC_HEADING } from "./locales.ts";
export * as colors from "./colors.ts";
export { printOptionsCss, mergeMargin } from "./render.ts";
export { brihadPalette, BRIHAD_PDF_MARGIN } from "./templates/kundliBrihadSections.ts";`,
  PDF_DIR,
);
const render = (fn, data, branding) => pdf[`render${fn}Html`](structuredClone(data), branding ?? undefined);
const sha = (value) => createHash("sha256").update(value).digest("hex");

// Each case names an input and, optionally, the fields set on top of it.
const inputs = [];
const inputIndex = new Map();
const cases = [];
const seen = new Set();
function addCase(fn, data, branding = null, set = null) {
  const args = set ? { ...data, ...set } : data;
  const key = fn + JSON.stringify([args, branding]);
  if (seen.has(key)) return;
  seen.add(key);
  const text = JSON.stringify(data);
  if (!inputIndex.has(text)) inputIndex.set(text, inputs.push(data) - 1);
  const html = render(fn, args, branding);
  const c = { id: `${fn}-${cases.length + 1}`, fn, input: inputIndex.get(text) };
  if (set) c.set = set;
  if (branding) c.branding = branding;
  c.sha256 = sha(html);
  c.chars = html.length;
  cases.push(c);
}

for (const c of recorded) addCase(c.fn, c.args[0], c.args[1] ?? null);
// The horoscope reports have no example response: the Node tests' inputs in every locale.
for (const c of recorded.filter((r) => r.fn === "Horoscope")) {
  for (const language of LOCALES) addCase(c.fn, c.args[0], c.args[1] ?? null, { language });
}

// 2. The website's example responses.
const PATHS = {
  KundliLite: "kundli/lite", KundliDetailed: "kundli/detailed", KundliBrihad: "kundli/brihad",
  MatchMaking: "match-making", DashaAnalysis: "dasha-analysis", Numerology: "numerology",
  SadeSati: "sade-sati", Varshaphal: "varshaphal", MangalDosha: "mangal-dosha",
};
if (!existsSync(EXAMPLES)) throw new Error(`examples.json not found at ${EXAMPLES} (set LIFEASTRO_EXAMPLES)`);
const examples = JSON.parse(readFileSync(EXAMPLES, "utf8"));
for (const [fn, path] of Object.entries(PATHS)) {
  const response = examples[`/v1/reports/${path}`]?.response;
  if (!response || typeof response !== "object") continue;
  for (const Locale of LOCALES) addCase(fn, response, null, { Locale });
  addCase(fn, response, BRANDING);
  addCase(fn, response, BRANDING, { Locale: "hi" });
}

// 3. The porting traps: truthiness, key order, number formatting, regexes, dates.
const emoji = chr(0x1f600);
const EDGE = [
  ["KundliLite", {}],
  ["KundliLite", { Subject: { Name: `A—${emoji}—B <&"'>` }, GeneratedAt: "2027-02-28T23:30:00.5+05:30", Ascendant: { pada: 0 } }],
  ["KundliLite", { Subject: { Name: 36.0, BirthDate: 1e21, BirthTime: 1e-7, BirthPlace: 0.1 + 0.2 }, GeneratedAt: "not a date" }],
  ["KundliLite", { Planets: [{ name: "x—" }, { house_num: -0, placement: { pada: null } }], LagnaSummary: 0 }],
  ["KundliLite", { Locale: "xx", Subject: { Name: ` ${chr(0xa0)}—${chr(0x3000)}x , ,y ` } }],
  ["Horoscope", { period: "yearly", rashi: "mesha", panchang: { tithi: "", paksha: "shukla" }, lucky: { number: 0 } }],
  ["Numerology", { driver: 0, conductor: 11, compatible_drivers: [1, 2.5], Subject: { DOB: "" }, dob: "1990-01-15" }],
  ["MatchMaking", { MangalDoshaBoy: { Computed: true, HasDosha: true, Type: "", HousesOccupied: [7, -4, 0] }, Ashtakoota: { Total: 23.5 } }],
  ["MangalDosha", { Locale: "ta", HasDosha: true, Status: "purn", HousesOccupied: [1, -8], MarsPlacement: { sign: "X" } }],
  ["SadeSati", { Locale: "pa", CurrentStatus: { status: "peak" }, Past: [{ DurationYears: 7.25, SignsTraversed: ["a", null, "b"] }] }],
  ["Varshaphal", { TargetYear: 2027, Muntha: { house: 9 }, Locale: "bn" }],
  ["DashaAnalysis", { Locale: "kn", AllMahadashas: [{ Lord: "Sun", DurationY: 6.0 }], ActivePath: null }],
  ["KundliLite", { Branding: { LogoURL: "https://cdn.example/a -> b—c, ,d.png?x=1&y='2'", SecondaryColor: "#12345" } }],
  ["KundliLite", { Branding: { LogoURL: "https://cdn.example/logo.png", SecondaryColor: "hsl(10, 20%, 30%)", FooterText: "f" } }],
  ["Numerology", { name: "Asha Rao", Subject: { Name: "" }, driver: 5, driver_factors: { planet: "Mercury" }, Locale: "ml" }],
  ["Varshaphal", { SolarReturnLocal: "2027-01-15 22:09 IST", SolarReturnISO: "2027-01-15T16:39:17Z" }],
  ["Varshaphal", { SolarReturnLocal: "", SolarReturnISO: "2027-01-15T16:39:17Z" }],
  ["KundliBrihad", {
    Ascendant: { sign: "Aries" },
    Planets: ["Sun", "Moon", "Mars", "Mercury", "Jupiter", "Venus", "Saturn"].map((name, i) => ({ name, house_num: i < 3 ? 3 : i < 5 ? 11 : i < 6 ? 2 : 4 })),
    rajyoga_power: { percent: 5, planets: ["<b>Sun</b>", "Moon & Mars"] },
    kp: { cusps: [{ house: 1 }], planet_significators: [{ key: "Sun", values: ["<i>2</i>", 11] }] },
  }],
  ["KundliBrihad", {
    kp: { cusps: [{ house: 1 }], ruling_planets: { z: "a", 10: "b", 2: "c", "01": "d" }, planet_significators: [{ key: "Sun", values: [2, 11] }] },
    shadbala: [{ total_rupas: 1.005 }, { total_rupas: -0.001 }, { total_rupas: 0.125 }],
    Ascendant: { sign: "Aries" },
    Planets: [{ name: "Sun", house_num: "5" }, { name: "Moon", house_num: 2, retro: true }],
  }],
];
for (const [fn, data] of EDGE) addCase(fn, data);

// Branding: colours, the Brihad palette, watermark sizes, text as written, blank fields.
const API_DEFAULTS = {
  CompanyName: "", LogoURL: "", PrimaryColor: "#1a1a1a", SecondaryColor: "#666666",
  FooterText: "Generated using LifeAstroAPI", WatermarkText: "",
};
const BLANK = { companyName: " ", logoUrl: "\t", primaryColor: "  ", secondaryColor: "\n", footerText: chr(0xa0), watermarkText: chr(0xfeff) };
const JSON_BRAND = {
  CompanyName: "Json Co", LogoURL: "https://j/l.png", PrimaryColor: "#0b5cad",
  SecondaryColor: "#0b6b36", FooterText: "Json footer", WatermarkText: "JSON",
};
const BRANDS = [
  [API_DEFAULTS, null],
  [{ ...API_DEFAULTS, PrimaryColor: "#1A1A1A", SecondaryColor: " #666666 " }, null],
  [API_DEFAULTS, { primaryColor: "#1a1a1a", secondaryColor: "#666666" }],
  [API_DEFAULTS, { primaryColor: "#1a1a1a" }],
  [API_DEFAULTS, { secondaryColor: "#666" }],
  [API_DEFAULTS, { primaryColor: "#0b5cad", secondaryColor: "#0b6b36", watermarkText: "SAMPLE" }],
  [API_DEFAULTS, { secondaryColor: "#0b6b36", watermarkText: "CONFIDENTIAL" }],
  [{ ...API_DEFAULTS, PrimaryColor: "RebeccaPurple" }, { watermarkText: "DRAFT FOR REVIEW ONLY" }],
  [JSON_BRAND, BLANK],
  [JSON_BRAND, null],
  [null, BLANK],
  [null, { primaryColor: "#ffe14d", secondaryColor: "rgba(255, 230, 0, .4)", watermarkText: "x".repeat(500) }],
  [null, { primaryColor: "hsl(210, 100%, 50%)", watermarkText: `${emoji.repeat(9)} ${chr(0x3000)}நகல்` }],
  [null, { primaryColor: "transparent", secondaryColor: "rgb(1.2.3, 4, 5)", watermarkText: "  पूर्वावलोकन\nप्रति  " }],
  [null, { primaryColor: "constructor", secondaryColor: "#12345", logoUrl: "//cdn.example/l.png" }],
  [null, { companyName: "Acme — Astro -> Pune, ,Ltd", footerText: "© Acme — <private> 'x'", logoUrl: " //cdn.example/a--b.png " }],
];
for (const [report, caller] of BRANDS) {
  for (const fn of RENDERERS) {
    if (fn === "KundliBrihad" || fn === "KundliLite" || cases.length % 7 === 0 || report === API_DEFAULTS) {
      addCase(fn, report ? { Branding: report } : {}, caller);
    }
  }
}

// Values named like Object properties, the API's English codes, and the section classes.
for (const v of ["constructor", "__proto__", "toString", "valueOf"]) {
  for (const Locale of ["en", "te"]) {
    addCase("MangalDosha", { Locale, Status: v, HasDosha: true, HousesOccupied: [7] });
    addCase("MatchMaking", { Locale, Ashtakoota: { Verdict: v } });
    addCase("SadeSati", { Locale, CurrentStatus: { status: v } });
    addCase("Numerology", { Locale, driver: 3, driver_factors: { planet: v, day: v } });
    addCase("DashaAnalysis", { Locale, AllMahadashas: [{ Lord: v }] });
    addCase("KundliBrihad", {
      Locale, Ascendant: { sign: "Aries" }, Planets: [{ name_en: v, name: v, house_num: 1 }],
      Houses: [{ HouseNum: v }], Remedies: [{ Category: v }],
      maitri: { order: [v], naisargik: [{ planet: "Sun", relations: {} }] },
    });
  }
}
for (const Category of ["graha_shanti", "charity", "Graha_Shanti", "graha shanti", "x1_y", "_a", "a__b", "a_b_c", "दान"]) {
  addCase("KundliBrihad", { Remedies: [{ Title: "A", Category, Description: "D" }] });
}
addCase("KundliBrihad", {
  maitri: { order: ["Sun", "Moon"], tatkalik: [{ planet: "Sun", relations: { Sun: "TempFriend", Moon: "TempEnemy" } }] },
});
for (const rows of [0, 2, 3]) {
  addCase("KundliBrihad", { rajyoga_power: { percent: 50, swarnim_kaal: Array(rows).fill({ lord: "Moon" }) } });
}
for (const body of ["", "Pray."]) addCase("KundliBrihad", { ishta_devata: { deity: "Vishnu", body } });
for (const Locale of LOCALES) {
  addCase("MangalDosha", { Locale, HasDosha: false, Status: "none", HousesOccupied: null });
  addCase("MangalDosha", { Locale, HasDosha: false, Status: "none", HousesOccupied: [] });
  addCase("KundliBrihad", { Locale, gems: { stones: [{ stone: "x" }] }, avakahada: { paya: "p" }, panchang: { tithi: "t" } });
}
// A locale that names something every object has, and a timestamp without a zone (UTC, on any machine).
for (const fn of RENDERERS) {
  const localeKey = fn === "Horoscope" ? "language" : "Locale";
  addCase(fn, { [localeKey]: "toString", GeneratedAt: "2027-01-15T23:30:00.5" });
  addCase(fn, { [localeKey]: "constructor", SolarReturnISO: "2027-03-28T02:30" });
  addCase(fn, { GeneratedAt: "2027-01-15 23:30:00.5", SolarReturnISO: "2027-03-28t02:30" });
}

// A null inside a list: the Node test's cases, a null in each place, nested lists and the depth cap (32).
let deep = [1, null];
for (let i = 0; i < 40; i++) deep = [deep];
for (const [fn, data] of [
  ["KundliBrihad", { Planets: [null] }],
  ["KundliBrihad", { Planets: ["x", null] }],
  ["KundliBrihad", { Planets: [7, null] }],
  ["KundliBrihad", { narrative_chapters: [{ key: "outlook" }, null] }],
  ["KundliDetailed", { Planets: [{}, null] }],
  ["DashaAnalysis", { AllMahadashas: [null] }],
  ["Horoscope", { slow_movers: [null] }],
  ["KundliBrihad", { Planets: [null, { name: "Sun", house_num: 1 }], Ascendant: { sign: "Aries" } }],
  ["KundliBrihad", { ashtakavarga: { sav: [null, 2, null, 4] }, kp: { cusps: [{ house: 1 }, null], planet_significators: [{ key: "Sun", values: [null, 2, null, false] }] } }],
  ["KundliLite", { Planets: [{ name: "Sun" }], Extra: deep }],
  ["MatchMaking", { MangalDoshaBoy: { Computed: true, HasDosha: true, HousesOccupied: [null, 7, null, -2] } }],
  ["SadeSati", { Past: [null, { SignsTraversed: [null, "a", null] }] }],
]) addCase(fn, data);

mkdirSync(OUT, { recursive: true });
const lines = (rows) => `[\n${rows.map((row) => JSON.stringify(row)).join(",\n")}\n]`;
writeFileSync(join(OUT, "cases.json"), `{"inputs":${lines(inputs)},\n"cases":${lines(cases)}}\n`);

// A field that should be a list and is not: one place for every shape of path, per renderer.
const NOT_LISTS = ["1, 5", { a: 1 }, 7];
const listRows = [];
const shapes = new Set();
for (const [at, c] of cases.entries()) {
  if (c.branding) continue;
  const data = c.set ? { ...inputs[c.input], ...c.set } : inputs[c.input];
  const lists = (value, path, shape) => {
    if (!value || typeof value !== "object") return;
    if (Array.isArray(value) && path.length && !shapes.has(c.fn + shape)) {
      shapes.add(c.fn + shape);
      for (const [i, wrong] of NOT_LISTS.entries()) {
        const copy = structuredClone(data);
        let parent = copy;
        for (const key of path.slice(0, -1)) parent = parent[key];
        parent[path.at(-1)] = wrong;
        listRows.push([at, path, i, sha(render(c.fn, copy))]);
      }
    }
    for (const [key, item] of Object.entries(value)) {
      const list = Array.isArray(value);
      lists(item, [...path, list ? Number(key) : key], shape + (list ? "[]" : `.${key}`));
    }
  };
  lists(data, [], "");
}
writeFileSync(join(OUT, "lists.json"), `{"values":${JSON.stringify(NOT_LISTS)},\n"rows":${lines(listRows)}}\n`);

// A wrong item inside a list, for the first place of every shape of path, per renderer.
const ITEM_EDITS = [["append", [null]], ["append", ["x"]], ["append", [7]], ["prepend", [null]], ["replace", [null]],
  ["replace", ["x", null]], ["replace", [7, null]], ["replace", [true, null, "x"]], ["replace", [[null]]]];
const nullRows = [];
const itemShapes = new Set();
for (const [at, c] of cases.entries()) {
  if (c.branding) continue;
  const data = c.set ? { ...inputs[c.input], ...c.set } : inputs[c.input];
  const visit = (value, path, shape) => {
    if (!value || typeof value !== "object" || path.length > 30) return;
    const list = Array.isArray(value);
    if (list && path.length && !itemShapes.has(c.fn + shape)) {
      itemShapes.add(c.fn + shape);
      for (const [i, [how, items]] of ITEM_EDITS.entries()) {
        const copy = structuredClone(data);
        let target = copy;
        for (const key of path) target = target[key];
        if (how === "replace") target.length = 0;
        if (how === "prepend") target.unshift(...structuredClone(items));
        else target.push(...structuredClone(items));
        nullRows.push([at, path, i, sha(render(c.fn, copy))]);
      }
    }
    for (const [key, item] of Object.entries(value)) {
      visit(item, [...path, list ? Number(key) : key], shape + (list ? "[]" : `.${key}`));
    }
  };
  visit(data, [], "");
}
writeFileSync(join(OUT, "nulls.json"), `{"edits":${JSON.stringify(ITEM_EDITS)},\n"rows":${lines(nullRows)}}\n`);

// Text helpers: only what differs from the string itself is written.
const strings = new Set();
const walk = (v) => {
  if (typeof v === "string") strings.add(v);
  else if (v && typeof v === "object") Object.values(v).forEach(walk);
};
for (const input of inputs) walk(input);
for (const s of [
  "A — B", "x – y", "a -> b => c", "—", " – ", "word —", "— word", "word —\n", "a , , b", "(, x ,)",
  `a—${emoji}—b`, `${emoji}—x—${emoji}`, `${chr(0xfeff)} x ${chr(0x2028)}`, "a—b—c", "x,\n",
  "In Vedic astrology the chart is read on three levels: birth, dasha and transit. It is about guidance.",
  "the native's career; The native is calm; native's luck; native; natives; énative",
  "जातक की कुंडली में जातक को लाभ। जातक", "जातकाच्या जीवनात जातकाला यश जातक",
  "वैदिक ज्योतिष में तीन स्तरों पर देखते हैं। यह दिशा देने वाला शास्त्र है। शेष",
]) strings.add(s);
const text = [...strings].sort().map((s) => {
  const row = { s };
  if (pdf.humanize(s) !== s) row.humanize = pdf.humanize(s);
  if (pdf.esc(s) !== s) row.esc = pdf.esc(s);
  for (const locale of LOCALES) {
    const clean = pdf.cleanNarrative(s, locale);
    if (clean !== s) (row.clean ??= {})[locale] = clean;
  }
  return row;
});
writeFileSync(join(OUT, "text.json"), `${lines(text)}\n`);

const numbers = [0, -0, 1, 36, -1, 0.1 + 0.2, 1 / 3, 1.005, 2.675, 0.125, 0.25, -0.01, 1e21, 999999999999999900000,
  1e23, 2e22, 1e-6, 1e-7, 5e-324, 2.2250738585072014e-308, 2 ** 53, 2 ** 60, 2e-3, 123.456, 9.95, 19.076, 0.045];
let seed = 20261122;
const random = () => ((seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 2 ** 32);
for (let i = 0; i < 150; i++) {
  numbers.push(Math.round(random() * 100000) / 1000);
  numbers.push((random() < 0.5 ? -1 : 1) * random() * 2 ** Math.floor(random() * 120 - 50));
}
numbers.push(0.49999999999999994, 0.5, -0.5, -1.5, 2.5, -2.5, 0.05, 0.15, 10.25, 88.05, -3.05, 4503599627370495.5);
writeFileSync(join(OUT, "numbers.json"), `${lines(numbers.map((n) => [
  Object.is(n, -0) ? "-0.0" : String(n), String(n), n.toFixed(0), n.toFixed(1), n.toFixed(2),
  String(Math.round(n * 10) / 10), String(Math.round(n)),
]))}\n`);

// The chart: each house (so each cell shape) with 1 to 12 planets, and a chart with every house in use.
const LABELS = ["Su", "Mo", "Ma", "Me", "Ju", "Ve", "Sa", "Ra", "Ke", "Ur", "Ne", "Pl"];
const charts = [];
for (let house = 1; house <= 12; house++) {
  for (let count = 1; count <= LABELS.length; count++) charts.push({ houses: Array(count).fill(house) });
}
charts.push({ houses: [1, 2, 2, 3, 3, 3, 5, 6, 8, 9, 11, 12] }, { houses: [] });
writeFileSync(join(OUT, "chart.json"), `${JSON.stringify({
  labels: LABELS,
  charts: charts.map((c, i) => ({
    ...c,
    lagna: i % 12,
    sha256: sha(pdf.northIndianChartSvg({
      lagnaSignIndex: i % 12,
      planets: c.houses.map((house, j) => ({ label: LABELS[j], house })),
    })),
  })),
  objectPrototype: Object.getOwnPropertyNames(Object.prototype).sort(),
})}\n`);

// Brihad helpers.
const tocEntries = [
  { title: "Part 1: Birth Details", page: 3 },
  { title: "Planets & <Houses>", page: 7 },
  { title: "भाग 2: दशा", page: 12 },
];
const brihad = {
  branding: BRANDING,
  margins: pdf.BRIHAD_PDF_MARGIN,
  templates: [[null, null], [null, BRANDING], [{ CompanyName: "Acme & Co", FooterText: "www.acme.example" }, null],
    [{ FooterText: "" }, null], ...BRANDS].map(([report, caller]) => ({
    report,
    caller,
    palette: pdf.brihadPalette(report ?? undefined, caller ?? undefined) ?? null,
    header: pdf.brihadHeaderTemplate(report ?? undefined, caller ?? undefined),
    footer: pdf.brihadFooterTemplate(report ?? undefined, caller ?? undefined),
  })),
  tocEntries,
  toc: LOCALES.map((locale) => ({
    locale,
    heading: pdf.TOC_HEADING[locale],
    html: pdf.buildBrihadToc(tocEntries, pdf.TOC_HEADING[locale]),
  })),
  tagged: cases.filter((c) => c.fn === "KundliBrihad").map((c) => {
    const args = c.set ? { ...inputs[c.input], ...c.set } : inputs[c.input];
    const { html, titles } = pdf.tagBrihadSectionsForToc(render(c.fn, args, c.branding));
    return { id: c.id, sha256: sha(html), titles };
  }),
};
writeFileSync(join(OUT, "brihad.json"), `${JSON.stringify(brihad, null, 1)}\n`);

// Colours: every form, and a grid over the whole cube. The contrasts are compared to 1e-12 only:
// Math.pow may differ in the last bit between platforms, and no colour lies within 1e-7 of a
// threshold (3, 4.5, 5.2), so that cannot change a printed colour.
const C = pdf.colors;
const FORMS = ["", "  ", "#0B5CAD", "#05a", "#05af", "#0b5cadff", "#0b5cad80", "#0000", "#12345", "#1234567", "#GGG",
  " #0b5cad ", `${chr(0xa0)}#05a${chr(0xfeff)}`, "RebeccaPurple", "rebeccapurple", "LIGHTGOLDENRODYELLOW", "Tan",
  "constructor", "toString", "inherit", "transparent", "notacolour", "re d", `IND${chr(0x130)}GO`, `pin${chr(0x212a)}`,
  "rgb(11, 92, 173)", "rgb(11 92 173)", "rgba(0,0,0,0.5)", "rgba(0,0,0,0)", "rgb(1,2)", "rgb(1.2.3, 4, 5)", "rgb(1., 2, 3)",
  "rgb(.5, 2.5, 3.5)", "rgb(300, 2, 3)", "rgb(100%, 0%, 0%)", "rgb(50%,50%,50%)", "rgb(1, 2 / 50%)", "rgb(1 2 3 / 50%)",
  `rgb(1,${chr(0x3000)}2,3)`, `rgb(${chr(0x967)},2,3)`, "RGB(1,2,3)", "hsl(210, 100%, 50%)", "hsla(0, 0%, 50%, 25%)",
  "hsl(1,2,3)", "hsl(370, 40%, 60%)", "hsl(59.9 100% 50%)", "hsl(10%, 2%, 3%)", "#ffe14d", "#767676", "#949494", "#959595",
  "#abc\n", `#05a${" ".repeat(70)}`, `rgb(${" ".repeat(55)}1,2,3)`, `${" ".repeat(70)}red`, "red}body{display:none"];
for (let i = 0; i < 150; i++) {
  const [a, b, c] = [random() * 255, random() * 255, random() * 255].map((n) => n.toFixed(i % 3));
  FORMS.push(`rgb(${a}, ${b}, ${c})`, `rgba(${a},${b},${c},${random().toFixed(2)})`,
    `hsl(${a}, ${(b / 2.55).toFixed(1)}%, ${(c / 2.55).toFixed(1)}%)`);
}
const grid = [];
const contrasts = [];
for (let r = 0; r < 256; r += 15) {
  for (let g = 0; g < 256; g += 15) {
    for (let b = 0; b < 256; b += 15) {
      const rgb = [r, g, b];
      grid.push([C.toHex(rgb), [3, 4.5, 5.2].map((min) => C.contrastOnWhite(rgb) >= min).join(","), C.toHex(C.darkenToContrast(rgb, 4.5)),
        C.toHex(C.darkenToContrast(rgb, 5.2)), C.toHex(C.tintOnWhite(rgb, 5)), C.toHex(C.tintOnWhite(rgb, 3)),
        C.toHex(C.tintOnWhite(rgb, 25)), C.seeThrough(rgb)].join(" "));
    }
  }
}
for (let c = 0; c < 256; c++) contrasts.push(C.contrastOnWhite([c, c, c]));
writeFileSync(join(OUT, "colors.json"), `${JSON.stringify({
  grid: sha(grid.join("\n")),
  contrasts: contrasts.map((v) => Number(v.toPrecision(14))),
  forms: FORMS.map((value) => [value, C.parseColor(value) ?? null, C.printableColor(value, "#1a1a1a")]),
})}\n`);

// The print options. A distinct style sheet is written once.
const css = [];
const optionRows = [];
const MARGINS = [null, { top: "40mm", left: "0" }, { top: " 12 ", right: ".5IN", bottom: " ", left: "1.25Cm" },
  { bottom: "007PX" }, { top: chr(0xa0), left: `${chr(0xfeff)}3mm` }];
for (const format of ["A4", "A3", "A5", "Letter", "Legal", "Tabloid"]) {
  for (const landscape of [false, true]) {
    for (const prefer of [null, true, false]) {
      for (const background of [true, false]) {
        for (const show of [null, true, false]) {
          for (const footer of [null, "", "<b>x</b>"]) {
            const margin = MARGINS[optionRows.length % MARGINS.length];
            const text = pdf.printOptionsCss({
              format, landscape, printBackground: background,
              preferCSSPageSize: prefer ?? undefined, displayHeaderFooter: show ?? undefined,
              footerTemplate: footer ?? undefined, margin: margin ?? undefined,
            });
            if (!css.includes(text)) css.push(text);
            optionRows.push([format, landscape, prefer, background, show, footer, optionRows.length % MARGINS.length,
              css.indexOf(text)]);
          }
        }
      }
    }
  }
}
writeFileSync(join(OUT, "options.json"), `${JSON.stringify({
  margins: MARGINS,
  css,
  rows: optionRows,
  merged: MARGINS.map((margin) => pdf.mergeMargin(pdf.BRIHAD_PDF_MARGIN, margin ?? undefined)),
})}\n`);

// addPdfOutline on a three-page PDF shaped like Chromium's.
// The catalog holds bytes 0x80-0x9f, which windows-1252 would change, and the trailer names /Info.
const binary = Array.from({ length: 32 }, (_, i) => chr(0x80 + i)).join("");
const objects = [`<< /Type /Catalog /Pages 2 0 R /Lang (${binary}) >>`,
  "<< /Type /Pages /Kids [3 0 R 4 0 R 5 0 R] /Count 3 >>",
  ...[3, 4, 5].map(() => "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >>"),
  "<< /Title (Kundli) >>"];
let body = "%PDF-1.4\n";
const offsets = objects.map((object, i) => {
  const at = body.length;
  body += `${i + 1} 0 obj\n${object}\nendobj\n`;
  return at;
});
const xref = body.length;
body += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n${offsets.map((at) => `${String(at).padStart(10, "0")} 00000 n \n`).join("")}`;
const withoutInfo = `${body}trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xref}\n%%EOF\n`;
body += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R /Info 6 0 R >>\nstartxref\n${xref}\n%%EOF\n`;
const outlines = [
  [{ title: "Part 1", page: 1, level: 1 }, { title: "Section 1.1", page: 2, level: 2 }],
  [{ title: "भाग 1 — आधार", page: 1, level: 1 }, { title: `(${emoji}) \\ (x)`, page: 99, level: 2 },
    { title: "   ", page: 2, level: 2 }, { title: "C", page: 0, level: 3 }, { title: "ਭਾਗ 2", page: 2, level: 1 }],
  [{ title: "nested first", page: 3, level: 2 }, { title: "then top", page: 1, level: 1 }],
  // Every Malayalam letter has the byte 0x0d; U+0D0A has 0x0d 0x0a, U+0A0D and U+200A have 0x0a.
  [{ title: "ഭാഗം 1: അടിസ്ഥാനം", page: 1, level: 1 }, { title: `${chr(0xd0a)} ${chr(0xa0d)} x${chr(0x200a)}y`, page: 2, level: 2 }],
].flatMap((items) => [body, withoutInfo].map((source) => ({
  items,
  info: source === body,
  sha256: sha(pdf.addPdfOutline(new Uint8Array(Buffer.from(source, "latin1")), items)),
})));
const base64 = (text) => Buffer.from(text, "latin1").toString("base64");
writeFileSync(join(OUT, "outline.json"),
  `${JSON.stringify({ pdf: base64(body), pdfWithoutInfo: base64(withoutInfo), outlines }, null, 1)}\n`);

console.log(`${listRows.length} malformed lists, ${nullRows.length} malformed items, ${cases.length} cases on ${inputs.length} inputs (${recorded.length} Node test calls), ` +
  `${text.length} text rows, ${numbers.length} numbers, ${outlines.length} outlines`);
