package vn.edu.uit.bankingapp.ui.payment;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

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

public class TopUpActivity extends AppCompatActivity {

    private static final long[] AMOUNTS = {10_000, 20_000, 50_000, 100_000, 200_000, 500_000};
    private static final double DISCOUNT = 0.02; // chiết khấu 2%

    private static final String PHONE_ME = "0901 234 567";
    private static final String PHONE_DUY = "0987 654 321";
    private static final String PHONE_NHI = "0912 345 678";

    private final List<MaterialCardView> amountCards = new ArrayList<>();
    private int selected = 3; // mặc định 100.000

    private EditText edtPhone;
    private TextView tvCarrier, tvPay;
    private LinearLayout summaryRows;
    private ChipGroup chipContacts;
    private MaterialButton btnTopUp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_top_up);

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

        edtPhone = findViewById(R.id.edtPhone);
        tvCarrier = findViewById(R.id.tvCarrier);
        tvPay = findViewById(R.id.tvPay);
        summaryRows = findViewById(R.id.summaryRows);
        chipContacts = findViewById(R.id.chipContacts);
        btnTopUp = findViewById(R.id.btnTopUp);

        // Chip điền nhanh số
        findViewById(R.id.chipMe).setOnClickListener(v -> setPhone(PHONE_ME));
        findViewById(R.id.chipDuy).setOnClickListener(v -> setPhone(PHONE_DUY));
        findViewById(R.id.chipNhi).setOnClickListener(v -> setPhone(PHONE_NHI));
        findViewById(R.id.btnContacts).setOnClickListener(v -> pickContact());

        edtPhone.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { onPhoneChanged(); }
        });

        // 6 ô mệnh giá
        GridLayout grid = findViewById(R.id.gridAmounts);
        for (int i = 0; i < AMOUNTS.length; i++) {
            MaterialCardView card = (MaterialCardView) getLayoutInflater()
                    .inflate(R.layout.item_topup_amount, grid, false);
            ((TextView) card.findViewById(R.id.tvValue)).setText(Format.money(AMOUNTS[i]));
            ((TextView) card.findViewById(R.id.tvPrice)).setText("Giá " + Format.money(priceOf(AMOUNTS[i])));

            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            card.setLayoutParams(lp);

            int index = i;
            card.setOnClickListener(v -> selectAmount(index));
            grid.addView(card);
            amountCards.add(card);
        }

        btnTopUp.setOnClickListener(v -> confirm());
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        setPhone(PHONE_ME);
        selectAmount(selected);
    }

    // ===== Số điện thoại =====

    private void setPhone(String phone) {
        edtPhone.setText(phone);
        edtPhone.setSelection(edtPhone.length());
    }

    private String digits() {
        return edtPhone.getText().toString().replaceAll("\\D", "");
    }

    private void onPhoneChanged() {
        String d = digits();
        String carrier = carrierOf(d);
        tvCarrier.setVisibility(carrier == null ? View.GONE : View.VISIBLE);
        if (carrier != null) tvCarrier.setText(carrier);

        // Gõ trúng số của ai thì sáng chip người đó
        if (d.equals(PHONE_ME.replace(" ", ""))) chipContacts.check(R.id.chipMe);
        else if (d.equals(PHONE_DUY.replace(" ", ""))) chipContacts.check(R.id.chipDuy);
        else if (d.equals(PHONE_NHI.replace(" ", ""))) chipContacts.check(R.id.chipNhi);
        else chipContacts.clearCheck();

        btnTopUp.setEnabled(d.length() == 10 && carrier != null);
    }

    /** Nhận nhà mạng theo 3 số đầu */
    private String carrierOf(String d) {
        if (d.length() < 3) return null;
        String p = d.substring(0, 3);
        if ("086 096 097 098 032 033 034 035 036 037 038 039".contains(p)) return "Viettel";
        if ("089 090 093 070 076 077 078 079".contains(p)) return "MobiFone";
        if ("088 091 094 081 082 083 084 085".contains(p)) return "VinaPhone";
        if ("092 052 056 058".contains(p)) return "Vietnamobile";
        return null;
    }

    private void pickContact() {
        String[] names = {"Tôi · " + PHONE_ME, "Bảo Duy · " + PHONE_DUY, "Hoàng Nhi · " + PHONE_NHI};
        String[] phones = {PHONE_ME, PHONE_DUY, PHONE_NHI};
        new MaterialAlertDialogBuilder(this)
                .setTitle("Chọn từ danh bạ")
                .setItems(names, (d, which) -> setPhone(phones[which]))
                .show();
    }

    // ===== Mệnh giá =====

    private long priceOf(long value) {
        return value - Math.round(value * DISCOUNT);
    }

    private void selectAmount(int index) {
        selected = index;
        for (int i = 0; i < amountCards.size(); i++) {
            MaterialCardView card = amountCards.get(i);
            boolean sel = (i == index);
            card.setStrokeColor(color(sel ? R.color.primary : R.color.border));
            card.setStrokeWidth(dp(sel ? 2 : 1));
            card.setCardBackgroundColor(color(sel ? R.color.primary_soft : R.color.white));
            ((TextView) card.findViewById(R.id.tvValue))
                    .setTextColor(color(sel ? R.color.primary_dark : R.color.text_primary));
            ((TextView) card.findViewById(R.id.tvPrice))
                    .setTextColor(color(sel ? R.color.primary : R.color.text_muted));
        }

        long value = AMOUNTS[index];
        summaryRows.removeAllViews();
        addRow("Từ tài khoản", MockData.ACCOUNT_NUMBER);
        addRow("Mệnh giá", Format.money(value) + " VND");
        addRow("Chiết khấu 2%", "−" + Format.money(value - priceOf(value)) + " VND")
                .setTextColor(color(R.color.success));
        tvPay.setText(Format.money(priceOf(value)) + " VND");
    }

    private TextView addRow(String label, String value) {
        View row = getLayoutInflater().inflate(R.layout.item_detail_row, summaryRows, false);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(label);
        TextView tv = row.findViewById(R.id.tvValue);
        tv.setText(value);
        summaryRows.addView(row);
        return tv;
    }

    // ===== Nạp tiền =====

    private void confirm() {
        String phone = edtPhone.getText().toString().trim();
        long value = AMOUNTS[selected];

        new MaterialAlertDialogBuilder(this)
                .setTitle("Xác nhận nạp tiền")
                .setMessage("Số điện thoại: " + phone + " (" + carrierOf(digits()) + ")"
                        + "\nMệnh giá: " + Format.money(value) + " VND"
                        + "\nThanh toán: " + Format.money(priceOf(value)) + " VND"
                        + "\nTừ tài khoản: " + MockData.ACCOUNT_NUMBER)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Nạp tiền", (d, w) -> showSuccess(phone, value))
                .show();
    }

    private void showSuccess(String phone, long value) {
        long now = System.currentTimeMillis();
        String txCode = String.format(Locale.US, "TU26%03d %04d", now % 1000, (now / 1000) % 10000);

        // Màn 34: nạp tiền thành công
        ResultActivity.Spec s = new ResultActivity.Spec();
        s.title = "Nạp tiền thành công";
        s.amount = priceOf(value);
        s.desc = new SimpleDateFormat("HH:mm · EEEE, dd/MM/yyyy", Ui.VI).format(new Date());
        s.row("Số điện thoại", phone)
                .row("Nhà mạng", String.valueOf(carrierOf(digits())))
                .row("Mệnh giá", Format.money(value) + " VND")
                .row("Chiết khấu 2%", "−" + Format.money(value - priceOf(value)) + " VND")
                .row("Mã giao dịch", txCode);
        s.shareText = "Đã nạp " + Format.money(value) + " VND vào số " + phone + ". Mã giao dịch: " + txCode;
        s.secondaryText = "Nạp tiếp";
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