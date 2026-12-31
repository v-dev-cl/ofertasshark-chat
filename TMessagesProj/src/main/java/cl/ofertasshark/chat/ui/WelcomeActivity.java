package cl.ofertasshark.chat.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.LoginActivity;

/** The first screen, instead of Telegram's IntroActivity, whose pages show its logo. */
public final class WelcomeActivity extends BaseFragment {

    public static final String SOURCE_URL = "https://github.com/v-dev-cl/ofertasshark-chat";

    private boolean onLogout;

    @Override
    public View createView(Context context) {
        actionBar.setAddToContainer(false);

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        column.setPadding(dp(28), AndroidUtilities.statusBarHeight + dp(24), dp(28), AndroidUtilities.navigationBarHeight + dp(24));

        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.shark_disc);
        column.addView(icon, LayoutHelper.createLinear(120, 120, Gravity.CENTER_HORIZONTAL));

        TextView title = text(context, "OfertasShark Chat", 26);
        title.setTypeface(AndroidUtilities.bold());
        column.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 24, 0, 0));

        TextView message = text(context, "App no oficial que usa la API de Telegram.\n\n"
                + "Entra con tu cuenta de siempre y elige qué alertas suenan en cada canal.\n\n"
                + "El código para entrar te llega en tu app de Telegram: no la borres todavía.", 16);
        message.setLineSpacing(dp(2), 1f);
        column.addView(message, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 16, 0, 0));

        TextView start = text(context, "Empezar", 16);
        start.setTypeface(AndroidUtilities.bold());
        ThemeBind.textColor(start, Theme.key_featuredStickers_buttonText);
        start.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(25), Theme.getColor(Theme.key_featuredStickers_addButton),
                Theme.getColor(Theme.key_featuredStickers_addButtonPressed)));
        // true: the login takes this screen's place, as with Telegram's own
        start.setOnClickListener(v -> presentFragment(new LoginActivity(), true));
        column.addView(start, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50, 0, 40, 0, 0));

        TextView source = text(context, "Código fuente", 15);
        ThemeBind.textColor(source, Theme.key_windowBackgroundWhiteLinkText);
        source.setOnClickListener(v -> Browser.openUrlInSystemBrowser(context, SOURCE_URL));
        column.addView(source, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 48, Gravity.CENTER_HORIZONTAL, 0, 8, 0, 0));

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        ThemeBind.backgroundColor(scroll, Theme.key_windowBackgroundWhite);
        scroll.addView(column, LayoutHelper.createScroll(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));

        // as Telegram's intro does, so that the login finds a connection and the languages
        ConnectionsManager.getInstance(currentAccount).updateDcSettings();
        LocaleController.getInstance().loadRemoteLanguages(currentAccount);
        return fragmentView = scroll;
    }

    private static TextView text(Context context, String text, int size) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        view.setGravity(Gravity.CENTER);
        ThemeBind.textColor(view, Theme.key_windowBackgroundWhiteBlackText);
        return view;
    }

    @Override
    public boolean isLightStatusBar() {
        return ColorUtils.calculateLuminance(Theme.getColor(Theme.key_windowBackgroundWhite, null, true)) > 0.7f;
    }

    public WelcomeActivity setOnLogout() {
        onLogout = true;
        return this;
    }

    // the old chats must not slide away after a logout
    @Override
    public AnimatorSet onCustomTransitionAnimation(boolean isOpen, Runnable callback) {
        if (!onLogout) {
            return null;
        }
        AnimatorSet set = new AnimatorSet().setDuration(50);
        set.playTogether(ValueAnimator.ofFloat());
        return set;
    }
}
