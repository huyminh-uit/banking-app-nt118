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

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.ui.SubScreenActivity;

/**
 * Tab Thống kê: biểu đồ vòng chi tiêu theo danh mục của 1 tháng, biểu đồ cột tổng chi 6 tháng gần nhất, và 1 dòng
 * nhận xét.
 * Số liệu là tổng hợp do server tính (GET /transactions/summary?month=yyyy-MM), app không tự cộng từ danh sách
 * giao dịch. Tải 6 tháng 1 lần rồi giữ trong mảng summaries, đổi tháng xem không cần gọi lại.
 * Vị trí trong 2 mảng months / summaries: 0 là tháng cũ nhất, 5 là tháng này.
 */
public class StatsFragment extends Fragment {

    private static final Locale VI = Locale.forLanguageTag("vi-VN");
    private static final int MONTHS = 6;   // cột biểu đồ: 6 tháng gần nhất
    private static final int[] CATEGORY_COLORS = {
            R.color.accent, R.color.info, R.color.peach, R.color.teal, R.color.cat_other};

    private DonutChartView donut;
    private LinearLayout legend, barChart;
    private TextView tvTotalLabel, tvTotal, tvCompare, tvAiNote;
    private ChipGroup chipMonths;
    private final int[] chipIds = {R.id.chipM8, R.id.chipM9, R.id.chipM10};

    // summaries[i]: tháng thứ i trong 6 tháng (0 = cũ nhất, 5 = tháng này)
    private final Dto.Summary[] summaries = new Dto.Summary[MONTHS];
    private final YearMonth[] months = new YearMonth[MONTHS];
    private int selected = MONTHS - 1;
    private boolean syncing = false;

