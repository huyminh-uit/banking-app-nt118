package vn.edu.uit.bankingapp.ui.support;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import com.google.android.material.button.MaterialButton;

import java.text.SimpleDateFormat;
import java.util.Date;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Vẽ các bong bóng tin nhắn, dùng chung cho chat nhân viên (50) và trợ lý AI (52). */
public class ChatUi {

    private final Activity a;
    private final LinearLayout list;
    private final NestedScrollView scroll;
    private final String botLetter;   // "L" = nhân viên Lan, null = trợ lý AI
    private final SimpleDateFormat time = new SimpleDateFormat("HH:mm", Ui.VI);

    /**
     * list là nơi thêm bong bóng, scroll để cuộn xuống cuối sau mỗi tin. botLetter là chữ trên ô tròn của bên trả
     * lời, null thì vẽ biểu tượng trợ lý AI.
     */
    public ChatUi(Activity a, LinearLayout list, NestedScrollView scroll, String botLetter) {
        this.a = a;
        this.list = list;
        this.scroll = scroll;
        this.botLetter = botLetter;
    }

    /** Dòng thông báo ở giữa (ngày, "đã kết nối"...). */
    public void system(String text) {
        TextView tv = new TextView(a);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setTextColor(Ui.color(a, R.color.text_secondary));
        tv.setPadding(Ui.dp(a, 12), Ui.dp(a, 4), Ui.dp(a, 12), Ui.dp(a, 4));
        tv.setBackground(round(R.color.divider, 12, 12, 12, 12));
        LinearLayout.LayoutParams lp = wrap();
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = Ui.dp(a, 10);
        list.addView(tv, lp);
        scrollEnd();
    }

    /** Tin của mình: bong bóng hồng bên phải. */
    public void user(String text) {
        addBubble(text(text, true), true);
    }

    /**
     * Tin của nhân viên / trợ lý: bong bóng trắng bên trái. Trả lại TextView để màn gọi sửa nội dung sau (trợ lý
     * AI thay dòng "đang trả lời" bằng câu trả lời).
     */
    public TextView bot(String text) {
        TextView tv = text(text, false);
        addBubble(tv, false);
        return tv;
    }

    /** "•••" khi đối phương đang gõ; trả về view để xoá sau. */
    public View typing() {
        TextView tv = text("•••", false);
        tv.setLetterSpacing(0.2f);
        return addBubble(tv, false);
    }

    /** Gỡ 1 dòng khỏi khung chat (ví dụ dòng "đang gõ"). */
    public void remove(View row) {
        list.removeView(row);
    }

    /** Thẻ giao dịch gửi trong khung chat. */
    public void transaction(Transaction t) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
        card.setBackground(round(R.color.white, 16, 16, 4, 16));

