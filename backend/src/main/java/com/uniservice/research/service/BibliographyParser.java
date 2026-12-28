package com.uniservice.research.service;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads BibTeX and RIS files exported from reference managers, Google Scholar, Scopus and the like. Lenient on purpose:
 * field names in any case, braces or quotes or bare numbers, {@code @string} macros, comments between entries, missing
 * trailing commas, RIS tags with odd spacing, continuation lines and a missing final {@code ER}. Entries without a
 * title are dropped; other gaps (no year, no authors) are reported on the entry so the preview can show them.
 */
public final class BibliographyParser {

    public static final long MAX_BYTES = 2L * 1024 * 1024;

    /** One reference read from the file. {@code category} uses the publication categories (JOURNAL, BOOK, ...). */
    public record Entry(String category, String title, List<String> authors, String venue, Integer year, String volume,
                        String issue, String pages, String doi, String url, List<String> problems) {}

    private static final Pattern RIS_TAG = Pattern.compile("^([A-Z][A-Z0-9])\\s{0,3}-\\s?(.*)$");
    private static final Pattern YEAR = Pattern.compile("(1[5-9]\\d\\d|20\\d\\d)");
    private static final Pattern DOI_PREFIX = Pattern.compile("^(?i)(https?://(dx\\.)?doi\\.org/|doi:\\s*)");

    private BibliographyParser() {}

    /** Reads either format, deciding from the file name and then from the content. */
    public static List<Entry> parse(byte[] bytes, String fileName) {
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("The file is empty");
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("The file is larger than 2 MB");
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        boolean ris = name.endsWith(".ris") || (!name.endsWith(".bib") && looksLikeRis(text));
        List<Entry> entries = ris ? parseRis(text) : parseBibtex(text);
        if (entries.isEmpty()) {
            throw new IllegalArgumentException("No references were found. Upload a BibTeX (.bib) or RIS (.ris) file");
        }
        return entries;
    }

    static boolean looksLikeRis(String text) {
        for (String line : text.split("\\R")) {
            String t = line.strip();
            if (t.isEmpty()) continue;
            return t.matches("^TY\\s{0,3}-.*");
        }
        return false;
    }

    // ---------------------------------------------------------------- BibTeX

    public static List<Entry> parseBibtex(String text) {
        List<Entry> out = new ArrayList<>();
        Map<String, String> macros = new HashMap<>(monthMacros());
        int i = 0;
        int n = text.length();
        while (true) {
            int at = text.indexOf('@', i);
            if (at < 0) break;
            int j = at + 1;
            while (j < n && (Character.isLetter(text.charAt(j)))) j++;
            String type = text.substring(at + 1, j).toLowerCase(Locale.ROOT);
            while (j < n && Character.isWhitespace(text.charAt(j))) j++;
            if (type.isEmpty() || j >= n || (text.charAt(j) != '{' && text.charAt(j) != '(')) { i = at + 1; continue; }
            char open = text.charAt(j);
            char close = open == '{' ? '}' : ')';
            int end = matching(text, j, open, close);
            if (end < 0) end = n; // unterminated last entry: read what is there
            String body = text.substring(j + 1, Math.min(end, n));
            i = Math.min(end + 1, n);
            switch (type) {
                case "comment", "preamble" -> { }
                case "string" -> {
                    Map<String, String> fields = bibFields(body, macros, false);
                    macros.putAll(fields);
                }
                default -> {
                    Map<String, String> fields = bibFields(body, macros, true);
                    Entry e = bibEntry(type, fields);
                    if (e != null) out.add(e);
                }
            }
        }
        return out;
    }

    /** Index of the closing delimiter matching the one at {@code from}, minding nested braces; -1 if none. */
    private static int matching(String s, int from, char open, char close) {
        int depth = open == '{' ? 1 : 0;
        boolean inQuote = false;
        for (int k = from + 1; k < s.length(); k++) {
            char c = s.charAt(k);
            if (c == '\\') { k++; continue; }
            if (c == '{') depth++;
            else if (c == '}') depth--;
            if (open == '{') {
                if (depth == 0) return k;
            } else {
                if (c == '"' && depth == 0) inQuote = !inQuote;
                if (c == close && depth == 0 && !inQuote) return k;
            }
        }
        return -1;
    }

