package cl.ofertasshark.chat.filter;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the text of one of our deal alerts says. The format is the template of the server that sends them;
 * its samples (alert-text-samples.json) are what AlertTextTest checks this against.
 */
public final class AlertText {

    // inserted by the sender, sometimes in the middle of a word or a price
    private static final Pattern ZERO_WIDTH = Pattern.compile("[\\u200B-\\u200D\\u2060\\uFEFF]");
    // \p{Z} and not only \s: on the JVM \s misses the no-break spaces
    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern ACCENTS = Pattern.compile("[\\u0300-\\u036f]");
    // only at the start of line 1, after emoji and symbols: other posts mention a rank too
    private static final Pattern RANK = Pattern.compile("^[^\\p{L}\\p{N}]*[SABCD]Rank(?![A-Za-z0-9])(?:\\s*💥)?");
    private static final Pattern HEADER_ICONS = Pattern.compile("⚠|\\uFE0F|📦|⚡");
    private static final Pattern DATE_LINE = Pattern.compile("\\s*([0-9]{2}/[0-9]{2}/[0-9]{4}|[0-9]{4}/[0-9]{2}/[0-9]{2}).*");
    private static final Pattern DIGIT = Pattern.compile("[0-9]");
    private static final Pattern ARROW = Pattern.compile("->|🔀");
    private static final Pattern PERCENTAGE = Pattern.compile("\\((-?[0-9]+(?:[.,][0-9]+)?)%\\)");
    // what stands next to a price: a percentage (also empty or "undefined"), "(req. 2)", the card icon
    private static final Pattern NOT_PRICE = Pattern.compile("\\([^()]*%\\)|\\(\\)|\\(req\\. [0-9]+\\)|💳");
    private static final Pattern PESOS = Pattern.compile("\\$ ?([0-9][0-9.,]*)");

    public final String header;
    public final boolean marketplace;
    public final Double discountPct;
    public final Long price;

    private AlertText(String header, boolean marketplace, Double discountPct, Long price) {
        this.header = header;
        this.marketplace = marketplace;
        this.discountPct = discountPct;
        this.price = price;
    }

    /** Null when the post is not an alert. */
    public static AlertText parse(String text) {
        if (text == null) {
            return null;
        }
        String[] lines = ZERO_WIDTH.matcher(text).replaceAll("").split("\n");
        if (lines.length == 0) {
            return null;
        }
        Matcher rank = RANK.matcher(lines[0]);
        if (!rank.find()) {
            return null;
        }

        int nameEnd = nameEnd(lines);
        boolean priceLineFound = false;
        boolean priceUnknown = false;
        Double discount = null;
        Long lowest = null;
        for (int i = nameEnd + 1; i < lines.length && !DATE_LINE.matcher(lines[i]).matches(); i++) {
            String line = lines[i];
            List<Double> percentages = percentages(line);
            boolean emptyBrackets = line.contains("()");
            if (!DIGIT.matcher(line).find() || !(ARROW.matcher(line).find() || !percentages.isEmpty() || emptyBrackets)) {
                continue;
            }
            priceLineFound = true;

            String[] sides = ARROW.split(NOT_PRICE.matcher(line).replaceAll(""));
            String current = sides.length == 0 ? "" : sides[sides.length - 1].trim();
            // the template writes a 0 % change as empty brackets
            if (emptyBrackets && sides.length > 1 && sides[sides.length - 2].trim().equals(current)) {
                percentages.add(0.0);
            }
            for (Double percentage : percentages) {
                discount = discount == null ? percentage : Math.max(discount, percentage);
            }

            // also null for a price per unit ("$7.196 x 1kg")
            Long amount = amount(current);
            if (amount == null) {
                priceUnknown = true;
            } else if (lowest == null || amount < lowest) {
                lowest = amount;
            }
        }
        if (!priceLineFound) {
            return null;
        }

        String header = String.join(" ", Arrays.asList(lines).subList(0, nameEnd + 1)).substring(rank.end());
        int search = header.indexOf("🔎");
        if (search >= 0) {
            header = header.substring(0, search);
        }
        return new AlertText(headerForm(header), lines[0].contains("⚠"),
                discount, priceUnknown ? null : lowest);
    }

    // A scraped name can hold line breaks. It ends on the line with the search link; without
    // one, only line 1 is the name.
    private static int nameEnd(String[] lines) {
        for (int i = 0; i < lines.length && !DATE_LINE.matcher(lines[i]).matches(); i++) {
            if (lines[i].contains("🔎")) {
                return i;
            }
        }
        return 0;
    }

    /** The form of a header, also for what a user types to be found in one. */
    static String headerForm(String s) {
        return normalize(HEADER_ICONS.matcher(ZERO_WIDTH.matcher(s).replaceAll("")).replaceAll(""));
    }

    /** As the server normalizes the texts of its own filters. */
    static String normalize(String s) {
        String plain = ACCENTS.matcher(Normalizer.normalize(s, Normalizer.Form.NFD)).replaceAll("");
        return SPACES.matcher(plain.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    /** Whole pesos, rounded down. Null when the amount is not written with a plain $. */
    static Long amount(String s) {
        Matcher pesos = PESOS.matcher(s);
        if (!pesos.matches()) {
            return null;
        }
        String number = pesos.group(1);
        // The first separator is for thousands only when exactly three digits follow it; the
        // template also writes decimals such as "$3.333,3.333.333.333.335".
        int first = 0;
        while (first < number.length() && isDigit(number.charAt(first))) {
            first++;
        }
        if (first < number.length()) {
            int next = first + 1;
            while (next < number.length() && isDigit(number.charAt(next))) {
                next++;
            }
            if (next - first - 1 == 3) {
                char separator = number.charAt(first);
                char other = separator == '.' ? ',' : '.';
                int decimals = number.indexOf(other);
                if (decimals != number.lastIndexOf(other)) {
                    // the other one is there more than once, so the first is the decimal one: "$33,333.333.333.333.336"
                    number = number.substring(0, first);
                } else if (decimals >= 0) {
                    number = number.substring(0, decimals);
                }
                number = number.replace(String.valueOf(separator), "");
            } else {
                number = number.substring(0, first);
            }
        }
        // a longer number does not fit in a long, and no price is that long
        return number.length() > 18 ? null : Long.valueOf(number);
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static List<Double> percentages(String line) {
        List<Double> found = new ArrayList<>();
        Matcher matcher = PERCENTAGE.matcher(line);
        while (matcher.find()) {
            found.add(Double.parseDouble(matcher.group(1).replace(',', '.')));
        }
        return found;
    }
}