        ImageView ic = new ImageView(a);
        ic.setImageResource(t.isIn() ? R.drawable.ic_arrow_in : R.drawable.ic_arrow_out);
        ic.setImageTintList(Ui.tint(a, t.isIn() ? R.color.success : R.color.danger));
        ic.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        ic.setBackground(round(t.isIn() ? R.color.success_soft : R.color.danger_soft, 10, 10, 10, 10));
        card.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 36), Ui.dp(a, 36)));

        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(Ui.dp(a, 10), 0, Ui.dp(a, 10), 0);
        TextView name = new TextView(a);
        name.setText(t.title());
        name.setTextSize(14);
        name.setTypeface(name.getTypeface(), Typeface.BOLD);
        name.setTextColor(Ui.color(a, R.color.text_primary));
        TextView sub = new TextView(a);
        sub.setText(t.subtitle());
        sub.setTextSize(12);
        sub.setTextColor(Ui.color(a, R.color.text_muted));
        texts.addView(name);
        texts.addView(sub);
        card.addView(texts);

        TextView amount = new TextView(a);
        amount.setText(Format.signedMoney(t.amount, t.isIn()));
        amount.setTextSize(14);
        amount.setTypeface(amount.getTypeface(), Typeface.BOLD);
        amount.setTextColor(Ui.color(a, t.isIn() ? R.color.success : R.color.danger));
        card.addView(amount);

        addBubble(card, true);
    }

    /** Ảnh người dùng gửi. */
    public void image(Uri uri) {
        imageBox().setImageURI(uri);
    }

    /** Ô ảnh trống (ảnh tải từ server xong mới đặt vào). */
    public ImageView imageBox() {
        ImageView iv = new ImageView(a);
        iv.setMinimumWidth(Ui.dp(a, 120));
        iv.setMinimumHeight(Ui.dp(a, 90));
        iv.setAdjustViewBounds(true);
        iv.setMaxWidth(Ui.dp(a, 200));
        iv.setMaxHeight(Ui.dp(a, 240));
        iv.setClipToOutline(true);
        iv.setBackground(round(R.color.white, 16, 16, 4, 16));
        addBubble(iv, true);
        return iv;
    }

    /** Hàng nút bấm dưới tin nhắn của bot. */
    public void actions(String[] labels, Runnable[] actions) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Ui.dp(a, botLetter == null ? 36 : 36), Ui.dp(a, 4), 0, 0);
        for (int i = 0; i < labels.length; i++) {
            MaterialButton b = new MaterialButton(a, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            b.setText(labels[i]);
            b.setTextSize(13);
            b.setAllCaps(false);
            b.setTextColor(Ui.color(a, R.color.primary));
            b.setStrokeColor(Ui.tint(a, R.color.primary));
            b.setInsetTop(0);
            b.setInsetBottom(0);
            b.setMinHeight(Ui.dp(a, 38));
            Runnable act = actions[i];
            b.setOnClickListener(v -> act.run());
            LinearLayout.LayoutParams lp = wrap();
            lp.setMarginEnd(Ui.dp(a, 8));
            row.addView(b, lp);
        }
        list.addView(row);
        scrollEnd();
    }

    /**
     * Cuộn xuống tin mới nhất. Dùng post để chạy sau khi dòng mới đã được đo kích thước, gọi thẳng thì cuộn thiếu.
     */
    public void scrollEnd() {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    // ------------------------------------------------------------

    /**
     * Tạo bong bóng chữ. Góc phía người nói bo nhỏ (4dp) còn 3 góc kia bo tròn 18dp, tạo cái "đuôi" của bong bóng.
     */
    private TextView text(String s, boolean fromUser) {
        TextView tv = new TextView(a);
        tv.setText(s);
        tv.setTextSize(15);
        tv.setLineSpacing(Ui.dp(a, 2), 1f);
        tv.setMaxWidth(Ui.dp(a, 260));
        tv.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 10));
        tv.setTextColor(Ui.color(a, fromUser ? R.color.white : R.color.text_primary));
        tv.setBackground(fromUser ? round(R.color.primary, 18, 18, 4, 18) : round(R.color.white, 4, 18, 18, 18));
        return tv;
    }

    /** Thêm một dòng tin: (avatar) + bong bóng + giờ. */
    private View addBubble(View bubble, boolean fromUser) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(fromUser ? Gravity.END : Gravity.START);

        if (!fromUser) {
            row.addView(avatar(), new LinearLayout.LayoutParams(Ui.dp(a, 28), Ui.dp(a, 28)));
        }

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(fromUser ? Gravity.END : Gravity.START);
        col.setPadding(fromUser ? 0 : Ui.dp(a, 8), 0, 0, 0);
        col.addView(bubble);

        TextView tvTime = new TextView(a);
        tvTime.setText(time.format(new Date()) + (fromUser ? "  ✓" : ""));
        tvTime.setTextSize(11);
        tvTime.setTextColor(Ui.color(a, R.color.text_muted));
        tvTime.setPadding(Ui.dp(a, 4), Ui.dp(a, 2), Ui.dp(a, 4), 0);
        col.addView(tvTime);
        row.addView(col);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(a, 10);
        list.addView(row, lp);
        scrollEnd();
        return row;
    }

    /** Ô tròn đầu dòng của bên trả lời: biểu tượng lấp lánh cho trợ lý AI, hoặc chữ cái cho nhân viên. */
    private View avatar() {
        if (botLetter == null) {
            ImageView iv = new ImageView(a);
            iv.setImageResource(R.drawable.ic_sparkle);
            iv.setImageTintList(Ui.tint(a, R.color.white));
            iv.setPadding(Ui.dp(a, 6), Ui.dp(a, 6), Ui.dp(a, 6), Ui.dp(a, 6));
            iv.setBackground(round(R.color.ai, 14, 14, 14, 14));
            return iv;
        }
        TextView tv = new TextView(a);
        tv.setText(botLetter);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(13);
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        tv.setTextColor(Ui.color(a, R.color.white));
        tv.setBackground(round(R.color.teal, 14, 14, 14, 14));
        return tv;
    }

    /** Nền bo góc: trái-trên, phải-trên, phải-dưới, trái-dưới (dp). */
    private GradientDrawable round(int color, int tl, int tr, int br, int bl) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Ui.color(a, color));
        float[] r = {Ui.dp(a, tl), Ui.dp(a, tl), Ui.dp(a, tr), Ui.dp(a, tr),
                Ui.dp(a, br), Ui.dp(a, br), Ui.dp(a, bl), Ui.dp(a, bl)};
        g.setCornerRadii(r);
        return g;
    }

    /** LayoutParams co theo nội dung. */
    private LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }
}
