package cl.ofertasshark.chat.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.core.app.NotificationManagerCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.NotificationsController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Cells.EditTextCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

import cl.ofertasshark.chat.filter.AlertFilter;
import cl.ofertasshark.chat.filter.FilterStore;

/**
 * "Filtros": which alerts of one channel may ring. A switch, an option or a tag is saved at once; a text
 * field on Done, when it loses the focus or when the screen is left, not while a name is half typed.
 */
public class FiltersActivity extends UniversalFragment implements NotificationCenter.NotificationCenterDelegate {

    // our texts are not string resources: Telegram's servers can replace those
    public static final String TITLE = "Filtros";

    private static final int ENABLED = 1, SOUND = 2, MARKETPLACE = 3, SILENT = 4, DROP = 5, PHONE_SETTINGS = 6;

    private final long dialogId;

    private boolean enabled, excludeMarketplace;
    private AlertFilter.Mode mode;

    // one view each for the life of the screen, so that a list update does not disturb typing
    private EditTextCell discount, minPrice, maxPrice;
    private TagField stores, words, excludeWords;
    private TextView blockText, countText;

    // the fields as they were filled or last saved: this page may be open twice, and the older one must not
    // write its old fields over the newer one's
    private String known;

    // an answer to an older request, or one after the screen closed, is dropped
    private int countRequest;
    private final Runnable recount = this::recount;

    public FiltersActivity(long dialogId) {
        this.dialogId = dialogId;
    }

    public static String rowValue(int account, long dialogId) {
        return FilterStore.get(account, dialogId).enabled ? "Activados" : "Desactivados";
    }

    @Override
    public boolean onFragmentCreate() {
        getNotificationCenter().addObserver(this, NotificationCenter.notificationsSettingsUpdated);
        return super.onFragmentCreate();
    }

    @Override
    public void onPause() {
        save();
        super.onPause();
    }

    // the views are rebuilt from what is saved, for instance when the theme changes
    @Override
    public void clearViews() {
        save();
        super.clearViews();
    }

    @Override
    public void onFragmentDestroy() {
        save();
        getNotificationCenter().removeObserver(this, NotificationCenter.notificationsSettingsUpdated);
        AndroidUtilities.cancelRunOnUIThread(recount);
        countRequest++;
        AndroidUtilities.removeAdjustResize(getParentActivity(), classGuid);
        super.onFragmentDestroy();
    }

    @Override
    public void onResume() {
        super.onResume();
        AndroidUtilities.requestAdjustResize(getParentActivity(), classGuid);
        if (!FilterStore.get(currentAccount, dialogId).toJson().equals(known)) {
            load();
        }
        // not update(false): that would drop the cursor and the focus
        listView.adapter.update(true);
        recount();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (listView != null) {
            listView.adapter.update(true);
        }
    }

    @Override
    public View createView(Context context) {
        discount = field(context, "Descuento mínimo %");
        minPrice = field(context, "Precio desde");
        maxPrice = field(context, "Precio hasta");
        stores = tags(context, "Tiendas", "Toca Enter o coma después de cada tienda.");
        words = tags(context, "Palabras", "Toca Enter o coma después de cada una. Basta con que aparezca una. "
                + "También sirven frases, como iphone 17.");
        excludeWords = tags(context, "Excluir palabras", "Toca Enter o coma después de cada una. "
                + "Si aparece alguna, la alerta no suena.");
        load();
        blockText = text(context, "");
        countText = text(context, "");
        white(blockText);
        white(countText);

        return super.createView(context);
    }

