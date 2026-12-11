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

    /** Bút vẽ kiểu nét (STROKE) dày 22dp: vẽ cung tròn bằng nét dày sẽ ra hình vành khuyên. */
    public DonutChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        stroke = 22 * getResources().getDisplayMetrics().density;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
    }

    /**
     * Đặt dữ liệu mới (giá trị từng phần và màu tương ứng) rồi chạy hiệu ứng vẽ dần trong 0,7 giây: progress đi từ
     * 0 tới 1, mỗi bước vẽ lại.
     */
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

    /**
     * Vẽ lần lượt từng cung, bắt đầu từ đỉnh (-90 độ) theo chiều kim đồng hồ. Mỗi phần chiếm số độ = 360 × giá trị
     * / tổng, trừ đi 2 độ làm khe hở.
     * Hiệu ứng: chỉ được vẽ tới góc 360 × progress, cung nào vượt quá thì cắt bớt, các cung sau chưa vẽ.
     * Hình chữ nhật bao lùi vào nửa bề dày nét để nét vẽ không bị cắt ở mép View.
     */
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