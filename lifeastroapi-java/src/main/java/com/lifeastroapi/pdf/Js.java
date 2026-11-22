package com.lifeastroapi.pdf;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * JavaScript semantics for the generated report templates ({@code tool/pdf-generate.mjs}), which
 * must give byte-identical HTML to the Node.js SDK.
 *
 * <p>Values: {@code null} is JavaScript's {@code undefined} (a field the JSON does not have),
 * {@link #NULL} is JSON {@code null}; strings are {@code String}, numbers {@code Double}, booleans
 * {@code Boolean}, arrays {@code List}, objects {@code Map} in JavaScript key order.
 *
 * <p>Nothing here reads the default locale or time zone. A value of an unexpected type gives an
 * empty result where JavaScript would throw a TypeError.
 */
final class Js {

    /** The inside of a character class that is JavaScript's {@code \s}. */
    static final String WS = "\\t\\n\\x0B\\f\\r \\x{A0}\\x{1680}\\x{2000}-\\x{200A}\\x{2028}\\x{2029}\\x{202F}\\x{205F}\\x{3000}\\x{FEFF}";

    private Js() {
    }

    /** JSON {@code null}. */
    static final Object NULL = new Object() {
        @Override
        public String toString() {
            return "null";
        }
    };

    @FunctionalInterface
    interface F0 {
        Object call();
    }

    @FunctionalInterface
    interface F1 {
        Object call(Object a);
    }

    @FunctionalInterface
    interface F2 {
        Object call(Object a, Object b);
    }

    @FunctionalInterface
    interface F3 {
        Object call(Object a, Object b, Object c);
    }

    /** A JavaScript {@code Map}: any key, insertion order. */
    private record JsMap(Map<Object, Object> entries) {
    }

    // ---- Truthiness, ??, || and &&

    static boolean t(Object v) {
        if (v == null || v == NULL) {
            return false;
        }
        if (v instanceof String s) {
            return !s.isEmpty();
        }
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof Double d) {
            return t(d.doubleValue());
        }
        return true;
    }

    static boolean t(double d) {
        return d != 0 && !Double.isNaN(d);
    }

    static Object or(Object a, Object b) {
        return t(a) ? a : b;
    }

    static Object and(Object a, Object b) {
        return t(a) ? b : a;
    }

    static String orStr(String a, String b) {
        return a.isEmpty() ? b : a;
    }

    static String andStr(String a, String b) {
        return a.isEmpty() ? a : b;
    }

    /** {@code a ?? b}. */
    static Object nn(Object a, Object b) {
        return a == null || a == NULL ? b : a;
    }

    /** A parameter or destructuring default: replaces {@code undefined} only. */
    static Object dflt(Object a, Object b) {
        return a == null ? b : a;
    }

    // ---- Conversion and operators

    /** {@code String(v)}. */
    static String s(Object v) {
        if (v == null) {
            return "undefined";
        }
        if (v instanceof String s) {
            return s;
        }
        if (v instanceof Double d) {
            return s(d.doubleValue());
        }
        if (v instanceof Boolean b) {
            return b ? "true" : "false";
        }
        if (v == NULL) {
            return "null";
        }
        if (v instanceof List<?> list) {
            return join(list, ",");
        }
        return "[object Object]";
    }

    /** {@code String(number)}: the shortest digits that read back, laid out as ECMAScript does. */
    static String s(double value) {
        if (Double.isNaN(value)) {
            return "NaN";
        }
        if (Double.isInfinite(value)) {
            return value > 0 ? "Infinity" : "-Infinity";
        }
        if (value == 0) {
            return "0";
        }
        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return Long.toString((long) value);
        }
        double abs = Math.abs(value);
        BigDecimal shortest = new BigDecimal(Double.toString(abs)).stripTrailingZeros();
        // Double.toString is not always the shortest on JDK 17. Up to 15 digits it can only be the shortest.
        if (shortest.precision() > 15 || abs < Double.MIN_NORMAL) {
            shortest = shortestRoundTrip(abs);
        }
        String digits = shortest.unscaledValue().toString();
        int k = digits.length();
        int n = k - shortest.scale();
        String sign = value < 0 ? "-" : "";
        if (k <= n && n <= 21) {
            return sign + digits + "0".repeat(n - k);
        }
        if (0 < n && n <= 21) {
            return sign + digits.substring(0, n) + "." + digits.substring(n);
        }
        if (-6 < n && n <= 0) {
            return sign + "0." + "0".repeat(-n) + digits;
        }
        int e = n - 1;
        String mantissa = k == 1 ? digits : digits.charAt(0) + "." + digits.substring(1);
        return sign + mantissa + (e < 0 ? "e-" : "e+") + Math.abs(e);
    }

    private static BigDecimal shortestRoundTrip(double abs) {
        BigDecimal exact = new BigDecimal(abs);
        for (int precision = 1; precision < 17; precision++) {
            BigDecimal near = exact.round(new MathContext(precision, RoundingMode.HALF_EVEN));
            if (near.doubleValue() == abs) {
                return near.stripTrailingZeros();
            }
            // Next to a power of two the interval is lopsided: the next decimal up can still read back.
            BigDecimal up = exact.round(new MathContext(precision, RoundingMode.CEILING));
            if (up.doubleValue() == abs) {
                return up.stripTrailingZeros();
            }
        }
        return exact.round(new MathContext(17, RoundingMode.HALF_EVEN)).stripTrailingZeros();
    }

    private static final Pattern DECIMAL = Pattern.compile(
            "[+-]?(?:[0-9]++(?:\\.[0-9]*+)?|\\.[0-9]++)(?:[eE][+-]?[0-9]++)?");
    private static final Pattern RADIX = Pattern.compile("0(?:[xX][0-9a-fA-F]++|[oO][0-7]++|[bB][01]++)");

    /** {@code Number(v)}. */
    static double num(Object v) {
        if (v instanceof Double d) {
            return d;
        }
        if (v == NULL) {
            return 0;
        }
        if (v instanceof Boolean b) {
            return b ? 1 : 0;
        }
        if (v instanceof List<?> list) {
            return num(join(list, ","));
        }
        if (!(v instanceof String raw)) {
            return Double.NaN;
        }
        String s = trim(raw);
        if (s.isEmpty()) {
            return 0;
        }
        if (DECIMAL.matcher(s).matches()) {
            return Double.parseDouble(s);
        }
        if (RADIX.matcher(s).matches()) {
            char base = Character.toLowerCase(s.charAt(1));
            return new BigInteger(s.substring(2), base == 'x' ? 16 : base == 'o' ? 8 : 2).doubleValue();
        }
        return switch (s) {
            case "Infinity", "+Infinity" -> Double.POSITIVE_INFINITY;
            case "-Infinity" -> Double.NEGATIVE_INFINITY;
            default -> Double.NaN;
        };
    }

    static Object add(Object a, Object b) {
        return concatenates(a) || concatenates(b) ? s(a) + s(b) : (Object) (num(a) + num(b));
    }

    private static boolean concatenates(Object v) {
        return v instanceof String || v instanceof List || v instanceof Map || v instanceof JsMap;
    }

    /** {@code a === b}. */
    static boolean eq(Object a, Object b) {
        if (a instanceof Double x && b instanceof Double y) {
            return x.doubleValue() == y.doubleValue();
        }
        if (a instanceof String || a instanceof Boolean) {
            return a.equals(b);
        }
        return a == b;
    }

    static boolean lt(Object a, Object b) {
        return a instanceof String x && b instanceof String y ? x.compareTo(y) < 0 : num(a) < num(b);
    }

    static boolean le(Object a, Object b) {
        return a instanceof String x && b instanceof String y ? x.compareTo(y) <= 0 : num(a) <= num(b);
    }

    static boolean gt(Object a, Object b) {
        return a instanceof String x && b instanceof String y ? x.compareTo(y) > 0 : num(a) > num(b);
    }

    static boolean ge(Object a, Object b) {
        return a instanceof String x && b instanceof String y ? x.compareTo(y) >= 0 : num(a) >= num(b);
    }

    static boolean isNum(Object v) {
        return v instanceof Double;
    }

    static boolean isStr(Object v) {
        return v instanceof String;
    }

    static boolean isArr(Object v) {
        return v instanceof List;
    }

    /** {@code typeof v === "object"}, which null is too. */
    static boolean isObj(Object v) {
        return v == NULL || v instanceof List || v instanceof Map || v instanceof JsMap;
    }

    /** {@code Number.isNaN(v)}. */
    static boolean isNaN(Object v) {
        return v instanceof Double d && d.isNaN();
    }

    /** {@code Math.round}: halves go up, towards +infinity ({@code floor(x + 0.5)} is wrong just below 0.5). */
    static double round(double x) {
        double down = Math.floor(x);
        return x - down >= 0.5 ? down + 1 : down;
    }

    /** {@code Math.min}. */
    static double min(double... values) {
        double out = Double.POSITIVE_INFINITY;
        for (double v : values) {
            out = Math.min(out, v);
        }
        return out;
    }

    /** {@code Math.max}. */
    static double max(double... values) {
        double out = Double.NEGATIVE_INFINITY;
        for (double v : values) {
            out = Math.max(out, v);
        }
        return out;
    }

    static double floor(double x) {
        return Math.floor(x);
    }

    static double sqrt(double x) {
        return Math.sqrt(x);
    }

    /**
     * {@code Math.pow}: fdlibm's, the same on every platform. V8's can differ in the last bit, which no
     * printed value is close enough to a threshold to show.
     */
    static double pow(double base, double exponent) {
        return StrictMath.pow(base, exponent);
    }

    /** {@code parseInt(text, radix)}: the leading digits, NaN when there are none. */
    static double parseInt(Object text, Object radix) {
        String s = trim(text);
        int base = (int) num(radix);
        int at = s.startsWith("-") || s.startsWith("+") ? 1 : 0;
        if (base == 16 && (s.startsWith("0x", at) || s.startsWith("0X", at))) {
            at += 2;
        }
        double out = 0;
        int digits = 0;
        for (; at < s.length() && s.charAt(at) < 128; at++, digits++) {
            int digit = Character.digit(s.charAt(at), base);
            if (digit < 0) {
                break;
            }
            out = out * base + digit;
        }
        if (digits == 0) {
            return Double.NaN;
        }
        return s.startsWith("-") ? -out : out;
    }

    /** {@code n.toFixed(digits)}: the exact binary value, rounded half up. */
    static String toFixed(Object value, Object digits) {
        double x = num(value);
        if (!Double.isFinite(x) || Math.abs(x) >= 1e21) {
            return s(x);
        }
        String out = new BigDecimal(Math.abs(x)).setScale((int) num(digits), RoundingMode.HALF_UP).toPlainString();
        // JavaScript keeps the sign of a negative number that rounds to zero ("-0.0").
        return x < 0 ? "-" + out : out;
    }

    /** {@code n.toString(radix)} of an integer. */
    static String radix(Object value, Object base) {
        double x = num(value);
        return Double.isFinite(x) ? Long.toString((long) x, (int) num(base)) : s(x);
    }

    // ---- Objects and arrays

    static Object get(Object target, String key) {
        if (target instanceof Map<?, ?> map) {
            return map.get(key);
        }
        if (target instanceof List<?> || target instanceof String) {
            if ("length".equals(key)) {
                return len(target);
            }
            int i = arrayIndex(key);
            return i < 0 ? null : at(target, i);
        }
        return null;
    }

    static Object get(Object target, Object key) {
        return get(target, s(key));
    }

    static Object at(Object target, double index) {
        if (target instanceof Map<?, ?> map) {
            return map.get(s(index));
        }
        if (index != Math.rint(index) || index < 0 || !(index < len(target))) {
            return null;
        }
        int i = (int) index;
        return target instanceof List<?> list ? list.get(i) : String.valueOf(((String) target).charAt(i));
    }

    /** {@code Object.prototype.hasOwnProperty.call(target, key)}. */
    static boolean hasOwn(Object target, Object key) {
        String name = s(key);
        if (target instanceof Map<?, ?> map) {
            return map.containsKey(name);
        }
        if (target instanceof List<?> || target instanceof String) {
            int i = arrayIndex(name);
            return "length".equals(name) || (i >= 0 && i < len(target));
        }
        return false;
    }

    static double len(Object v) {
        if (v instanceof String s) {
            return s.length();
        }
        return v instanceof List<?> list ? list.size() : Double.NaN;
    }

    private static int arrayIndex(String key) {
        int n = key.length();
        if (n == 0 || n > 9 || (n > 1 && key.charAt(0) == '0')) {
            return -1;
        }
        int value = 0;
        for (int i = 0; i < n; i++) {
            char c = key.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
            value = value * 10 + (c - '0');
        }
        return value;
    }

    /** A JSON object's fields in JavaScript's key order: array indexes first, ascending. */
    static Map<String, Object> inKeyOrder(Map<String, Object> fields) {
        List<String> indexes = new ArrayList<>();
        for (String key : fields.keySet()) {
            if (arrayIndex(key) >= 0) {
                indexes.add(key);
            }
        }
        if (indexes.isEmpty()) {
            return fields;
        }
        indexes.sort((a, b) -> Integer.compare(arrayIndex(a), arrayIndex(b)));
        Map<String, Object> out = new LinkedHashMap<>();
        for (String key : indexes) {
            out.put(key, fields.get(key));
        }
        fields.forEach(out::putIfAbsent);
        return out;
    }

    static List<Object> keys(Object v) {
        List<Object> out = new ArrayList<>();
        if (v instanceof Map<?, ?> map) {
            out.addAll(map.keySet());
        } else if (v instanceof List<?> || v instanceof String) {
            for (int i = 0; i < len(v); i++) {
                out.add(Integer.toString(i));
            }
        }
        return out;
    }

    private static final Set<String> OBJECT_PROTOTYPE = Set.of("__defineGetter__", "__defineSetter__",
            "__lookupGetter__", "__lookupSetter__", "__proto__", "constructor", "hasOwnProperty", "isPrototypeOf",
            "propertyIsEnumerable", "toLocaleString", "toString", "valueOf");

    /** {@code key in Object.prototype}. */
    static boolean inObjectPrototype(Object key) {
        return OBJECT_PROTOTYPE.contains(s(key));
    }

    /** {@code { ...base, key: value }}: a copy, so the caller's report never changes. */
    static Map<String, Object> withFields(Object base, Object... keysAndValues) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (base instanceof Map<?, ?> map) {
            map.forEach((key, value) -> out.put(s(key), value));
        }
        for (int i = 0; i < keysAndValues.length; i += 2) {
            out.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return out;
    }

    static List<Object> list(Object... items) {
        List<Object> out = new ArrayList<>(items.length);
        Collections.addAll(out, items);
        return out;
    }

    static Map<String, Object> obj(Object... keysAndValues) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            out.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return out;
    }

    /** A constant table: shared by every thread, so read-only. */
    static List<Object> constList(Object... items) {
        return Collections.unmodifiableList(list(items));
    }

    /** A constant table: shared by every thread, so read-only. */
    static Map<String, Object> constObj(Object... keysAndValues) {
        return Collections.unmodifiableMap(inKeyOrder(obj(keysAndValues)));
    }

    /** Joins the parts of a constant too long for one Java string literal. */
    static String cat(String... parts) {
        return String.join("", parts);
    }

    private static List<?> items(Object v) {
        return v instanceof List<?> list ? list : List.of();
    }

    static List<Object> map(Object v, F1 fn) {
        List<?> in = items(v);
        List<Object> out = new ArrayList<>(in.size());
        for (Object item : in) {
            out.add(fn.call(item));
        }
        return out;
    }

    static List<Object> map(Object v, F2 fn) {
        List<?> in = items(v);
        List<Object> out = new ArrayList<>(in.size());
        for (int i = 0; i < in.size(); i++) {
            out.add(fn.call(in.get(i), (double) i));
        }
        return out;
    }

    static List<Object> filter(Object v, F1 keep) {
        List<Object> out = new ArrayList<>();
        for (Object item : items(v)) {
            if (t(keep.call(item))) {
                out.add(item);
            }
        }
        return out;
    }

    static boolean some(Object v, F1 test) {
        for (Object item : items(v)) {
            if (t(test.call(item))) {
                return true;
            }
        }
        return false;
    }

    static boolean some(Object v, F2 test) {
        List<?> in = items(v);
        for (int i = 0; i < in.size(); i++) {
            if (t(test.call(in.get(i), (double) i))) {
                return true;
            }
        }
        return false;
    }

    /** {@code copy[key] = value}: only on an object the template made with {@link #withFields}. */
    @SuppressWarnings("unchecked") // withFields makes string keys
    static Object put(Object copy, Object key, Object value) {
        ((Map<String, Object>) copy).put(s(key), value);
        return value;
    }

    static Object find(Object v, F1 test) {
        for (Object item : items(v)) {
            if (t(test.call(item))) {
                return item;
            }
        }
        return null;
    }

    static String join(Object v, Object separator) {
        List<?> in = items(v);
        String sep = separator == null ? "," : s(separator);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < in.size(); i++) {
            if (i > 0) {
                out.append(sep);
            }
            Object item = in.get(i);
            if (item != null && item != NULL) {
                out.append(s(item));
            }
        }
        return out.toString();
    }

    @SuppressWarnings("unchecked") // only called on lists the templates created with list()
    static double push(Object v, Object item) {
        List<Object> list = (List<Object>) v;
        list.add(item);
        return list.size();
    }

    static Object slice(Object v, Object... range) {
        if (v instanceof String) {
            return sliceStr(v, range);
        }
        List<?> in = items(v);
        int from = bound(range, 0, in.size(), 0);
        int to = bound(range, 1, in.size(), in.size());
        List<Object> out = new ArrayList<>();
        for (int i = from; i < to; i++) {
            out.add(in.get(i));
        }
        return out;
    }

    static String sliceStr(Object v, Object... range) {
        String s = s(v);
        int from = bound(range, 0, s.length(), 0);
        int to = bound(range, 1, s.length(), s.length());
        return from < to ? s.substring(from, to) : "";
    }

    private static int bound(Object[] range, int which, int size, int absent) {
        if (range.length <= which || range[which] == null) {
            return absent;
        }
        double at = num(range[which]);
        if (Double.isNaN(at)) {
            return 0;
        }
        if (at <= -1) {
            return (int) Math.max(0, size + (long) at);
        }
        return (int) Math.max(0, Math.min(size, at));
    }

    static boolean includes(Object v, Object item) {
        if (v instanceof String s) {
            return s.contains(s(item));
        }
        for (Object x : items(v)) {
            if (eq(x, item) || (isNaN(x) && isNaN(item))) {
                return true;
            }
        }
        return false;
    }

    static double indexOf(Object v, Object item) {
        if (v instanceof String s) {
            return s.indexOf(s(item));
        }
        List<?> in = items(v);
        for (int i = 0; i < in.size(); i++) {
            if (eq(in.get(i), item)) {
                return i;
            }
        }
        return -1;
    }

    static Object newMap() {
        return new JsMap(new LinkedHashMap<>());
    }

    static Object newMap(Object pairs) {
        Object map = newMap();
        for (Object pair : items(pairs)) {
            mapSet(map, at(pair, 0), at(pair, 1));
        }
        return map;
    }

    static Object mapGet(Object map, Object key) {
        return map instanceof JsMap m ? m.entries().get(mapKey(key)) : null;
    }

    static Object mapSet(Object map, Object key, Object value) {
        if (map instanceof JsMap m) {
            m.entries().put(mapKey(key), value);
        }
        return map;
    }

    private static Object mapKey(Object key) {
        return key instanceof Double d && d == 0.0 ? (Object) 0.0 : key;
    }

    static List<Object> iter(Object v) {
        List<Object> out = new ArrayList<>();
        if (v instanceof JsMap m) {
            m.entries().forEach((key, value) -> out.add(list(key, value)));
        } else {
            out.addAll(items(v));
        }
        return out;
    }

    // ---- Strings

    private static boolean jsSpace(char c) {
        return (c >= 9 && c <= 13) || c == ' ' || c == 0xA0 || c == 0x1680 || (c >= 0x2000 && c <= 0x200A)
                || c == 0x2028 || c == 0x2029 || c == 0x202F || c == 0x205F || c == 0x3000 || c == 0xFEFF;
    }

    /** {@code s.trim()}: JavaScript's white space, which is neither trim()'s nor strip()'s. */
    static String trim(Object v) {
        String s = s(v);
        int from = 0;
        int to = s.length();
        while (from < to && jsSpace(s.charAt(from))) {
            from++;
        }
        while (to > from && jsSpace(s.charAt(to - 1))) {
            to--;
        }
        return s.substring(from, to);
    }

    static String toLowerCase(Object v) {
        return s(v).toLowerCase(Locale.ROOT);
    }

    static String toUpperCase(Object v) {
        return s(v).toUpperCase(Locale.ROOT);
    }

    static String charAt(Object v, Object index) {
        String s = s(v);
        double i = index == null ? 0 : num(index);
        int at = Double.isNaN(i) ? 0 : (int) i;
        return at >= 0 && at < s.length() ? s.substring(at, at + 1) : "";
    }

    static boolean endsWith(Object v, Object suffix) {
        return s(v).endsWith(s(suffix));
    }

    /** {@code Array.from(text)}: its code points. */
    static List<Object> codePoints(Object v) {
        List<Object> out = new ArrayList<>();
        s(v).codePoints().forEach(point -> out.add(new String(Character.toChars(point))));
        return out;
    }

    static boolean startsWith(Object v, Object prefix) {
        return s(v).startsWith(s(prefix));
    }

    static String padStart(Object v, Object width, Object pad) {
        String s = s(v);
        int missing = (int) num(width) - s.length();
        String fill = pad == null ? " " : s(pad);
        if (missing <= 0 || fill.isEmpty()) {
            return s;
        }
        return fill.repeat(missing / fill.length() + 1).substring(0, missing) + s;
    }

    static double charCodeAt(Object v, Object index) {
        String s = s(v);
        double i = num(index);
        return i >= 0 && i < s.length() ? s.charAt((int) i) : Double.NaN;
    }

    // ---- Dates

    /** The range of a JavaScript Date. */
    private static final double MAX_DATE_MS = 8.64e15;

    private static final Pattern ISO_DATE = Pattern.compile(
            "([0-9]{4}|[+-][0-9]{6})(?:-([0-9]{2})(?:-([0-9]{2}))?)?"
                    + "(?:[Tt ]([0-9]{2}):([0-9]{2})(?::([0-9]{2})(?:[.,]([0-9]++))?)?)?"
                    + "(?:([Zz])|([+-])([0-9]{2}):?([0-9]{2}))?");

    /**
     * {@code new Date(v)} as epoch milliseconds (NaN when unreadable), for ISO-8601 text. Text
     * without an offset is UTC, so the server's time zone never changes a report.
     */
    static double date(Object v) {
        if (v instanceof Double || v instanceof Boolean || v == NULL) {
            double ms = num(v);
            return Math.abs(ms) <= MAX_DATE_MS ? Math.floor(Math.abs(ms)) * Math.signum(ms) : Double.NaN;
        }
        if (v instanceof List<?> || v instanceof Map<?, ?>) {
            return date(s(v));
        }
        if (!(v instanceof String text)) {
            return Double.NaN;
        }
        Matcher m = ISO_DATE.matcher(text);
        if (!m.matches()) {
            return Double.NaN;
        }
        int month = part(m, 2, 1);
        int day = part(m, 3, 1);
        int hour = part(m, 4, 0);
        int minute = part(m, 5, 0);
        int second = part(m, 6, 0);
        int millis = m.group(7) == null ? 0 : Integer.parseInt((m.group(7) + "00").substring(0, 3));
        int zoneHours = part(m, 10, 0);
        int zoneMinutes = part(m, 11, 0);
        boolean clock = (hour < 24 && minute < 60 && second < 60) || (hour == 24 && minute + second + millis == 0);
        if (month < 1 || month > 12 || day < 1 || day > 31 || !clock || zoneHours > 23 || zoneMinutes > 59) {
            return Double.NaN;
        }
        // Day 30 and 31 roll over in short months, as in V8.
        long days = LocalDate.of(Integer.parseInt(m.group(1)), month, 1).toEpochDay() + day - 1;
        long offset = (zoneHours * 60L + zoneMinutes) * ("-".equals(m.group(9)) ? -1 : 1);
        long minutes = days * 1440 + hour * 60L + minute - offset;
        return minutes * 60_000d + second * 1000d + millis;
    }

    private static int part(Matcher m, int group, int absent) {
        return m.group(group) == null ? absent : Integer.parseInt(m.group(group));
    }

    static double getTime(Object date) {
        return num(date);
    }

    private static Instant instant(Object date) {
        double ms = num(date);
        return Double.isFinite(ms) ? Instant.ofEpochMilli((long) Math.floor(ms)) : null;
    }

    static double getUTCFullYear(Object date) {
        Instant at = instant(date);
        return at == null ? Double.NaN : at.atOffset(ZoneOffset.UTC).getYear();
    }

    static double getUTCMonth(Object date) {
        Instant at = instant(date);
        return at == null ? Double.NaN : at.atOffset(ZoneOffset.UTC).getMonthValue() - 1;
    }

    static double getUTCDate(Object date) {
        Instant at = instant(date);
        return at == null ? Double.NaN : at.atOffset(ZoneOffset.UTC).getDayOfMonth();
    }

    static double getUTCHours(Object date) {
        Instant at = instant(date);
        return at == null ? Double.NaN : at.atOffset(ZoneOffset.UTC).getHour();
    }

    static double getUTCMinutes(Object date) {
        Instant at = instant(date);
        return at == null ? Double.NaN : at.atOffset(ZoneOffset.UTC).getMinute();
    }

    // ---- Regular expressions

    static Re re(String javaPattern, boolean global, boolean ignoreCase, boolean codeUnits, String... required) {
        // CASE_INSENSITIVE alone folds ASCII only, which is all the templates' patterns need.
        Pattern p = Pattern.compile(javaPattern, ignoreCase ? Pattern.CASE_INSENSITIVE : 0);
        return new Re(p, global, List.of(required), codeUnits);
    }

    /**
     * A translated JavaScript regular expression.
     *
     * @param pattern   the pattern in Java's dialect
     * @param global    the {@code g} flag
     * @param required  texts of which every match contains one, checked first: some patterns are quadratic
     * @param codeUnits whether {@code \S} must match one UTF-16 code unit, as in JavaScript
     */
    record Re(Pattern pattern, boolean global, List<String> required, boolean codeUnits) {

        private boolean canMatch(String s) {
            if (required.isEmpty()) {
                return true;
            }
            for (String text : required) {
                if (s.contains(text)) {
                    return true;
                }
            }
            return false;
        }


        boolean test(Object v) {
            String s = s(v);
            return canMatch(s) && pattern.matcher(s).find();
        }

        /** {@code re.exec(s)}: the match and its groups, or NULL. */
        Object exec(Object v) {
            String s = s(v);
            if (!canMatch(s)) {
                return NULL;
            }
            Matcher m = pattern.matcher(s);
            return m.find() ? groups(m) : NULL;
        }

        private static List<Object> groups(Matcher m) {
            List<Object> out = new ArrayList<>();
            for (int g = 0; g <= m.groupCount(); g++) {
                out.add(m.group(g));
            }
            return out;
        }

        /** {@code s.replace(re, replacement)}, with JavaScript's {@code $} syntax. */
        String replace(Object v, String replacement) {
            String original = s(v);
            if (!canMatch(original)) {
                return original;
            }
            int shift = codeUnits ? unitShift(original) : 0;
            String s = shift == 0 ? original : shiftUnits(original, 0xD800, shift);
            Matcher m = pattern.matcher(s);
            if (!m.find()) {
                return original;
            }
            StringBuilder out = new StringBuilder(s.length());
            int done = 0;
            do {
                out.append(s, done, m.start());
                expand(out, s, m, replacement);
                done = m.end();
            } while (global && m.find());
            out.append(s, done, s.length());
            return shift == 0 ? out.toString() : shiftUnits(out.toString(), 0xD800 + shift, -shift);
        }

        /** {@code s.replace(re, fn)}: {@code fn} gets the match and its groups as a list. */
        String replace(Object v, F1 fn) {
            String s = s(v);
            if (!canMatch(s)) {
                return s;
            }
            Matcher m = pattern.matcher(s);
            StringBuilder out = new StringBuilder(s.length());
            int done = 0;
            while (m.find()) {
                out.append(s, done, m.start()).append(s(fn.call(groups(m))));
                done = m.end();
                if (!global) {
                    break;
                }
            }
            return out.append(s, done, s.length()).toString();
        }

        /** {@code s.split(re)}, for a pattern without groups that never matches nothing. */
        List<Object> split(Object v) {
            String s = s(v);
            List<Object> out = new ArrayList<>();
            Matcher m = pattern.matcher(s);
            int from = 0;
            while (m.find()) {
                out.add(s.substring(from, m.start()));
                from = m.end();
            }
            out.add(s.substring(from));
            return out;
        }

        private static void expand(StringBuilder out, String s, Matcher m, String replacement) {
            for (int i = 0; i < replacement.length(); i++) {
                char c = replacement.charAt(i);
                if (c != '$' || i + 1 == replacement.length()) {
                    out.append(c);
                    continue;
                }
                char next = replacement.charAt(i + 1);
                if (next == '$') {
                    out.append('$');
                } else if (next == '&') {
                    out.append(m.group());
                } else if (next == '`') {
                    out.append(s, 0, m.start());
                } else if (next == '\'') {
                    out.append(s, m.end(), s.length());
                } else if (next >= '0' && next <= '9') {
                    int group = next - '0';
                    int used = 1;
                    if (i + 2 < replacement.length()) {
                        char second = replacement.charAt(i + 2);
                        int two = group * 10 + (second - '0');
                        if (second >= '0' && second <= '9' && two >= 1 && two <= m.groupCount()) {
                            group = two;
                            used = 2;
                        }
                    }
                    if (group < 1 || group > m.groupCount()) {
                        out.append('$');
                        continue;
                    }
                    if (m.group(group) != null) {
                        out.append(m.group(group));
                    }
                    i += used - 1;
                } else {
                    out.append('$');
                    continue;
                }
                i++;
            }
        }

        /**
         * Java matches a surrogate pair as one character. To match halves as JavaScript does, they
         * are moved to a private-use range the text does not use; 0 when there is nothing to move.
         */
        private static int unitShift(String s) {
            boolean pairs = false;
            for (int i = 0; i < s.length() && !pairs; i++) {
                pairs = Character.isSurrogate(s.charAt(i));
            }
            if (!pairs) {
                return 0;
            }
            for (int base = 0xE000; base + 0x800 <= 0xF900; base += 0x800) {
                boolean free = true;
                for (int i = 0; i < s.length() && free; i++) {
                    free = s.charAt(i) < base || s.charAt(i) >= base + 0x800;
                }
                if (free) {
                    return base - 0xD800;
                }
            }
            return 0;
        }

        private static String shiftUnits(String s, int from, int by) {
            char[] units = s.toCharArray();
            for (int i = 0; i < units.length; i++) {
                if (units[i] >= from && units[i] < from + 0x800) {
                    units[i] = (char) (units[i] + by);
                }
            }
            return new String(units);
        }
    }
}
