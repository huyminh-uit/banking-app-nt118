package vn.edu.uit.bankingapp.ui.stats;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

/** Biểu đồ vòng (donut) tự vẽ bằng Canvas, có hiệu ứng chạy vòng khi đổi dữ liệu. */
public class DonutChartView extends View {

    private static final float GAP = 2f; // khe hở giữa các phần, tính bằng độ

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float stroke;

    private float[] values = new float[0];
    private int[] colors = new int[0];
    private float progress = 1f;
    private ValueAnimator animator;

    public DonutChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        stroke = 22 * getResources().getDisplayMetrics().density;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
    }

    public void setData(float[] values, int[] colors) {
        this.values = values;
        this.colors = colors;

        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(700);
        animator.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float size = Math.min(getWidth(), getHeight());
        float left = (getWidth() - size) / 2f + stroke / 2f;
        float top = (getHeight() - size) / 2f + stroke / 2f;
        rect.set(left, top, left + size - stroke, top + size - stroke);

        float total = 0f;
        for (float v : values) total += v;
        if (total <= 0f) return;

        float acc = 0f;                 // góc đã vẽ
        float limit = 360f * progress;  // góc tối đa theo animation
        for (int i = 0; i < values.length; i++) {
            float sweep = 360f * values[i] / total;
            float visible = Math.min(sweep, limit - acc);
            if (visible <= 0f) break;

            paint.setColor(colors[i]);
            canvas.drawArc(rect, -90f + acc + GAP / 2f, Math.max(0f, visible - GAP), false, paint);
            acc += sweep;
        }
    }
}