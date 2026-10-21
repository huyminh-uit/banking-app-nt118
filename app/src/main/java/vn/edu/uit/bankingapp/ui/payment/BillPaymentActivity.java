package vn.edu.uit.bankingapp.ui.payment;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import java.text.SimpleDateFormat;
import java.util.Date;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.utils.Ui;
import vn.edu.uit.bankingapp.data.MockData;
import vn.edu.uit.bankingapp.utils.Format;

public class BillPaymentActivity extends AppCompatActivity {

    /** Một loại hoá đơn (dữ liệu mẫu, sau này lấy từ backend) */
    private static class Bill {
        final String label, service;
        final int icon, color, soft;
        final String[] providers;
        final String code, period, usageLabel, usage, due;
        final long amount;
        boolean paid = false;

        Bill(String label, String service, int icon, int color, int soft, String[] providers,
             String code, String period, String usageLabel, String usage, String due, long amount) {
            this.label = label;
            this.service = service;
            this.icon = icon;
            this.color = color;
            this.soft = soft;
            this.providers = providers;
            this.code = code;
            this.period = period;
            this.usageLabel = usageLabel;
            this.usage = usage;
            this.due = due;
            this.amount = amount;
        }
    }

    private final Bill[] bills = {
            new Bill("Điện", "Tiền điện", R.drawable.ic_zap, R.color.warning, R.color.warning_soft,
                    new String[]{"EVN Hồ Chí Minh", "EVN Hà Nội", "EVN Miền Trung"},
                    "PE0400123456", "Tháng 9/2026", "Điện tiêu thụ", "176 kWh", "20/10/2026", 412_000),
            new Bill("Nước", "Tiền nước", R.drawable.ic_drop, R.color.info, R.color.info_soft,
                    new String[]{"Cấp nước Thủ Đức", "Cấp nước Bến Thành", "Cấp nước Chợ Lớn"},
                    "TD2401837", "Tháng 9/2026", "Nước tiêu thụ", "12 m³", "25/10/2026", 156_000),
            new Bill("Internet", "Cước Internet", R.drawable.ic_wifi, R.color.teal, R.color.teal_soft,
                    new String[]{"Viettel", "VNPT", "FPT Telecom"},
                    "HCMFTTH0917", "Tháng 10/2026", "Gói cước", "Home 150 Mbps", "25/10/2026", 220_000),
            new Bill("TV", "Cước truyền hình", R.drawable.ic_language, R.color.cat_other, R.color.accent_soft,
                    new String[]{"VTVcab", "SCTV", "K+"},
                    "VC88213405", "Tháng 10/2026", "Gói cước", "Gói Cơ bản", "30/10/2026", 99_000)
    };

    private final List<MaterialCardView> cards = new ArrayList<>();
    private int current = 0;

