package vn.edu.uit.bankingapp.ui.home;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;

import java.time.LocalDate;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.ui.BalanceWatcher;
import vn.edu.uit.bankingapp.ui.SubScreenActivity;
import vn.edu.uit.bankingapp.ui.account.AccountActivity;
import vn.edu.uit.bankingapp.ui.notification.NotificationsActivity;
import vn.edu.uit.bankingapp.ui.promo.PromotionsActivity;
import vn.edu.uit.bankingapp.ui.qr.MyQrActivity;
import vn.edu.uit.bankingapp.ui.transfer.ContactsActivity;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.ui.account.OpenSavingsActivity;
import vn.edu.uit.bankingapp.ui.account.SavingsActivity;
import vn.edu.uit.bankingapp.ui.history.TransactionDetailActivity;
import vn.edu.uit.bankingapp.ui.payment.BillPaymentActivity;
import vn.edu.uit.bankingapp.ui.payment.TopUpActivity;
import vn.edu.uit.bankingapp.ui.stats.AiAnalysisActivity;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Tab Trang chủ: thẻ số dư, 3 nút chính (chuyển tiền, nhận tiền, lịch sử), 8 ô tiện ích, dòng nhận xét
 * chi tiêu và 3 giao dịch gần nhất.
 * Dữ liệu lấy từ AccountStore. Vào màn là vẽ ngay bằng bản đã lưu trên máy (render) rồi mới hỏi server ở onResume,
 * nên mở app không bị trắng màn trong lúc chờ mạng.
 * Fragment này đăng ký nghe BalanceWatcher: đang ở Trang chủ mà có tiền vào / ra thì số dư và danh sách giao dịch
 * tự cập nhật.
 */
public class HomeFragment extends Fragment implements BalanceWatcher.Listener {

    private boolean balanceHidden = false;
    private TextView tvBalance, tvName, tvAvatar, tvAccountNo, tvInsight;
    private LinearLayout listRecent;
    private TextView tvEmpty;

    // ===== Dữ liệu 8 ô tiện ích: tên - icon - màu icon - màu nền =====
    private static final String[] ACTION_LABELS = {
            "Nạp ĐT", "Hoá đơn", "Tiết kiệm", "Thống kê",
            "Danh bạ", "Ưu đãi", "QR của tôi", "Xem thêm"};
    private static final int[] ACTION_ICONS = {
            R.drawable.ic_phone, R.drawable.ic_bill, R.drawable.ic_savings, R.drawable.ic_chart,
            R.drawable.ic_users, R.drawable.ic_gift, R.drawable.ic_qr_scan, R.drawable.ic_plus};
    private static final int[] ACTION_FG = {
            R.color.success, R.color.warning, R.color.teal, R.color.info,
            R.color.ai, R.color.accent, R.color.primary, R.color.text_secondary};
    private static final int[] ACTION_BG = {
            R.color.success_soft, R.color.warning_soft, R.color.teal_soft, R.color.info_soft,
            R.color.ai_soft, R.color.accent_soft, R.color.primary_soft, R.color.divider};

