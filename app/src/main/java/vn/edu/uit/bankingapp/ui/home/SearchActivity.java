package vn.edu.uit.bankingapp.ui.home;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.wallet.WalletsActivity;
import vn.edu.uit.bankingapp.data.Cards;
import vn.edu.uit.bankingapp.data.Loans;
import vn.edu.uit.bankingapp.ui.card.CardProductActivity;
import vn.edu.uit.bankingapp.ui.card.MyCardsActivity;
import vn.edu.uit.bankingapp.ui.loan.LoanProductActivity;
import vn.edu.uit.bankingapp.ui.loan.LoansActivity;
import vn.edu.uit.bankingapp.ui.profile.ChangePasswordActivity;
import vn.edu.uit.bankingapp.ui.profile.ProfileInfoActivity;
import vn.edu.uit.bankingapp.ui.profile.TransferLimitActivity;
import vn.edu.uit.bankingapp.ui.support.AssistantActivity;
import vn.edu.uit.bankingapp.ui.support.ChatActivity;
import vn.edu.uit.bankingapp.ui.support.HelpCenterActivity;
import vn.edu.uit.bankingapp.ui.SubScreenActivity;
import vn.edu.uit.bankingapp.ui.account.AccountActivity;
import vn.edu.uit.bankingapp.ui.auth.CreatePinActivity;
import vn.edu.uit.bankingapp.ui.ekyc.EkycGuideActivity;
import vn.edu.uit.bankingapp.ui.account.SavingsActivity;
import vn.edu.uit.bankingapp.ui.notification.NotificationsActivity;
import vn.edu.uit.bankingapp.ui.qr.MyQrActivity;
import vn.edu.uit.bankingapp.ui.qr.ScanQrActivity;
import vn.edu.uit.bankingapp.ui.transfer.ContactsActivity;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.ui.account.OpenSavingsActivity;
import vn.edu.uit.bankingapp.ui.payment.BillPaymentActivity;
import vn.edu.uit.bankingapp.ui.payment.TopUpActivity;
import vn.edu.uit.bankingapp.ui.profile.SecuritySettingsActivity;
import vn.edu.uit.bankingapp.ui.stats.AiAnalysisActivity;

/**
 * Màn tìm kiếm chức năng (kính lúp ở Trang chủ). Không gọi server: toàn bộ các mục tìm được khai báo sẵn trong
 * onCreate bằng add(), mỗi mục có tên, từ khoá phụ không dấu và việc cần làm khi bấm.
 * Thêm chức năng mới vào app thì nhớ thêm 1 dòng add() ở đây để người dùng tìm ra.
 */
public class SearchActivity extends AppCompatActivity {

    private static final Locale VI = Locale.forLanguageTag("vi-VN");
    private static final String[] GROUPS = {"Chức năng", "Cài đặt"};

    /** Một mục tìm được: thuộc nhóm nào, tên, từ khoá phụ, việc cần làm khi bấm */
    private static class Item {
        final String group, title, keywords;
        final Runnable action;

        /** keywords là các từ người dùng có thể gõ mà không nằm trong tên, viết không dấu. */
        Item(String group, String title, String keywords, Runnable action) {
            this.group = group;
            this.title = title;
            this.keywords = keywords;
            this.action = action;
        }
    }

    private final List<Item> items = new ArrayList<>();
    private EditText edtSearch;
    private View btnClear;
    private LinearLayout results;
    private TextView tvEmpty;

