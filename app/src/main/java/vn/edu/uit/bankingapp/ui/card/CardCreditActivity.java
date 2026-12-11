package vn.edu.uit.bankingapp.ui.card;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.MoneyInput;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn dư nợ thẻ tín dụng: hạn mức, dư nợ, sao kê gần nhất, các giao dịch thẻ, và nút thanh toán dư nợ từ tài khoản
 * thanh toán.
 * Số liệu lấy từ GET /cards/{id}/credit, trả nợ gọi POST /cards/{id}/repay (cần PIN).
 * Quy tắc thẻ (xử lý ở backend/src/services/credit.js, app chỉ hiển thị):
 * - Ngày 25 hằng tháng chốt sao kê: gom các khoản chi trong kỳ thành "dư nợ sao kê".
 * - Hạn thanh toán là ngày 10 tháng sau. Trả đủ dư nợ sao kê trước hạn thì không mất lãi.
 * - Trả ít nhất mức tối thiểu thì thẻ vẫn dùng được nhưng phần còn lại bị tính lãi.
 * - Quá hạn mà chưa trả đủ mức tối thiểu: thẻ tạm ngừng chi tiêu, bị tính lãi và phí chậm thanh toán.
 */
public class CardCreditActivity extends AppCompatActivity {

    private static final String EXTRA_ID = "card_id";

    private long cardId;
    private Dto.CreditSummary credit;

    /** Mở từ màn chi tiết thẻ, truyền id thẻ tín dụng. */
    public static void open(Context c, long cardId) {
        c.startActivity(new Intent(c, CardCreditActivity.class).putExtra(EXTRA_ID, cardId));
    }

    /** Chỉ dựng khung, dữ liệu tải ở onResume. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_card_credit);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Dư nợ thẻ tín dụng");
        cardId = getIntent().getLongExtra(EXTRA_ID, 0);
        findViewById(R.id.btnRepay).setOnClickListener(v -> chooseAmount());
    }

    /**
     * Tải lại mỗi lần màn hiện lên (kể cả khi quay về từ màn kết quả) để số liệu luôn mới. Lỗi ngay lần tải đầu
     * thì đóng màn vì không có gì để hiện.
     */
    @Override
    protected void onResume() {
        super.onResume();
        Api.call(this, Api.get().cardCredit(cardId), this::render, e -> {
            Toast.makeText(this, e.message, Toast.LENGTH_LONG).show();
            if (credit == null) finish();
        });
    }

