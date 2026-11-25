package vn.edu.uit.bankingapp.ui.card;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Cards;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Vẽ mặt trước của thẻ: nền theo loại thẻ, chip, số thẻ, tên chủ thẻ, logo NAPAS/VISA.
 * mini = true: hình thu nhỏ trong danh sách (chỉ nền + logo).
 */
public class CardFaceView extends View {

    private static final float RATIO = 1.586f; // tỉ lệ thẻ ngân hàng thật

    private Cards.Type type = Cards.ALL[0];
    private boolean full, locked, mini;
    private String holder = null;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private Typeface regular, bold;

    public CardFaceView(Context c) {
        this(c, null);
    }

    public CardFaceView(Context c, @Nullable AttributeSet attrs) {
        super(c, attrs);
        try {
            regular = ResourcesCompat.getFont(c, R.font.be_vietnam_pro_medium);
            bold = ResourcesCompat.getFont(c, R.font.be_vietnam_pro_bold);
        } catch (Exception e) {
            regular = Typeface.DEFAULT;
            bold = Typeface.DEFAULT_BOLD;
        }
        setElevation(Ui.dp(c, 6));
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius());
            }
        });
    }

    public void setType(Cards.Type t) {
        type = t;
        invalidate();
    }

    public Cards.Type getType() {
        return type;
    }

    /** Tên in trên thẻ (mặc định là tên chủ tài khoản, viết hoa không dấu). */
    public void setHolder(String name) {
        holder = name;
        invalidate();
    }

    /** Hiện đủ 16 số (sau khi xác thực PIN). */
    public void setShowFull(boolean value) {
        full = value;
        invalidate();
    }

    public void setLocked(boolean value) {
        locked = value;
        invalidate();
    }

    public void setMini(boolean value) {
        mini = value;
        setElevation(value ? 0 : Ui.dp(getContext(), 6));
        invalidate();
    }

    private float radius() {
        return getWidth() * (mini ? 0.08f : 0.055f);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(w, Math.round(w / RATIO));
    }

    private int[] colors() {
        if (type.key.equals(Cards.VISA)) return new int[]{0xFF3B6FE0, 0xFF1C3A9A};
        if (type.key.equals(Cards.PLATINUM)) return new int[]{0xFF4A4A4E, 0xFF111114};
        return new int[]{0xFFE8879F, 0xFFC2557A};
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float s = w / 300f; // tỉ lệ chữ theo bề ngang thẻ
        int[] col = colors();
        rect.set(0, 0, w, h);

        paint.setShader(new LinearGradient(0, 0, w, h, col[0], col[1], Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, radius(), radius(), paint);
        paint.setShader(null);

        // Vòng tròn trang trí góc phải
        canvas.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(rect, radius(), radius(), android.graphics.Path.Direction.CW);
        canvas.clipPath(clip);
        paint.setColor(Color.argb(22, 255, 255, 255));
        canvas.drawCircle(w * 0.86f, h * 0.05f, h * 0.72f, paint);
        canvas.restore();

        paint.setColor(Color.WHITE);
        if (mini) {
            paint.setTypeface(bold);
            paint.setTextSize(h * 0.26f);
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(type.brand, w - h * 0.14f, h - h * 0.16f, paint);
            paint.setTextAlign(Paint.Align.LEFT);
            return;
        }

        float pad = 18 * s;
        // Tên ngân hàng + loại thẻ
        paint.setTypeface(bold);
        paint.setTextSize(14 * s);
        canvas.drawText("Banking App", pad, pad + 12 * s, paint);
        paint.setTypeface(regular);
        paint.setTextSize(10.5f * s);
        paint.setColor(0xFFFFD4A3);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(type.label, w - pad, pad + 11 * s, paint);
        paint.setTextAlign(Paint.Align.LEFT);

        // Chip
        paint.setColor(0xFFF2C14E);
        RectF chip = new RectF(pad, h * 0.34f, pad + 30 * s, h * 0.34f + 22 * s);
        canvas.drawRoundRect(chip, 5 * s, 5 * s, paint);

        // Số thẻ
        paint.setColor(Color.WHITE);
        paint.setTypeface(regular);
        paint.setTextSize(14 * s);
        paint.setLetterSpacing(0.08f);
        String number = full ? type.number(true) : "••••  ••••  ••••  " + type.last4();
        canvas.drawText(number, pad, h * 0.63f, paint);
        paint.setLetterSpacing(0f);

        // Tên chủ thẻ + logo
        paint.setTextSize(11.5f * s);
        paint.setColor(Color.argb(230, 255, 255, 255));
        String name = holder != null ? holder : Ui.norm(AccountStore.ownerName()).toUpperCase(Ui.VI);
        canvas.drawText(name, pad, h - pad, paint);
        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.create(bold, Typeface.BOLD_ITALIC));
        paint.setTextSize(type.brand.equals("VISA") ? 22 * s : 17 * s);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(type.brand, w - pad, h - pad, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(regular);

        // Thẻ đang khoá: phủ tối + chữ
        if (locked) {
            paint.setColor(Color.argb(120, 0, 0, 0));
            canvas.drawRoundRect(rect, radius(), radius(), paint);
            paint.setColor(Color.WHITE);
            paint.setTypeface(bold);
            paint.setTextSize(15 * s);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("ĐÃ KHOÁ", w / 2, h / 2 + 5 * s, paint);
            paint.setTextAlign(Paint.Align.LEFT);
        }
    }
}
