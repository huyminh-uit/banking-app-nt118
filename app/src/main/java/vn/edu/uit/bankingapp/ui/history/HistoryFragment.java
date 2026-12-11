package vn.edu.uit.bankingapp.ui.history;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.ui.BalanceWatcher;
import vn.edu.uit.bankingapp.ui.SubScreenActivity;
import vn.edu.uit.bankingapp.utils.Categories;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 28 (lịch sử giao dịch) + màn 29 (bảng bộ lọc).
 * Cách lấy dữ liệu: server trả giao dịch theo trang 100 dòng, mới nhất trước (GET
 * /transactions?limit=100&before=...). App giữ các trang đã tải trong `transactions` rồi LỌC TRÊN MÁY theo tháng /
 * khoảng ngày / loại / danh mục / từ khoá. Lọc trên máy nên đổi bộ lọc không phải gọi server lại.
 * Vì chỉ có những trang đã tải, khi người dùng lùi về tháng cũ hơn thì ensureLoaded() tự tải thêm trang cho tới
 * khi phủ hết khoảng đang xem.
 * 2 chế độ xem thời gian: mặc định xem theo tháng (2 mũi tên lùi / tới, monthOffset), hoặc theo khoảng chọn trong
 * bộ lọc (filter.period).
 */
public class HistoryFragment extends Fragment implements BalanceWatcher.Listener {

    private static final int TYPE_ALL = 0, TYPE_IN = 1, TYPE_OUT = 2;
    private static final int P_NONE = -1, P_7 = 0, P_30 = 1, P_MONTH = 2, P_CUSTOM = 3;
    private static final int PAGE = 100;

    /** Điều kiện lọc hiện tại. */
    private static class Filter {
        int period = P_NONE;
        long from, to;               // dùng khi period = P_CUSTOM (mili giây)
        int type = TYPE_ALL;
        Set<String> categories = new HashSet<>();
        String query = "";

        /** Bản sao để chỉnh trong bảng bộ lọc. Bấm Áp dụng mới thay bộ lọc thật, đóng bảng thì bỏ. */
        Filter copy() {
            Filter f = new Filter();
            f.period = period;
            f.from = from;
            f.to = to;
            f.type = type;
            f.categories = new HashSet<>(categories);
            f.query = query;
            return f;
        }

        /** Đang có lọc gì không (để chọn câu báo khi danh sách trống). */
        boolean active() {
            return period != P_NONE || !categories.isEmpty() || !query.isEmpty();
        }
    }

    private final SimpleDateFormat dayFormat = new SimpleDateFormat("dd/MM/yyyy", Ui.VI);

    private final List<Transaction> transactions = new ArrayList<>();
    private boolean hasMore = false, loading = false, loadedOnce = false;
    /** Mốc để xin trang kế tiếp: server trả về trong mỗi trang, gửi lại ở tham số before. */
    private Long nextBefore = null;
    private Filter filter = new Filter();
    private Calendar latest;          // hôm nay
    private int monthOffset = 0;      // 0 = tháng này, -1 = tháng trước...

    private LinearLayout listContainer;
    private TextView tvEmpty, tvMonth, tvTotalIn, tvTotalOut;
    private ChipGroup chipGroup;
    private ImageButton btnFilter, btnSearch;
    /** Đang tự đổi trạng thái 3 chip bằng code, bỏ qua sự kiện để không vẽ lại 2 lần. */
    private boolean syncingChips = false;

