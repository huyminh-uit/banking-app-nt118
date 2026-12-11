package vn.edu.uit.bankingapp.ui.qr;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

/** Lớp phủ khung quét: làm tối xung quanh, 4 góc cam, vạch quét chạy lên xuống. */
public class ScanOverlayView extends View {

    private final Paint dim = new Paint();
    private final Paint corner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private float lineProgress = 0f;
    private ValueAnimator anim;

    /** Chuẩn bị bút vẽ: nền tối, 4 góc cam bo đầu, vạch quét hồng. */
    public ScanOverlayView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        d = getResources().getDisplayMetrics().density;

        dim.setColor(Color.parseColor("#99000000"));

        corner.setStyle(Paint.Style.STROKE);
        corner.setStrokeWidth(5 * d);
        corner.setStrokeCap(Paint.Cap.ROUND);
        corner.setColor(Color.parseColor("#FF6B3D"));

        line.setStrokeWidth(2 * d);
        line.setColor(Color.parseColor("#FF4D6D"));
    }

    /**
     * View vừa được gắn lên màn hình: chạy hoạt ảnh vạch quét. lineProgress đi từ 0 → 1 rồi ngược lại mãi mãi, mỗi
     * lần đổi thì vẽ lại.
     */
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(1800);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.addUpdateListener(a -> {
            lineProgress = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    /** Rời màn hình thì dừng hoạt ảnh, không thì nó chạy ngầm mãi. */
    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    /**
     * Vẽ khung quét vuông rộng 68% màn hình, tâm ở 40% chiều cao: 4 hình chữ nhật tối bao quanh, 8 đoạn thẳng làm
     * 4 góc, và vạch quét ở vị trí theo lineProgress.
     */
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        float size = w * 0.68f;
        float left = (w - size) / 2f, top = h * 0.40f - size / 2f;
        float right = left + size, bottom = top + size;

        // Làm tối 4 phía ngoài khung
        canvas.drawRect(0, 0, w, top, dim);
        canvas.drawRect(0, bottom, w, h, dim);
        canvas.drawRect(0, top, left, bottom, dim);
        canvas.drawRect(right, top, w, bottom, dim);

        // 4 góc
        float len = 30 * d;
        canvas.drawLine(left, top, left + len, top, corner);
        canvas.drawLine(left, top, left, top + len, corner);
        canvas.drawLine(right, top, right - len, top, corner);
        canvas.drawLine(right, top, right, top + len, corner);
        canvas.drawLine(left, bottom, left + len, bottom, corner);
        canvas.drawLine(left, bottom, left, bottom - len, corner);
        canvas.drawLine(right, bottom, right - len, bottom, corner);
        canvas.drawLine(right, bottom, right, bottom - len, corner);

        // Vạch quét
        float y = top + 12 * d + (size - 24 * d) * lineProgress;
        canvas.drawLine(left + 12 * d, y, right - 12 * d, y, line);
    }
}
