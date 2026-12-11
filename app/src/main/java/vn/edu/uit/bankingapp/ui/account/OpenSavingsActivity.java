package vn.edu.uit.bankingapp.ui.account;

import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.Savings;
import vn.edu.uit.bankingapp.utils.Format;

/**
 * Mở sổ tiết kiệm online. Nhập số tiền (tối thiểu 1 triệu), chọn 1 trong 4 kỳ hạn, chọn nhận lãi cuối kỳ
 * hay hằng tháng, có tự tái tục không; rồi xác nhận, nhập PIN và gọi POST /savings.
 * Tiền gửi bị trừ khỏi tài khoản thanh toán ngay khi mở sổ. Lãi dự kiến hiện trên màn là app tự tính để xem trước,
 * lãi thật do server tính khi trả.
 */
public class OpenSavingsActivity extends AppCompatActivity {

    private static final Locale VI = Locale.forLanguageTag("vi-VN");
    private static final long MIN_AMOUNT = 1_000_000;

    // Kỳ hạn (tháng) và lãi suất (%/năm), trùng biểu lãi suất ở backend
    private static final int[] MONTHS = Savings.MONTHS;
    private static final double[] RATES = Savings.RATES;

    private final List<MaterialCardView> termCards = new ArrayList<>();
    private int selected = 3; // mặc định 12 tháng
    /** Cờ chặn vòng lặp khi code tự thêm dấu chấm vào ô số tiền (giống màn Chuyển tiền). */
    private boolean formatting = false;

    private TextInputLayout tilAmount;
    private TextInputEditText edtAmount;
    private LinearLayout summaryRows;
    private RadioGroup rgInterest;
    private MaterialSwitch swRenew;
    private MaterialButton btnOpen;

    /**
     * Dựng màn: ô số tiền tự thêm dấu chấm, 4 ô kỳ hạn kèm lãi suất, lựa chọn nhận lãi, công tắc tái tục. Mặc định
     * 3 triệu, kỳ hạn 12 tháng.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_open_savings);

        View topBar = findViewById(R.id.topBar);
        View bottomBar = findViewById(R.id.bottomBar);
        int baseBottom = bottomBar.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            topBar.setPadding(0, bars.top, 0, 0);
            bottomBar.setPadding(bottomBar.getPaddingLeft(), bottomBar.getPaddingTop(),
                    bottomBar.getPaddingRight(), baseBottom + Math.max(bars.bottom, ime.bottom));
            return insets;
        });

        tilAmount = findViewById(R.id.tilAmount);
        edtAmount = findViewById(R.id.edtAmount);
        summaryRows = findViewById(R.id.summaryRows);
        rgInterest = findViewById(R.id.rgInterest);
        swRenew = findViewById(R.id.swRenew);
        btnOpen = findViewById(R.id.btnOpen);

        tilAmount.setHelperText("Số dư khả dụng: " + Format.money(AccountStore.balance()) + " VND");

        // Tự thêm dấu chấm khi gõ số tiền
        edtAmount.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (formatting) return;
                formatting = true;
                String d = s.toString().replaceAll("\\D", "");
                if (d.length() > 12) d = d.substring(0, 12);
                String pretty = d.isEmpty() ? "" : Format.money(Long.parseLong(d));
                s.replace(0, s.length(), pretty);
                edtAmount.setSelection(edtAmount.length());
                formatting = false;
                updateSummary();
            }
        });

        // 4 ô kỳ hạn (dùng lại layout ô mệnh giá của màn Nạp ĐT)
        LinearLayout termRow = findViewById(R.id.termRow);
        for (int i = 0; i < MONTHS.length; i++) {
            MaterialCardView card = (MaterialCardView) getLayoutInflater()
                    .inflate(R.layout.item_topup_amount, termRow, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.setMarginStart(dp(8));
            card.setLayoutParams(lp);

            TextView tvValue = card.findViewById(R.id.tvValue);
            tvValue.setText(MONTHS[i] + " tháng");
            tvValue.setTextSize(15);
            tvValue.setTypeface(Typeface.create(tvValue.getTypeface(), Typeface.NORMAL));
            ((TextView) card.findViewById(R.id.tvPrice)).setText(rateText(RATES[i]));

            int index = i;
            card.setOnClickListener(v -> selectTerm(index));
            termRow.addView(card);
            termCards.add(card);
        }

        rgInterest.setOnCheckedChangeListener((g, id) -> updateSummary());
        btnOpen.setOnClickListener(v -> confirm());
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        edtAmount.setText("3000000");
        selectTerm(selected);
    }

    /** Chọn 1 kỳ hạn: tô đậm ô được chọn rồi tính lại phần tóm tắt. */
    private void selectTerm(int index) {
        selected = index;
        for (int i = 0; i < termCards.size(); i++) {
            MaterialCardView card = termCards.get(i);
            boolean sel = (i == index);
            card.setStrokeColor(color(sel ? R.color.primary : R.color.border));
            card.setStrokeWidth(dp(sel ? 2 : 1));
            card.setCardBackgroundColor(color(sel ? R.color.primary_soft : R.color.white));
            ((TextView) card.findViewById(R.id.tvValue))
                    .setTextColor(color(sel ? R.color.primary_dark : R.color.text_primary));
            ((TextView) card.findViewById(R.id.tvPrice))
                    .setTextColor(color(sel ? R.color.primary : R.color.text_muted));
        }
        updateSummary();
    }

