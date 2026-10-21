package vn.edu.uit.bankingapp.ui.transfer;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 23: bảng nhập mã PIN 6 số với bàn phím số riêng. */
public class PinSheet {

    public interface Listener {
        void onSuccess();
        void onLocked();
    }

    private static final int LENGTH = 6;
    private static final int MAX_TRIES = 3;
    private static final String[] KEYS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫"};

    private final Context context;
    private final Listener listener;
    private final BottomSheetDialog dialog;
    private final LinearLayout pinBoxes;
    private final TextView tvError;
    private final StringBuilder pin = new StringBuilder();
    private int tries = 0;
    private boolean checking = false;

    public static void show(Context context, String subtitle, Listener listener) {
        new PinSheet(context, subtitle, listener).dialog.show();
    }

    private PinSheet(Context context, String subtitle, Listener listener) {
        this.context = context;
        this.listener = listener;

        View view = LayoutInflater.from(context).inflate(R.layout.sheet_pin, null);
        dialog = new BottomSheetDialog(context);
        dialog.setContentView(view);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.getBehavior().setSkipCollapsed(true);
        View parent = (View) view.getParent();
        if (parent != null) parent.setBackgroundColor(Color.TRANSPARENT);

        ((TextView) view.findViewById(R.id.tvSub)).setText(subtitle);
        pinBoxes = view.findViewById(R.id.pinBoxes);
        tvError = view.findViewById(R.id.tvError);
        view.findViewById(R.id.tvForgot).setOnClickListener(v -> Toast.makeText(context,
                "Gọi tổng đài 1900 1234 để được cấp lại mã PIN", Toast.LENGTH_SHORT).show());

        buildBoxes();
        buildKeypad(view.findViewById(R.id.keypad));
        refresh();
    }

    private void buildBoxes() {
        for (int i = 0; i < LENGTH; i++) {
            FrameLayout box = new FrameLayout(context);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(context, 44), Ui.dp(context, 52));
            lp.setMargins(Ui.dp(context, 4), 0, Ui.dp(context, 4), 0);
            box.setLayoutParams(lp);

            View dot = new View(context);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(Ui.color(context, R.color.primary));
            dot.setBackground(dotBg);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(Ui.dp(context, 12), Ui.dp(context, 12));
            dlp.gravity = Gravity.CENTER;
            box.addView(dot, dlp);

            pinBoxes.addView(box);
        }
    }

    private void buildKeypad(GridLayout keypad) {
        TypedValue ripple = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);

        for (String key : KEYS) {
            TextView tv = new TextView(context);
            tv.setText(key);
            tv.setGravity(Gravity.CENTER);
            tv.setTextSize(key.equals("⌫") ? 22 : 24);
            tv.setTextColor(Ui.color(context, R.color.text_primary));
            tv.setTypeface(tv.getTypeface(), Typeface.BOLD);

            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = Ui.dp(context, 58);
            tv.setLayoutParams(lp);

            if (!key.isEmpty()) {
                tv.setBackgroundResource(ripple.resourceId);
                tv.setOnClickListener(v -> press(key));
            }
            keypad.addView(tv);
        }
    }

    private void press(String key) {
        if (checking) return;
        if (key.equals("⌫")) {
            if (pin.length() > 0) pin.deleteCharAt(pin.length() - 1);
        } else if (pin.length() < LENGTH) {
            pin.append(key);
            tvError.setVisibility(View.GONE);
        }
        refresh();

        if (pin.length() == LENGTH) {
            checking = true;
            pinBoxes.postDelayed(this::verify, 180); // cho người dùng thấy chấm thứ 6
        }
    }

    /** Vẽ lại 6 ô: ô đã nhập có chấm, ô đang chờ viền hồng đậm. */
    private void refresh() {
        for (int i = 0; i < LENGTH; i++) {
            FrameLayout box = (FrameLayout) pinBoxes.getChildAt(i);
            boolean active = i == pin.length();
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Ui.color(context, R.color.white));
            bg.setCornerRadius(Ui.dp(context, 12));
            bg.setStroke(Ui.dp(context, active ? 2 : 1.5f),
                    Ui.color(context, active ? R.color.primary : R.color.border));
            box.setBackground(bg);
            box.getChildAt(0).setVisibility(i < pin.length() ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private void verify() {
        checking = false;
        if (pin.toString().equals(AppSettings.getPin(context))) {
            dialog.dismiss();
            listener.onSuccess();
            return;
        }

        tries++;
        pin.setLength(0);
        refresh();
        ObjectAnimator.ofFloat(pinBoxes, "translationX", 0, 24, -24, 16, -16, 8, -8, 0)
                .setDuration(400).start();

        if (tries >= MAX_TRIES) {
            dialog.dismiss();
            listener.onLocked();
        } else {
            tvError.setText("Mã PIN không đúng, còn " + (MAX_TRIES - tries) + " lần thử");
            tvError.setVisibility(View.VISIBLE);
        }
    }
}