    /** Chỉ nạp layout. */
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_stats, container, false);
    }

    /**
     * Tính 6 tháng cần xem, đặt tên 3 chip theo 3 tháng gần nhất (id chip trong layout là chipM8/M9/M10 từ bản
     * thiết kế, tên hiển thị thì đặt lại ở đây). Tháng cũ hơn chọn qua nút lịch.
     */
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
        chipMonths = view.findViewById(R.id.chipMonths);

        YearMonth now = YearMonth.now(Transaction.VN);
        for (int i = 0; i < MONTHS; i++) months[i] = now.minusMonths(MONTHS - 1 - i);

        // 3 chip = 3 tháng gần nhất
        for (int k = 0; k < chipIds.length; k++) {
            ((Chip) view.findViewById(chipIds[k])).setText("Tháng " + months[MONTHS - 3 + k].getMonthValue());
        }
        chipMonths.setOnCheckedStateChangeListener((group, ids) -> {
            if (syncing || ids.isEmpty()) return;
            for (int k = 0; k < chipIds.length; k++) {
                if (chipIds[k] == ids.get(0)) select(MONTHS - 3 + k);
            }
        });

        view.findViewById(R.id.btnCalendar).setOnClickListener(v -> pickMonth());
        view.findViewById(R.id.tvAiMore).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), AiAnalysisActivity.class)));

        tvTotalLabel.setText("Tổng chi tháng " + months[selected].getMonthValue());
        tvTotal.setText("…");
        tvAiNote.setText("Đang phân tích chi tiêu…");
    }

    /** Tải lại số liệu mỗi lần mở tab. */
    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    /** Tải tổng thu chi của 6 tháng gần nhất. */
    private void load() {
        for (int i = 0; i < MONTHS; i++) {
            int index = i;
            String m = String.format(Locale.US, "%d-%02d", months[i].getYear(), months[i].getMonthValue());
            Api.call(this, Api.get().summary(m), sum -> {
                summaries[index] = sum;
                renderBars(selected);
                if (index == selected || index == selected - 1) select(selected);
            }, e -> {
                if (index == selected) tvAiNote.setText(e.message);
            });
        }
    }

    /**
     * Hộp thoại chọn 1 trong 6 tháng, tháng mới nhất nằm trên cùng nên vị trí trong danh sách ngược với vị trí
     * trong mảng.
     */
    private void pickMonth() {
        String[] labels = new String[MONTHS];
        for (int i = 0; i < MONTHS; i++) {
            labels[MONTHS - 1 - i] = "Tháng " + months[i].getMonthValue() + "/" + months[i].getYear();
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Chọn tháng")
                .setSingleChoiceItems(labels, MONTHS - 1 - selected, (d, which) -> {
                    d.dismiss();
                    select(MONTHS - 1 - which);
                })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    /** Hiện số liệu của tháng thứ m (0..5). */
    private void select(int m) {
        selected = m;
        syncing = true;
        if (m >= MONTHS - 3) chipMonths.check(chipIds[m - (MONTHS - 3)]);
        else chipMonths.clearCheck();
        syncing = false;

        YearMonth ym = months[m];
        tvTotalLabel.setText("Tổng chi tháng " + ym.getMonthValue());
        Dto.Summary sum = summaries[m];
        renderBars(m);
        if (sum == null) return;
        tvTotal.setText(Format.money(sum.totalOut));

        Dto.Summary prev = m > 0 ? summaries[m - 1] : null;
        if (prev != null && prev.totalOut > 0) {
            long diff = Math.round((sum.totalOut - prev.totalOut) * 100.0 / prev.totalOut);
            boolean down = diff <= 0;
            tvCompare.setVisibility(View.VISIBLE);
            tvCompare.setText((down ? "↓ " : "↑ ") + Math.abs(diff) + "% so với T" + months[m - 1].getMonthValue());
            tvCompare.setTextColor(color(down ? R.color.success : R.color.danger));
            tvCompare.setBackgroundTintList(ColorStateList.valueOf(
                    color(down ? R.color.success_soft : R.color.danger_soft)));
        } else {
            tvCompare.setVisibility(View.GONE);
        }

        // Biểu đồ vòng: 4 danh mục chi nhiều nhất + "Khác"
        List<String> names = new ArrayList<>();
        List<Long> totals = new ArrayList<>();
        long others = 0;
        for (Dto.CategoryTotal c : sum.categories) {
            if (names.size() < 4 && !"Khác".equals(c.category)) {
                names.add(c.category);
                totals.add(c.total);
            } else {
                others += c.total;
            }
        }
        if (others > 0) {
            names.add("Khác");
            totals.add(others);
        }

        int[] colors = new int[names.size()];
        float[] values = new float[names.size()];
        legend.removeAllViews();
        for (int i = 0; i < names.size(); i++) {
            colors[i] = color(CATEGORY_COLORS[i % CATEGORY_COLORS.length]);
            values[i] = totals.get(i);
            int pct = sum.totalOut == 0 ? 0 : Math.round(totals.get(i) * 100f / sum.totalOut);

            View row = getLayoutInflater().inflate(R.layout.item_legend, legend, false);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(colors[i]);
            row.findViewById(R.id.dot).setBackground(dot);
            ((TextView) row.findViewById(R.id.tvName)).setText(names.get(i));
            ((TextView) row.findViewById(R.id.tvPercent)).setText(pct + "%");
            legend.addView(row);
        }
        if (names.isEmpty()) {
            TextView none = new TextView(requireContext());
            none.setText("Chưa có khoản chi nào trong tháng");
            none.setTextColor(color(R.color.text_secondary));
            legend.addView(none);
        }
        donut.setData(values, colors);
        tvAiNote.setText(insight(sum, prev, names, totals));
    }

    /** Nhận xét tự động từ số liệu thật của tháng. */
    private String insight(Dto.Summary sum, @Nullable Dto.Summary prev, List<String> names, List<Long> totals) {
        if (sum.totalOut == 0) {
            return sum.totalIn > 0 ? "Tháng này bạn chưa chi tiêu gì, tiền vào " + Format.money(sum.totalIn) + " VND."
                    : "Chưa có giao dịch nào trong tháng này.";
        }
        StringBuilder sb = new StringBuilder();
        int pct = Math.round(totals.get(0) * 100f / sum.totalOut);
        sb.append(names.get(0)).append(" chiếm nhiều nhất (").append(pct).append("%, ")
                .append(Format.money(totals.get(0))).append(" VND). ");
        if (prev != null && prev.totalOut > 0) {
            long diff = sum.totalOut - prev.totalOut;
            sb.append(diff <= 0 ? "Bạn chi ít hơn tháng trước " : "Bạn chi nhiều hơn tháng trước ")
                    .append(Format.money(Math.abs(diff))).append(" VND. ");
        }
        long net = sum.totalIn - sum.totalOut;
        sb.append(net >= 0 ? "Thu nhiều hơn chi " + Format.money(net) + " VND, có thể gửi tiết kiệm phần dư."
                : "Chi vượt thu " + Format.money(-net) + " VND, nên xem lại các khoản " + names.get(0).toLowerCase(VI) + ".");
        return sb.toString();
    }

    /**
     * Vẽ 6 cột bằng View thường (không dùng thư viện biểu đồ). Chiều cao cột tỉ lệ với tháng chi nhiều nhất (cột
     * đó cao 90dp); tháng không chi vẫn có vạch 2dp để thấy có cột. Số trên đầu cột tính bằng triệu đồng.
     */
    private void renderBars(int selected) {
        barChart.removeAllViews();

        long[] barValues = new long[MONTHS];
        long max = 1;
        for (int i = 0; i < MONTHS; i++) {
            barValues[i] = summaries[i] == null ? 0 : summaries[i].totalOut;
            max = Math.max(max, barValues[i]);
        }
        int maxHeight = dp(90);

        for (int i = 0; i < MONTHS; i++) {
            boolean sel = (i == selected);

            LinearLayout col = new LinearLayout(requireContext());
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

            TextView value = new TextView(requireContext());
            value.setText(String.format(VI, "%.1f", barValues[i] / 1_000_000f));
            value.setTextSize(12);
            value.setTextColor(color(sel ? R.color.primary : R.color.text_muted));

            View bar = new View(requireContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    dp(30), Math.max(dp(2), (int) (maxHeight * barValues[i] / (float) max)));
            lp.topMargin = dp(4);
            lp.bottomMargin = dp(6);
            bar.setLayoutParams(lp);
            GradientDrawable bg = new GradientDrawable();
            float r = dp(6);
            bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0}); // chỉ bo 2 góc trên
            bg.setColor(color(sel ? R.color.accent : R.color.primary_soft));
            bar.setBackground(bg);

            TextView label = new TextView(requireContext());
            label.setText("T" + months[i].getMonthValue());
            label.setTextSize(13);
            label.setTextColor(color(sel ? R.color.text_primary : R.color.text_secondary));
            if (sel) label.setTypeface(label.getTypeface(), Typeface.BOLD);

            col.addView(value);
            col.addView(bar);
            col.addView(label);
            barChart.addView(col);
        }
    }

    /** Viết tắt cho ContextCompat.getColor. */
    private int color(@ColorRes int res) {
        return ContextCompat.getColor(requireContext(), res);
    }

    /** Đổi dp sang pixel. */
    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}