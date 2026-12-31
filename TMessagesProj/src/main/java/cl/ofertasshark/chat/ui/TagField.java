package cl.ofertasshark.chat.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * A list of words: its name, one tag per word, a text field for the next one and a line that explains it.
 * Enter, a separator or leaving the field makes a tag of what is typed.
 */
abstract class TagField extends LinearLayout {

    private static final int LINE = 38, GAP = 8;

    private final Theme.ResourcesProvider colors;
    private final Tags tagViews;
    private final EditTextBoldCursor input;

    private List<String> tags = new ArrayList<>();

    TagField(Context context, String name, String hint, Theme.ResourcesProvider colors) {
        super(context);
        this.colors = colors;
        setOrientation(VERTICAL);
        setWillNotDraw(false);
        setPadding(dp(21), dp(13), dp(21), dp(13));

        TextView title = text(name, 17, Theme.key_windowBackgroundWhiteBlackText);
        addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        input = input();
        input.setId(View.generateViewId());
        title.setLabelFor(input.getId()); // for a screen reader the fields would all be "Agregar…"
        tagViews = new Tags(context);
        tagViews.addView(input);
        addView(tagViews, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 8, 0, 6));
        addView(text(hint, 14, Theme.key_windowBackgroundWhiteGrayText),
                LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        setOnClickListener(v -> {
            input.requestFocus();
            AndroidUtilities.showKeyboard(input);
        });
    }

    /** What is saved, instead of what the field holds. */
    void set(List<String> saved) {
        input.getText().clear();
        show(saved);
    }

    /** Something is typed that is not a tag yet. */
    protected abstract void onTyped();

    protected abstract void onTagsChanged();

    /** With what is typed and not a tag yet. */
    List<String> values() {
        return FilterForm.add(tags, input.getText().toString());
    }

    private void typedToTags() {
        typedToTags(input.length());
    }

    private void typedToTags(int end) {
        if (end == 0) {
            return;
        }
        List<String> all = FilterForm.add(tags, input.getText().subSequence(0, end).toString());
        // not setText: that restarts the keyboard, which then loses the next letters of a fast typist
        input.getText().delete(0, end);
        if (all.size() > tags.size()) {
            show(all);
            onTagsChanged();
        }
    }

    private void enter() {
        if (input.length() == 0) {
            AndroidUtilities.hideKeyboard(input);
        } else {
            typedToTags();
        }
    }

    private void remove(String tag) {
        List<String> left = new ArrayList<>(tags);
        left.remove(tag);
        show(left);
        onTagsChanged();
    }

    // the text field stays where it is: a view that is taken out loses the keyboard
    private void show(List<String> all) {
        tagViews.removeViews(0, tagViews.getChildCount() - 1);
        for (String tag : all) {
            tagViews.addView(tagView(tag), tagViews.getChildCount() - 1);
        }
        tags = all;
    }

    private View tagView(String tag) {
        LinearLayout view = new LinearLayout(getContext());
        int bubble = Theme.key_groupcreate_spanBackground;
        ThemeBind.fillBackground(view, Theme.createRoundRectDrawable(dp(LINE / 2f), Theme.getColor(bubble, colors)),
                ThemeBind.of(bubble), colors);
        TextView word = text(tag, 15, Theme.key_groupcreate_spanText);
        word.setGravity(Gravity.CENTER_VERTICAL);
        word.setSingleLine(true);
        word.setEllipsize(TextUtils.TruncateAt.END);
        word.setPadding(dp(13), 0, 0, 0);
        // the weight makes a long word give way to the ×
        view.addView(word, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, 1f));
        ImageView remove = new ImageView(getContext());
        remove.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        remove.setImageResource(R.drawable.msg_close);
        remove.setPadding(dp(12), dp(10), dp(14), dp(10));
        remove.setContentDescription("Quitar " + tag);
        ThemeBind.colorFilter(remove, Theme.key_windowBackgroundWhiteGrayText, colors, PorterDuff.Mode.MULTIPLY);
        remove.setOnClickListener(v -> remove(tag));
        view.addView(remove, LayoutHelper.createLinear(44, LayoutHelper.MATCH_PARENT));
        return view;
    }

    private EditTextBoldCursor input() {
        EditTextBoldCursor view = new EditTextBoldCursor(getContext()) {
            @Override
            public boolean onTextContextMenuItem(int id) {
                int before = tags.size();
                boolean done = super.onTextContextMenuItem(id);
                if (tags.size() > before) {
                    typedToTags(); // a list was pasted: its last entry too
                }
                return done;
            }
        };
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        view.setHint("Agregar…");
        view.setBackground(null);
        view.setPadding(0, 0, 0, 0);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setSingleLine(true);
        // no corrections: they change brand names
        view.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // an Enter key, as the line below says, and not the tick of a finished form
        view.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_ENTER_ACTION
                | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        ThemeBind.textColor(view, Theme.key_windowBackgroundWhiteBlackText, colors);
        ThemeBind.hintTextColor(view, Theme.key_windowBackgroundWhiteHintText, colors);
        ThemeBind.cursorColor(view, Theme.key_windowBackgroundWhiteBlackText, colors);
        view.setCursorSize(dp(19));
        view.setCursorWidth(1.5f);
        view.setOnEditorActionListener((v, action, event) -> {
            // a key comes twice, down and up
            if (event == null || event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                enter();
            }
            return true;
        });
        view.setOnFocusChangeListener((v, focused) -> {
            if (!focused) {
                typedToTags();
            }
        });
        view.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable text) {
                int end = FilterForm.finishedEnd(text.toString());
                if (text.toString().equals("\n")) { // some keyboards write their Enter
                    text.clear();
                    enter();
                } else if (end > 0) {
                    typedToTags(end);
                } else {
                    onTyped();
                }
            }
        });
        return view;
    }

    private TextView text(String text, int size, int color) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        ThemeBind.textColor(view, color, colors);
        return view;
    }

    // as Telegram's EditTextCell
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawLine(dp(22), getMeasuredHeight() - 1, getMeasuredWidth(), getMeasuredHeight() - 1, Theme.dividerPaint);
    }

    /** Lines of tags; the text field, the last child, takes the rest of its line. */
    private static final class Tags extends ViewGroup {

        private static final int MIN_INPUT = 110;

        Tags(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            setMeasuredDimension(width, arrange(width, false));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            arrange(right - left, true);
        }

        /** Measures the children or places them. Returns the height. */
        private int arrange(int width, boolean place) {
            int height = MeasureSpec.makeMeasureSpec(dp(LINE), MeasureSpec.EXACTLY);
            int x = 0, y = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                boolean input = i == getChildCount() - 1;
                if (!place && !input) {
                    child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), height);
                }
                if (x > 0 && x + (input ? dp(MIN_INPUT) : child.getMeasuredWidth()) > width) {
                    x = 0;
                    y += dp(LINE + GAP);
                }
                if (!place && input) {
                    child.measure(MeasureSpec.makeMeasureSpec(width - x, MeasureSpec.EXACTLY), height);
                }
                if (place) {
                    child.layout(x, y, x + child.getMeasuredWidth(), y + dp(LINE));
                }
                x += child.getMeasuredWidth() + dp(GAP);
            }
            return y + dp(LINE);
        }
    }
}
