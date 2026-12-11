package vn.edu.uit.bankingapp.ui.payment;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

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

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.PaySource;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 33 → 34: thanh toán hoá đơn điện, nước, internet, TV.
 * Luồng: chọn dịch vụ → nhập mã khách hàng → app tra hoá đơn chưa trả trên server (GET /payments/bills/lookup) →
 * chọn nguồn tiền (tài khoản hoặc thẻ tín dụng) → xác nhận → nhập PIN → POST thanh toán → màn kết quả.
 * Hoá đơn là dữ liệu do server sinh ra (mỗi tháng job trên server phát hành hoá đơn mới cho các mã khách hàng),
 * app không tự nghĩ ra số tiền.
 */
public class BillPaymentActivity extends AppCompatActivity {

    /** Một loại dịch vụ hoá đơn. */
    private static class Service {
        final String label, code;
        final int icon, color, soft;
        final String[] providers;

        /** code là mã dịch vụ gửi lên server (electric / water / internet / tv). */
        Service(String label, String code, int icon, int color, int soft, String[] providers) {
            this.label = label;
            this.code = code;
            this.icon = icon;
            this.color = color;
            this.soft = soft;
            this.providers = providers;
        }
    }

    private final Service[] services = {
            new Service("Điện", "electric", R.drawable.ic_zap, R.color.warning, R.color.warning_soft,
                    new String[]{"EVN Hồ Chí Minh", "EVN Hà Nội", "EVN Miền Trung"}),
            new Service("Nước", "water", R.drawable.ic_drop, R.color.info, R.color.info_soft,
                    new String[]{"Cấp nước Thủ Đức", "Cấp nước Bến Thành", "Cấp nước Chợ Lớn"}),
            new Service("Internet", "internet", R.drawable.ic_wifi, R.color.teal, R.color.teal_soft,
                    new String[]{"Viettel", "VNPT", "FPT Telecom"}),
            new Service("TV", "tv", R.drawable.ic_language, R.color.cat_other, R.color.accent_soft,
                    new String[]{"VTVcab", "SCTV", "K+"})
    };

    private final List<MaterialCardView> cards = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingLookup;
    private Call<Dto.Bill> lookupCall;
    private int current = 0;
    private Dto.Bill bill;          // hoá đơn đang hiện
    /** Đang tự điền mã khách hàng bằng code, TextWatcher bỏ qua để không tra cứu thừa. */
    private boolean settingCode = false;
    /**
     * Nhà cung cấp do người dùng tự chọn trong danh sách. null = chưa chọn, app tự điền theo hoá đơn tra được.
     * Đã chọn thì hoá đơn của nhà cung cấp khác không được hiện ra dưới tên nhà cung cấp này.
     */
    private String pickedProvider;

    private MaterialAutoCompleteTextView edtProvider;
    private TextInputEditText edtCode;
    private View cardBill;
    private TextView tvNoBill;
    private LinearLayout billRows;
    private TextView tvStatus, tvBillTotal;
    private MaterialButton btnPay;

    /**
     * Tự xử lý insets thay vì dùng Ui.applyInsets vì màn này có ô nhập ở giữa: khi bàn phím bật lên thì thanh nút
     * Thanh toán phải được đẩy lên trên bàn phím (lấy max giữa thanh điều hướng và bàn phím).
     */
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
        for (int i = 0; i < services.length; i++) {
            Service sv = services[i];
            MaterialCardView card = (MaterialCardView) getLayoutInflater()
                    .inflate(R.layout.item_bill_service, serviceRow, false);
            if (i > 0) ((LinearLayout.LayoutParams) card.getLayoutParams()).setMarginStart(dp(8));

            card.findViewById(R.id.iconBox).setBackgroundTintList(ColorStateList.valueOf(color(sv.soft)));
            ImageView iv = card.findViewById(R.id.ivIcon);
            iv.setImageResource(sv.icon);
            ImageViewCompat.setImageTintList(iv, ColorStateList.valueOf(color(sv.color)));
            ((TextView) card.findViewById(R.id.tvLabel)).setText(sv.label);

            int index = i;
            card.setOnClickListener(v -> selectService(index));
            serviceRow.addView(card);
            cards.add(card);
        }