    /** Khai báo danh sách mục tìm kiếm, gắn ô tìm và bật bàn phím ngay khi vào màn. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_search);

        View topBar = findViewById(R.id.topBar);
        View content = findViewById(R.id.content);
        int topBase = topBar.getPaddingTop();
        int bottomBase = content.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            topBar.setPadding(topBar.getPaddingLeft(), topBase + bars.top,
                    topBar.getPaddingRight(), topBar.getPaddingBottom());
            content.setPadding(0, 0, 0, bottomBase + Math.max(bars.bottom, ime.bottom));
            return insets;
        });

        edtSearch = findViewById(R.id.edtSearch);
        btnClear = findViewById(R.id.btnClear);
        results = findViewById(R.id.results);
        tvEmpty = findViewById(R.id.tvEmpty);

        // ----- Chức năng -----
        add("Chức năng", "Chuyển tiền", "chuyen khoan gui tien",
                () -> TransferActivity.open(this, null));
        add("Chức năng", "Danh bạ người nhận", "nguoi nhan da luu",
                () -> ContactsActivity.open(this));
        add("Chức năng", "QR nhận tiền", "ma qr cua toi nhan tien",
                () -> open(MyQrActivity.class));
        add("Chức năng", "Tài khoản của tôi", "tai khoan the so du tong tai san",
                () -> open(AccountActivity.class));
        add("Chức năng", "Nạp tiền điện thoại", "nap the sim viettel mobifone vinaphone",
                () -> open(TopUpActivity.class));
        add("Chức năng", "Thanh toán hoá đơn", "dien nuoc internet truyen hinh evn",
                () -> open(BillPaymentActivity.class));
        add("Chức năng", "Sổ tiết kiệm", "so tiet kiem dang gui tat toan",
                () -> open(SavingsActivity.class));
        add("Chức năng", "Mở sổ tiết kiệm", "gui tiet kiem lai suat ky han",
                () -> open(OpenSavingsActivity.class));
        add("Chức năng", "Lịch sử giao dịch", "sao ke bien dong",
                () -> SubScreenActivity.open(this, SubScreenActivity.SCREEN_HISTORY));
        add("Chức năng", "Thống kê chi tiêu", "bieu do chi tieu thang",
                () -> SubScreenActivity.open(this, SubScreenActivity.SCREEN_STATS));
        add("Chức năng", "Phân tích chi tiêu bằng AI", "ai tro ly nhan xet ngan sach",
                () -> open(AiAnalysisActivity.class));
        add("Chức năng", "Quét QR", "qr vietqr ma thanh toan",
                () -> open(ScanQrActivity.class));
        add("Chức năng", "Thông báo", "thong bao bien dong",
                () -> open(NotificationsActivity.class));
        add("Chức năng", "Ưu đãi", "uu dai khuyen mai hoan tien",
                () -> open(vn.edu.uit.bankingapp.ui.promo.PromotionsActivity.class));
        add("Chức năng", "Thẻ của tôi", "the ghi no napas visa khoa the",
                () -> MyCardsActivity.open(this));
        add("Chức năng", "Mở thẻ Visa", "mo the visa quoc te ghi no",
                () -> CardProductActivity.open(this, Cards.VISA));
        add("Chức năng", "Thẻ tín dụng Visa Platinum", "the tin dung credit platinum",
                () -> CardProductActivity.open(this, Cards.PLATINUM));
        add("Chức năng", "Vay", "vay von khoan vay cua toi tra no",
                () -> LoansActivity.open(this));
        add("Chức năng", "Vay tiêu dùng", "vay tieu dung tin chap",
                () -> LoanProductActivity.open(this, Loans.CONSUMER));
        add("Chức năng", "Vay kinh doanh", "vay kinh doanh ho kinh doanh",
                () -> LoanProductActivity.open(this, Loans.BUSINESS));
        add("Chức năng", "Liên kết ví điện tử", "lien ket vi dien tu momo zalopay vnpay shopeepay",
                () -> open(WalletsActivity.class));
        add("Chức năng", "Tất cả dịch vụ", "dich vu tien ich xem them the vay vi",
                () -> open(AllServicesActivity.class));
        add("Chức năng", "Trung tâm hỗ trợ", "ho tro tong dai cham soc khach hang tra soat",
                () -> open(HelpCenterActivity.class));
        add("Chức năng", "Trợ lý AI", "tro ly ai hoi dap chatbot",
                () -> AssistantActivity.open(this, null));
        add("Chức năng", "Chat với nhân viên", "chat nhan tin nhan vien ho tro",
                () -> open(ChatActivity.class));

        // ----- Cài đặt -----
        add("Cài đặt", "Bảo mật & cài đặt", "bao mat cai dat",
                () -> open(SecuritySettingsActivity.class));
        add("Cài đặt", "Đăng nhập bằng vân tay, Face ID", "van tay khuon mat sinh trac hoc",
                () -> open(SecuritySettingsActivity.class));
        add("Cài đặt", "Thông tin cá nhân", "ho so so dien thoai email anh dai dien",
                () -> open(ProfileInfoActivity.class));
        add("Cài đặt", "Hạn mức chuyển tiền", "han muc chuyen tien moi ngay",
                () -> open(TransferLimitActivity.class));
        add("Cài đặt", "Đổi mật khẩu", "doi mat khau dang nhap",
                () -> open(ChangePasswordActivity.class));
        add("Cài đặt", "Đổi mã PIN", "doi ma pin giao dich",
                () -> CreatePinActivity.openChange(this));
        add("Cài đặt", "Xác thực CCCD (eKYC)", "ekyc can cuoc cong dan cccd xac thuc danh tinh",
                () -> EkycGuideActivity.start(this));
        add("Cài đặt", "Ẩn số dư ở trang chủ", "an so du",
                () -> open(SecuritySettingsActivity.class));
        add("Cài đặt", "Quản lý thông báo", "thong bao bien dong so du",
                () -> open(SecuritySettingsActivity.class));

        edtSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { search(s.toString()); }
        });
        edtSearch.setOnEditorActionListener((v, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                WindowCompat.getInsetsController(getWindow(), edtSearch).hide(WindowInsetsCompat.Type.ime());
                return true;
            }
            return false;
        });
        btnClear.setOnClickListener(v -> edtSearch.setText(""));
        findViewById(R.id.btnCancel).setOnClickListener(v -> finish());

        search("");

        // Mở màn là bật bàn phím luôn
        edtSearch.requestFocus();
        edtSearch.post(() -> WindowCompat.getInsetsController(getWindow(), edtSearch)
                .show(WindowInsetsCompat.Type.ime()));
    }

    /** Thêm 1 mục vào danh sách tìm kiếm. */
    private void add(String group, String title, String keywords, Runnable action) {
        items.add(new Item(group, title, keywords, action));
    }