    @Override
    protected CharSequence getTitle() {
        return TITLE;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asCheck(ENABLED, "Usar filtros en este canal").setChecked(enabled));
        items.add(UItem.asShadow(null));
        FilterForm.Block block = enabled ? block() : null;
        if (block != null) {
            addBlock(items, block);
        }
        items.add(UItem.asCustom(discount));
        items.add(UItem.asCustom(minPrice));
        items.add(UItem.asCustom(maxPrice));
        items.add(UItem.asCustom(stores));
        items.add(UItem.asCustom(words));
        items.add(UItem.asCustom(excludeWords));
        items.add(UItem.asCheck(MARKETPLACE, "Excluir marketplace").setChecked(excludeMarketplace));
        items.add(UItem.asShadow(null));
        items.add(UItem.asCustom(countText));
        items.add(UItem.asShadow(null));
        items.add(UItem.asHeader("Alertas que no coinciden"));
        // asRadio2, the text below: side by side, a 360 dp phone cuts "No notificar"
        items.add(UItem.asRadio2(SILENT, "Sin sonido", "llegan, pero no suenan")
                .setChecked(mode == AlertFilter.Mode.SILENT));
        items.add(UItem.asRadio2(DROP, "No notificar", "solo se ven al abrir el canal")
                .setChecked(mode == AlertFilter.Mode.DROP));
        items.add(UItem.asShadow("Los cambios valen para las alertas nuevas."));
    }

    private void addBlock(ArrayList<UItem> items, FilterForm.Block block) {
        switch (block) {
            case PHONE:
                items.add(UItem.asHeader("⚠ Las notificaciones están apagadas"));
                blockText.setText("Tu teléfono no muestra avisos de esta app, así que ninguna alerta va a sonar.");
                break;
            case MUTED:
                items.add(UItem.asHeader("⚠ Este canal está silenciado"));
                blockText.setText("Telegram no le avisa a esta app mientras el canal esté silenciado.");
                break;
            case NO_SOUND:
                items.add(UItem.asHeader("⚠ Este canal no tiene sonido"));
                blockText.setText("Las alertas que coinciden llegan, pero no suenan.");
                break;
            case GENERAL_TONE:
                items.add(UItem.asHeader("⚠ Este canal no tiene sonido"));
                blockText.setText("El tono de todos los canales está en silencio. Para cambiarlo, ve a "
                        + "Ajustes > Notificaciones y sonidos > Canales.");
                break;
        }
        items.add(UItem.asCustom(blockText));
        if (block == FilterForm.Block.PHONE) {
            items.add(UItem.asButton(PHONE_SETTINGS, "Abrir los ajustes del teléfono").accent());
        }
        if (block == FilterForm.Block.MUTED || block == FilterForm.Block.NO_SOUND) {
            items.add(UItem.asButton(SOUND, "Activar sonido").accent());
            items.add(UItem.asShadow("La app oficial de Telegram también va a sonar con todas las alertas de este "
                    + "canal. Para evitarlo, apaga sus notificaciones en los ajustes de tu teléfono."));
        } else {
            items.add(UItem.asShadow(null));
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ENABLED) {
            enabled = !enabled;
            ((TextCheckCell) view).setChecked(enabled);
        } else if (item.id == MARKETPLACE) {
            excludeMarketplace = !excludeMarketplace;
            ((TextCheckCell) view).setChecked(excludeMarketplace);
        } else if (item.id == SILENT) {
            mode = AlertFilter.Mode.SILENT;
        } else if (item.id == DROP) {
            mode = AlertFilter.Mode.DROP;
        } else if (item.id == SOUND) {
            turnSoundOn();
            listView.adapter.update(true);
            return;
        } else if (item.id == PHONE_SETTINGS) {
            openPhoneSettings();
            return;
        } else {
            return;
        }
        save();
        scheduleRecount();
        listView.adapter.update(true);
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    /** Reads what NotificationsController reads to decide about a channel's sound. */
    private FilterForm.Block block() {
        SharedPreferences preferences = MessagesController.getNotificationsSettings(currentAccount);
        return FilterForm.block(
                NotificationManagerCompat.from(ApplicationLoader.applicationContext).areNotificationsEnabled(),
                getMessagesController().isDialogMuted(dialogId, 0),
                getMessagesController().isDialogNotificationsSoundEnabled(dialogId, 0),
                preferences.getBoolean("custom_" + NotificationsController.getSharedPrefKey(dialogId, 0), false),
                ownTone(),
                new FilterForm.Tone(preferences.getString("ChannelSoundPath", null),
                        preferences.getLong("ChannelSoundDocId", 0)));
    }

    private FilterForm.Tone ownTone() {
        SharedPreferences preferences = MessagesController.getNotificationsSettings(currentAccount);
        String key = NotificationsController.getSharedPrefKey(dialogId, 0);
        return new FilterForm.Tone(preferences.getString("sound_path_" + key, null),
                preferences.getLong("sound_document_id_" + key, 0));
    }

    // onResume looks at the block again
    private void openPhoneSettings() {
        String app = ApplicationLoader.applicationContext.getPackageName();
        // before Android 8 only the app's general page can be opened
        Intent intent = Build.VERSION.SDK_INT >= 26
                ? new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app)
                : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app));
        try {
            getParentActivity().startActivity(intent);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    // only on the user's tap: filters never change these settings by themselves
    private void turnSoundOn() {
        String key = NotificationsController.getSharedPrefKey(dialogId, 0);
        SharedPreferences.Editor editor = MessagesController.getNotificationsSettings(currentAccount).edit()
                .putBoolean("sound_enabled_" + key, true);
        if (ownTone().isSilent()) {
            // as NotificationsSoundActivity writes Telegram's default tone
            editor.putString("sound_" + key, "Default").putString("sound_path_" + key, "Default");
        }
        editor.apply();
        // this also sends the channel's settings, tone included, to Telegram
        getNotificationsController().setDialogNotificationsSettings(dialogId, 0,
                NotificationsController.SETTING_MUTE_UNMUTE);
    }

    private AlertFilter typedFilter() {
        return FilterForm.filter(enabled, discount.getText().toString(), minPrice.getText().toString(),
                maxPrice.getText().toString(), stores.values(), words.values(), excludeWords.values(),
                excludeMarketplace, mode);
    }

    private void load() {
        AlertFilter saved = FilterStore.get(currentAccount, dialogId);
        enabled = saved.enabled;
        excludeMarketplace = saved.excludeMarketplace;
        mode = saved.mode;
        discount.setText(typed(saved.minDiscountPct));
        minPrice.setText(typed(saved.minPrice));
        maxPrice.setText(typed(saved.maxPrice));
        stores.set(saved.stores);
        words.set(saved.words);
        excludeWords.set(saved.excludeWords);
        known = typedFilter().toJson();
    }

    private static String typed(Number value) {
        return value == null ? "" : value.toString();
    }

    private void save() {
        // null: left before the views were built
        if (known == null) {
            return;
        }
        AlertFilter filter = typedFilter();
        String json = filter.toJson();
        if (!json.equals(known)) {
            known = json;
            FilterStore.set(currentAccount, dialogId, filter);
        }
    }

    private void scheduleRecount() {
        AndroidUtilities.cancelRunOnUIThread(recount);
        AndroidUtilities.runOnUIThread(recount, 300);
    }

    private void recount() {
        final int request = ++countRequest;
        RecentAlerts.count(currentAccount, dialogId, typedFilter(), count -> {
            if (request == countRequest) {
                countText.setText(FilterForm.countLine(count));
            }
        });
    }

    // Telegram's text field with its name at the left: a hint would be gone once something is typed
    private EditTextCell field(Context context, String name) {
        EditTextCell cell = new EditTextCell(context, "…", false, false, -1, resourceProvider) {
            @Override
            protected void onTextChanged(CharSequence text) {
                scheduleRecount();
            }

            @Override
            protected void onFocusChanged(boolean focused) {
                if (!focused) {
                    save();
                }
            }
        };
        // the keyboard only: a pasted "$20.000" or "12,5" stays as it is for FilterForm
        cell.editText.setRawInputType(InputType.TYPE_CLASS_NUMBER);
        cell.whenHitEnter(() -> {
            save();
            AndroidUtilities.hideKeyboard(cell.editText);
        });
        cell.setDivider(true);
        white(cell);

        TextView label = text(context, name);
        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        label.setPadding(dp(21), dp(15), 0, dp(15));
        label.setOnClickListener(v -> {
            cell.editText.requestFocus();
            AndroidUtilities.showKeyboard(cell.editText);
        });
        cell.addView(label, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        ((FrameLayout.LayoutParams) cell.editText.getLayoutParams()).leftMargin =
                dp(21) + (int) Math.ceil(label.getPaint().measureText(name));
        cell.editText.setPadding(dp(12), dp(15), dp(21), dp(15));
        return cell;
    }

    private TagField tags(Context context, String name, String hint) {
        TagField field = new TagField(context, name, hint, resourceProvider) {
            @Override
            protected void onTyped() {
                scheduleRecount();
            }

            @Override
            protected void onTagsChanged() {
                save();
                scheduleRecount();
            }
        };
        white(field);
        return field;
    }

    // Telegram's cells come with their background, our views do not
    private void white(View view) {
        ThemeBind.backgroundColor(view, Theme.key_windowBackgroundWhite, resourceProvider);
    }

    private TextView text(Context context, String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        view.setPadding(dp(21), dp(13), dp(21), dp(13));
        ThemeBind.textColor(view, Theme.key_windowBackgroundWhiteBlackText, resourceProvider);
        return view;
    }
}
