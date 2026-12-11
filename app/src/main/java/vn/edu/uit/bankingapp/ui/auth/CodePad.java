package vn.edu.uit.bankingapp.ui.auth;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Consumer;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Ô nhập mã 6 số + bàn phím số tự vẽ, dùng chung cho màn OTP (08) và Tạo mã PIN (09). OTP hiện chữ số, PIN hiện
 * chấm tròn (masked = true).
 * Tự vẽ bàn phím thay vì dùng bàn phím của điện thoại để bố cục màn hình không bị bàn phím đẩy lên, và PIN không
 * lọt vào gợi ý / bộ nhớ của bàn phím bên ngoài.
 * Lớp này không phải View: nó nhận sẵn 2 khung trống trong layout (hàng ô và lưới phím) rồi tự thêm view con vào.
 */
public class CodePad {

    public static final int LENGTH = 6;
    private static final String[] KEYS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫"};

    private final Context c;
    private final LinearLayout boxes;
    private final boolean masked;
    private final StringBuilder code = new StringBuilder();
    private boolean error = false;

    /** onChange nhận mã hiện tại mỗi lần bấm phím. */
    public CodePad(LinearLayout boxes, GridLayout keypad, boolean masked, Consumer<String> onChange) {
        this.c = boxes.getContext();
        this.boxes = boxes;
        this.masked = masked;
        buildBoxes();
        buildKeypad(keypad, key -> {
            if (key.equals("⌫")) {
                if (code.length() > 0) code.deleteCharAt(code.length() - 1);
            } else if (code.length() < LENGTH) {
                code.append(key);
            }
            error = false;
            render();
            onChange.accept(code.toString());
        });
        render();
    }

    /** Mã đang nhập. */
    public String code() {
        return code.toString();
    }

    /** Gán lại mã (thường là set("") để xoá) và bỏ trạng thái báo lỗi. */
    public void set(String value) {
        code.setLength(0);
        code.append(value);
        error = false;
        render();
    }

    /** Báo sai: viền đỏ, rung, xoá mã. */
    public void fail() {
        error = true;
        render();
        ObjectAnimator.ofFloat(boxes, "translationX", 0, 24, -24, 16, -16, 8, -8, 0)
                .setDuration(400).start();
        boxes.postDelayed(() -> set(""), 450);
    }

    /** Tạo 6 ô. Mỗi ô có sẵn cả chữ số lẫn chấm tròn chồng lên nhau, render() sẽ chọn hiện cái nào. */
    private void buildBoxes() {
        boxes.removeAllViews();
        for (int i = 0; i < LENGTH; i++) {
            FrameLayout box = new FrameLayout(c);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 46), Ui.dp(c, 56));
            lp.setMargins(Ui.dp(c, 4), 0, Ui.dp(c, 4), 0);
            box.setLayoutParams(lp);

            TextView digit = new TextView(c);
            digit.setGravity(Gravity.CENTER);
            digit.setTextSize(22);
            digit.setTypeface(digit.getTypeface(), Typeface.BOLD);
            digit.setTextColor(Ui.color(c, R.color.text_primary));
            box.addView(digit, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

            View dot = new View(c);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(Ui.color(c, R.color.primary));
            dot.setBackground(dotBg);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(Ui.dp(c, 12), Ui.dp(c, 12));
            dlp.gravity = Gravity.CENTER;
            box.addView(dot, dlp);

            boxes.addView(box);
        }
    }

    /** Vẽ lại 6 ô theo mã hiện tại: ô đang chờ nhập viền hồng, đang báo sai thì cả 6 ô viền đỏ. */
    private void render() {
        for (int i = 0; i < LENGTH; i++) {
            FrameLayout box = (FrameLayout) boxes.getChildAt(i);
            boolean filled = i < code.length();
            boolean active = i == code.length();

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Ui.color(c, R.color.white));
            bg.setCornerRadius(Ui.dp(c, 12));
            int stroke = error ? R.color.danger : active ? R.color.primary : R.color.border;
            bg.setStroke(Ui.dp(c, active || error ? 2 : 1.5f), Ui.color(c, stroke));
            box.setBackground(bg);

            TextView digit = (TextView) box.getChildAt(0);
            View dot = box.getChildAt(1);
            digit.setText(filled && !masked ? String.valueOf(code.charAt(i)) : "");
            dot.setVisibility(filled && masked ? View.VISIBLE : View.INVISIBLE);
        }
    }

    /**
     * Tạo 12 phím theo thứ tự trong KEYS. Phím rỗng (bên trái số 0) chỉ để giữ chỗ nên không gắn sự kiện bấm.
     */
    private void buildKeypad(GridLayout keypad, Consumer<String> onKey) {
        TypedValue ripple = new TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);

        for (String key : KEYS) {
            TextView tv = new TextView(c);
            tv.setText(key);
            tv.setGravity(Gravity.CENTER);
            tv.setTextSize(24);
            tv.setTextColor(Ui.color(c, R.color.text_primary));
            tv.setTypeface(tv.getTypeface(), Typeface.BOLD);

            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = Ui.dp(c, 60);
            tv.setLayoutParams(lp);

            if (!key.isEmpty()) {
                tv.setBackgroundResource(ripple.resourceId);
                tv.setOnClickListener(v -> onKey.accept(key));
            }
            keypad.addView(tv);
        }
    }
}
