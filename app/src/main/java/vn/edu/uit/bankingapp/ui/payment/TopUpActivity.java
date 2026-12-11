package vn.edu.uit.bankingapp.ui.payment;

import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Profile;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.utils.Ui;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.PaySource;

/**
 * Nạp tiền điện thoại. Chọn số, chọn 1 trong 6 mệnh giá, chọn nguồn tiền (tài khoản hoặc thẻ tín dụng),
 * nhập PIN rồi gọi POST /payments/topup.
 * Được chiết khấu 2% nên số tiền thực trả nhỏ hơn mệnh giá. Giá hiện trên màn hình do app tự tính cho nhanh, còn
 * số tiền thật sự bị trừ là do server tính lại và trả về (r.price), màn kết quả hiện theo số của server.
 */
public class TopUpActivity extends AppCompatActivity {

    private static final long[] AMOUNTS = {10_000, 20_000, 50_000, 100_000, 200_000, 500_000};
    private static final double DISCOUNT = 0.02; // chiết khấu 2%


    private final List<MaterialCardView> amountCards = new ArrayList<>();
    private final List<String> recentPhones = new ArrayList<>();   // 2 số hay nạp gần đây (chip 2, 3)

    /**
     * Mở danh bạ của điện thoại cho người dùng chọn 1 số. Dùng ACTION_PICK nên Android chỉ cấp quyền đọc đúng 1 số
     * vừa chọn, app không cần xin quyền READ_CONTACTS.
     * Số lưu dạng +84 / 84xxxxxxxxx thì đổi về dạng 0xxxxxxxxx.
     */
    private final ActivityResultLauncher<Intent> pickPhone = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() != RESULT_OK || r.getData() == null || r.getData().getData() == null) return;
                try (Cursor c = getContentResolver().query(r.getData().getData(),
                        new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null)) {
                    if (c != null && c.moveToFirst()) {
                        String d = c.getString(0).replaceAll("\\D", "");
                        if (d.startsWith("84") && d.length() == 11) d = "0" + d.substring(2);
                        setPhone(Profile.formatPhone(d));
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "Không đọc được số điện thoại này", Toast.LENGTH_SHORT).show();
                }
            });
    private int selected = 3; // mặc định 100.000

    private EditText edtPhone;
    private TextView tvCarrier, tvPay;
    private LinearLayout summaryRows;
    private ChipGroup chipContacts;
    private MaterialButton btnTopUp;

    /**
     * Dựng màn: chip điền nhanh số (số của mình + 2 số hay nạp gần đây lấy từ server), ô nhập số, lưới 6 mệnh giá.
     * Hai chip chipDuy / chipNhi là id cũ trong layout từ lúc còn dữ liệu mẫu, giờ dùng để hiện 2 số nạp gần đây.
     */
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

        // Chip điền nhanh số: số của mình + 2 số hay nạp gần đây
        findViewById(R.id.chipMe).setOnClickListener(v -> setPhone(AccountStore.phoneDisplay()));
        findViewById(R.id.chipDuy).setVisibility(View.GONE);
        findViewById(R.id.chipNhi).setVisibility(View.GONE);
        findViewById(R.id.btnContacts).setOnClickListener(v -> pickPhone.launch(
                new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)));
        Api.call(this, Api.get().recentTopups(), list -> {
            int[] ids = {R.id.chipDuy, R.id.chipNhi};
            for (Dto.RecentPhone r : list) {
                if (r.phone.equals(AccountStore.phone()) || recentPhones.size() >= ids.length) continue;
                Chip chip = findViewById(ids[recentPhones.size()]);
                String phone = Profile.formatPhone(r.phone);
                chip.setText(phone);
                chip.setVisibility(View.VISIBLE);
                chip.setOnClickListener(v -> setPhone(phone));
                recentPhones.add(r.phone);
            }
            onPhoneChanged();
        }, e -> { });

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

        setPhone(AccountStore.phoneDisplay());
        selectAmount(selected);
    }

    // ===== Số điện thoại =====

    /** Điền số vào ô và đưa con trỏ về cuối. */
    private void setPhone(String phone) {
        edtPhone.setText(phone);
        edtPhone.setSelection(edtPhone.length());
    }

    /** Số điện thoại đang nhập, chỉ giữ chữ số. */
    private String digits() {
        return edtPhone.getText().toString().replaceAll("\\D", "");
    }

    /**
     * Mỗi lần số thay đổi: nhận lại nhà mạng, làm sáng chip trùng số, và chỉ bật nút Nạp khi đủ 10 số thuộc đầu số
     * có hỗ trợ.
     */
    private void onPhoneChanged() {
        String d = digits();
        String carrier = carrierOf(d);
        tvCarrier.setVisibility(carrier == null ? View.GONE : View.VISIBLE);
        if (carrier != null) tvCarrier.setText(carrier);

        // Gõ trúng số nào thì sáng chip của số đó
        if (d.equals(AccountStore.phone())) chipContacts.check(R.id.chipMe);
        else if (recentPhones.size() > 0 && d.equals(recentPhones.get(0))) chipContacts.check(R.id.chipDuy);
        else if (recentPhones.size() > 1 && d.equals(recentPhones.get(1))) chipContacts.check(R.id.chipNhi);
        else chipContacts.clearCheck();

        btnTopUp.setEnabled(d.length() == 10 && carrier != null);
    }

    /**
     * Nhận nhà mạng theo 3 số đầu. Mỗi chuỗi là danh sách đầu số của 1 nhà mạng viết cách nhau bằng dấu cách,
     * contains() để kiểm tra có nằm trong danh sách không. Đầu số lạ trả null = không hỗ trợ nạp.
     */
    private String carrierOf(String d) {
        if (d.length() < 3) return null;
        String p = d.substring(0, 3);
        if ("086 096 097 098 032 033 034 035 036 037 038 039".contains(p)) return "Viettel";
        if ("089 090 093 070 076 077 078 079".contains(p)) return "MobiFone";
        if ("088 091 094 081 082 083 084 085".contains(p)) return "VinaPhone";
        if ("092 052 056 058".contains(p)) return "Vietnamobile";
        return null;
    }

    // ===== Mệnh giá =====

    /** Giá phải trả sau chiết khấu 2%. Ví dụ mệnh giá 100.000 trả 98.000. */
    private long priceOf(long value) {
        return value - Math.round(value * DISCOUNT);
    }

    /**
     * Chọn 1 mệnh giá: tô đậm ô được chọn và viết lại phần tóm tắt (mệnh giá, chiết khấu, số tiền thanh toán).
     */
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
        addRow("Từ tài khoản", AccountStore.accountDisplay());
        addRow("Mệnh giá", Format.money(value) + " VND");
        addRow("Chiết khấu 2%", "−" + Format.money(value - priceOf(value)) + " VND")
                .setTextColor(color(R.color.success));
        tvPay.setText(Format.money(priceOf(value)) + " VND");
    }

    /** Thêm 1 dòng vào phần tóm tắt, trả lại ô giá trị để đổi màu nếu cần. */
    private TextView addRow(String label, String value) {
        View row = getLayoutInflater().inflate(R.layout.item_detail_row, summaryRows, false);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(label);
        TextView tv = row.findViewById(R.id.tvValue);
        tv.setText(value);
        summaryRows.addView(row);
        return tv;
    }

    // ===== Nạp tiền =====

    /** Bấm Nạp tiền: chọn nguồn tiền theo số tiền THỰC TRẢ (sau chiết khấu), rồi hiện hộp xác nhận. */
    private void confirm() {
        String phone = edtPhone.getText().toString().trim();
        long value = AMOUNTS[selected];

        PaySource.choose(this, priceOf(value), (cardId, source) -> new MaterialAlertDialogBuilder(this)
                .setTitle("Xác nhận nạp tiền")
                .setMessage("Số điện thoại: " + phone + " (" + carrierOf(digits()) + ")"
                        + "\nMệnh giá: " + Format.money(value) + " VND"
                        + "\nThanh toán: " + Format.money(priceOf(value)) + " VND"
                        + "\nNguồn tiền: " + source)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Nạp tiền", (d, w) -> askPin(digits(), value, cardId))
                .show());
    }

    /**
     * Nhập đúng PIN thì gọi API nạp. Gửi mệnh giá chứ không gửi giá sau chiết khấu, server tự tính số tiền trừ.
     * Cách cập nhật số dư giống màn hoá đơn: chỉ khi trả bằng tài khoản mới có transaction.
     */
    private void askPin(String phone, long value, Long cardId) {
        PinSheet.show(this, "Nạp " + Format.money(value) + " VND cho " + Profile.formatPhone(phone), new PinSheet.Listener() {
            @Override
            public void onSuccess(String pinToken) {
                btnTopUp.setEnabled(false);
                Api.call(TopUpActivity.this, Api.get().topup(new Dto.TopupReq(phone, value, pinToken, cardId)), r -> {
                    btnTopUp.setEnabled(true);
                    if (r.transaction != null) AccountStore.setBalance(r.balance);
                    showSuccess(r);
                }, e -> {
                    btnTopUp.setEnabled(true);
                    new MaterialAlertDialogBuilder(TopUpActivity.this)
                            .setTitle("Nạp tiền không thành công")
                            .setMessage(e.message)
                            .setPositiveButton("Đã hiểu", null)
                            .show();
                });
            }

            @Override
            public void onLocked(String message) {
                Toast.makeText(TopUpActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Màn kết quả, mọi con số lấy từ phản hồi của server. */
    private void showSuccess(Dto.TopupRes r) {
        String phone = Profile.formatPhone(r.phone);
        boolean byCard = r.transaction == null && r.cardTransaction != null;
        String txCode = byCard ? r.cardTransaction.code : r.transaction.code;

        // Màn 34: nạp tiền thành công
        ResultActivity.Spec s = new ResultActivity.Spec();
        s.title = "Nạp tiền thành công";
        s.amount = r.price;
        s.desc = byCard ? Format.dateTime(r.cardTransaction.createdAt) : r.transaction.fullTime();
        s.row("Số điện thoại", phone)
                .row("Nhà mạng", r.carrier)
                .row("Mệnh giá", Format.money(r.faceValue) + " VND")
                .row("Chiết khấu 2%", "−" + Format.money(r.discount) + " VND");
        if (byCard) {
            s.row("Nguồn tiền", "Thẻ tín dụng •" + r.cardTransaction.last4)
                    .row("Hạn mức thẻ còn lại", Format.money(r.cardTransaction.creditAvailable) + " VND");
        } else {
            s.row("Số dư còn lại", Format.money(r.balance) + " VND");
        }
        s.row("Mã giao dịch", txCode);
        if (r.reward != null) s.row("Hoàn tiền ưu đãi", "+" + Format.money(r.reward.amount) + " VND");
        s.shareText = "Đã nạp " + Format.money(r.faceValue) + " VND vào số " + phone + ". Mã giao dịch: " + txCode;
        s.secondaryText = "Nạp tiếp";
        s.secondaryAction = ResultActivity.ACTION_BACK;
        ResultActivity.open(this, s);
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