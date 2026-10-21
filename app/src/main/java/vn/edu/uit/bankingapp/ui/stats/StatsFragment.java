package vn.edu.uit.bankingapp.ui.stats;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.chip.ChipGroup;

import java.util.Locale;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.ui.SubScreenActivity;

public class StatsFragment extends Fragment {

    private static final Locale VI = Locale.forLanguageTag("vi-VN");

    private static final String[] CATEGORIES = {"Ăn uống", "Mua sắm", "Hoá đơn", "Di chuyển", "Khác"};
    private static final int[] CATEGORY_COLORS = {
            R.color.accent, R.color.info, R.color.peach, R.color.teal, R.color.cat_other};

    // Tổng chi 6 tháng gần nhất (T5 → T10)
    private static final String[] BAR_LABELS = {"T5", "T6", "T7", "T8", "T9", "T10"};
    private static final long[] BAR_VALUES = {
            2_100_000, 2_400_000, 1_900_000, 2_600_000, 2_100_000, 1_845_000};

    // % theo danh mục của Tháng 8, 9, 10 (sau này lấy từ backend)
    private static final int[][] PERCENTS = {
            {35, 28, 20, 12, 5},
            {36, 22, 25, 11, 6},
            {38, 24, 22, 10, 6}
    };

    // Nhận xét mẫu, sau này thay bằng kết quả từ Gemini
    private static final String[] AI_NOTES = {
            "Tháng 8 bạn mua sắm nhiều hơn hẳn mọi tháng (28%). Đặt hạn mức mua sắm khoảng 600.000 VND/tháng sẽ dễ kiểm soát hơn.",
            "Hoá đơn tăng lên 25% do tiền điện mùa nóng. Hạn chế bật điều hoà ban ngày có thể bớt 80.000 – 100.000 VND.",
            "Ăn uống chiếm nhiều nhất (38%), phần lớn là trà sữa. Giảm 2 ly mỗi tuần, bạn tiết kiệm được khoảng 280.000 VND/tháng."
    };

    private DonutChartView donut;
    private LinearLayout legend, barChart;
    private TextView tvTotalLabel, tvTotal, tvCompare, tvAiNote;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_stats, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        SubScreenActivity.addBackIfStandalone(this, view.findViewById(R.id.header));

        // Đẩy tiêu đề xuống dưới thanh trạng thái
        View header = view.findViewById(R.id.header);
        int baseTop = header.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(header, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.statusBars());
            v.setPadding(v.getPaddingLeft(), baseTop + bars.top, v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });
        ViewCompat.requestApplyInsets(view);

        donut = view.findViewById(R.id.donut);
        legend = view.findViewById(R.id.legend);
        barChart = view.findViewById(R.id.barChart);
        tvTotalLabel = view.findViewById(R.id.tvTotalLabel);
        tvTotal = view.findViewById(R.id.tvTotal);
        tvCompare = view.findViewById(R.id.tvCompare);
        tvAiNote = view.findViewById(R.id.tvAiNote);

        ChipGroup chipMonths = view.findViewById(R.id.chipMonths);
        chipMonths.setOnCheckedStateChangeListener((group, ids) -> {
            if (ids.isEmpty()) return;
            int id = ids.get(0);
            if (id == R.id.chipM8) showMonth(0);
            else if (id == R.id.chipM9) showMonth(1);
            else showMonth(2);
        });

        view.findViewById(R.id.btnCalendar).setOnClickListener(v -> toast("Chọn tháng khác: đang làm"));
        view.findViewById(R.id.tvAiMore).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), AiAnalysisActivity.class)));

        showMonth(2); // mặc định Tháng 10
    }

    /** m = 0 (T8), 1 (T9), 2 (T10) */
    private void showMonth(int m) {
        int barIndex = m + 3;
        int monthNumber = 8 + m;
        long total = BAR_VALUES[barIndex];
        long prev = BAR_VALUES[barIndex - 1];

        tvTotalLabel.setText("Tổng chi tháng " + monthNumber);
        tvTotal.setText(Format.money(total));

        long diff = Math.round((total - prev) * 100.0 / prev);
        boolean down = diff < 0;
        tvCompare.setText((down ? "↓ " : "↑ ") + Math.abs(diff) + "% so với T" + (monthNumber - 1));
        tvCompare.setTextColor(color(down ? R.color.success : R.color.danger));
        tvCompare.setBackgroundTintList(ColorStateList.valueOf(
                color(down ? R.color.success_soft : R.color.danger_soft)));

        // Chú thích + biểu đồ vòng
        int[] colors = new int[CATEGORIES.length];
        float[] values = new float[CATEGORIES.length];
        legend.removeAllViews();
        for (int i = 0; i < CATEGORIES.length; i++) {
            colors[i] = color(CATEGORY_COLORS[i]);
            values[i] = PERCENTS[m][i];

            View row = getLayoutInflater().inflate(R.layout.item_legend, legend, false);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(colors[i]);
            row.findViewById(R.id.dot).setBackground(dot);
            ((TextView) row.findViewById(R.id.tvName)).setText(CATEGORIES[i]);
            ((TextView) row.findViewById(R.id.tvPercent)).setText(PERCENTS[m][i] + "%");
            legend.addView(row);
        }
        donut.setData(values, colors);

        tvAiNote.setText(AI_NOTES[m]);
        renderBars(barIndex);
    }

    private void renderBars(int selected) {
        barChart.removeAllViews();

        long max = 0;
        for (long v : BAR_VALUES) max = Math.max(max, v);
        int maxHeight = dp(90);

        for (int i = 0; i < BAR_VALUES.length; i++) {
            boolean sel = (i == selected);

            LinearLayout col = new LinearLayout(requireContext());
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

            TextView value = new TextView(requireContext());
            value.setText(String.format(VI, "%.1f", BAR_VALUES[i] / 1_000_000f));
            value.setTextSize(12);
            value.setTextColor(color(sel ? R.color.primary : R.color.text_muted));

            View bar = new View(requireContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    dp(30), (int) (maxHeight * BAR_VALUES[i] / (float) max));
            lp.topMargin = dp(4);
            lp.bottomMargin = dp(6);
            bar.setLayoutParams(lp);
            GradientDrawable bg = new GradientDrawable();
            float r = dp(6);
            bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0}); // chỉ bo 2 góc trên
            bg.setColor(color(sel ? R.color.accent : R.color.primary_soft));
            bar.setBackground(bg);

            TextView label = new TextView(requireContext());
            label.setText(BAR_LABELS[i]);
            label.setTextSize(13);
            label.setTextColor(color(sel ? R.color.text_primary : R.color.text_secondary));
            if (sel) label.setTypeface(label.getTypeface(), Typeface.BOLD);

            col.addView(value);
            col.addView(bar);
            col.addView(label);
            barChart.addView(col);
        }
    }

    private int color(@ColorRes int res) {
        return ContextCompat.getColor(requireContext(), res);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String msg) {
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
    }
}