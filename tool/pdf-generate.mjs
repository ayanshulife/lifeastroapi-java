// Generates the Java report templates from the Node.js SDK's TypeScript templates
// (lifeastroapi-node/src/pdf), so both SDKs render byte-identical HTML.
//
//   node tool/pdf-generate.mjs            write lifeastroapi-java/src/main/java/com/lifeastroapi/pdf/*
//   node tool/pdf-generate.mjs --check    fail when a generated file is not up to date
//
// Functions are translated statement by statement to Java that calls the JavaScript semantics in
// Js.java (truthiness, ?? and ||, String(x), toFixed, regex dialect). Constant tables (labels, CSS,
// glyphs) are evaluated by Node and written as Java literals, so no Indic text is retyped.
// Anything the translator does not know stops the script with the file and line: extend it then,
// and run tool/pdf-goldens.mjs and the tests afterwards.
//
// Environment: LIFEASTRO_NODE_SDK (default ../lifeastroapi-node, with its dev dependencies).
import { createRequire } from "node:module";
import { readFileSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const NODE_SDK = resolve(process.env.LIFEASTRO_NODE_SDK ?? join(ROOT, "..", "lifeastroapi-node"));
const OUT = join(ROOT, "lifeastroapi-java", "src", "main", "java", "com", "lifeastroapi", "pdf");
const require = createRequire(join(NODE_SDK, "package.json"));
const ts = require("typescript");
const esbuild = require("esbuild");
const K = ts.SyntaxKind;

// TypeScript file -> Java class.
const MODULES = {
  "shared.ts": "Shared",
  "colors.ts": "Colors",
  "locales.ts": "Locales",
  "templates/northIndianChart.ts": "NorthIndianChart",
  "templates/planetGlyphs.ts": "PlanetGlyphs",
  "templates/kundliBrihadSections.ts": "BrihadSections",
  "templates/kundliBrihad.ts": "KundliBrihadTemplate",
  "templates/kundliLite.ts": "KundliLiteTemplate",
  "templates/kundliDetailed.ts": "KundliDetailedTemplate",
  "templates/matchMaking.ts": "MatchMakingTemplate",
  "templates/dashaAnalysis.ts": "DashaAnalysisTemplate",
  "templates/numerology.ts": "NumerologyTemplate",
  "templates/sadeSati.ts": "SadeSatiTemplate",
  "templates/mangalDosha.ts": "MangalDoshaTemplate",
  "templates/varshaphal.ts": "VarshaphalTemplate",
  "templates/horoscope.ts": "HoroscopeTemplate",
};
// Constants that the hand-written Java reads (others are written only when a template uses them).
const JAVA_READS = ["TOC_HEADING", "PART_PREFIX_RE", "BRIHAD_PDF_MARGIN"];

const JAVA_WORDS = new Set(
  ("abstract assert boolean break byte case catch char class const continue default do double else enum extends final " +
    "finally float for goto if implements import instanceof int interface long native new package private protected " +
    "public return short static strictfp super switch synchronized this throw throws transient try void volatile while " +
    "true false null var record yield sealed permits _").split(" "),
);

const paths = Object.keys(MODULES).map((m) => join(NODE_SDK, "src", "pdf", m));
const program = ts.createProgram(paths, {
  target: ts.ScriptTarget.ES2022,
  module: ts.ModuleKind.NodeNext,
  moduleResolution: ts.ModuleResolutionKind.NodeNext,
  strict: true,
  noEmit: true,
  types: [],
});
const checker = program.getTypeChecker();

function fail(node, what) {
  const sf = node.getSourceFile();
  const { line } = sf.getLineAndCharacterOfPosition(node.getStart());
  throw new Error(`${sf.fileName}:${line + 1}: ${what}: ${node.getText().slice(0, 160)}`);
}

// ---- The top level of every module

const modules = [];
const tops = new Map(); // symbol -> { node, name, module, ... }
for (const [i, path] of paths.entries()) {
  const sf = program.getSourceFile(path);
  const mod = { path, rel: Object.keys(MODULES)[i], cls: Object.values(MODULES)[i], fns: [], consts: [] };
  for (const st of sf.statements) {
    if (ts.isFunctionDeclaration(st) && st.body) {
      const top = { type: "fn", node: st, name: st.name.text, mod, returns: "O" };
      mod.fns.push(top);
      tops.set(checker.getSymbolAtLocation(st.name), top);
    } else if (ts.isVariableStatement(st)) {
      for (const d of st.declarationList.declarations) {
        if (d.initializer && ts.isArrowFunction(d.initializer)) {
          // const f = (...) => ...: a function.
          const top = { type: "fn", node: d.initializer, name: d.name.getText(), mod, returns: "O" };
          mod.fns.push(top);
          tops.set(checker.getSymbolAtLocation(d.name), top);
          continue;
        }
        const top = { type: "const", node: d, name: d.name.getText(), mod };
        mod.consts.push(top);
        tops.set(checker.getSymbolAtLocation(d.name), top);
      }
    }
  }
  // The constants' values, evaluated from the source (nothing is written into the Node repo).
  const names = mod.consts.map((c) => c.name);
  const built = await esbuild.build({
    stdin: {
      contents: `${readFileSync(path, "utf8")}\nexport const __values = { ${names.join(", ")} };\n`,
      resolveDir: dirname(path),
      loader: "ts",
    },
    bundle: true,
    write: false,
    format: "esm",
    platform: "node",
    logLevel: "error",
  });
  const evaluated = await import("data:text/javascript;base64," + Buffer.from(built.outputFiles[0].text).toString("base64"));
  for (const c of mod.consts) c.value = evaluated.__values[c.name];
  modules.push(mod);
}

const isPlainData = (v) =>
  typeof v === "string" || typeof v === "number" || typeof v === "boolean" ||
  (Array.isArray(v) && v.every(isPlainData)) ||
  (!!v && Object.getPrototypeOf(v) === Object.prototype && Object.values(v).every(isPlainData));

function constKind(c) {
  if (c.value instanceof RegExp) return "R";
  return { string: "S", number: "N", boolean: "B" }[typeof c.value] ?? "O";
}

// ---- Literals

const INVISIBLE =
  /[\u0000-\u001f\u007f-\u00a0\u00ad\u1680\u2000-\u200f\u2028-\u202f\u205f-\u206f\u3000\ufeff\ud800-\udfff]/g;
function quote(s) {
  let body = "";
  // Escape per code point, so surrogate pairs (emoji) stay readable and lone surrogates are escaped.
  for (const ch of s) {
    if (ch === "\\") body += "\\\\";
    else if (ch === '"') body += '\\"';
    else if (ch === "\n") body += "\\n";
    else if (ch === "\t") body += "\\t";
    else if (ch === "\r") body += "\\r";
    else if (ch.length === 1) body += ch.replace(INVISIBLE, (c) => "\\u" + c.charCodeAt(0).toString(16).padStart(4, "0"));
    else body += ch;
  }
  return `"${body}"`;
}

/** A string as Java source: one literal per line, and never more than javac's 64 KB per constant. */
function stringLiteral(s, indent = "            ") {
  if (s.length > 12000) {
    const parts = [];
    for (let at = 0; at < s.length; ) {
      let end = Math.min(s.length, at + 12000);
      const line = s.lastIndexOf("\n", end - 1);
      if (end < s.length && line > at) end = line + 1; // a part ends with a line
      if (end < s.length && /[\ud800-\udbff]/.test(s[end - 1])) end--;
      parts.push(stringLiteral(s.slice(at, end), indent));
      at = end;
    }
    return `Js.cat(\n${indent}${parts.join(`,\n${indent}`)})`;
  }
  const lines = s.split(/(?<=\n)/);
  if (lines.length < 2) return quote(s);
  return `(${lines.map(quote).join(`\n${indent}+ `)})`;
}

function number(n) {
  if (!Number.isFinite(n)) throw new Error(`cannot write the number ${n}`);
  return `${n}d`;
}

// ---- JavaScript regex -> java.util.regex

const WS = "\u0001"; // stands for Js.WS, JavaScript's \\s
const WORD_BOUNDARY = "(?:(?<=[A-Za-z0-9_])(?![A-Za-z0-9_])|(?<![A-Za-z0-9_])(?=[A-Za-z0-9_]))";

function javaPattern(src, flags) {
  if (/[^gi]/.test(flags)) throw new Error(`unsupported regex flags /${src}/${flags}`);
  let out = "";
  let inClass = false;
  for (let i = 0; i < src.length; i++) {
    const c = src[i];
    if (c === "\\") {
      const n = src[++i];
      if (inClass && src.slice(i - 1, i + 3) === "\\s\\S") {
        // [\s\S] is "any character" in both engines.
        out += "\\s\\S";
        i += 2;
      } else if (n === "s") out += inClass ? WS : `[${WS}]`;
      else if (n === "S") {
        if (inClass) throw new Error(`\\S inside a class: /${src}/`);
        out += `[^${WS}]`;
      } else if (n === "b" && !inClass) out += WORD_BOUNDARY; // Java 17's \b is Unicode-aware, JS's is ASCII
      else if (n === "B") throw new Error(`\\B: /${src}/`);
      else out += "\\" + n;
    } else if (inClass) {
      if (c === "]") inClass = false;
      out += c === "[" ? "\\[" : c === "&" && src[i + 1] === "&" ? "\\&" : c;
    } else if (c === "[") {
      inClass = true;
      out += c;
      if (src[i + 1] === "^") out += src[++i];
    } else if (c === "$") out += "(?![\\s\\S])"; // Java's $ also matches before a final newline
    else if (c === ".") out += "[^\\n\\r\\u2028\\u2029]";
    else out += c;
  }
  return out;
}

/**
 * Texts of which every match contains one, so a string with none of them skips the regex (several
 * patterns are quadratic on long white space or narrative bodies). Empty when there are none.
 */
function requiredTexts(src, flags) {
  if (flags.includes("i")) return [];
  const quant = (i) => {
    const m = /^(?:[?*+]|\{(\d+)(?:,\d*)?\})\??/.exec(src.slice(i));
    if (!m) return { optional: false, length: 0 };
    return { optional: m[0][0] === "?" || m[0][0] === "*" || m[1] === "0", length: m[0].length };
  };
  // The most selective: the fewest texts, then the longest.
  const score = (set) => Math.min(...set.map((t) => t.length)) - set.length * 1000;
  const best = (sets) => sets.reduce((a, b) => (!a || score(b) > score(a) ? b : a), null);
  function sequence(from) {
    const branches = [];
    let here = [];
    let run = "";
    const end = () => {
      if (run) here.push([run]);
      run = "";
    };
    let i = from;
    while (i < src.length && src[i] !== ")") {
      const c = src[i];
      let literal = null;
      let inner = null;
      if (c === "|") {
        end();
        branches.push(best(here));
        here = [];
      } else if (c === "[") {
        const start = ++i;
        let simple = src[i] !== "^";
        for (; src[i] !== "]"; i++) {
          if (src[i] === "\\") {
            i++;
            simple = false;
          } else if (src[i] === "-" && i > start && src[i + 1] !== "]") simple = false;
        }
        const chars = [...src.slice(start, i)];
        if (simple && chars.length <= 6 && chars.every((x) => x.length === 1)) inner = chars;
      } else if (c === "(") {
        let start = i + 1;
        let use = true;
        if (src[start] === "?") {
          use = src[start + 1] === ":";
          start += 2;
        }
        const r = sequence(start);
        inner = use ? r.found : null;
        i = r.end;
      } else if (c === "\\") {
        const n = src[++i];
        if (n === "n") literal = "\n";
        else if (n === "u") {
          literal = String.fromCharCode(parseInt(src.slice(i + 1, i + 5), 16));
          i += 4;
        } else if (!/[A-Za-z0-9]/.test(n)) literal = n;
      } else if (!"^$.".includes(c)) literal = c;
      i++;
      const q = quant(i);
      i += q.length;
      if (literal !== null && !q.optional) {
        run += literal;
        if (q.length) end();
      } else {
        end();
        if (inner && !q.optional) here.push(inner);
      }
    }
    end();
    branches.push(best(here));
    return { found: branches.every(Boolean) ? [...new Set(branches.flat())] : null, end: i };
  }
  return sequence(0).found ?? [];
}

function regexLiteral(src, flags) {
  const args = [
    quote(javaPattern(src, flags)).split(quote(WS).slice(1, -1)).join('" + Js.WS + "').replace(/^"" \+ | \+ ""$/g, ""),
    String(flags.includes("g")),
    String(flags.includes("i")),
    // Without /u, \S matches one UTF-16 code unit in JavaScript, a whole code point in Java.
    String(src.includes("\\S") && !src.includes("[\\s\\S]")),
    ...requiredTexts(src, flags).map(quote),
  ];
  return `Js.re(${args.join(", ")})`;
}

// ---- Translation

const JAVA_TYPE = { O: "Object", S: "String", B: "boolean", N: "double", R: "Js.Re", F0: "Js.F0", F1: "Js.F1", F2: "Js.F2", F3: "Js.F3" };
const commaList = (items) =>
  items.length > 4 && items.join(", ").length > 110 ? `\n${items.join(",\n")}` : items.join(", ");
const joinKinds = (kinds) => (kinds.length && kinds.every((k) => k === kinds[0]) ? kinds[0] : "O");
const isFnKind = (k) => /^F\d$/.test(k);

function functionArity(node) {
  const type = checker.getNonNullableType(checker.getTypeAtLocation(node));
  const sigs = type.getCallSignatures();
  if (!sigs.length) return null;
  const n = sigs[0].parameters.length;
  if (n > 3) fail(node, "a function value with more than 3 parameters");
  return n;
}

function unwrap(n) {
  while (
    ts.isParenthesizedExpression(n) || ts.isAsExpression(n) || ts.isNonNullExpression(n) ||
    ts.isTypeAssertionExpression(n) || ts.isSatisfiesExpression(n)
  ) n = n.expression;
  return n;
}

/** `=`, `+=` and `??=`. */
function assigns(n) {
  return ts.isBinaryExpression(n) &&
    [K.EqualsToken, K.PlusEqualsToken, K.QuestionQuestionEqualsToken].includes(n.operatorToken.kind);
}

function walk(node, visit) {
  visit(node);
  ts.forEachChild(node, (child) => walk(child, visit));
}

/** The `return` statements of one function (not of the functions inside it). */
function returnsOf(body) {
  const out = [];
  const visit = (n) => {
    if (ts.isReturnStatement(n)) out.push(n);
    else if (!ts.isFunctionLike(n)) ts.forEachChild(n, visit);
  };
  ts.forEachChild(body, visit);
  return out;
}

/** The arguments of a `...rest` parameter travel as one list. */
function gatherRest(params, args) {
  if (!params.at(-1)?.dotDotDotToken) return;
  const fixed = params.length - 1;
  args.splice(fixed, args.length, `Js.list(${args.slice(fixed).join(", ")})`);
}

function isForEachCallback(f) {
  let call = f.parent;
  while (call && ts.isParenthesizedExpression(call)) call = call.parent;
  return !!call && ts.isCallExpression(call) && ts.isExpressionStatement(call.parent) &&
    ts.isPropertyAccessExpression(call.expression) && call.expression.name.text === "forEach";
}

function completes(st) {
  // True when control can reach the statement after `st`.
  if (!st) return true;
  if (ts.isReturnStatement(st)) return false;
  if (ts.isBlock(st)) return completes(st.statements.at(-1));
  if (ts.isIfStatement(st)) return !st.elseStatement || completes(st.thenStatement) || completes(st.elseStatement);
  if (ts.isSwitchStatement(st)) {
    const clauses = st.caseBlock.clauses;
    if (!clauses.some(ts.isDefaultClause)) return true;
    return clauses.some((c) => (c.statements.length ? completes(c.statements.at(-1)) : c === clauses.at(-1)));
  }
  return true;
}

class Translator {
  constructor(mod, root, emit = {}) {
    this.mod = mod;
    this.refs = emit.refs ?? new Set();
    this.regexes = emit.regexes ?? new Map();
    this.kinds = new Map();
    this.writes = new Map();
    this.names = new Map();
    this.used = new Set();
    this.done = new Set(); // statements already written as part of the prologue
    this.skips = new Set();
    // Java lambdas cannot shadow, so every variable of the function gets a name of its own.
    walk(root, (n) => {
      if (
        (ts.isVariableDeclaration(n) || ts.isParameter(n) || ts.isBindingElement(n)) &&
        ts.isIdentifier(n.name) && !(ts.isVariableDeclaration(n) && n === root)
      ) {
        const sym = checker.getSymbolAtLocation(n.name);
        if (!this.names.has(sym)) this.names.set(sym, this.fresh(n.name.text));
      } else if (assigns(n) && ts.isIdentifier(n.left)) {
        const sym = checker.getSymbolAtLocation(n.left);
        if (!this.writes.has(sym)) this.writes.set(sym, []);
        this.writes.get(sym).push(n);
      }
    });
    this.findCaptures(root);
  }

  /**
   * Java's lambdas read only variables that never change. One that changes is kept in a one-element
   * array, which gives JavaScript's behaviour: both sides see the same variable. A loop counter
   * gets a copy for each turn, as `let` does.
   */
  findCaptures(root) {
    this.boxed = new Set();
    this.perTurn = new Set();
    const changed = new Map(); // symbol -> the nodes that change it
    walk(root, (n) => {
      const target =
        assigns(n)
          ? n.left
          : (ts.isPostfixUnaryExpression(n) || ts.isPrefixUnaryExpression(n)) &&
              [K.PlusPlusToken, K.MinusMinusToken].includes(n.operator)
            ? n.operand
            : null;
      if (!target || !ts.isIdentifier(target)) return;
      const sym = checker.getSymbolAtLocation(target);
      const d = sym?.valueDeclaration;
      if (!d || !ts.isVariableDeclaration(d)) return; // a reassigned parameter: see fn()
      if (!changed.has(sym)) changed.set(sym, []);
      changed.get(sym).push(n);
    });
    const owner = (node) => {
      for (let up = node.parent; up; up = up.parent) if (ts.isFunctionLike(up) && !isForEachCallback(up)) return up;
      return null;
    };
    walk(root, (n) => {
      if (!ts.isIdentifier(n)) return;
      const sym = checker.getSymbolAtLocation(n);
      if (!changed.has(sym) || owner(n) === owner(sym.valueDeclaration)) return;
      const loop = sym.valueDeclaration.parent.parent;
      if (!ts.isForStatement(loop)) this.boxed.add(sym);
      else if (changed.get(sym).every((w) => w === loop.incrementor)) this.perTurn.add(sym);
      else fail(n, "a loop counter that the body changes, read by a function");
    });
  }

  fresh(base) {
    let name = base === "_" ? "unused" : JAVA_WORDS.has(base) ? `${base}Value` : base;
    let candidate = name;
    for (let i = 2; this.used.has(candidate); i++) candidate = `${name}${i}`;
    this.used.add(candidate);
    return candidate;
  }

  temp(node, base) {
    this.tempNames ??= new Map();
    const key = `${base}@${node.pos}:${node.end}`;
    if (!this.tempNames.has(key)) this.tempNames.set(key, this.fresh(base));
    return this.tempNames.get(key);
  }

  member(top) {
    return top.mod === this.mod ? top.name : `${top.mod.cls}.${top.name}`;
  }

  symbol(id) {
    let sym = ts.isShorthandPropertyAssignment(id.parent) && id.parent.name === id
      ? checker.getShorthandAssignmentValueSymbol(id.parent)
      : checker.getSymbolAtLocation(id);
    if (sym && sym.flags & ts.SymbolFlags.Alias) sym = checker.getAliasedSymbol(sym);
    return sym;
  }

  paramKind(p) {
    const arity = functionArity(p.name);
    return arity === null ? "O" : `F${arity}`;
  }

  variableKind(sym) {
    if (this.kinds.has(sym)) return this.kinds.get(sym);
    this.kinds.set(sym, "O");
    const d = sym.valueDeclaration;
    let kind = "O";
    if (ts.isParameter(d)) kind = d.initializer ? "O" : this.paramKind(d);
    else if (ts.isVariableDeclaration(d) && !ts.isForOfStatement(d.parent.parent)) {
      const writes = this.writes.get(sym) ?? [];
      const plain = [
        ...(d.initializer ? [d.initializer] : []),
        ...writes.filter((w) => w.operatorToken.kind === K.EqualsToken).map((w) => w.right),
      ];
      kind = this.startsEmpty(sym) ? "O" : joinKinds(plain.map((e) => this.kindOf(e)));
      for (const w of writes.filter((w) => w.operatorToken.kind === K.PlusEqualsToken)) {
        if (kind === "N" && this.kindOf(w.right) === "N") continue;
        if (kind !== "S") kind = "O";
      }
    }
    this.kinds.set(sym, kind);
    return kind;
  }

  /** A variable that `??=` fills in: it can be empty, so it is an Object that starts as null. */
  startsEmpty(sym) {
    return (this.writes.get(sym) ?? []).some((w) => w.operatorToken.kind === K.QuestionQuestionEqualsToken);
  }

  kindOf(node) {
    const n = unwrap(node);
    if (ts.isArrowFunction(n)) return `F${n.parameters.length}`;
    return this.expr(n).k;
  }

  str(x) {
    return x.k === "S" ? x.c : `Js.s(${x.c})`;
  }

  num(x) {
    return x.k === "N" ? x.c : `Js.num(${x.c})`;
  }

  /** An expression used as a condition: short-circuits, gives a Java boolean. */
  cond(node) {
    const n = unwrap(node);
    if (ts.isBinaryExpression(n)) {
      const op = n.operatorToken.kind;
      if (op === K.AmpersandAmpersandToken) return `(${this.cond(n.left)} && ${this.cond(n.right)})`;
      if (op === K.BarBarToken) return `(${this.cond(n.left)} || ${this.cond(n.right)})`;
    }
    if (ts.isPrefixUnaryExpression(n) && n.operator === K.ExclamationToken) return `!${this.cond(n.operand)}`;
    const x = this.expr(n);
    return x.k === "B" ? x.c : `Js.t(${x.c})`;
  }

  expr(node) {
    const n = unwrap(node);
    const v = (c, k = "O") => ({ c, k });
    switch (n.kind) {
      case K.StringLiteral:
      case K.NoSubstitutionTemplateLiteral:
        return v(stringLiteral(n.text), "S");
      case K.NumericLiteral:
        return v(number(Number(n.text)), "N");
      case K.TrueKeyword:
        return v("true", "B");
      case K.FalseKeyword:
        return v("false", "B");
      case K.NullKeyword:
        return v("Js.NULL");
      case K.Identifier:
        return this.identifier(n);
      case K.TemplateExpression:
        return v(this.template(n), "S");
      case K.RegularExpressionLiteral:
        return v(this.regex(n), "R");
      case K.ConditionalExpression: {
        const a = this.expr(n.whenTrue);
        const b = this.expr(n.whenFalse);
        return v(`(${this.cond(n.condition)} ? ${a.c} : ${b.c})`, joinKinds([a.k, b.k]));
      }
      case K.PrefixUnaryExpression: {
        if (n.operator === K.ExclamationToken) return v(`(${this.cond(n)})`, "B");
        if (n.operator === K.MinusToken) return v(`(-${this.num(this.expr(n.operand))})`, "N");
        return fail(n, "unary operator");
      }
      case K.BinaryExpression:
        return this.binary(n);
      case K.PropertyAccessExpression: {
        const target = this.expr(n.expression);
        if (n.name.text === "length") return v(`Js.len(${target.c})`, "N");
        return v(`Js.get(${target.c}, ${quote(n.name.text)})`);
      }
      case K.ElementAccessExpression: {
        const target = this.expr(n.expression);
        const key = this.expr(n.argumentExpression);
        return v(`Js.${key.k === "N" ? "at" : "get"}(${target.c}, ${key.c})`);
      }
      case K.CallExpression:
        return this.call(n);
      case K.ArrayLiteralExpression:
        return v(`Js.list(${commaList(n.elements.map((e) => this.expr(e).c))})`);
      case K.ObjectLiteralExpression: {
        const [head] = n.properties;
        const spread = head && ts.isSpreadAssignment(head) ? this.expr(head.expression).c : null;
        const args = n.properties.slice(spread === null ? 0 : 1).map((p) => {
          if (ts.isShorthandPropertyAssignment(p)) return `${quote(p.name.text)}, ${this.identifier(p.name).c}`;
          if (!ts.isPropertyAssignment(p) || ts.isComputedPropertyName(p.name)) fail(p, "object property");
          return `${quote(p.name.text)}, ${this.expr(p.initializer).c}`;
        });
        if (spread !== null) return v(`Js.withFields(${commaList([spread, ...args])})`);
        return v(`Js.obj(${commaList(args)})`);
      }
      case K.ArrowFunction: {
        const k = `F${n.parameters.length}`;
        if (!JAVA_TYPE[k]) fail(n, "arrow function arity");
        return v(`((${JAVA_TYPE[k]}) ${this.lambda(n)})`, k);
      }
      case K.NewExpression: {
        const args = (n.arguments ?? []).map((a) => this.expr(a).c);
        if (n.expression.getText() === "Map") return v(`Js.newMap(${args.join(", ")})`);
        if (n.expression.getText() === "Date" && args.length === 1) return v(`Js.date(${args[0]})`);
        return fail(n, "new");
      }
      default:
        return fail(n, `expression ${K[n.kind]}`);
    }
  }

  identifier(n) {
    const sym = this.symbol(n);
    if (n.text === "undefined") return { c: "null", k: "O" };
    if (this.names.has(sym)) {
      const name = this.names.get(sym);
      return { c: this.boxed.has(sym) ? `${name}[0]` : name, k: this.variableKind(sym) };
    }
    const top = tops.get(sym);
    if (top?.type === "const") {
      this.refs.add(top);
      return { c: this.member(top), k: constKind(top) };
    }
    return fail(n, "identifier");
  }

  template(n) {
    const parts = [];
    if (n.head.text) parts.push(stringLiteral(n.head.text));
    for (const span of n.templateSpans) {
      parts.push(this.str(this.expr(span.expression)));
      if (span.literal.text) parts.push(stringLiteral(span.literal.text));
    }
    return `(${parts.join(" + ")})`;
  }

  regex(n) {
    const text = n.text;
    if (!this.regexes.has(text)) this.regexes.set(text, `RE_${this.regexes.size + 1}`);
    return this.regexes.get(text);
  }

  binary(n) {
    const v = (c, k = "O") => ({ c, k });
    const op = n.operatorToken.kind;
    const L = unwrap(n.left);
    const R = unwrap(n.right);
    if (op === K.EqualsEqualsEqualsToken || op === K.ExclamationEqualsEqualsToken) {
      const not = op === K.ExclamationEqualsEqualsToken ? "!" : "";
      if (ts.isTypeOfExpression(L) && ts.isStringLiteral(R)) {
        const test = { number: "isNum", string: "isStr", object: "isObj" }[R.text];
        if (!test) fail(n, "typeof");
        return v(`${not}Js.${test}(${this.expr(L.expression).c})`, "B");
      }
      const a = this.expr(L);
      const b = this.expr(R);
      if (R.getText() === "undefined") return v(`(${a.c} ${not || "="}= null)`, "B");
      if (ts.isStringLiteral(R)) return v(`${not}${quote(R.text)}.equals(${a.c})`, "B");
      if (a.k === b.k && (a.k === "N" || a.k === "B")) return v(`(${a.c} ${not || "="}= ${b.c})`, "B");
      return v(`${not}Js.eq(${a.c}, ${b.c})`, "B");
    }
    if (op === K.InKeyword) {
      if (R.getText() !== "Object.prototype") fail(n, "in");
      return v(`Js.inObjectPrototype(${this.expr(L).c})`, "B");
    }
    const a = this.expr(L);
    const b = this.expr(R);
    const compare = {
      [K.LessThanToken]: ["<", "lt"], [K.LessThanEqualsToken]: ["<=", "le"],
      [K.GreaterThanToken]: [">", "gt"], [K.GreaterThanEqualsToken]: [">=", "ge"],
    }[op];
    if (compare) {
      if (a.k === "N" && b.k === "N") return v(`(${a.c} ${compare[0]} ${b.c})`, "B");
      return v(`Js.${compare[1]}(${a.c}, ${b.c})`, "B");
    }
    switch (op) {
      case K.PlusToken:
        if (a.k === "S" || b.k === "S") return v(`(${this.str(a)} + ${this.str(b)})`, "S");
        if (a.k === "N" && b.k === "N") return v(`(${a.c} + ${b.c})`, "N");
        return v(`Js.add(${a.c}, ${b.c})`);
      case K.MinusToken:
      case K.AsteriskToken:
      case K.SlashToken:
      case K.PercentToken:
        return v(`(${this.num(a)} ${n.operatorToken.getText()} ${this.num(b)})`, "N");
      case K.QuestionQuestionToken:
        return a.k === "S" ? a : v(`Js.nn(${a.c}, ${b.c})`);
      case K.BarBarToken:
      case K.AmpersandAmpersandToken: {
        if (a.k === "B" && b.k === "B") return v(`(${this.cond(n)})`, "B");
        // Both sides are evaluated: the templates use && and || as values only with pure operands.
        const fn = op === K.BarBarToken ? "or" : "and";
        if (a.k === "S" && b.k === "S") return v(`Js.${fn}Str(${a.c}, ${b.c})`, "S");
        return v(`Js.${fn}(${a.c}, ${b.c})`);
      }
      default:
        return fail(n, "operator");
    }
  }

  callback(node, maxParams) {
    const f = unwrap(node);
    if (ts.isIdentifier(f) && (f.text === "String" || f.text === "Boolean")) {
      return `${this.temp(f, "item")} -> Js.${f.text === "String" ? "s" : "t"}(${this.temp(f, "item")})`;
    }
    if (!ts.isArrowFunction(f) || f.parameters.length > maxParams) fail(f, "callback");
    return this.lambda(f, 1);
  }

  lambda(f, minParams = 0) {
    const names = [];
    const prelude = [];
    for (const p of f.parameters) {
      if (ts.isIdentifier(p.name)) {
        if (p.initializer) fail(p, "default in an arrow");
        names.push(this.names.get(checker.getSymbolAtLocation(p.name)));
      } else {
        const item = this.temp(p, "item");
        names.push(item);
        prelude.push(...this.destructure(p.name, item));
      }
    }
    while (names.length < minParams) names.push(this.temp(f, "ignored"));
    // Parameters of a lambda are Object; one that is itself a function cannot be typed here.
    for (const p of f.parameters) if (ts.isIdentifier(p.name) && this.paramKind(p) !== "O") fail(p, "function parameter");
    const head = `(${names.join(", ")}) ->`;
    if (!ts.isBlock(f.body)) {
      const value = this.expr(f.body).c;
      if (!prelude.length) return `${head} ${value}`;
      return `${head} {\n${prelude.join("\n")}\n return ${value};\n}`;
    }
    return `${head} {\n${[...prelude, this.body(f.body)].join("\n")}\n}`;
  }

  body(block) {
    const lines = block.statements.filter((s) => !this.done.has(s)).map((s) => this.stmt(s)).filter(Boolean);
    if (completes(block)) lines.push("return null;");
    return lines.join("\n");
  }

  call(n) {
    const v = (c, k = "O") => ({ c, k });
    const callee = unwrap(n.expression);
    const argv = () => n.arguments.map((a) => this.expr(a));
    if (ts.isArrowFunction(callee) && callee.parameters.length === 0) {
      const body = callee.body;
      const kind = ts.isBlock(body)
        ? joinKinds(returnsOf(body).map((r) => (r.expression ? this.kindOf(r.expression) : "O")))
        : this.kindOf(body);
      const run = `((Js.F0) ${this.lambda(callee)}).call()`;
      return kind === "S" ? v(`((String) ${run})`, "S") : v(run);
    }
    if (ts.isIdentifier(callee)) {
      const top = tops.get(this.symbol(callee));
      if (top?.type === "fn") {
        const params = top.node.parameters;
        const args = argv().map((a) => a.c);
        gatherRest(params, args);
        while (args.length < params.length) args.push("null");
        return v(`${this.member(top)}(${args.join(", ")})`, top.returns);
      }
      if (this.names.has(this.symbol(callee))) {
        const f = this.identifier(callee);
        if (!isFnKind(f.k)) fail(n, "call of a value that is not a function");
        const args = argv().map((a) => a.c);
        gatherRest(checker.getResolvedSignature(n)?.declaration?.parameters ?? [], args);
        while (args.length < Number(f.k[1])) args.push("null");
        return v(`${f.c}.call(${args.join(", ")})`);
      }
      const global = { String: ["s", "S"], Number: ["num", "N"], Boolean: ["t", "B"] }[callee.text];
      if (global && n.arguments.length === 1) return v(`Js.${global[0]}(${argv()[0].c})`, global[1]);
      if (callee.text === "parseInt" && n.arguments.length === 2) {
        return v(`Js.parseInt(${argv().map((a) => a.c).join(", ")})`, "N");
      }
      return fail(n, "function");
    }
    if (!ts.isPropertyAccessExpression(callee)) return fail(n, "callee");

    const name = callee.name.text;
    const recv = unwrap(callee.expression);
    const global = {
      "Array.isArray": ["isArr", "B"], "Object.keys": ["keys", "O"], "Number.isNaN": ["isNaN", "B"],
    }[`${recv.getText()}.${name}`];
    if (global) return v(`Js.${global[0]}(${argv()[0].c})`, global[1]);
    if (recv.getText() === "Object.prototype.hasOwnProperty" && name === "call" && n.arguments.length === 2) {
      return v(`Js.hasOwn(${argv().map((a) => a.c).join(", ")})`, "B");
    }
    if (recv.getText() === "Array" && name === "from") {
      const type = n.arguments.length === 1 ? checker.getTypeAtLocation(n.arguments[0]) : null;
      if (!type || !(type.flags & ts.TypeFlags.StringLike)) fail(n, "Array.from of anything but a string");
      return v(`Js.codePoints(${argv()[0].c})`);
    }
    const math = {
      "Math.round": ["round", 1], "Math.floor": ["floor", 1], "Math.sqrt": ["sqrt", 1], "Math.pow": ["pow", 2],
      "Math.min": ["min", null], "Math.max": ["max", null],
    }[`${recv.getText()}.${name}`];
    if (math) {
      const args = argv();
      if (math[1] !== null && args.length !== math[1]) fail(n, "Math arity");
      return v(`Js.${math[0]}(${args.map((a) => this.num(a)).join(", ")})`, "N");
    }

    const r = this.expr(recv);
    const recvType = checker.getNonNullableType(checker.getTypeAtLocation(recv));
    if (recvType.getSymbol()?.name === "Map") {
      const fn = { get: "mapGet", set: "mapSet" }[name];
      if (!fn) fail(n, "Map method");
      return v(`Js.${fn}(${[r, ...argv()].map((a) => a.c).join(", ")})`);
    }
    switch (name) {
      case "map":
      case "filter":
      case "find":
        return v(`Js.${name}(${r.c}, ${this.callback(n.arguments[0], 2)})`);
      case "some":
        return v(`Js.some(${r.c}, ${this.callback(n.arguments[0], 2)})`, "B");
      case "replace": {
        const re = this.expr(n.arguments[0]);
        if (re.k !== "R") fail(n, "replace without a regex");
        const by = unwrap(n.arguments[1]);
        if (!ts.isArrowFunction(by)) {
          const to = this.expr(by);
          if (to.k !== "S") fail(by, "replacement");
          return v(`${re.c}.replace(${r.c}, ${to.c})`, "S");
        }
        // replace(re, (match, g1, g2) => ...): the groups arrive as a list.
        const m = this.temp(by, "found");
        const lines = by.parameters.map((p, i) =>
          `Object ${this.names.get(checker.getSymbolAtLocation(p.name))} = Js.at(${m}, ${number(i)});`);
        lines.push(ts.isBlock(by.body) ? this.body(by.body) : `return ${this.expr(by.body).c};`);
        return v(`${re.c}.replace(${r.c}, ${m} -> {\n${lines.join("\n")}\n})`, "S");
      }
      case "split": {
        const re = this.expr(n.arguments[0]);
        if (re.k !== "R" || n.arguments.length !== 1) fail(n, "split without a regex");
        return v(`${re.c}.split(${r.c})`);
      }
      case "test":
      case "exec": {
        if (r.k !== "R") fail(n, "regex method");
        return v(`${r.c}.${name}(${argv()[0].c})`, name === "test" ? "B" : "O");
      }
      case "toString": {
        if (n.arguments.length !== 1) fail(n, "toString");
        return v(`Js.radix(${r.c}, ${argv()[0].c})`, "S");
      }
      case "slice":
        return v(`Js.${r.k === "S" ? "sliceStr" : "slice"}(${[r, ...argv()].map((a) => a.c).join(", ")})`,
          r.k === "S" ? "S" : "O");
    }
    const builtin = {
      join: "S", trim: "S", toLowerCase: "S", toUpperCase: "S", toFixed: "S", padStart: "S", charAt: "S",
      includes: "B", startsWith: "B", endsWith: "B", indexOf: "N", charCodeAt: "N", push: "N",
      getTime: "N", getUTCFullYear: "N", getUTCMonth: "N", getUTCDate: "N", getUTCHours: "N", getUTCMinutes: "N",
    }[name];
    if (builtin) return v(`Js.${name}(${[r, ...argv()].map((a) => a.c).join(", ")})`, builtin);
    // A function held by a table, e.g. south.fromLagna(x).
    const arity = functionArity(callee);
    const prop = checker.getPropertyOfType(recvType, name);
    if (arity !== null && prop && prop.declarations?.every((d) => paths.includes(d.getSourceFile().fileName))) {
      const args = argv().map((a) => a.c);
      while (args.length < arity) args.push("null");
      return v(`((${JAVA_TYPE[`F${arity}`]}) Js.get(${r.c}, ${quote(name)})).call(${args.join(", ")})`);
    }
    return fail(n, `method ${name}`);
  }

  destructure(pattern, from) {
    const lines = [];
    pattern.elements.forEach((el, i) => {
      if (ts.isOmittedExpression(el)) return;
      if (!ts.isIdentifier(el.name) || el.dotDotDotToken) fail(el, "binding");
      let value = ts.isArrayBindingPattern(pattern)
        ? `Js.at(${from}, ${number(i)})`
        : `Js.get(${from}, ${quote((el.propertyName ?? el.name).getText())})`;
      if (el.initializer) value = `Js.dflt(${value}, ${this.expr(el.initializer).c})`;
      lines.push(`Object ${this.names.get(checker.getSymbolAtLocation(el.name))} = ${value};`);
    });
    return lines;
  }

  declare(d) {
    if (!ts.isIdentifier(d.name)) {
      const tmp = this.temp(d, "parts");
      return [`Object ${tmp} = ${this.expr(d.initializer).c};`, ...this.destructure(d.name, tmp)];
    }
    const sym = checker.getSymbolAtLocation(d.name);
    const kind = this.variableKind(sym);
    const name = this.names.get(sym);
    const box = this.boxed.has(sym);
    const type = JAVA_TYPE[kind];
    if (!d.initializer) {
      if (box) return [`${type}[] ${name} = new ${type}[1];`];
      return [this.startsEmpty(sym) ? `${type} ${name} = null;` : `${type} ${name};`];
    }
    const init = unwrap(d.initializer);
    const value = ts.isArrowFunction(init) && isFnKind(kind) ? this.lambda(init) : this.expr(init).c;
    return [box ? `${type}[] ${name} = {${value}};` : `${type} ${name} = ${value};`];
  }

  effect(e) {
    const n = unwrap(e);
    if (ts.isPostfixUnaryExpression(n) && [K.PlusPlusToken, K.MinusMinusToken].includes(n.operator)) {
      const t = this.expr(n.operand);
      if (t.k !== "N") fail(n, "++ or -- on a value that is not a number");
      return `${t.c}${n.operator === K.PlusPlusToken ? "++" : "--"}`;
    }
    if (ts.isBinaryExpression(n)) {
      const op = n.operatorToken.kind;
      if (op === K.EqualsToken && ts.isElementAccessExpression(n.left) && ts.isIdentifier(unwrap(n.left.expression))) {
        // copy[key] = value, on a copy the function made.
        const parts = [n.left.expression, n.left.argumentExpression, n.right].map((part) => this.expr(part).c);
        return `Js.put(${parts.join(", ")})`;
      }
      if (!ts.isIdentifier(n.left)) fail(n, "assignment target");
      const to = this.expr(n.left);
      const value = this.expr(n.right);
      if (op === K.EqualsToken) return `${to.c} = ${value.c}`;
      if (op === K.QuestionQuestionEqualsToken) {
        // The right side is evaluated only when it is needed.
        return `${to.c} = (${to.c} == null || ${to.c} == Js.NULL) ? ${value.c} : ${to.c}`;
      }
      if (op === K.PlusEqualsToken) {
        if (to.k === "S") return `${to.c} += ${this.str(value)}`;
        if (to.k === "N" && value.k === "N") return `${to.c} += ${value.c}`;
        return `${to.c} = Js.add(${to.c}, ${value.c})`;
      }
    }
    if (ts.isCallExpression(n)) return this.expr(n).c;
    return fail(n, "statement expression");
  }

  stmt(st) {
    switch (st.kind) {
      case K.VariableStatement:
        return st.declarationList.declarations.flatMap((d) => this.declare(d)).join("\n");
      case K.ReturnStatement:
        if (this.skips.has(st)) return "continue;"; // return from a forEach callback
        return `return ${st.expression ? this.expr(st.expression).c : "null"};`;
      case K.Block:
        return `{\n${st.statements.map((s) => this.stmt(s)).join("\n")}\n}`;
      case K.IfStatement: {
        let out = `if (${this.cond(st.expression)}) ${this.blockOf(st.thenStatement)}`;
        if (st.elseStatement) {
          out += ` else ${ts.isIfStatement(st.elseStatement) ? this.stmt(st.elseStatement) : this.blockOf(st.elseStatement)}`;
        }
        return out;
      }
      case K.ContinueStatement:
        return "continue;";
      case K.BreakStatement:
        return "break;";
      case K.ForStatement: {
        if (!ts.isVariableDeclarationList(st.initializer) || st.initializer.declarations.length !== 1) fail(st, "for");
        const d = st.initializer.declarations[0];
        const sym = checker.getSymbolAtLocation(d.name);
        const perTurn = this.perTurn.has(sym);
        const name = this.names.get(sym);
        if (perTurn) this.names.set(sym, this.temp(d, `${name}Loop`)); // the header's own variable
        const counter = this.names.get(sym);
        const head = `for (${this.declare(d)[0]} ${this.cond(st.condition)}; ${this.effect(st.incrementor)})`;
        this.names.set(sym, name);
        const pre = perTurn ? [`${JAVA_TYPE[this.variableKind(sym)]} ${name} = ${counter};`] : [];
        return `${head} ${this.blockOf(st.statement, pre)}`;
      }
      case K.ForOfStatement: {
        const d = st.initializer.declarations[0];
        const simple = ts.isIdentifier(d.name);
        const item = simple ? this.names.get(checker.getSymbolAtLocation(d.name)) : this.temp(d, "entry");
        const pre = simple ? [] : this.destructure(d.name, item);
        return `for (Object ${item} : Js.iter(${this.expr(st.expression).c})) ${this.blockOf(st.statement, pre)}`;
      }
      case K.SwitchStatement:
        return this.switchStmt(st);
      case K.ExpressionStatement: {
        const e = unwrap(st.expression);
        if (ts.isVoidExpression(e)) return ""; // `void unused;`
        if (ts.isCallExpression(e) && ts.isPropertyAccessExpression(e.expression) && e.expression.name.text === "forEach") {
          return this.forEach(e);
        }
        return `${this.effect(e)};`;
      }
      default:
        return fail(st, `statement ${K[st.kind]}`);
    }
  }

  blockOf(st, pre = []) {
    const inner = ts.isBlock(st) ? st.statements.map((s) => this.stmt(s)) : [this.stmt(st)];
    return `{\n${[...pre, ...inner].filter(Boolean).join("\n")}\n}`;
  }

  /** forEach becomes a loop, so its body may change the variables around it. */
  forEach(e) {
    const f = unwrap(e.arguments[0]);
    if (!ts.isArrowFunction(f) || !ts.isBlock(f.body) || f.parameters.length > 2) fail(e, "forEach");
    for (const r of returnsOf(f.body)) {
      if (r.expression) fail(r, "a value returned from forEach");
      for (let up = r.parent; up !== f; up = up.parent) {
        if (ts.isIterationStatement(up, false)) fail(r, "return from a loop inside forEach");
      }
      this.skips.add(r);
    }
    const [first, second] = f.parameters;
    if (second && !ts.isIdentifier(second.name)) fail(second, "forEach index");
    const simple = ts.isIdentifier(first.name);
    const item = simple ? this.names.get(checker.getSymbolAtLocation(first.name)) : this.temp(first, "item");
    const index = second && this.names.get(checker.getSymbolAtLocation(second.name));
    const all = this.temp(f, "all");
    const at = this.temp(f, "position");
    const pre = [`Object ${item} = Js.at(${all}, ${at});`];
    if (!simple) pre.push(...this.destructure(first.name, item));
    if (index) pre.push(`Object ${index} = (double) ${at};`);
    return `Object ${all} = ${this.expr(e.expression.expression).c};\n` +
      `for (int ${at} = 0; ${at} < Js.len(${all}); ${at}++) ${this.blockOf(f.body, pre)}`;
  }

  switchStmt(st) {
    const subject = this.expr(st.expression);
    const tmp = this.temp(st, "choice");
    const clauses = st.caseBlock.clauses;
    const branches = [];
    let labels = [];
    clauses.forEach((c, i) => {
      if (ts.isDefaultClause(c)) {
        if (i !== clauses.length - 1 || labels.length) fail(c, "default clause position");
        branches.push({ test: null, c });
        return;
      }
      const label = unwrap(c.expression);
      labels.push(ts.isStringLiteral(label)
        ? `${quote(label.text)}.equals(${tmp})`
        : `Js.eq(${tmp}, ${this.expr(label).c})`);
      if (!c.statements.length) return;
      if (completes(c.statements.at(-1))) fail(c, "case that falls through");
      c.statements.forEach((s) => walk(s, (x) => {
        if (ts.isBreakStatement(x)) fail(x, "break inside a switch");
      }));
      branches.push({ test: labels.join(" || "), c });
      labels = [];
    });
    let out = `Object ${tmp} = ${subject.c};\n`;
    branches.forEach(({ test, c }, i) => {
      let body = [...c.statements];
      while (body.length === 1 && ts.isBlock(body[0])) body = [...body[0].statements];
      const lines = `{\n${body.map((s) => this.stmt(s)).join("\n")}\n}`;
      if (test === null) out += i ? ` else ${lines}` : lines;
      else out += `${i ? " else " : ""}if (${test}) ${lines}`;
    });
    return out;
  }

  fn(top) {
    const node = top.node;
    const pre = [];
    const params = node.parameters.map((p) => {
      if (!ts.isIdentifier(p.name)) fail(p, "parameter");
      const name = this.names.get(checker.getSymbolAtLocation(p.name));
      const sym = checker.getSymbolAtLocation(p.name);
      const writes = this.writes.get(sym) ?? [];
      if (writes.length) {
        // `data = { ...data, X }` first thing in a function: Java needs a second variable, for the lambdas.
        const first = ts.isBlock(node.body) ? node.body.statements[0] : undefined;
        const ok = writes.length === 1 && !p.initializer && first && ts.isExpressionStatement(first) &&
          first.expression === writes[0] && writes[0].operatorToken.kind === K.EqualsToken;
        if (!ok || this.paramKind(p) !== "O") fail(p, "assignment to a parameter");
        const raw = this.temp(p, `${name}Arg`);
        this.kinds.set(sym, "O");
        this.names.set(sym, raw);
        const value = this.expr(writes[0].right).c;
        this.names.set(sym, name);
        pre.push(`Object ${name} = ${value};`);
        this.done.add(first);
        return `Object ${raw}`;
      }
      if (p.initializer) {
        const raw = this.temp(p, `${name}Arg`);
        pre.push(`Object ${name} = Js.dflt(${raw}, ${this.expr(p.initializer).c});`);
        return `Object ${raw}`;
      }
      return `${JAVA_TYPE[this.paramKind(p)]} ${name}`;
    });
    const block = ts.isBlock(node.body);
    const body = [...pre, block ? this.body(node.body) : `return ${this.expr(node.body).c};`].join("\n");
    const kind = !block
      ? this.kindOf(node.body)
      : completes(node.body)
        ? "O"
        : joinKinds(returnsOf(node.body).map((r) => (r.expression ? this.kindOf(r.expression) : "O")));
    return { kind, java: `static ${JAVA_TYPE[kind]} ${top.name}(${params.join(", ")}) {\n${body}\n}` };
  }
}

// Which functions always return a string (and can be concatenated as they are): to a fixed point.
for (let changed = true; changed; ) {
  changed = false;
  for (const mod of modules) {
    for (const top of mod.fns) {
      const { kind } = new Translator(mod, top.node).fn(top);
      if (kind !== top.returns) {
        top.returns = kind;
        changed = true;
      }
    }
  }
}

// ---- Emission

/** A constant table as Java: big nested tables get a method each (javac's 64 KB method limit). */
function table(value, name, helpers) {
  let n = 0;
  const lit = (v, depth) => {
    if (typeof v === "string") return stringLiteral(v);
    if (typeof v === "number") return number(v);
    if (typeof v === "boolean") return String(v);
    const list = Array.isArray(v);
    const items = list
      ? v.map((x) => lit(x, depth + 1))
      : Object.keys(v).map((k) => `${quote(k)}, ${lit(v[k], depth + 1)}`);
    const size = items.reduce((a, b) => a + b.length, 0);
    const sep = size < 90 ? ", " : ",\n";
    const code = `Js.${list ? "constList" : "constObj"}(${size < 90 ? "" : "\n"}${items.join(sep)})`;
    if (depth > 0 && size > 400) {
      const helper = `${name.toLowerCase()}${++n}`;
      helpers.push(`private static Object ${helper}() {\nreturn ${code};\n}`);
      return `${helper}()`;
    }
    return code;
  };
  return lit(value, 0);
}

/** Indents by bracket depth (the translator emits flat lines). */
function pretty(code) {
  let braces = 0;
  let parens = 0;
  return code.split("\n").map((raw) => {
    const line = raw.trim();
    if (!line) return "";
    let lead = 0;
    while (line[lead] === "}" ) lead++;
    let depth = braces - lead + (parens > 0 ? 1 : 0);
    if (/^\+ /.test(line) && parens === 0) depth++;
    let inString = false;
    for (let i = 0; i < line.length; i++) {
      const c = line[i];
      if (inString) {
        if (c === "\\") i++;
        else if (c === '"') inString = false;
      } else if (c === '"') inString = true;
      else if (c === "{") braces++;
      else if (c === "}") braces--;
      else if (c === "(") parens++;
      else if (c === ")") parens--;
    }
    if (line.endsWith("{")) parens = 0;
    return "    ".repeat(Math.max(0, depth)) + line;
  }).join("\n");
}

const refs = new Set();
for (const mod of modules) {
  for (const c of mod.consts) if (JAVA_READS.includes(c.name)) refs.add(c);
  mod.regexes = new Map();
  mod.methods = mod.fns.map((top) => new Translator(mod, top.node, { refs, regexes: mod.regexes }).fn(top).java);
}

const written = new Set();
for (let again = true; again; ) {
  again = false;
  for (const c of refs) {
    if (written.has(c)) continue;
    written.add(c);
    again = true;
    c.helpers = [];
    if (c.value instanceof RegExp) c.java = regexLiteral(c.value.source, c.value.flags);
    else if (isPlainData(c.value)) c.java = table(c.value, c.name, c.helpers);
    else {
      // A table that holds functions (templated prose): translated, one method per entry.
      const init = unwrap(c.node.initializer);
      if (!ts.isObjectLiteralExpression(init)) fail(c.node, "constant");
      const args = init.properties.map((p, i) => {
        const tr = new Translator(c.mod, p, { refs, regexes: c.mod.regexes });
        const helper = `${c.name.toLowerCase()}${i + 1}`;
        c.helpers.push(`private static Object ${helper}() {\nreturn ${tr.expr(p.initializer).c};\n}`);
        return `${quote(p.name.text)}, ${helper}()`;
      });
      c.java = `Js.constObj(\n${args.join(",\n")})`;
    }
  }
}

const stale = [];
for (const mod of modules) {
  const members = [];
  for (const [text, name] of mod.regexes) {
    const close = text.lastIndexOf("/");
    members.push(`private static final Js.Re ${name} = ${regexLiteral(text.slice(1, close), text.slice(close + 1))};`);
  }
  const consts = mod.consts.filter((c) => written.has(c));
  for (const c of consts) members.push(`static final ${JAVA_TYPE[constKind(c)]} ${c.name} = ${c.java};`);
  members.push(`private ${mod.cls}() {\n}`);
  members.push(...mod.methods);
  for (const c of consts) members.push(...c.helpers);
  const java = `// Generated by tool/pdf-generate.mjs from lifeastroapi-node src/pdf/${mod.rel}. Do not edit by hand.
package com.lifeastroapi.pdf;

final class ${mod.cls} {

${members.map((m) => pretty(m).replace(/^(?=.)/gm, "    ")).join("\n\n")}
}
`;
  const file = join(OUT, `${mod.cls}.java`);
  if (process.argv.includes("--check")) {
    let now = "";
    try {
      now = readFileSync(file, "utf8");
    } catch {
      // Reported as stale below.
    }
    if (now !== java) stale.push(mod.cls);
  } else {
    writeFileSync(file, java);
  }
}
if (stale.length) {
  console.error(`Out of date (run node tool/pdf-generate.mjs): ${stale.join(", ")}`);
  process.exit(1);
}
console.log(`${modules.length} template classes ${process.argv.includes("--check") ? "are up to date" : "written"}`);