    /** {@code key, name = value, ...}; with {@code hasKey} the leading citation key is skipped. */
    private static Map<String, String> bibFields(String body, Map<String, String> macros, boolean hasKey) {
        Map<String, String> fields = new LinkedHashMap<>();
        int k = 0;
        int n = body.length();
        if (hasKey) {
            int comma = body.indexOf(',');
            int eq = body.indexOf('=');
            if (comma >= 0 && (eq < 0 || comma < eq)) k = comma + 1;
        }
        while (k < n) {
            while (k < n && (Character.isWhitespace(body.charAt(k)) || body.charAt(k) == ',')) k++;
            int nameStart = k;
            while (k < n && body.charAt(k) != '=' && body.charAt(k) != ',') k++;
            if (k >= n || body.charAt(k) == ',') { continue; }
            String name = body.substring(nameStart, k).strip().toLowerCase(Locale.ROOT);
            k++; // '='
            StringBuilder value = new StringBuilder();
            while (true) {
                while (k < n && Character.isWhitespace(body.charAt(k))) k++;
                if (k >= n) break;
                char c = body.charAt(k);
                if (c == '{') {
                    int end = matching(body, k, '{', '}');
                    if (end < 0) end = n;
                    value.append(body, k + 1, Math.min(end, n));
                    k = end + 1;
                } else if (c == '"') {
                    int end = k + 1;
                    int depth = 0;
                    while (end < n && !(body.charAt(end) == '"' && depth == 0 && body.charAt(end - 1) != '\\')) {
                        if (body.charAt(end) == '{') depth++;
                        else if (body.charAt(end) == '}') depth--;
                        end++;
                    }
                    value.append(body, k + 1, Math.min(end, n));
                    k = end + 1;
                } else {
                    int end = k;
                    while (end < n && body.charAt(end) != ',' && body.charAt(end) != '#' && !Character.isWhitespace(body.charAt(end))) end++;
                    String word = body.substring(k, end);
                    value.append(macros.getOrDefault(word.toLowerCase(Locale.ROOT), word));
                    k = end;
                }
                while (k < n && Character.isWhitespace(body.charAt(k))) k++;
                if (k < n && body.charAt(k) == '#') { k++; continue; }
                break;
            }
            if (!name.isEmpty()) fields.put(name, value.toString());
        }
        return fields;
    }

    private static Entry bibEntry(String type, Map<String, String> f) {
        String title = clean(f.get("title"));
        if (title == null) return null;
        String category = switch (type) {
            case "article" -> "JOURNAL";
            case "book", "booklet" -> "BOOK";
            case "inbook", "incollection" -> "BOOK_CHAPTER";
            case "inproceedings", "conference", "proceedings" -> "CONFERENCE";
            case "patent" -> "PATENT";
            default -> "OTHER";
        };
        String venue = switch (category) {
            case "JOURNAL" -> first(f.get("journal"), f.get("journaltitle"), f.get("publisher"));
            case "BOOK_CHAPTER", "CONFERENCE" -> first(f.get("booktitle"), f.get("publisher"), f.get("organization"));
            default -> first(f.get("publisher"), f.get("journal"), f.get("booktitle"), f.get("institution"), f.get("school"));
        };
        List<String> authors = splitBibAuthors(f.get("author"));
        Integer year = year(first(f.get("year"), f.get("date")));
        return entry(category, title, authors, clean(venue), year, clean(f.get("volume")), clean(first(f.get("number"), f.get("issue"))),
                pages(f.get("pages")), doi(f.get("doi")), url(f.get("url")));
    }

    /** Splits "A and B and C" at brace depth 0, any case of "and". */
    static List<String> splitBibAuthors(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        StringBuilder cur = new StringBuilder();
        int depth = 0;
        String s = raw.replaceAll("\\s+", " ");
        for (int k = 0; k < s.length(); k++) {
            char c = s.charAt(k);
            if (c == '{') depth++;
            if (c == '}') depth--;
            if (depth == 0 && s.regionMatches(true, k, " and ", 0, 5)) {
                add(out, cur.toString());
                cur.setLength(0);
                k += 4;
                continue;
            }
            cur.append(c);
        }
        add(out, cur.toString());
        return out;
    }

    private static void add(List<String> out, String name) {
        String c = clean(name);
        if (c != null && !c.equalsIgnoreCase("others")) out.add(c);
    }

    private static Map<String, String> monthMacros() {
        Map<String, String> m = new HashMap<>();
        String[] names = {"January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"};
        for (String name : names) m.put(name.substring(0, 3).toLowerCase(Locale.ROOT), name);
        return m;
    }

    // ---------------------------------------------------------------- RIS

    public static List<Entry> parseRis(String text) {
        List<Entry> out = new ArrayList<>();
        Map<String, List<String>> cur = null;
        String lastTag = null;
        for (String line : text.split("\\R")) {
            if (line.isBlank()) continue;
            Matcher m = RIS_TAG.matcher(line.stripLeading());
            if (m.matches()) {
                String tag = m.group(1);
                String value = m.group(2).strip();
                if (tag.equals("TY")) {
                    if (cur != null) addRis(out, cur);
                    cur = new LinkedHashMap<>();
                } else if (tag.equals("ER")) {
                    if (cur != null) addRis(out, cur);
                    cur = null;
                    lastTag = null;
                    continue;
                }
                if (cur == null) cur = new LinkedHashMap<>(); // tags before any TY: start an entry anyway
                cur.computeIfAbsent(tag, t -> new ArrayList<>()).add(value);
                lastTag = tag;
            } else if (cur != null && lastTag != null) {
                List<String> values = cur.get(lastTag);
                int last = values.size() - 1;
                values.set(last, (values.get(last) + " " + line.strip()).strip());
            }
        }
        if (cur != null) addRis(out, cur);
        return out;
    }