    private MaterialAutoCompleteTextView edtProvider;
    private TextInputEditText edtCode;
    private View cardBill, tvNoBill;
    private LinearLayout billRows;
    private TextView tvStatus, tvBillTotal;
    private MaterialButton btnPay;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_bill_payment);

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

        edtProvider = findViewById(R.id.edtProvider);
        edtCode = findViewById(R.id.edtCode);
        cardBill = findViewById(R.id.cardBill);
        tvNoBill = findViewById(R.id.tvNoBill);
        billRows = findViewById(R.id.billRows);
        tvStatus = findViewById(R.id.tvStatus);
        tvBillTotal = findViewById(R.id.tvBillTotal);
        btnPay = findViewById(R.id.btnPay);

        // 4 ô dịch vụ
        LinearLayout serviceRow = findViewById(R.id.serviceRow);
        for (int i = 0; i < bills.length; i++) {
            Bill b = bills[i];
            MaterialCardView card = (MaterialCardView) getLayoutInflater()
                    .inflate(R.layout.item_bill_service, serviceRow, false);
            if (i > 0) ((LinearLayout.LayoutParams) card.getLayoutParams()).setMarginStart(dp(8));

            card.findViewById(R.id.iconBox).setBackgroundTintList(ColorStateList.valueOf(color(b.soft)));
            ImageView iv = card.findViewById(R.id.ivIcon);
            iv.setImageResource(b.icon);
            ImageViewCompat.setImageTintList(iv, ColorStateList.valueOf(color(b.color)));
            ((TextView) card.findViewById(R.id.tvLabel)).setText(b.label);

            int index = i;
            card.setOnClickListener(v -> selectService(index));
            serviceRow.addView(card);
            cards.add(card);
        }

        // Sửa mã khách hàng thì cập nhật lại hoá đơn
        edtCode.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { renderBill(); }
        });

        btnPay.setOnClickListener(v -> confirmPay());
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        selectService(0);
    }

    private void selectService(int index) {
        current = index;
        for (int i = 0; i < cards.size(); i++) styleCard(cards.get(i), i == index);

        Bill b = bills[index];
        edtProvider.setSimpleItems(b.providers);
        edtProvider.setText(b.providers[0], false);
        edtCode.setText(b.code);
        renderBill();
    }

    private void styleCard(MaterialCardView card, boolean selected) {
        card.setStrokeColor(color(selected ? R.color.primary : R.color.border));
        card.setStrokeWidth(dp(selected ? 2 : 1));
        card.setCardBackgroundColor(color(selected ? R.color.primary_soft : R.color.white));
        TextView label = card.findViewById(R.id.tvLabel);
        label.setTextColor(color(selected ? R.color.primary_dark : R.color.text_secondary));
    }

    private void renderBill() {
        Bill b = bills[current];
        String code = edtCode.getText() == null ? "" : edtCode.getText().toString().trim();
        boolean hasBill = code.length() >= 6;

        cardBill.setVisibility(hasBill ? View.VISIBLE : View.GONE);
        tvNoBill.setVisibility(hasBill ? View.GONE : View.VISIBLE);

        billRows.removeAllViews();
        addRow("Khách hàng", MockData.OWNER_NAME);
        addRow("Địa chỉ", "TP. Thủ Đức, TP.HCM");
        addRow("Kỳ hoá đơn", b.period);
        addRow(b.usageLabel, b.usage);
        addRow("Hạn thanh toán", b.due);
        tvBillTotal.setText(Format.money(b.amount) + " VND");

        tvStatus.setText(b.paid ? "Đã thanh toán" : "Chưa thanh toán");
        tvStatus.setTextColor(color(b.paid ? R.color.success : R.color.warning));
        tvStatus.setBackgroundTintList(ColorStateList.valueOf(
                color(b.paid ? R.color.success_soft : R.color.warning_soft)));

        btnPay.setEnabled(hasBill && !b.paid);
        btnPay.setText(b.paid ? "Đã thanh toán" : "Thanh toán " + Format.money(b.amount) + " VND");
    }

    private void addRow(String label, String value) {
        View row = getLayoutInflater().inflate(R.layout.item_detail_row, billRows, false);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(label);
        ((TextView) row.findViewById(R.id.tvValue)).setText(value);
        billRows.addView(row);
    }

    private void confirmPay() {
        Bill b = bills[current];
        String provider = edtProvider.getText().toString();
        String code = edtCode.getText() == null ? "" : edtCode.getText().toString().trim();

        new MaterialAlertDialogBuilder(this)
                .setTitle("Xác nhận thanh toán")
                .setMessage(b.service + " " + b.period.toLowerCase(Locale.forLanguageTag("vi-VN"))
                        + "\nNhà cung cấp: " + provider
                        + "\nMã khách hàng: " + code
                        + "\nSố tiền: " + Format.money(b.amount) + " VND"
                        + "\nTừ tài khoản: " + MockData.ACCOUNT_NUMBER)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Thanh toán", (d, w) -> {
                    b.paid = true;
                    renderBill();
                    showSuccess(b, provider);
                })
                .show();
    }

    private void showSuccess(Bill b, String provider) {
        long now = System.currentTimeMillis();
        String txCode = String.format(Locale.US, "BL26%03d %04d", now % 1000, (now / 1000) % 10000);
        String code = edtCode.getText() == null ? "" : edtCode.getText().toString().trim();

        // Màn 34: thanh toán thành công
        ResultActivity.Spec s = new ResultActivity.Spec();
        s.title = "Thanh toán thành công";
        s.amount = b.amount;
        s.desc = new SimpleDateFormat("HH:mm · EEEE, dd/MM/yyyy", Ui.VI).format(new Date());
        s.row("Nhà cung cấp", provider)
                .row("Mã khách hàng", code)
                .row("Kỳ hoá đơn", b.period)
                .row("Dịch vụ", b.service)
                .row("Mã giao dịch", txCode);
        s.autoPayKey = "autopay_" + b.label;
        s.shareText = "Đã thanh toán " + b.service.toLowerCase(Ui.VI) + " " + Format.money(b.amount)
                + " VND cho " + provider + " (mã KH " + code + "). Mã giao dịch: " + txCode;
        s.secondaryText = "Thanh toán hoá đơn khác";
        s.secondaryAction = ResultActivity.ACTION_BACK;
        ResultActivity.open(this, s);
    }

    private int color(int res) {
        return ContextCompat.getColor(this, res);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}