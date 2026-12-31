package cl.ofertasshark.chat.filter;

import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Android's file in memory. Counts the writes that change it. */
final class FakePreferences implements SharedPreferences {

    final Map<String, Object> values = new HashMap<>();
    int writes;

    @Override
    public Map<String, ?> getAll() {
        return values;
    }

    // as Android's: a value of another type is a ClassCastException
    @Override
    public String getString(String key, String defValue) {
        String value = (String) values.get(key);
        return value != null ? value : defValue;
    }

    @Override
    public boolean contains(String key) {
        return values.containsKey(key);
    }

    @Override
    public Editor edit() {
        return new FakeEditor();
    }

    private final class FakeEditor implements Editor {

        private final Map<String, Object> changed = new HashMap<>(values);

        @Override
        public Editor putString(String key, String value) {
            changed.put(key, value);
            return this;
        }

        @Override
        public Editor remove(String key) {
            changed.remove(key);
            return this;
        }

        @Override
        public Editor clear() {
            changed.clear();
            return this;
        }

        @Override
        public boolean commit() {
            writes++;
            values.clear();
            values.putAll(changed);
            return true;
        }

        @Override
        public void apply() {
            commit();
        }

        @Override
        public Editor putStringSet(String key, Set<String> value) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Editor putInt(String key, int value) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Editor putLong(String key, long value) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Editor putFloat(String key, float value) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Editor putBoolean(String key, boolean value) {
            throw new UnsupportedOperationException();
        }
    }

    @Override
    public Set<String> getStringSet(String key, Set<String> defValues) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int getInt(String key, int defValue) {
        throw new UnsupportedOperationException();
    }

    @Override
    public long getLong(String key, long defValue) {
        throw new UnsupportedOperationException();
    }

    @Override
    public float getFloat(String key, float defValue) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean getBoolean(String key, boolean defValue) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        throw new UnsupportedOperationException();
    }

    @Override
    public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        throw new UnsupportedOperationException();
    }
}