    /** Số tiền gửi đang nhập (đã bỏ dấu chấm). */
    private long amount() {
        String d = edtAmount.getText() == null ? "" : edtAmount.getText().toString().replaceAll("\\D", "");
        return d.isEmpty() ? 0 : Long.parseLong(d);
    }

    /**
     * Lãi dự kiến cả kỳ = tiền gửi × lãi suất năm × số tháng / 12. Ví dụ 3 triệu, 12 tháng, 5,8%/năm → 174.000đ.
     */
    private long interest() {
        return Math.round(amount() * RATES[selected] / 100.0 * MONTHS[selected] / 12.0);
    }

    /** Ngày đáo hạn = hôm nay + số tháng của kỳ hạn. */
    private String maturityDate() {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.MONTH, MONTHS[selected]);
        return new SimpleDateFormat("dd/MM/yyyy", VI).format(c.getTime());
    }

    /** Kiểm tra số tiền (đủ 1 triệu, không vượt số dư) để bật / tắt nút Mở sổ, và viết lại 3 dòng tóm tắt. */
    private void updateSummary() {
        if (summaryRows == null) return;
        long amount = amount();

        String error = null;
        if (amount > 0 && amount < MIN_AMOUNT) {
            error = "Số tiền gửi tối thiểu " + Format.money(MIN_AMOUNT) + " VND";
        } else if (amount > AccountStore.balance()) {
            error = "Vượt quá số dư khả dụng";
        }
        tilAmount.setError(error);
        btnOpen.setEnabled(error == null && amount >= MIN_AMOUNT);

        summaryRows.removeAllViews();
        addRow("Nguồn tiền", AccountStore.accountDisplay());
        addRow("Ngày đáo hạn", maturityDate());
        addRow("Lãi dự kiến", "+" + Format.money(interest()) + " VND")
                .setTextColor(color(R.color.success));
    }

    /** Thêm 1 dòng tóm tắt, trả lại ô giá trị để đổi màu. */
    private TextView addRow(String label, String value) {
        View row = getLayoutInflater().inflate(R.layout.item_detail_row, summaryRows, false);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(label);
        TextView tv = row.findViewById(R.id.tvValue);
        tv.setText(value);
        summaryRows.addView(row);
        return tv;
    }

    /** Hộp thoại xác nhận trước khi hỏi PIN, liệt kê đủ các lựa chọn. */
    private void confirm() {
        boolean monthly = rgInterest.getCheckedRadioButtonId() == R.id.rbMonthly;
        new MaterialAlertDialogBuilder(this)
                .setTitle("Xác nhận mở sổ")
                .setMessage("Số tiền: " + Format.money(amount()) + " VND"
                        + "\nKỳ hạn: " + MONTHS[selected] + " tháng · " + rateText(RATES[selected]) + "/năm"
                        + "\nNhận lãi: " + (monthly ? "Hằng tháng" : "Cuối kỳ")
                        + "\nĐáo hạn: " + maturityDate()
                        + "\nLãi dự kiến: +" + Format.money(interest()) + " VND"
                        + "\nTự động tái tục: " + (swRenew.isChecked() ? "Có" : "Không"))
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Mở sổ", (d, w) -> askPin(monthly))
                .show();
    }

    /** Nhập đúng PIN thì mở sổ. Server trừ tiền, tạo sổ và trả về số dư mới. */
    private void askPin(boolean monthly) {
        PinSheet.show(this, "Gửi tiết kiệm " + Format.money(amount()) + " VND", new PinSheet.Listener() {
            @Override
            public void onSuccess(String pinToken) {
                Dto.SavingsReq req = new Dto.SavingsReq();
                req.months = MONTHS[selected];
                req.amount = amount();
                req.monthlyInterest = monthly;
                req.autoRenew = swRenew.isChecked();
                req.pinToken = pinToken;
                btnOpen.setEnabled(false);
                Api.call(OpenSavingsActivity.this, Api.get().openSavings(req), r -> {
                    AccountStore.setBalance(r.balance);
                    showSuccess(r.savings);
                }, e -> {
                    btnOpen.setEnabled(true);
                    Toast.makeText(OpenSavingsActivity.this, e.message, Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onLocked(String message) {
                Toast.makeText(OpenSavingsActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    /**
     * Báo mở sổ thành công. Chọn "Xem sổ" thì phải tải lại danh sách sổ trước, vì màn chi tiết tìm sổ trong danh
     * sách đang nhớ (Savings.find).
     */
    private void showSuccess(Dto.Savings book) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Mở sổ thành công")
                .setMessage("Sổ " + book.code + " · " + Format.money(book.amount) + " VND"
                        + "\nKỳ hạn " + book.months + " tháng, đáo hạn " + maturityDate())
                .setNegativeButton("Xong", (d, w) -> finish())
                .setPositiveButton("Xem sổ", (d, w) -> Api.call(this, Api.get().savings(), list -> {
                    Savings.set(list);
                    SavingsDetailActivity.open(this, book.code);
                    finish();
                }, e -> finish()))
                .setCancelable(false)
                .show();
    }

    /** Lãi suất 1 chữ số thập phân kiểu Việt Nam: "5,8%". */
    private String rateText(double rate) {
        return String.format(VI, "%.1f%%", rate);
    }

    /** Viết tắt cho ContextCompat.getColor. */
    private int color(int res) {
        return ContextCompat.getColor(this, res);
    }

    /** Đổi dp sang pixel. */
    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}