    /** Chỉ nạp layout. */
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_history, container, false);
    }

    /**
     * Gắn các nút. Fragment này dùng ở 2 nơi: làm tab trong MainActivity, và làm màn riêng trong SubScreenActivity
     * (khi đó addBackIfStandalone thêm nút Back).
     */
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        SubScreenActivity.addBackIfStandalone(this, view.findViewById(R.id.header));

        View header = view.findViewById(R.id.header);
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            header.setPadding(header.getPaddingLeft(), bars.top + dp(12),
                    header.getPaddingRight(), header.getPaddingBottom());
            return insets;
        });
        ViewCompat.requestApplyInsets(view);

        listContainer = view.findViewById(R.id.listContainer);
        tvEmpty = view.findViewById(R.id.tvEmpty);
        tvMonth = view.findViewById(R.id.tvMonth);
        tvTotalIn = view.findViewById(R.id.tvTotalIn);
        tvTotalOut = view.findViewById(R.id.tvTotalOut);
        chipGroup = view.findViewById(R.id.chipGroup);
        btnFilter = view.findViewById(R.id.btnFilter);
        btnSearch = view.findViewById(R.id.btnSearch);

        latest = startOfDayCal(System.currentTimeMillis());

        chipGroup.setOnCheckedStateChangeListener((group, ids) -> {
            if (syncingChips) return;
            filter.type = ids.contains(R.id.chipIn) ? TYPE_IN : ids.contains(R.id.chipOut) ? TYPE_OUT : TYPE_ALL;
            render();
        });

        btnSearch.setOnClickListener(v -> askQuery());
        btnFilter.setOnClickListener(v -> showFilter());
        view.findViewById(R.id.btnPrevMonth).setOnClickListener(v -> changeMonth(-1));
        view.findViewById(R.id.btnNextMonth).setOnClickListener(v -> changeMonth(1));

        tvEmpty.setText("Đang tải lịch sử giao dịch…");
        tvEmpty.setVisibility(View.VISIBLE);
    }

    /** Mỗi lần mở lại tab thì tải trang mới nhất (có giao dịch vừa làm). */
    @Override
    public void onResume() {
        super.onResume();
        BalanceWatcher.setListener(this);
        reload();
    }

    /** Thôi nghe biến động số dư khi rời màn. */
    @Override
    public void onPause() {
        super.onPause();
        BalanceWatcher.clearListener(this);
    }

    /** Đang mở tab Lịch sử mà có tiền vào/ra thì tải lại ngay, không cần thoát ra vào lại. */
    @Override
    public void onBalanceChanged() {
        if (isResumed()) reload();
    }

    /**
     * Tải lại từ trang đầu (100 giao dịch mới nhất) và bỏ các trang cũ đã tải. Cờ loading chặn 2 lần tải chồng
     * nhau. Lỗi mạng mà trước đó đã có dữ liệu thì giữ nguyên danh sách cũ, không xoá trắng.
     */
    private void reload() {
        if (loading) return;
        loading = true;
        Api.call(this, Api.get().transactions(PAGE, null), page -> {
            loading = false;
            loadedOnce = true;
            transactions.clear();
            transactions.addAll(page.items);
            hasMore = page.hasMore;
            nextBefore = page.nextBefore;
            render();
            ensureLoaded();
        }, e -> {
            loading = false;
            if (!loadedOnce) {
                tvEmpty.setText(e.message);
                tvEmpty.setVisibility(View.VISIBLE);
            }
        });
    }

    /**
     * Tải thêm trang cũ hơn nếu khoảng đang xem bắt đầu trước giao dịch cũ nhất đang có. Hàm tự gọi lại chính nó
     * sau mỗi trang, dừng khi đã phủ tới đầu khoảng hoặc server báo hết dữ liệu (hasMore = false).
     */
    private void ensureLoaded() {
        if (!hasMore || loading || transactions.isEmpty()) return;
        long oldest = transactions.get(transactions.size() - 1).millis();
        if (oldest <= periodStart()) return;
        loading = true;
        Api.call(this, Api.get().transactions(PAGE, nextBefore), page -> {
            loading = false;
            transactions.addAll(page.items);
            hasMore = page.hasMore;
            nextBefore = page.nextBefore;
            render();
            ensureLoaded();
        }, e -> loading = false);
    }

    /** Thời điểm bắt đầu của khoảng đang xem (mili giây). */
    private long periodStart() {
        switch (filter.period) {
            case P_7:
            case P_30: {
                Calendar start = (Calendar) latest.clone();
                start.add(Calendar.DAY_OF_MONTH, filter.period == P_7 ? -6 : -29);
                return start.getTimeInMillis();
            }
            case P_MONTH: {
                Calendar m = (Calendar) latest.clone();
                m.set(Calendar.DAY_OF_MONTH, 1);
                return m.getTimeInMillis();
            }
            case P_CUSTOM:
                return startOfDay(filter.from);
            default:
                return selectedMonth().getTimeInMillis();
        }
    }

    // ================== Lọc & vẽ danh sách ==================

    /** Ngày của giao dịch (0 giờ), bỏ phần giờ phút để so sánh theo ngày. */
    private Calendar dateOf(Transaction t) {
        return startOfDayCal(t.millis());
    }

    /** Như startOfDay nhưng trả Calendar. */
    private Calendar startOfDayCal(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(startOfDay(millis));
        return c;
    }

    /** Ngày 1 của tháng đang xem (tháng này lùi monthOffset tháng). */
    private Calendar selectedMonth() {
        Calendar m = (Calendar) latest.clone();
        m.set(Calendar.DAY_OF_MONTH, 1);
        m.add(Calendar.MONTH, monthOffset);
        return m;
    }

    /**
     * Ngày d có nằm trong khoảng đang xem không. "7 ngày gần nhất" tính cả hôm nay nên lùi 6 ngày, 30 ngày thì lùi
     * 29.
     */
    private boolean inPeriod(Calendar d) {
        switch (filter.period) {
            case P_7:
            case P_30: {
                Calendar start = (Calendar) latest.clone();
                start.add(Calendar.DAY_OF_MONTH, filter.period == P_7 ? -6 : -29);
                return !d.before(start) && !d.after(latest);
            }
            case P_MONTH:
                return d.get(Calendar.MONTH) == latest.get(Calendar.MONTH)
                        && d.get(Calendar.YEAR) == latest.get(Calendar.YEAR);
            case P_CUSTOM:
                return d.getTimeInMillis() >= startOfDay(filter.from)
                        && d.getTimeInMillis() <= startOfDay(filter.to);
            default: {
                Calendar m = selectedMonth();
                return d.get(Calendar.MONTH) == m.get(Calendar.MONTH)
                        && d.get(Calendar.YEAR) == m.get(Calendar.YEAR);
            }
        }
    }

    /** Thời điểm 0 giờ của ngày chứa millis, theo giờ của máy. */
    private long startOfDay(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        Calendar d = Calendar.getInstance();
        d.clear();
        d.set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
        return d.getTimeInMillis();
    }

    /**
     * Lọc theo danh mục và từ khoá. Tìm không phân biệt hoa thường và dấu (Ui.norm), tìm trong tên, nội dung và mã
     * giao dịch.
     */
    private boolean matchesOthers(Transaction t) {
        if (!filter.categories.isEmpty() && !filter.categories.contains(Categories.of(t))) return false;
        if (!filter.query.isEmpty() && !Ui.norm(t.title() + " " + t.note + " " + t.code)
                .contains(Ui.norm(filter.query))) return false;
        return true;
    }

    /**
     * Vẽ lại danh sách theo bộ lọc hiện tại, gom theo ngày ("HÔM NAY, 11/12", "HÔM QUA, 10/12", các ngày cũ hơn thì ghi thứ + ngày).
     * Lưu ý thứ tự trong vòng lặp: tổng tiền vào / ra được cộng TRƯỚC khi lọc theo loại. Nhờ vậy bấm chip "Tiền
     * vào" thì danh sách chỉ còn tiền vào nhưng 2 con số tổng của tháng vẫn đủ cả hai.
     */
    private void render() {
        // Tiêu đề thẻ tháng
        Calendar m = selectedMonth();
        switch (filter.period) {
            case P_7: tvMonth.setText("7 ngày gần nhất"); break;
            case P_30: tvMonth.setText("30 ngày gần nhất"); break;
            case P_MONTH: tvMonth.setText("Tháng này"); break;
            case P_CUSTOM:
                tvMonth.setText(new SimpleDateFormat("dd/MM", Ui.VI).format(filter.from) + " – "
                        + new SimpleDateFormat("dd/MM", Ui.VI).format(filter.to));
                break;
            default:
                tvMonth.setText("Tháng " + (m.get(Calendar.MONTH) + 1) + "/" + m.get(Calendar.YEAR));
        }

        // Nút lọc / tìm sáng lên khi đang dùng
        tint(btnFilter, filter.period != P_NONE || !filter.categories.isEmpty());
        tint(btnSearch, !filter.query.isEmpty());

        listContainer.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(requireContext());
        String currentDate = null;
        LinearLayout groupList = null;
        int count = 0;
        long totalIn = 0, totalOut = 0;

        for (Transaction t : transactions) {
            if (!inPeriod(dateOf(t)) || !matchesOthers(t)) continue;
            if (t.isIn()) totalIn += t.amount;
            else totalOut += t.amount;

            if (filter.type == TYPE_IN && !t.isIn()) continue;
            if (filter.type == TYPE_OUT && t.isIn()) continue;

            String label = t.dateLabel();
            if (!label.equals(currentDate)) {
                View group = inf.inflate(R.layout.item_history_group, listContainer, false);
                ((TextView) group.findViewById(R.id.tvDate)).setText(label);
                groupList = group.findViewById(R.id.groupList);
                listContainer.addView(group);
                currentDate = label;
            }
            View row = inf.inflate(R.layout.item_transaction, groupList, false);
            bindRow(row, t);
            groupList.addView(row);
            count++;
        }

        tvTotalIn.setText(Format.signedMoney(totalIn, true));
        tvTotalOut.setText(Format.signedMoney(totalOut, false));
        tvEmpty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        if (count == 0) {
            tvEmpty.setText(loading ? "Đang tải…"
                    : filter.active() ? "Không có giao dịch phù hợp bộ lọc" : "Chưa có giao dịch trong tháng này");
        }
    }

    /** Tô hồng nút đang được dùng (đang lọc / đang tìm). */
    private void tint(ImageButton b, boolean on) {
        ImageViewCompat.setImageTintList(b, ColorStateList.valueOf(color(on ? R.color.primary : R.color.text_primary)));
    }

    /**
     * Bấm mũi tên lùi / tới tháng. Đang lọc theo khoảng ngày thì lần bấm đầu chỉ thoát chế độ đó về xem theo
     * tháng.
     */
    private void changeMonth(int delta) {
        if (filter.period != P_NONE) {
            filter.period = P_NONE;   // đang lọc theo khoảng thời gian thì quay về xem theo tháng
        } else {
            if (monthOffset + delta > 0) return; // không xem tháng tương lai
            monthOffset += delta;
        }
        render();
        ensureLoaded();
    }

    /** Đổ dữ liệu 1 giao dịch vào 1 dòng. */
    private void bindRow(View row, Transaction t) {
        ImageView ic = row.findViewById(R.id.ivIcon);
        ic.setImageResource(t.isIn() ? R.drawable.ic_arrow_in : R.drawable.ic_arrow_out);
        ImageViewCompat.setImageTintList(ic, ColorStateList.valueOf(color(t.isIn() ? R.color.success : R.color.danger)));
        row.findViewById(R.id.iconBox).setBackgroundTintList(
                ColorStateList.valueOf(color(t.isIn() ? R.color.success_soft : R.color.danger_soft)));
        ((TextView) row.findViewById(R.id.tvName)).setText(t.title());
        ((TextView) row.findViewById(R.id.tvSub)).setText(t.subtitle());
        TextView tvAmount = row.findViewById(R.id.tvAmount);
        tvAmount.setText(Format.signedMoney(t.amount, t.isIn()));
        tvAmount.setTextColor(color(t.isIn() ? R.color.success : R.color.danger));
        row.setOnClickListener(v -> TransactionDetailActivity.open(requireContext(), t));
    }

    // ================== Tìm kiếm ==================

    /** Hộp thoại nhập từ khoá tìm giao dịch. */
    private void askQuery() {
        EditText input = new EditText(requireContext());
        input.setHint("Tên người, nội dung…");
        input.setSingleLine(true);
        input.setText(filter.query);
        FrameLayout box = new FrameLayout(requireContext());
        box.setPadding(dp(24), dp(8), dp(24), 0);
        box.addView(input);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Tìm giao dịch")
                .setView(box)
                .setNeutralButton("Xoá tìm", (d, w) -> {
                    filter.query = "";
                    render();
                })
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Tìm", (d, w) -> {
                    filter.query = input.getText().toString().trim();
                    render();
                })
                .show();
    }

    // ================== Màn 29: bộ lọc ==================

    /**
     * Màn 29: bảng bộ lọc trượt từ dưới lên. Mọi thay đổi ghi vào bản nháp draft; Áp dụng thì draft thành bộ lọc
     * thật, Đặt lại thì về mặc định, đóng bảng thì bỏ bản nháp.
     * Chọn ngày ở "Từ ngày / Đến ngày" tự chuyển sang chế độ Tuỳ chọn, và tự kéo ngày còn lại để không bị từ >
     * đến.
     */
    private void showFilter() {
        Filter draft = filter.copy();
        if (draft.period == P_NONE) draft.period = P_MONTH;
        if (draft.from == 0) {
            Calendar first = (Calendar) latest.clone();
            first.set(Calendar.DAY_OF_MONTH, 1);
            draft.from = first.getTimeInMillis();
            draft.to = latest.getTimeInMillis();
        }

        View view = LayoutInflater.from(requireContext()).inflate(R.layout.sheet_history_filter, null);
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        dialog.setContentView(view);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.getBehavior().setSkipCollapsed(true);
        View parent = (View) view.getParent();
        if (parent != null) parent.setBackgroundColor(Color.TRANSPARENT);

        ChipGroup chipPeriod = view.findViewById(R.id.chipPeriod);
        ChipGroup chipType = view.findViewById(R.id.chipType);
        ChipGroup chipCategory = view.findViewById(R.id.chipCategory);
        TextView tvFrom = view.findViewById(R.id.tvFrom);
        TextView tvTo = view.findViewById(R.id.tvTo);

        int[] periodIds = {R.id.chip7, R.id.chip30, R.id.chipMonth, R.id.chipCustom};
        int[] typeIds = {R.id.typeAll, R.id.typeIn, R.id.typeOut};

        // Danh mục: chọn được nhiều
        for (String cat : Categories.FILTERABLE) {
            Chip chip = (Chip) LayoutInflater.from(requireContext())
                    .inflate(R.layout.item_filter_chip, chipCategory, false);
            chip.setText(cat);
            chip.setChecked(draft.categories.contains(cat));
            chip.setOnCheckedChangeListener((b, on) -> {
                if (on) draft.categories.add(cat);
                else draft.categories.remove(cat);
            });
            chipCategory.addView(chip);
        }

        Runnable showDates = () -> {
            tvFrom.setText(dayFormat.format(draft.from));
            tvTo.setText(dayFormat.format(draft.to));
            float alpha = draft.period == P_CUSTOM ? 1f : 0.5f;
            tvFrom.setAlpha(alpha);
            tvTo.setAlpha(alpha);
        };

        chipPeriod.check(periodIds[draft.period]);
        chipType.check(typeIds[draft.type]);
        showDates.run();

        chipPeriod.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty()) return;
            for (int i = 0; i < periodIds.length; i++) if (periodIds[i] == ids.get(0)) draft.period = i;
            showDates.run();
        });
        chipType.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty()) return;
            for (int i = 0; i < typeIds.length; i++) if (typeIds[i] == ids.get(0)) draft.type = i;
        });

        tvFrom.setOnClickListener(v -> pickDate("Từ ngày", draft.from, millis -> {
            draft.from = millis;
            if (draft.to < draft.from) draft.to = draft.from;
            draft.period = P_CUSTOM;
            chipPeriod.check(R.id.chipCustom);
            showDates.run();
        }));
        tvTo.setOnClickListener(v -> pickDate("Đến ngày", draft.to, millis -> {
            draft.to = millis;
            if (draft.from > draft.to) draft.from = draft.to;
            draft.period = P_CUSTOM;
            chipPeriod.check(R.id.chipCustom);
            showDates.run();
        }));

        view.findViewById(R.id.btnClose).setOnClickListener(v -> dialog.dismiss());
        view.findViewById(R.id.btnReset).setOnClickListener(v -> {
            filter = new Filter();
            monthOffset = 0;
            syncTypeChips();
            render();
            dialog.dismiss();
        });
        view.findViewById(R.id.btnApply).setOnClickListener(v -> {
            filter = draft;
            syncTypeChips();
            render();
            ensureLoaded();
            dialog.dismiss();
        });

        dialog.show();
    }

    private interface OnDate {
        void picked(long millis);
    }

    /**
     * Mở lịch chọn ngày. MaterialDatePicker nhận và trả thời gian theo giờ UTC, còn app tính theo giờ máy (UTC+7).
     * Nếu đưa thẳng mili giây thì ngày hiển thị có thể bị lệch 1 ngày, nên phải đổi "ngày/tháng/năm theo giờ máy"
     * sang 0 giờ UTC trước khi đưa vào, và đổi ngược lại khi nhận kết quả.
     */
    private void pickDate(String title, long current, OnDate callback) {
        // MaterialDatePicker làm việc theo giờ UTC
        Calendar local = Calendar.getInstance();
        local.setTimeInMillis(current);
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH));

        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(title)
                .setSelection(utc.getTimeInMillis())
                .build();
        picker.addOnPositiveButtonClickListener(sel -> {
            Calendar u = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            u.setTimeInMillis(sel);
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH));
            callback.picked(c.getTimeInMillis());
        });
        picker.show(getChildFragmentManager(), "date");
    }

    /** Đồng bộ 3 chip Tất cả / Tiền vào / Tiền ra trên màn với bộ lọc. */
    private void syncTypeChips() {
        syncingChips = true;
        chipGroup.check(filter.type == TYPE_IN ? R.id.chipIn : filter.type == TYPE_OUT ? R.id.chipOut : R.id.chipAll);
        syncingChips = false;
    }

    /** Viết tắt cho ContextCompat.getColor. */
    private int color(int resId) {
        return ContextCompat.getColor(requireContext(), resId);
    }

    /** Đổi dp sang pixel. */
    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