    /** Bỏ dấu tiếng Việt: "Hoá đơn" -> "hoa don" */
    private static String norm(String s) {
        String n = Normalizer.normalize(s.toLowerCase(VI), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return n.replace('đ', 'd').trim();
    }

    /**
     * Lọc và vẽ kết quả theo từng nhóm. So khớp trên chuỗi đã bỏ dấu + viết thường của "tên + từ khoá", nên gõ
     * "hoa don" hay "hoá đơn" đều ra. Ô trống thì hiện tất cả.
     */
    private void search(String raw) {
        String q = norm(raw);
        btnClear.setVisibility(raw.isEmpty() ? View.GONE : View.VISIBLE);
        results.removeAllViews();

        int found = 0;
        for (String group : GROUPS) {
            boolean headerAdded = false;
            for (Item it : items) {
                if (!it.group.equals(group)) continue;
                if (!q.isEmpty() && !norm(it.title + " " + it.keywords).contains(q)) continue;
                if (!headerAdded) {
                    addHeader(group);
                    headerAdded = true;
                }
                addRow(it);
                found++;
            }
        }

        tvEmpty.setVisibility(found == 0 ? View.VISIBLE : View.GONE);
        if (found == 0) tvEmpty.setText("Không tìm thấy kết quả cho “" + raw.trim() + "”");
    }

    /** Tên nhóm kết quả. */
    private void addHeader(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(18);
        tv.setTextColor(ContextCompat.getColor(this, R.color.primary));
        tv.setTypeface(ResourcesCompat.getFont(this, R.font.be_vietnam_pro_bold));
        tv.setPadding(dp(20), dp(20), dp(20), dp(6));
        results.addView(tv);
    }

    /** 1 dòng kết quả có hiệu ứng gợn khi bấm. */
    private void addRow(Item it) {
        TextView tv = new TextView(this);
        tv.setText(it.title);
        tv.setTextSize(16);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setMinHeight(dp(52));
        tv.setPadding(dp(20), 0, dp(20), 0);
        TypedValue ripple = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        tv.setBackgroundResource(ripple.resourceId);
        tv.setOnClickListener(v -> it.action.run());
        results.addView(tv);
    }

    /** Mở 1 màn không cần tham số. */
    private void open(Class<?> screen) {
        startActivity(new Intent(this, screen));
    }

    /** Đổi dp sang pixel. */
    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** Toast ngắn. */
    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}