        // Sửa mã khách hàng thì tra lại hoá đơn
        edtCode.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (!settingCode) lookup();
            }
        });

        // Đổi nhà cung cấp thì tra lại, hoá đơn của nhà cung cấp cũ không được nằm lại trên màn
        edtProvider.setOnItemClickListener((parent, v, pos, id) -> {
            pickedProvider = services[current].providers[pos];
            lookup();
        });
        btnPay.setOnClickListener(v -> confirmPay());
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        selectService(0);
    }

    /** Mã khách hàng đang nhập, viết hoa để "pe0123" và "PE0123" là một. */
    private String code() {
        return edtCode.getText() == null ? "" : edtCode.getText().toString().trim().toUpperCase(Ui.VI);
    }

    /**
     * Chọn 1 trong 4 dịch vụ: tô đậm ô, nạp danh sách nhà cung cấp, xoá mã cũ. Sau đó hỏi server xem tài khoản này
     * có hoá đơn nào đứng tên mình ở dịch vụ đó không để điền sẵn mã.
     * Kết quả về chậm mà người dùng đã bấm dịch vụ khác, hoặc đã tự gõ mã, thì bỏ qua.
     */
    private void selectService(int index) {
        current = index;
        for (int i = 0; i < cards.size(); i++) styleCard(cards.get(i), i == index);

        Service sv = services[index];
        edtProvider.setSimpleItems(sv.providers);
        edtProvider.setText(sv.providers[0], false);
        pickedProvider = null;
        setCode("");
        showBill(null, null);

        // Điền sẵn mã khách hàng của hoá đơn đứng tên mình (nếu có)
        Api.call(this, Api.get().myBills(sv.code), list -> {
            if (current != index || list.isEmpty() || !code().isEmpty()) return;
            // Còn nhiều kỳ chưa trả thì đưa kỳ có hạn sớm nhất lên trước (kỳ quá hạn phải trả trước)
            Dto.Bill b = list.get(0);
            for (Dto.Bill x : list) {
                if (!x.paid && (b.paid || x.dueDate.compareTo(b.dueDate) < 0)) b = x;
            }
            setCode(b.customerCode);
            showBill(b, null);
        }, e -> { });
    }

    /** Gán mã khách hàng mà không kích hoạt tra cứu. */
    private void setCode(String value) {
        settingCode = true;
        edtCode.setText(value);
        settingCode = false;
    }

    /** Ô dịch vụ đang chọn: viền hồng đậm, nền hồng nhạt. */
    private void styleCard(MaterialCardView card, boolean selected) {
        card.setStrokeColor(color(selected ? R.color.primary : R.color.border));
        card.setStrokeWidth(dp(selected ? 2 : 1));
        card.setCardBackgroundColor(color(selected ? R.color.primary_soft : R.color.white));
        TextView label = card.findViewById(R.id.tvLabel);
        label.setTextColor(color(selected ? R.color.primary_dark : R.color.text_secondary));
    }

    /**
     * Tra hoá đơn mới nhất theo mã khách hàng. Cùng kiểu với tra tên người nhận ở màn Chuyển tiền: đợi ngừng gõ
     * 0,5 giây mới hỏi server, và bỏ kết quả nếu trong lúc chờ người dùng đã đổi mã hoặc đổi dịch vụ.
     */
    private void lookup() {
        if (pendingLookup != null) handler.removeCallbacks(pendingLookup);
        if (lookupCall != null) lookupCall.cancel();
        String c = code();
        if (c.length() < 6) {
            showBill(null, null);
            return;
        }
        showBill(null, "Đang tra cứu hoá đơn…");
        int index = current;
        pendingLookup = () -> {
            lookupCall = Api.get().lookupBill(services[index].code, c);
            Api.call(this, lookupCall, b -> {
                if (index != current || !c.equals(code())) return;
                if (pickedProvider != null && !pickedProvider.equals(b.provider)) {
                    showBill(null, "Không tìm thấy hoá đơn của mã " + c + " tại " + pickedProvider
                            + ". Kiểm tra lại nhà cung cấp hoặc mã khách hàng.");
                    return;
                }
                showBill(b, null);
            }, e -> {
                if (index == current && c.equals(code())) showBill(null, e.message);
            });
        };
        handler.postDelayed(pendingLookup, 500);
    }

    /** Hiện hoá đơn; b == null thì hiện dòng thông báo message (hoặc hướng dẫn nhập mã). */
    private void showBill(Dto.Bill b, String message) {
        bill = b;
        cardBill.setVisibility(b != null ? View.VISIBLE : View.GONE);
        tvNoBill.setVisibility(b != null ? View.GONE : View.VISIBLE);
        if (b == null) {
            tvNoBill.setText(message != null ? message : "Nhập mã khách hàng in trên hoá đơn để tra cứu");
            btnPay.setEnabled(false);
            btnPay.setText("Thanh toán");
            return;
        }
        edtProvider.setText(b.provider, false);

        billRows.removeAllViews();
        addRow("Khách hàng", b.holderName);
        addRow("Địa chỉ", b.address);
        addRow("Kỳ hoá đơn", b.period);
        addRow(b.usageLabel, b.usage);
        addRow("Hạn thanh toán", dateVi(b.dueDate));
        showAutopay(b);
        tvBillTotal.setText(Format.money(b.amount) + " VND");

        // Chưa trả mà đã qua hạn thì báo đỏ "Quá hạn" kèm số ngày trễ
        long late = b.paid ? 0 : daysLate(b.dueDate);
        tvStatus.setText(b.paid ? "Đã thanh toán" : late > 0 ? "Quá hạn " + late + " ngày" : "Chưa thanh toán");
        tvStatus.setTextColor(color(b.paid ? R.color.success : late > 0 ? R.color.danger : R.color.warning));
        tvStatus.setBackgroundTintList(ColorStateList.valueOf(
                color(b.paid ? R.color.success_soft : late > 0 ? R.color.danger_soft : R.color.warning_soft)));

        btnPay.setEnabled(!b.paid);
        btnPay.setText(b.paid ? "Đã thanh toán" : "Thanh toán " + Format.money(b.amount) + " VND");
    }

    /** Số ngày đã trễ so với hạn thanh toán "2026-11-20" (tính theo ngày Việt Nam); chưa tới hạn thì trả 0. */
    private static long daysLate(String due) {
        try {
            long d = ChronoUnit.DAYS.between(LocalDate.parse(due.substring(0, 10)), LocalDate.now(Transaction.VN));
            return Math.max(0, d);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** "2026-11-20" -> "20/11/2026" */
    private static String dateVi(String iso) {
        if (iso == null || iso.length() < 10) return "";
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
    }

    /** Thêm 1 dòng vào khung thông tin hoá đơn. */
    private void addRow(String label, String value) {
        View row = getLayoutInflater().inflate(R.layout.item_detail_row, billRows, false);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(label);
        ((TextView) row.findViewById(R.id.tvValue)).setText(value);
        billRows.addView(row);
    }

    /**
     * Bấm Thanh toán: chọn nguồn tiền trước (PaySource), rồi hiện hộp xác nhận đầy đủ thông tin, đồng ý mới hỏi
     * PIN.
     */
    private void confirmPay() {
        Dto.Bill b = bill;
        if (b == null || b.paid) return;
        PaySource.choose(this, b.amount, (cardId, source) -> new MaterialAlertDialogBuilder(this)
                .setTitle("Xác nhận thanh toán")
                .setMessage(b.serviceName + " " + b.period.toLowerCase(Ui.VI)
                        + "\nNhà cung cấp: " + b.provider
                        + "\nMã khách hàng: " + b.customerCode
                        + "\nSố tiền: " + Format.money(b.amount) + " VND"
                        + "\nNguồn tiền: " + source)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Thanh toán", (d, w) -> askPin(b, cardId))
                .show());
    }

    /**
     * Nhập đúng PIN thì gọi API thanh toán. cardId = null là trả từ tài khoản thanh toán, khác null là ghi nợ vào
     * thẻ tín dụng.
     * Trả bằng tài khoản thì server trả transaction + số dư mới. Trả bằng thẻ thì transaction = null (không có
     * dòng nào trong sổ tài khoản) và có cardTransaction, nên chỉ cập nhật số dư khi có transaction.
     */
    private void askPin(Dto.Bill b, Long cardId) {
        PinSheet.show(this, "Thanh toán " + Format.money(b.amount) + " VND cho " + b.provider, new PinSheet.Listener() {
            @Override
            public void onSuccess(String pinToken) {
                btnPay.setEnabled(false);
                btnPay.setText("Đang thanh toán…");
                Api.call(BillPaymentActivity.this, Api.get().payBill(b.id, new Dto.PinTokenReq(pinToken, cardId)), r -> {
                    if (r.transaction != null) AccountStore.setBalance(r.balance);
                    showBill(r.bill, null);
                    showSuccess(r);
                }, e -> {
                    showBill(b, null);
                    new MaterialAlertDialogBuilder(BillPaymentActivity.this)
                            .setTitle("Thanh toán không thành công")
                            .setMessage(e.message)
                            .setPositiveButton("Đã hiểu", null)
                            .show();
                });
            }

            @Override
            public void onLocked(String message) {
                Toast.makeText(BillPaymentActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    /**
     * Màn 34: thanh toán thành công. 2 nguồn tiền hiện khác nhau: trả bằng tài khoản thì hiện số dư còn lại, trả
     * bằng thẻ thì hiện hạn mức thẻ còn lại.
     * autoPayKey để màn kết quả hiện công tắc "Tự động thanh toán kỳ sau" cho đúng dịch vụ + mã khách hàng này.
     */
    private void showSuccess(Dto.BillPayRes r) {
        Dto.Bill b = r.bill;
        boolean byCard = r.transaction == null && r.cardTransaction != null;
        String txCode = byCard ? r.cardTransaction.code : r.transaction.code;
        ResultActivity.Spec s = new ResultActivity.Spec();
        s.title = "Thanh toán thành công";
        s.amount = b.amount;
        s.desc = byCard ? Format.dateTime(r.cardTransaction.createdAt) : r.transaction.fullTime();
        s.row("Nhà cung cấp", b.provider)
                .row("Mã khách hàng", b.customerCode)
                .row("Kỳ hoá đơn", b.period)
                .row("Dịch vụ", b.serviceName);
        if (byCard) {
            s.row("Nguồn tiền", "Thẻ tín dụng •" + r.cardTransaction.last4)
                    .row("Hạn mức thẻ còn lại", Format.money(r.cardTransaction.creditAvailable) + " VND");
        } else {
            s.row("Số dư còn lại", Format.money(r.balance) + " VND");
        }
        s.row("Mã giao dịch", txCode);
        // Có ưu đãi hoàn tiền đang chạy: server đã cộng tiền hoàn vào tài khoản, số dư ở trên là số sau khi hoàn
        if (r.reward != null) s.row("Hoàn tiền ưu đãi", "+" + Format.money(r.reward.amount) + " VND");
        // Tự động thanh toán kỳ sau: máy chủ tự trích từ tài khoản khi có hoá đơn mới của mã khách hàng này
        s.autoPayKey = b.service + "|" + b.customerCode;
        s.shareText = "Đã thanh toán " + b.serviceName.toLowerCase(Ui.VI) + " " + Format.money(b.amount)
                + " VND cho " + b.provider + " (mã KH " + b.customerCode + "). Mã giao dịch: " + txCode;
        s.secondaryText = "Thanh toán hoá đơn khác";
        s.secondaryAction = ResultActivity.ACTION_BACK;
        ResultActivity.open(this, s);
    }

    /** Hoá đơn của mã khách hàng đang bật tự động thanh toán: hiện thêm 1 dòng, chạm vào để tắt. */
    private void showAutopay(Dto.Bill b) {
        Api.call(this, Api.get().autopay(), list -> {
            if (bill != b || list == null) return;
            for (Dto.Autopay a : list) {
                if (!a.enabled || !a.service.equals(b.service) || !a.customerCode.equalsIgnoreCase(b.customerCode)) continue;
                View row = getLayoutInflater().inflate(R.layout.item_detail_row, billRows, false);
                ((TextView) row.findViewById(R.id.tvLabel)).setText("Tự động thanh toán");
                TextView value = row.findViewById(R.id.tvValue);
                value.setText("Đang bật · chạm để tắt");
                value.setTextColor(color(R.color.success));
                row.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                        .setTitle("Tắt tự động thanh toán?")
                        .setMessage("Hệ thống sẽ không tự trích tiền cho hoá đơn " + b.serviceName.toLowerCase(Ui.VI)
                                + " mã " + b.customerCode + " nữa. Bạn cần tự thanh toán khi có hoá đơn mới.")
                        .setNegativeButton("Giữ nguyên", null)
                        .setPositiveButton("Tắt", (d, w) -> Api.call(this,
                                Api.get().setAutopay(new Dto.AutopayReq(b.service, b.customerCode, false)), ok -> {
                                    Toast.makeText(this, "Đã tắt tự động thanh toán", Toast.LENGTH_SHORT).show();
                                    billRows.removeView(row);
                                }, Api.toast(this)))
                        .show());
                billRows.addView(row);
                return;
            }
        }, e -> { });
    }

    /** Huỷ tra cứu đang hẹn và request đang bay. */
    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (lookupCall != null) lookupCall.cancel();
        super.onDestroy();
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
