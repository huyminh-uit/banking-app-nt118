package vn.edu.uit.bankingapp.ui.transfer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import vn.edu.uit.bankingapp.R;

/** Viền oval quanh khuôn mặt, phần xanh chạy theo % so khớp. */
public class FaceRingView extends View {

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float progress = 0f;

    /** 2 bút vẽ: vòng nền xám 4dp và cung tiến độ xanh 6dp đầu tròn. */
    public FaceRingView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float d = getResources().getDisplayMetrics().density;

        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(4 * d);
        track.setColor(Color.parseColor("#4A5061"));

        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(6 * d);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(ContextCompat.getColor(context, R.color.success));
    }

    /** p từ 0 đến 1 */
    public void setProgress(float p) {
        progress = p;
        invalidate();
    }

    /** Vẽ vòng oval nền rồi cung xanh chạy từ đỉnh theo chiều kim đồng hồ, dài theo progress (0 → 1). */
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float inset = arc.getStrokeWidth() / 2f;
        rect.set(inset, inset, getWidth() - inset, getHeight() - inset);
        canvas.drawOval(rect, track);
        if (progress > 0f) canvas.drawArc(rect, -90f, 360f * progress, false, arc);
    }
}
