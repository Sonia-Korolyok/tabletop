package com.tabletop.recipe.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns "1 1/2 ч. л. соли" or "фарш - 500 г" into structured quantity, optional quantityMax, unit, name, note.
 * Never throws on unparseable text: anything it cannot understand stays in the name, and raw text is stored anyway.
 * Plain Java on purpose: no Spring, easy to unit-test.
 */
public final class IngredientParser {

    private static final Map<Character, String> UNICODE_FRACTIONS = Map.of(
            '½', "1/2", '⅓', "1/3", '⅔', "2/3", '¼', "1/4", '¾', "3/4", '⅛', "1/8");

    // number: "2", "1.5", "1,5", "1/2", "1 1/2"
    // order matters: the regex takes the first alternative that matches
    private static final String NUMBER = "\\d+\\s+\\d+/\\d+|\\d+/\\d+|\\d+(?:[.,]\\d+)?";
    // optional range at start: "2-3", "2–3"
    private static final Pattern LEADING_QUANTITY = Pattern.compile(
            "^(" + NUMBER + ")(?:\\s*[-–—]\\s*(" + NUMBER + "))?\\s*");
    // optional range at end: "фарш 500 г", "яйцо - 4 шт", "чеснок — 2-3 зубчика"
    private static final Pattern TRAILING_QUANTITY = Pattern.compile(
            "(?:\\s*[-–—]\\s*|\\s+)(" + NUMBER + ")(?:\\s*[-–—]\\s*(" + NUMBER + "))?(?:\\s+(.*))?$");

    private static final Set<String> TO_TASTE = Set.of("по вкусу", "to taste", "optional", "по желанию");

    /** Aliases sorted longest first, so "ст. л." wins over "с". */
    private static final List<Map.Entry<String, Unit>> ALIASES = buildAliases();

    public ParsedIngredient parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Ingredient text is empty");
        }
        String text = normalize(raw);
        String note = null;

        // "(about 300 g)" and everything after the first comma go to note
        Matcher paren = Pattern.compile("\\(([^)]*)\\)").matcher(text);
        List<String> notes = new ArrayList<>();
        while (paren.find()) notes.add(paren.group(1).trim());
        text = paren.replaceAll("").replaceAll("\\s{2,}", " ").trim();
        int comma = text.indexOf(',');
        if (comma > 0 && !Character.isDigit(text.charAt(comma - 1))) {
            notes.add(text.substring(comma + 1).trim());
            text = text.substring(0, comma).trim();
        }
        for (String phrase : TO_TASTE) {
            if (text.toLowerCase(Locale.ROOT).endsWith(" " + phrase)) {
                notes.add(phrase);
                text = text.substring(0, text.length() - phrase.length()).trim();
            }
        }
        notes.removeIf(String::isBlank);
        if (!notes.isEmpty()) note = String.join("; ", notes);

        BigDecimal quantity = null;
        BigDecimal quantityMax = null;
        Unit unit = null;

        Matcher q = LEADING_QUANTITY.matcher(text);
        if (q.find()) {
            quantity = toNumber(q.group(1));
            quantityMax = parseMax(quantity, q.group(2));
            text = text.substring(q.end());
            for (Map.Entry<String, Unit> alias : ALIASES) {
                String a = alias.getKey();
                if (startsWithWord(text, a)) {
                    unit = alias.getValue();
                    text = text.substring(a.length()).replaceFirst("^\\.", "").trim();
                    break;
                }
            }
            if (text.toLowerCase(Locale.ROOT).startsWith("of ")) text = text.substring(3);
        } else {
            Matcher t = TRAILING_QUANTITY.matcher(text);
            int searchFrom = 0;
            while (t.find(searchFrom)) {
                String prefix = text.substring(0, t.start()).trim();
                String tail = t.group(3);
                if (!prefix.isEmpty()) {
                    Unit matchedUnit = null;
                    boolean tailOk = tail == null || tail.isBlank();
                    if (!tailOk) {
                        matchedUnit = matchExactUnit(tail.trim());
                        tailOk = matchedUnit != null;
                    }
                    if (tailOk) {
                        quantity = toNumber(t.group(1));
                        quantityMax = parseMax(quantity, t.group(2));
                        unit = matchedUnit;
                        text = prefix;
                        break;
                    }
                }
                searchFrom = t.start() + 1;
            }
        }

        String name = text.trim();
        if (name.isEmpty()) name = raw.trim();   // e.g. "200 g" alone: better than an empty name
        return new ParsedIngredient(quantity, quantityMax, unit, name, note);
    }

    private static BigDecimal parseMax(BigDecimal min, String maxStr) {
        if (maxStr == null) return null;
        BigDecimal max = toNumber(maxStr);
        return max.compareTo(min) > 0 ? max : null;
    }

    private static String normalize(String raw) {
        StringBuilder sb = new StringBuilder();
        for (char c : raw.trim().toCharArray()) {
            String fraction = UNICODE_FRACTIONS.get(c);
            if (fraction != null) {
                // "1½" -> "1 1/2"
                if (!sb.isEmpty() && Character.isDigit(sb.charAt(sb.length() - 1))) sb.append(' ');
                sb.append(fraction);
            } else {
                sb.append(c);
            }
        }
        // "200g" -> "200 g", keep "20%" intact
        return sb.toString().replaceAll("(\\d)([^\\d\\s.,/%\\-–—])", "$1 $2").replaceAll("\\s+", " ");
    }

    static BigDecimal toNumber(String s) {
        s = s.trim().replace(',', '.');
        String[] parts = s.split("\\s+");
        BigDecimal total = BigDecimal.ZERO;
        for (String part : parts) {
            if (part.contains("/")) {
                String[] f = part.split("/");
                total = total.add(new BigDecimal(f[0]).divide(new BigDecimal(f[1]), 3, RoundingMode.HALF_UP));
            } else {
                total = total.add(new BigDecimal(part));
            }
        }
        return total.stripTrailingZeros();
    }

    /** Alias must be followed by end of text, a space or a dot: "г" matches "г муки", not "горчицы". */
    private static boolean startsWithWord(String text, String alias) {
        if (!text.regionMatches(true, 0, alias, 0, alias.length())) return false;
        if (text.length() == alias.length()) return true;
        char next = text.charAt(alias.length());
        return Character.isWhitespace(next) || (next == '.' && !alias.endsWith("."));
    }

    private static Unit matchExactUnit(String tail) {
        for (Map.Entry<String, Unit> alias : ALIASES) {
            String a = alias.getKey();
            if (tail.equalsIgnoreCase(a) || (!a.endsWith(".") && tail.equalsIgnoreCase(a + "."))) {
                return alias.getValue();
            }
        }
        return null;
    }

    private static List<Map.Entry<String, Unit>> buildAliases() {
        List<Map.Entry<String, Unit>> list = new ArrayList<>();
        for (Unit u : Unit.values()) for (String a : u.aliases()) list.add(Map.entry(a, u));
        list.sort((x, y) -> y.getKey().length() - x.getKey().length());
        return List.copyOf(list);
    }
}