    /** Chỉ nạp layout, mọi việc gắn dữ liệu làm ở onViewCreated. */
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    /**
     * Dựng Trang chủ: nền hồng tràn lên thanh trạng thái, lời chào theo giờ, nút ẩn / hiện số dư, các nút điều
     * hướng, và 8 ô tiện ích tạo bằng vòng lặp từ 4 mảng ACTION_* ở trên (muốn thêm / đổi ô thì sửa 4 mảng đó, nhớ
     * sửa cả onActionClick).
     */
    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // --- Nền hồng kéo dài lên tận thanh trạng thái ---
        View header = view.findViewById(R.id.header);
        View headerBg = view.findViewById(R.id.headerBg);
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            header.setPadding(header.getPaddingLeft(), bars.top + dp(12), header.getPaddingRight(), 0);
            ViewGroup.LayoutParams lp = headerBg.getLayoutParams();
            lp.height = dp(200) + bars.top;
            headerBg.setLayoutParams(lp);
            return insets;
        });
        ViewCompat.requestApplyInsets(view);

        // --- Lời chào theo giờ ---
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greeting = hour < 11 ? "Chào buổi sáng"
                : hour < 14 ? "Chào buổi trưa"
                : hour < 18 ? "Chào buổi chiều" : "Chào buổi tối";
        ((TextView) view.findViewById(R.id.tvGreeting)).setText(greeting);

        tvBalance = view.findViewById(R.id.tvBalance);
        tvName = view.findViewById(R.id.tvName);
        tvAvatar = view.findViewById(R.id.tvAvatar);
        tvAccountNo = view.findViewById(R.id.tvAccountNo);
        tvInsight = view.findViewById(R.id.tvInsight);
        listRecent = view.findViewById(R.id.listRecent);

        // --- Ẩn / hiện số dư ---
        ImageButton btnEye = view.findViewById(R.id.btnEye);
        btnEye.setOnClickListener(v -> {
            balanceHidden = !balanceHidden;
            btnEye.setImageResource(balanceHidden ? R.drawable.ic_eye_off : R.drawable.ic_eye);
            showBalance();
        });

        // --- Sao chép số tài khoản ---
        view.findViewById(R.id.btnCopy).setOnClickListener(v -> {
            ClipboardManager cb = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            cb.setPrimaryClip(ClipData.newPlainText("Số tài khoản", AccountStore.accountNo()));
            toast("Đã sao chép số tài khoản");
        });

        // --- Các nút ---
        view.findViewById(R.id.btnSearch).setOnClickListener(v -> open(SearchActivity.class));
        view.findViewById(R.id.btnBell).setOnClickListener(v -> open(NotificationsActivity.class));
        view.findViewById(R.id.actTransfer).setOnClickListener(v -> TransferActivity.open(requireContext(), null));
        view.findViewById(R.id.actReceive).setOnClickListener(v -> open(MyQrActivity.class));
        view.findViewById(R.id.cardBalance).setOnClickListener(v -> open(AccountActivity.class));
        view.findViewById(R.id.actHistory).setOnClickListener(v -> openHistory());
        view.findViewById(R.id.tvSeeAll).setOnClickListener(v -> openHistory());
        view.findViewById(R.id.aiInsight).setOnClickListener(v -> open(AiAnalysisActivity.class));
        view.findViewById(R.id.banner).setOnClickListener(v -> open(OpenSavingsActivity.class));

        // --- Tạo 8 ô tiện ích ---
        LayoutInflater inf = LayoutInflater.from(requireContext());
        GridLayout grid = view.findViewById(R.id.gridActions);
        for (int i = 0; i < ACTION_LABELS.length; i++) {
            View item = inf.inflate(R.layout.item_quick_action, grid, false);

            ImageView ic = item.findViewById(R.id.ivIcon);
            ic.setImageResource(ACTION_ICONS[i]);
            ImageViewCompat.setImageTintList(ic, ColorStateList.valueOf(color(ACTION_FG[i])));
            item.findViewById(R.id.iconBox).setBackgroundTintList(ColorStateList.valueOf(color(ACTION_BG[i])));
            ((TextView) item.findViewById(R.id.tvLabel)).setText(ACTION_LABELS[i]);

            // Mỗi ô rộng bằng nhau (4 ô 1 hàng)
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            item.setLayoutParams(lp);

            String label = ACTION_LABELS[i];
            item.setOnClickListener(v -> onActionClick(label));
            grid.addView(item);
        }

        if (AppSettings.isHideBalance(requireContext())) {
            balanceHidden = true;
            btnEye.setImageResource(R.drawable.ic_eye_off);
        }
        render();   // hiện ngay dữ liệu đã lưu, rồi tải mới ở onResume
    }

    /** Vẽ lại tên, số tài khoản, số dư, giao dịch gần đây từ AccountStore. */
    private void render() {
        if (getView() == null) return;
        tvName.setText(AccountStore.ownerName());
        tvAvatar.setText(Ui.initials(AccountStore.ownerName()));
        tvAccountNo.setText(AccountStore.accountDisplay());
        showBalance();

        listRecent.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(requireContext());
        List<Transaction> all = AccountStore.recent();
        for (int i = 0; i < 3 && i < all.size(); i++) addTransaction(inf, listRecent, all.get(i));
        if (all.isEmpty()) {
            if (tvEmpty == null) {
                tvEmpty = new TextView(requireContext());
                tvEmpty.setText("Chưa có giao dịch nào");
                tvEmpty.setTextColor(color(R.color.text_secondary));
                tvEmpty.setPadding(dp(16), dp(20), dp(16), dp(20));
            }
            listRecent.addView(tvEmpty);
        }
    }

    /** Hiện số dư hoặc dãy chấm nếu đang ẩn. */
    private void showBalance() {
        tvBalance.setText(balanceHidden ? "••••••••" : Format.money(AccountStore.balance()));
    }

    /**
     * Dòng nhận xét trên thẻ AI: so tổng chi tháng này với tháng trước. Gọi GET thống kê 2 lần lồng nhau (tháng
     * này xong mới gọi tháng trước). Tháng trước không chi gì thì không tính được phần trăm, chỉ báo số đã chi.
     */
    private void loadInsight() {
        LocalDate now = LocalDate.now(Transaction.VN);
        String month = String.format(Locale.US, "%d-%02d", now.getYear(), now.getMonthValue());
        LocalDate prev = now.minusMonths(1);
        String prevMonth = String.format(Locale.US, "%d-%02d", prev.getYear(), prev.getMonthValue());
        Api.call(this, Api.get().summary(month), cur -> Api.call(this, Api.get().summary(prevMonth), old -> {
            if (old.totalOut == 0 || cur.totalOut == 0) {
                tvInsight.setText("Tháng này đã chi " + Format.money(cur.totalOut) + " VND");
                return;
            }
            long pct = Math.round(Math.abs(cur.totalOut - old.totalOut) * 100.0 / old.totalOut);
            tvInsight.setText(cur.totalOut <= old.totalOut
                    ? "Tháng này bạn chi ít hơn " + pct + "%"
                    : "Tháng này bạn chi nhiều hơn " + pct + "%");
        }, e -> { }), e -> { });
    }

    /** BalanceWatcher báo số dư vừa đổi (AccountStore đã được cập nhật trước khi gọi tới đây). */
    @Override
    public void onBalanceChanged() {
        render();
    }

    /**
     * Bấm 1 trong 8 ô tiện ích. Phân biệt bằng chính nhãn của ô, nên đổi chữ trong ACTION_LABELS thì phải đổi cả ở
     * đây.
     */
    private void onActionClick(String label) {
        switch (label) {
            case "Nạp ĐT":
                open(TopUpActivity.class);
                break;
            case "Hoá đơn":
                open(BillPaymentActivity.class);
                break;
            case "Tiết kiệm":
                open(SavingsActivity.class);
                break;
            case "Danh bạ":
                ContactsActivity.open(requireContext());
                break;
            case "QR của tôi":
                open(MyQrActivity.class);
                break;
            case "Thống kê":
                SubScreenActivity.open(requireContext(), SubScreenActivity.SCREEN_STATS);
                break;
            case "Ưu đãi":
                open(PromotionsActivity.class);
                break;
            case "Xem thêm":
                open(AllServicesActivity.class);
                break;
            default:
                break;
        }
    }

    /** Mở lịch sử giao dịch dạng màn riêng (có nút Back) thay vì chuyển tab. */
    private void openHistory() {
        SubScreenActivity.open(requireContext(), SubScreenActivity.SCREEN_HISTORY);
    }

    /** Mở 1 màn không cần tham số. */
    private void open(Class<?> screen) {
        startActivity(new Intent(requireContext(), screen));
    }

    /** 1 dòng giao dịch gần đây: mũi tên xanh là tiền vào, đỏ là tiền ra. Bấm vào mở chi tiết. */
    private void addTransaction(LayoutInflater inf, LinearLayout list, Transaction t) {
        View row = inf.inflate(R.layout.item_transaction, list, false);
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
        list.addView(row);
    }

    // Màn này nền hồng nên chữ giờ/pin màu trắng, rời màn thì trả lại màu đen
    @Override
    public void onResume() {
        super.onResume();
        setLightStatusBar(false);
        BalanceWatcher.setListener(this);
        // Quay lại Trang chủ (sau khi chuyển tiền, thanh toán...) thì lấy số dư mới nhất
        AccountStore.refresh(this, this::render);
        loadInsight();
    }

    /** Rời Trang chủ: trả màu thanh trạng thái và thôi nghe biến động số dư. */
    @Override
    public void onPause() {
        super.onPause();
        setLightStatusBar(true);
        BalanceWatcher.clearListener(this);
    }

    /** light = true: chữ giờ / pin màu đen (cho màn nền sáng). Trang chủ nền hồng nên cần false. */
    private void setLightStatusBar(boolean light) {
        if (getActivity() == null) return;
        WindowCompat.getInsetsController(getActivity().getWindow(), getActivity().getWindow().getDecorView())
                .setAppearanceLightStatusBars(light);
    }

    /** Viết tắt cho ContextCompat.getColor. */
    private int color(int resId) {
        return ContextCompat.getColor(requireContext(), resId);
    }

    /** Đổi dp sang pixel. */
    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    /** Toast ngắn. */
    private void toast(String msg) {
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
    }
}