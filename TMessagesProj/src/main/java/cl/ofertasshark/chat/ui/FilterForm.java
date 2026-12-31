package cl.ofertasshark.chat.ui;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cl.ofertasshark.chat.filter.AlertFilter;
import cl.ofertasshark.chat.filter.AlertText;

/** What the screen "Filtros" reads from its fields and writes in its count line. */
final class FilterForm {

    private static final Pattern SEPARATOR = Pattern.compile("[,;\\r\\n]");
    private static final Pattern INVISIBLE = Pattern.compile("\\p{Cf}");
    private static final Pattern ACCENTS = Pattern.compile("[\\u0300-\\u036f]");
    // \p{Z} too: on the JVM \s misses the no-break spaces
    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern EDGES = Pattern.compile("^[\\s\\p{Z}]+|[\\s\\p{Z}]+$");
    private static final Pattern QUOTED = Pattern.compile("^[\"“«](.*)[\"”»]$");
    private static final Pattern NOT_DIGIT = Pattern.compile("[^0-9]");
    private static final Pattern DECIMALS = Pattern.compile("[,.].*", Pattern.DOTALL);
    private static final Pattern LEADING_ZEROS = Pattern.compile("^0+(?=[0-9])");

    /** The entries between separators, without blanks and repeats; the first spelling stays. */
    static List<String> splitList(String typed) {
        return add(Collections.emptyList(), typed);
    }

    /** The tags and, after them, the entries of what is typed that are not among them. */
    static List<String> add(List<String> tags, String typed) {
        Map<String, String> entries = new LinkedHashMap<>();
        for (String tag : tags) {
            entries.put(key(tag), tag);
        }
        for (String part : SEPARATOR.split(typed)) {
            // an alert has no quotes around a name, and AlertText keeps an invisible character that was copied along
            String entry = EDGES.matcher(INVISIBLE.matcher(part).replaceAll("")).replaceAll("");
            entry = EDGES.matcher(QUOTED.matcher(entry).replaceAll("$1")).replaceAll("");
            String key = key(entry);
            if (!key.isEmpty() && !entries.containsKey(key)) {
                entries.put(key, entry);
            }
        }
        return new ArrayList<>(entries.values());
    }

    /** Where the last separator ends, 0 without one: what is before it becomes tags, the rest is still being typed. */
    static int finishedEnd(String typed) {
        Matcher separator = SEPARATOR.matcher(typed);
        int end = 0;
        while (separator.find()) {
            end = separator.end();
        }
        return end;
    }

    private static String key(String entry) {
        String plain = ACCENTS.matcher(Normalizer.normalize(INVISIBLE.matcher(entry).replaceAll(""),
                Normalizer.Form.NFD)).replaceAll("");
        return SPACES.matcher(plain).replaceAll(" ").trim().toLowerCase(Locale.ROOT);
    }

    /** Null when not set. */
    static Integer discount(String typed) {
        String digits = digits(DECIMALS.matcher(typed).replaceAll(""));
        if (digits.isEmpty() || digits.equals("0")) {
            return null;
        }
        return digits.length() > 2 ? 99 : Integer.parseInt(digits);
    }

    /** Null when not set. */
    static Long money(String typed) {
        String digits = digits(typed);
        // as the discount: a highest price of 0 would block every alert with a price
        if (digits.isEmpty() || digits.equals("0")) {
            return null;
        }
        return digits.length() > 18 ? Long.MAX_VALUE : Long.parseLong(digits);
    }

    static AlertFilter filter(boolean enabled, String discount, String minPrice, String maxPrice, List<String> stores,
                              List<String> words, List<String> excludeWords, boolean excludeMarketplace,
                              AlertFilter.Mode mode) {
        return new AlertFilter(enabled, discount(discount), money(minPrice), money(maxPrice), stores, words, excludeWords,
                excludeMarketplace, mode);
    }

    /** A tone as Telegram saves it: a path, or the ID of a tone from its cloud. */
    static final class Tone {

        private final String path;
        private final long documentId;

        Tone(String path, long documentId) {
            this.path = path;
            this.documentId = documentId;
        }

        private boolean isSet() {
            return documentId != 0 || path != null && !path.isEmpty();
        }

        /** Telegram's "No sound". It also writes that next to the ID of a cloud tone, which does ring. */
        boolean isSilent() {
            return documentId == 0 && "NoSound".equalsIgnoreCase(path);
        }
    }

    /** Why no alert of the channel can ring. The screen shows the first one that applies. */
    enum Block { PHONE, MUTED, NO_SOUND, GENERAL_TONE }

    /**
     * Null when alerts can ring.
     *
     * @param allowed Android shows the app's notifications
     * @param custom  the channel has settings of its own; without them Telegram ignores its tone
     * @param general the tone of all channels, for a channel without one
     */
    static Block block(boolean allowed, boolean muted, boolean soundOn, boolean custom, Tone own, Tone general) {
        if (!allowed) {
            return Block.PHONE;
        }
        if (muted) {
            return Block.MUTED;
        }
        boolean usesOwn = custom && own.isSet();
        if (!soundOn || usesOwn && own.isSilent()) {
            return Block.NO_SOUND;
        }
        return !usesOwn && general.isSilent() ? Block.GENERAL_TONE : null;
    }

    static final class Count {

        final int matching, alerts;
        /** The typed stores without a single alert among them: misspelt, or just quiet. */
        final List<String> quietStores;

        Count(int matching, int alerts, List<String> quietStores) {
            this.matching = matching;
            this.alerts = alerts;
            this.quietStores = quietStores;
        }
    }

    /**
     * Posts that are not alerts are not counted. Counts as if the switch were on, so that fields filled in
     * first are seen to do something.
     */
    static Count count(List<String> texts, AlertFilter filter) {
        AlertFilter on = new AlertFilter(true, filter.minDiscountPct, filter.minPrice, filter.maxPrice,
                filter.stores, filter.words, filter.excludeWords, filter.excludeMarketplace, filter.mode);
        int matching = 0, alerts = 0;
        List<String> quietStores = new ArrayList<>(filter.stores);
        for (String text : texts) {
            if (AlertText.parse(text) != null) {
                alerts++;
                if (on.matches(text)) {
                    matching++;
                }
                for (int i = quietStores.size() - 1; i >= 0; i--) {
                    if (AlertFilter.isFromStore(text, quietStores.get(i))) {
                        quietStores.remove(i);
                    }
                }
            }
        }
        return new Count(matching, alerts, quietStores);
    }

    static String countLine(Count count) {
        if (count.alerts == 0) {
            return "Abre el canal para ver cuántas alertas coinciden";
        }
        String line = count.matching == 0 ? "Ninguna de las últimas " + count.alerts + " alertas coincide"
                : "Coinciden " + count.matching + " de las últimas " + count.alerts + " alertas";
        return count.quietStores.isEmpty() ? line
                : line + ". Sin alertas recientes de: " + String.join(", ", count.quietStores) + ". ¿Está bien escrito?";
    }

    private static String digits(String typed) {
        return LEADING_ZEROS.matcher(NOT_DIGIT.matcher(typed).replaceAll("")).replaceAll("");
    }
}