    private static void addRis(List<Entry> out, Map<String, List<String>> f) {
        String title = clean(firstOf(f, "TI", "T1", "CT", "BT"));
        if (title == null) return;
        String ty = Optional.ofNullable(firstOf(f, "TY")).orElse("").strip().toUpperCase(Locale.ROOT);
        String category = switch (ty) {
            case "JOUR", "JFULL", "EJOUR", "MGZN", "NEWS" -> "JOURNAL";
            case "BOOK", "EBOOK", "EDBOOK" -> "BOOK";
            case "CHAP", "ECHAP" -> "BOOK_CHAPTER";
            case "CONF", "CPAPER" -> "CONFERENCE";
            case "PAT" -> "PATENT";
            default -> "OTHER";
        };
        List<String> authors = new ArrayList<>();
        for (String tag : List.of("AU", "A1")) {
            for (String a : f.getOrDefault(tag, List.of())) {
                // Some exports put every author in one AU line, separated by semicolons.
                for (String part : a.split(";")) add(authors, part);
            }
        }
        String venue = category.equals("BOOK") ? firstOf(f, "PB", "T2", "JO")
                : firstOf(f, "JO", "JF", "T2", "JA", "J2", "BT", "PB");
        String sp = firstOf(f, "SP");
        String ep = firstOf(f, "EP");
        String pages = sp == null ? null : ep == null || ep.isBlank() || sp.contains("-") ? sp : sp + "-" + ep;
        out.add(entry(category, title, authors, clean(venue), year(firstOf(f, "PY", "Y1", "DA", "Y2")), clean(firstOf(f, "VL")),
                clean(firstOf(f, "IS")), pages(pages), doi(firstOf(f, "DO")), url(firstOf(f, "UR", "L1", "LK"))));
    }

    private static String firstOf(Map<String, List<String>> f, String... tags) {
        for (String t : tags) {
            List<String> v = f.get(t);
            if (v != null) for (String s : v) if (s != null && !s.isBlank()) return s;
        }
        return null;
    }

    // ---------------------------------------------------------------- shared

    private static Entry entry(String category, String title, List<String> authors, String venue, Integer year, String volume,
                               String issue, String pages, String doi, String url) {
        List<String> problems = new ArrayList<>();
        if (year == null) problems.add("No year");
        if (authors.isEmpty()) problems.add("No authors");
        return new Entry(category, truncate(title, 500), authors.stream().map(a -> truncate(a, 200)).toList(), truncate(venue, 200), year,
                truncate(volume, 50), truncate(issue, 50), truncate(pages, 50), truncate(doi, 100), truncate(url, 500), problems);
    }

    static Integer year(String raw) {
        if (raw == null) return null;
        Matcher m = YEAR.matcher(raw);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }

    static String doi(String raw) {
        String c = clean(raw);
        if (c == null) return null;
        c = DOI_PREFIX.matcher(c).replaceFirst("").strip();
        return c.isEmpty() ? null : c;
    }

    private static String url(String raw) {
        if (raw == null) return null;
        String s = raw.replace("{", "").replace("}", "").replace("\\_", "_").replace("\\%", "%").replaceAll("\\s+", "");
        return s.isEmpty() ? null : s;
    }

    private static String pages(String raw) {
        String c = clean(raw);
        return c == null ? null : c.replaceAll("\\s*-+\\s*", "-").replace('\u2013', '-');
    }

    /** Removes BibTeX braces and the common accent commands, and collapses white space. */
    static String clean(String raw) {
        if (raw == null) return null;
        String s = raw;
        s = s.replaceAll("\\\\[`'^\"~=.]\\{?([A-Za-z])\\}?", "$1"); // \'{e}, \"o -> e, o
        s = s.replaceAll("\\\\(textendash|textemdash)\\{?\\}?", "-");
        s = s.replace("\\&", "&").replace("\\%", "%").replace("\\_", "_").replace("\\$", "$").replace("--", "-").replace("~", " ");
        s = s.replaceAll("\\\\[a-zA-Z]+\\s*\\{", "{"); // \emph{x} -> {x}
        s = s.replace("{", "").replace("}", "");
        s = s.replaceAll("\\s+", " ").strip();
        if (s.endsWith(",")) s = s.substring(0, s.length() - 1).strip();
        return s.isEmpty() ? null : s;
    }

    private static String first(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v;
        return null;
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
