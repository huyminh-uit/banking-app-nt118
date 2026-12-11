package vn.edu.uit.bankingapp.ui.ekyc;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

/**
 * Lớp phủ lên hình camera ở màn chụp CCCD: 1 khung chữ nhật bo góc đúng tỉ lệ thẻ (85,6 x 54 mm), phần bên ngoài
 * khung bị làm tối để người dùng biết đặt thẻ vào đâu.
 */
public class CardOverlayView extends View {

    private static final float CARD_RATIO = 85.6f / 54f;

    private final Paint dim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF frame = new RectF();
    private final Path path = new Path();
    private final float d;

    /** Chuẩn bị sẵn bút vẽ: nền tối trong suốt 60% và viền trắng 3dp. */
    public CardOverlayView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        d = getResources().getDisplayMetrics().density;
        dim.setColor(Color.parseColor("#99000000"));
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(3 * d);
        border.setColor(Color.WHITE);
    }

    /** Vị trí khung (để đặt chữ hướng dẫn ngay trên khung). */
    public RectF frame() {
        return frame;
    }

    /**
     * Tính vị trí khung khi biết kích thước màn: rộng 86% màn hình, tâm nằm ở 40% chiều cao.
     * Cách "đục lỗ": tạo 1 path gồm hình chữ nhật cả màn + hình khung thẻ với kiểu tô EVEN_ODD. Vùng nào bị 2 hình
     * cùng phủ (chính là khung thẻ) thì không được tô, nên chỉ phần ngoài khung bị làm tối.
     */
    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float width = w * 0.86f;
        float height = width / CARD_RATIO;
        float left = (w - width) / 2f;
        float top = h * 0.40f - height / 2f;
        frame.set(left, top, left + width, top + height);

        float r = 16 * d;
        path.reset();
        path.setFillType(Path.FillType.EVEN_ODD);
        path.addRect(0, 0, w, h, Path.Direction.CW);
        path.addRoundRect(frame, r, r, Path.Direction.CW);
    }

    /** Tô phần tối rồi vẽ viền trắng quanh khung. */
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawPath(path, dim);
        canvas.drawRoundRect(frame, 16 * d, 16 * d, border);
    }
}
