package cl.ofertasshark.chat.filter;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** The rules of one channel. Matching follows the server's rules for custom channels. */
public final class AlertFilter {

    public enum Mode { SILENT, DROP }

    public static final AlertFilter OFF =
            new AlertFilter(false, null, null, null, null, null, null, false, Mode.DROP);

    private static final Pattern NOT_ALNUM = Pattern.compile("[^a-z0-9]");

    public final boolean enabled, excludeMarketplace;
    public final Integer minDiscountPct;
    public final Long minPrice, maxPrice;
    public final List<String> stores, words, excludeWords;
    public final Mode mode;

    // the lists in the header's form, without their blank entries
    private final List<String> storeKeys, wordKeys, excludeKeys;

    public AlertFilter(boolean enabled, Integer minDiscountPct, Long minPrice, Long maxPrice, List<String> stores,
                       List<String> words, List<String> excludeWords, boolean excludeMarketplace, Mode mode) {
        this.enabled = enabled;
        this.minDiscountPct = minDiscountPct;
        this.minPrice = minPrice;
        this.maxPrice = maxPrice;
        this.stores = copy(stores);
        this.words = copy(words);
        this.excludeWords = copy(excludeWords);
        this.excludeMarketplace = excludeMarketplace;
        this.mode = mode;
        storeKeys = keys(this.stores);
        wordKeys = keys(this.words);
        excludeKeys = keys(this.excludeWords);
    }

    public boolean isActive() {
        return enabled && (minDiscountPct != null || minPrice != null || maxPrice != null || excludeMarketplace
                || !storeKeys.isEmpty() || !wordKeys.isEmpty() || !excludeKeys.isEmpty());
    }

    /** True also when the filter is not active or the post is not an alert. */
    public boolean matches(String text) {
        if (!isActive()) {
            return true;
        }
        AlertText alert = AlertText.parse(text);
        if (alert == null) {
            return true;
        }
        // an unknown discount or price passes
        if (minDiscountPct != null && alert.discountPct != null && alert.discountPct < minDiscountPct) {
            return false;
        }
        if (alert.price != null
                && (minPrice != null && alert.price < minPrice || maxPrice != null && alert.price > maxPrice)) {
            return false;
        }
        if (excludeMarketplace && alert.marketplace) {
            return false;
        }
        if (!storeKeys.isEmpty() && !startsWithAny(alert.header, storeKeys)) {
            return false;
        }
        if (!wordKeys.isEmpty() && !containsWord(alert.header)) {
            return false;
        }
        return !isExcluded(alert.header);
    }

    /** The typed store's alerts, whatever the other rules say. False for a post that is not an alert. */
    public static boolean isFromStore(String text, String store) {
        AlertText alert = AlertText.parse(text);
        return alert != null && startsWithAny(alert.header, keys(Collections.singletonList(store)));
    }

    // the header does not mark where the store ends, so its name has to end at a word end
    private static boolean startsWithAny(String header, List<String> storeKeys) {
        for (String store : storeKeys) {
            if (header.startsWith(store)
                    && (header.length() == store.length() || !Character.isLetterOrDigit(header.charAt(store.length())))) {
                return true;
            }
        }
        return false;
    }

    private boolean containsWord(String header) {
        for (String word : wordKeys) {
            if (header.contains(word)) {
                return true;
            }
        }
        return false;
    }

    // letters and digits only: a whole word, so "kit" leaves "KitchenAid". Anything else: a plain search.
    private boolean isExcluded(String header) {
        if (excludeKeys.isEmpty()) {
            return false;
        }
        Set<String> tokens = new HashSet<>(Arrays.asList(NOT_ALNUM.split(header)));
        for (String excluded : excludeKeys) {
            if (NOT_ALNUM.matcher(excluded).find() ? header.contains(excluded) : tokens.contains(excluded)) {
                return true;
            }
        }
        return false;
    }

    public String toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("enabled", enabled);
        json.addProperty("minDiscountPct", minDiscountPct);
        json.addProperty("minPrice", minPrice);
        json.addProperty("maxPrice", maxPrice);
        json.add("stores", array(stores));
        json.add("words", array(words));
        json.add("excludeWords", array(excludeWords));
        json.addProperty("excludeMarketplace", excludeMarketplace);
        json.addProperty("mode", mode.name());
        return json.toString();
    }

    /** OFF when null or unreadable. A field that is missing or of the wrong type gets its OFF value. */
    public static AlertFilter fromJson(String json) {
        if (json == null) {
            return OFF;
        }
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (RuntimeException e) {
            return OFF;
        }
        if (!root.isJsonObject()) {
            return OFF;
        }
        JsonObject object = root.getAsJsonObject();
        Long discount = whole(object.get("minDiscountPct"));
        return new AlertFilter(
                flag(object.get("enabled")),
                discount == null || discount != discount.intValue() ? null : discount.intValue(),
                whole(object.get("minPrice")),
                whole(object.get("maxPrice")),
                strings(object.get("stores")),
                strings(object.get("words")),
                strings(object.get("excludeWords")),
                flag(object.get("excludeMarketplace")),
                Mode.SILENT.name().equals(string(object.get("mode"))) ? Mode.SILENT : Mode.DROP);
    }

    private static List<String> copy(List<String> list) {
        return list == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(list));
    }

    private static List<String> keys(List<String> typed) {
        List<String> keys = new ArrayList<>();
        for (String entry : typed) {
            String key = AlertText.headerForm(entry);
            if (!key.isEmpty()) {
                keys.add(key);
            }
        }
        return keys;
    }

    private static JsonArray array(List<String> list) {
        JsonArray array = new JsonArray();
        for (String entry : list) {
            array.add(entry);
        }
        return array;
    }

    private static boolean flag(JsonElement value) {
        return value instanceof JsonPrimitive && ((JsonPrimitive) value).isBoolean() && value.getAsBoolean();
    }

    private static String string(JsonElement value) {
        return value instanceof JsonPrimitive && ((JsonPrimitive) value).isString() ? value.getAsString() : null;
    }

    private static Long whole(JsonElement value) {
        if (!(value instanceof JsonPrimitive) || !((JsonPrimitive) value).isNumber()) {
            return null;
        }
        try {
            return value.getAsBigDecimal().longValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            return null;
        }
    }

    private static List<String> strings(JsonElement value) {
        List<String> strings = new ArrayList<>();
        if (value instanceof JsonArray) {
            for (JsonElement element : (JsonArray) value) {
                String string = string(element);
                if (string != null) {
                    strings.add(string);
                }
            }
        }
        return strings;
    }
}