    /**
     * Vẽ toàn bộ màn từ dữ liệu server, gồm 4 phần:
     * 1. Hộp nhắc ở trên cùng, có 3 trường hợp: đang quá hạn (đỏ) / có sao kê còn phải trả / bình thường.
     * 2. Tổng quan: hạn mức, dư nợ, còn được chi, chi tiêu chưa lên sao kê.
     * 3. Sao kê gần nhất (ẩn nếu thẻ mới, chưa qua kỳ chốt nào).
     * 4. Danh sách giao dịch thẻ: chi tiêu làm tăng dư nợ (dấu +), thanh toán làm giảm (dấu −), lãi và phí hiện
     * màu cam.
     */
    private void render(Dto.CreditSummary c) {
        credit = c;
        Dto.CardStatement st = c.statement;

        TextView intro = findViewById(R.id.tvIntro);
        boolean overdue = st != null && "overdue".equals(st.status);
        if (overdue) {
            intro.setText("Thẻ đang quá hạn thanh toán và tạm ngừng chi tiêu. Vui lòng trả tối thiểu "
                    + Format.money(st.minRemaining) + " VND để tiếp tục sử dụng thẻ.");
        } else if (st != null && st.remaining > 0) {
            intro.setText("Sao kê chốt ngày " + dmy(st.periodTo) + ": còn phải trả " + Format.money(st.remaining)
                    + " VND, hạn " + dmy(st.dueDate) + ". Trả đủ trước hạn để không bị tính lãi.");
        } else {
            intro.setText("Sao kê chốt ngày " + c.closingDay + " hằng tháng, hạn thanh toán ngày " + c.dueDay
                    + " tháng sau. Trả đủ dư nợ sao kê trước hạn thì không mất lãi.");
        }
        int tone = overdue ? R.color.danger : R.color.info;
        intro.setBackgroundTintList(Ui.tint(this, overdue ? R.color.danger_soft : R.color.info_soft));
        androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(intro, Ui.tint(this, tone));

        LinearLayout rows = findViewById(R.id.rows);
        rows.removeAllViews();
        Ui.addRow(getLayoutInflater(), rows, "Hạn mức tín dụng", Format.money(c.limit) + " VND");
        Ui.addRow(getLayoutInflater(), rows, "Dư nợ hiện tại", Format.money(c.used) + " VND");
        Ui.addRow(getLayoutInflater(), rows, "Còn được chi tiêu", Format.money(c.available) + " VND");
        Ui.addRow(getLayoutInflater(), rows, "Chi tiêu chưa lên sao kê", Format.money(c.unbilled) + " VND");
        Ui.addRow(getLayoutInflater(), rows, "Ngày chốt sao kê kế tiếp", dmy(c.nextClosing));
        Ui.addRow(getLayoutInflater(), rows, "Lãi suất khi trả không đủ", trim(c.apr) + "%/năm");

        MaterialButton btn = findViewById(R.id.btnRepay);
        btn.setEnabled(c.used > 0);
        btn.setText(c.used > 0 ? "Thanh toán dư nợ" : "Không có dư nợ");

        findViewById(R.id.tvStatementTitle).setVisibility(st == null ? View.GONE : View.VISIBLE);
        findViewById(R.id.cardStatement).setVisibility(st == null ? View.GONE : View.VISIBLE);
        if (st != null) {
            LinearLayout sr = findViewById(R.id.statementRows);
            sr.removeAllViews();
            Ui.addRow(getLayoutInflater(), sr, "Kỳ sao kê", dmy(st.periodFrom) + " – " + dmy(st.periodTo));
            Ui.addRow(getLayoutInflater(), sr, "Dư nợ sao kê", Format.money(st.balance) + " VND");
            Ui.addRow(getLayoutInflater(), sr, "Thanh toán tối thiểu", Format.money(st.minDue) + " VND");
            Ui.addRow(getLayoutInflater(), sr, "Hạn thanh toán", dmy(st.dueDate));
            Ui.addRow(getLayoutInflater(), sr, "Đã thanh toán", Format.money(st.paid) + " VND");
            TextView status = Ui.addRow(getLayoutInflater(), sr, "Tình trạng", statusText(st.status));
            status.setTextColor(Ui.color(this, overdue ? R.color.danger : "paid".equals(st.status) ? R.color.success : R.color.warning));
        }

        LinearLayout list = findViewById(R.id.txList);
        list.removeAllViews();
        if (c.transactions == null || c.transactions.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Chưa có giao dịch thẻ nào. Bạn có thể chọn thẻ tín dụng làm nguồn tiền khi thanh toán hoá đơn hoặc nạp điện thoại.");
            empty.setTextSize(14);
            empty.setTextColor(Ui.color(this, R.color.text_secondary));
            int p = Ui.dp(this, 16);
            empty.setPadding(p, p, p, p);
            list.addView(empty);
            return;
        }
        for (Dto.CardTx t : c.transactions) {
            boolean payment = "payment".equals(t.kind);
            boolean charge = "interest".equals(t.kind) || "fee".equals(t.kind);
            int icon = payment ? R.drawable.ic_arrow_in : charge ? R.drawable.ic_alert : R.drawable.ic_arrow_out;
            int color = payment ? R.color.success : charge ? R.color.warning : R.color.danger;
            int soft = payment ? R.color.success_soft : charge ? R.color.warning_soft : R.color.danger_soft;
            View row = getLayoutInflater().inflate(R.layout.item_account_row, list, false);
            row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, soft));
            ImageView iv = row.findViewById(R.id.ivIcon);
            iv.setImageResource(icon);
            ImageViewCompat.setImageTintList(iv, Ui.tint(this, color));
            ((TextView) row.findViewById(R.id.tvTitle)).setText(titleOf(t));
            ((TextView) row.findViewById(R.id.tvSub)).setText(Format.dateTime(t.createdAt));
            TextView amount = row.findViewById(R.id.tvAmount);
            amount.setText((payment ? "−" : "+") + Format.money(t.amount));
            amount.setTextColor(Ui.color(this, payment ? R.color.success : R.color.text_primary));
            row.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                    .setTitle(titleOf(t))
                    .setMessage((t.note == null ? "" : t.note + "\n")
                            + "Số tiền: " + Format.money(t.amount) + " VND"
                            + "\nDư nợ sau giao dịch: " + Format.money(t.balanceAfter) + " VND"
                            + "\nThời gian: " + Format.dateTime(t.createdAt)
                            + "\nMã giao dịch: " + t.code)
                    .setPositiveButton("Đóng", null)
                    .show());
            list.addView(row);
        }
    }

    /** Tên hiển thị của 1 giao dịch thẻ theo loại. */
    private static String titleOf(Dto.CardTx t) {
        switch (t.kind == null ? "" : t.kind) {
            case "payment": return "Thanh toán dư nợ";
            case "interest": return "Lãi thẻ tín dụng";
            case "fee": return "Phí chậm thanh toán";
            default: return t.merchant == null ? "Chi tiêu thẻ" : t.merchant;
        }
    }

    /** Tình trạng sao kê bằng chữ. */
    private static String statusText(String status) {
        switch (status == null ? "" : status) {
            case "paid": return "Đã thanh toán đủ";
            case "partial": return "Đã trả một phần";
            case "overdue": return "Quá hạn";
            default: return "Chờ thanh toán";
        }
    }

    /** "2026-12-25" -> "25/12/2026" */
    private static String dmy(String iso) {
        if (iso == null || iso.length() < 10) return "";
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
    }

    /** Bỏ ".0" thừa: 28.0 → "28", 27.5 → "27.5". */
    private static String trim(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    // ===== Thanh toán dư nợ =====

    /**
     * Bấm "Thanh toán dư nợ": đưa ra các mức trả. Mức tối thiểu và mức dư nợ sao kê chỉ hiện khi nó nhỏ hơn toàn
     * bộ dư nợ, không thì bị trùng với lựa chọn "Toàn bộ dư nợ".
     * 2 danh sách labels và amounts đi song song theo vị trí; amount = 0 là lựa chọn "Số tiền khác".
     */
    private void chooseAmount() {
        Dto.CreditSummary c = credit;
        if (c == null || c.used <= 0) return;
        Dto.CardStatement st = c.statement;
        List<String> labels = new ArrayList<>();
        List<Long> amounts = new ArrayList<>();
        if (st != null && st.minRemaining > 0 && st.minRemaining < c.used) {
            labels.add("Tối thiểu: " + Format.money(st.minRemaining) + " VND");
            amounts.add(st.minRemaining);
        }
        if (st != null && st.remaining > 0 && st.remaining < c.used) {
            labels.add("Dư nợ sao kê: " + Format.money(st.remaining) + " VND");
            amounts.add(st.remaining);
        }
        labels.add("Toàn bộ dư nợ: " + Format.money(c.used) + " VND");
        amounts.add(c.used);
        labels.add("Số tiền khác…");
        amounts.add(0L);
        new MaterialAlertDialogBuilder(this)
                .setTitle("Chọn số tiền thanh toán")
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    if (amounts.get(which) > 0) confirm(amounts.get(which));
                    else askOther(c.used);
                })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    /**
     * Tự nhập số tiền trả. Tối thiểu 10.000đ (trừ khi dư nợ còn ít hơn thế thì cho trả hết), tối đa bằng dư nợ.
     * Chặn chuỗi dài quá 12 chữ số để Long.parseLong không bị tràn.
     */
    private void askOther(long max) {
        View view = getLayoutInflater().inflate(R.layout.dialog_input, null);
        TextInputEditText edt = view.findViewById(R.id.edt);
        edt.setInputType(InputType.TYPE_CLASS_NUMBER);
        edt.setHint("Số tiền (VND)");
        MoneyInput.attach(edt, null);
        new MaterialAlertDialogBuilder(this)
                .setTitle("Thanh toán dư nợ thẻ")
                .setMessage("Dư nợ hiện tại " + Format.money(max) + " VND")
                .setView(view)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Tiếp tục", (d, w) -> {
                    String digits = Ui.digits(edt.getText());
                    long amount = digits.isEmpty() || digits.length() > 12 ? 0 : Long.parseLong(digits);
                    if (amount < 10000 && amount < max) {
                        Toast.makeText(this, "Số tiền thanh toán tối thiểu 10.000 VND", Toast.LENGTH_LONG).show();
                    } else if (amount > max) {
                        Toast.makeText(this, "Số tiền vượt quá dư nợ thẻ (" + Format.money(max) + " VND)", Toast.LENGTH_LONG).show();
                    } else {
                        confirm(amount);
                    }
                })
                .show();
    }

    /**
     * Kiểm tra số dư tài khoản thanh toán, hỏi PIN rồi gọi API trả nợ. Server trả về số dư mới và toàn bộ số liệu
     * thẻ sau khi trả, nên vẽ lại màn luôn mà không cần tải lần nữa.
     */
    private void confirm(long amount) {
        if (amount > AccountStore.balance()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Số dư không đủ")
                    .setMessage("Tài khoản thanh toán còn " + Format.money(AccountStore.balance()) + " VND, không đủ để trả "
                            + Format.money(amount) + " VND.")
                    .setPositiveButton("Đã hiểu", null)
                    .show();
            return;
        }
        PinSheet.show(this, "Trả " + Format.money(amount) + " VND dư nợ thẻ •" + credit.last4, new PinSheet.Listener() {
            @Override
            public void onSuccess(String pinToken) {
                MaterialButton btn = findViewById(R.id.btnRepay);
                btn.setEnabled(false);
                Api.call(CardCreditActivity.this, Api.get().repayCard(cardId, new Dto.AmountPinReq(amount, pinToken)), r -> {
                    AccountStore.setBalance(r.balance);
                    render(r.credit);
                    showSuccess(amount, r);
                }, e -> {
                    btn.setEnabled(true);
                    new MaterialAlertDialogBuilder(CardCreditActivity.this)
                            .setTitle("Thanh toán không thành công")
                            .setMessage(e.message)
                            .setPositiveButton("Đã hiểu", null)
                            .show();
                });
            }

            @Override
            public void onLocked(String message) {
                Toast.makeText(CardCreditActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Màn kết quả sau khi trả nợ thẻ. */
    private void showSuccess(long amount, Dto.RepayRes r) {
        ResultActivity.Spec s = new ResultActivity.Spec();
        s.title = "Thanh toán dư nợ thành công";
        s.amount = amount;
        s.desc = r.transaction.fullTime();
        s.row("Thẻ tín dụng", "•••• " + r.credit.last4)
                .row("Từ tài khoản", AccountStore.accountDisplay())
                .row("Dư nợ còn lại", Format.money(r.credit.used) + " VND")
                .row("Hạn mức còn được chi", Format.money(r.credit.available) + " VND")
                .row("Số dư tài khoản", Format.money(r.balance) + " VND")
                .row("Mã giao dịch", r.transaction.code);
        s.shareText = "Đã thanh toán " + Format.money(amount) + " VND dư nợ thẻ tín dụng. Mã giao dịch: " + r.transaction.code;
        s.secondaryText = "Về chi tiết thẻ";
        s.secondaryAction = ResultActivity.ACTION_BACK;
        ResultActivity.open(this, s);
    }
}
