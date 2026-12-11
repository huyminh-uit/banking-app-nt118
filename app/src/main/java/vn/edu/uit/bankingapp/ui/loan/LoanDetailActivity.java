package vn.edu.uit.bankingapp.ui.loan;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.Calendar;
import java.util.List;
import java.util.concurrent.TimeUnit;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.Loans;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.ui.NoticeDialog;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 82: khoản vay của tôi. Hiện dư nợ còn lại, tiến độ đã trả mấy kỳ, kỳ trả tiếp theo, lịch trả nợ, công tắc tự
 * động trích nợ và 2 nút Trả kỳ này / Tất toán.
 * Toàn bộ số liệu (lịch trả nợ chính thức, kỳ tiếp theo, lãi phạt quá hạn) do server tính và trả trong Dto.Loan.
 * Mỗi thao tác xong server trả lại khoản vay mới, màn chỉ việc vẽ lại.
 */
public class LoanDetailActivity extends AppCompatActivity {

    private static final String EXTRA_CODE = "code";

    /** code là mã hồ sơ vay. */
    public static void open(Context c, String code) {
        c.startActivity(new Intent(c, LoanDetailActivity.class).putExtra(EXTRA_CODE, code));
    }

    private String code;
    private Dto.Loan loan;
    private boolean showAll = false;
    /** Đang gán trạng thái công tắc từ dữ liệu server, bỏ qua sự kiện để không gọi API ngược lại. */
    private boolean binding = false;

    /**
     * Gắn công tắc tự động trích nợ và các nút. Gạt công tắc mà server báo lỗi thì show(loan) vẽ lại theo trạng
     * thái cũ, công tắc tự quay về.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_loan_detail);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Khoản vay của tôi");

        code = getIntent().getStringExtra(EXTRA_CODE);
        if (code == null) {
            finish();
            return;
        }
        MaterialSwitch sw = findViewById(R.id.swAuto);
        sw.setOnCheckedChangeListener((b, on) -> {
            if (binding || loan == null) return;
            sw.setEnabled(false);
            Loans.setAutoDebit(this, code, on, l -> {
                sw.setEnabled(true);
                toast(on ? "Đã bật tự động trích nợ" : "Đã tắt tự động trích nợ. Nhớ trả trước ngày " + Loans.PAY_DAY);
                show(l);
            }, e -> {
                sw.setEnabled(true);
                toast(e.message);
                show(loan);
            });
        });
        ((TextView) findViewById(R.id.tvAutoSub)).setText("Từ TK " + AccountStore.accountDisplay() + " vào ngày " + Loans.PAY_DAY);
        findViewById(R.id.btnPay).setOnClickListener(v -> payNext());
        findViewById(R.id.btnSettle).setOnClickListener(v -> settle());
        findViewById(R.id.tvToggleAll).setOnClickListener(v -> {
            showAll = !showAll;
            render();
        });
    }

    /** Tải lại khoản vay mỗi lần màn hiện lên. */
    @Override
    protected void onResume() {
        super.onResume();
        Loans.load(this, code, this::show);
    }

    /** Nhận khoản vay mới từ server và vẽ lại. */
    private void show(Dto.Loan l) {
        loan = l;
        render();
    }

    /**
     * Vẽ toàn bộ màn. Phần lịch trả nợ mặc định chỉ hiện mấy kỳ quanh kỳ sắp tới cho gọn (2 kỳ trước + kỳ tới + 2
     * kỳ sau), bấm "Xem đủ" mới hiện hết.
     * Kỳ tới đang quá hạn thì số phải trả = tiền kỳ đó + lãi phạt (lateFee, server tính theo số ngày chậm).
     */
    private void render() {
        if (loan == null) return;
        Dto.Loan a = loan;
        boolean closed = "closed".equals(a.status);
        Dto.LoanRow next = a.next;

        ((TextView) findViewById(R.id.tvProduct)).setText(a.productName);
        ((TextView) findViewById(R.id.tvCode)).setText(a.code);
        ((TextView) findViewById(R.id.tvBalanceLabel)).setText(closed ? "Đã tất toán" : "Dư nợ còn lại");
        ((TextView) findViewById(R.id.tvBalance)).setText(Format.money(a.remainingPrincipal));
        ((LinearProgressIndicator) findViewById(R.id.progress)).setProgressCompat(
                closed ? 100 : a.paidPeriods * 100 / Math.max(1, a.months), true);
        ((TextView) findViewById(R.id.tvPaid)).setText(closed ? "Đã tất toán khoản vay"
                : "Đã trả " + a.paidPeriods + "/" + a.months + " kỳ");
        ((TextView) findViewById(R.id.tvOriginal)).setText("Gốc ban đầu " + Format.money(a.amount));

        binding = true;
        MaterialSwitch sw = findViewById(R.id.swAuto);
        sw.setChecked(a.autoDebit);
        sw.setEnabled(!closed);
        binding = false;

        View cardNext = findViewById(R.id.cardNext);
        cardNext.setVisibility(next == null ? View.GONE : View.VISIBLE);
        if (next != null) {
            ((TextView) findViewById(R.id.tvNextLabel)).setText("Kỳ " + next.index + " · hạn " + Loans.dateText(next.dueDate));
            // Quá hạn thì cộng thêm lãi phạt (server tính theo số ngày chậm)
            ((TextView) findViewById(R.id.tvNextAmount)).setText(Format.money(next.total + a.lateFee) + " VND"
                    + (a.lateFee > 0 ? "\n(gồm lãi phạt " + Format.money(a.lateFee) + ")" : ""));
            TextView days = findViewById(R.id.tvDays);
            long left = daysUntil(Loans.date(next.dueDate));
            days.setText(left > 0 ? "Còn " + left + " ngày" : left == 0 ? "Hạn hôm nay" : "Quá hạn " + (-left) + " ngày");
            int fg = left >= 0 ? R.color.warning : R.color.danger;
            int bg = left >= 0 ? R.color.warning_soft : R.color.danger_soft;
            days.setTextColor(Ui.color(this, fg));
            days.setBackgroundTintList(Ui.tint(this, bg));
        }

        // Lịch trả nợ: mặc định 2 kỳ trước + kỳ tới + 2 kỳ sau
        LinearLayout table = findViewById(R.id.table);
        table.removeAllViews();
        Table.header(table, "Kỳ", "Ngày", "Trạng thái", "Số tiền");
        List<Dto.LoanRow> rows = a.schedule;
        if (rows == null || rows.isEmpty()) return;
        int current = closed ? rows.size() : a.paidPeriods;
        int from = showAll ? 0 : Math.max(0, current - 2);
        int to = showAll ? rows.size() - 1 : Math.min(rows.size() - 1, from + 4);
        for (int i = from; i <= to; i++) {
            Dto.LoanRow r = rows.get(i);
            String status;
            int color;
            if (r.paid) {
                status = "Đã trả";
                color = R.color.success;
            } else if (closed) {
                status = "Đã tất toán";
                color = R.color.success;
            } else if (i == a.paidPeriods) {
                status = a.overdue ? "Quá hạn" : "Sắp đến hạn";
                color = a.overdue ? R.color.danger : R.color.warning;
            } else {
                status = "Chưa đến hạn";
                color = R.color.text_secondary;
            }
            Table.row(table, new String[]{String.valueOf(r.index), Loans.dateText(r.dueDate), status,
                    Format.money(r.total)}, new int[]{0, 0, color, 0}, true);
        }
        ((TextView) findViewById(R.id.tvToggleAll)).setText(showAll ? "Thu gọn" : "Xem đủ " + rows.size() + " kỳ");
    }

    /**
     * Số ngày từ hôm nay tới hạn trả (âm = đã quá hạn). Đưa "hôm nay" về 0 giờ trước khi trừ để không bị lệch theo
     * giờ trong ngày.
     */
    private long daysUntil(Calendar due) {
        Calendar today = Calendar.getInstance();
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);
        return Math.round((due.getTimeInMillis() - today.getTimeInMillis()) / (double) TimeUnit.DAYS.toMillis(1));
    }

    /**
     * Trả kỳ tiếp theo từ tài khoản thanh toán. Kiểm tra số dư trước cho đỡ mất công nhập PIN, server vẫn kiểm tra
     * lại.
     */
    private void payNext() {
        if (loan == null || loan.next == null) return;
        Dto.LoanRow next = loan.next;
        long due = next.total + loan.lateFee;
        if (AccountStore.balance() < due) {
            toast("Số dư không đủ để trả kỳ này");
            return;
        }
        PinSheet.show(this, "Trả kỳ " + next.index + ": " + Format.money(due) + " VND", new PinSheet.Listener() {
            @Override
            public void onSuccess(String pinToken) {
                Loans.pay(LoanDetailActivity.this, code, false, pinToken, l -> {
                    toast("closed".equals(l.status) ? "Đã trả kỳ cuối, khoản vay đã tất toán" : "Đã trả kỳ " + next.index);
                    show(l);
                });
            }

            @Override
            public void onLocked(String message) {
                toast(message);
            }
        });
    }

    /** Tất toán trước hạn: trả hết dư nợ gốc + phí trả trước 1%. */
    private void settle() {
        if (loan == null || !"active".equals(loan.status)) return;
        Dto.Loan a = loan;
        long amount = a.settleAmount;
        long fee = amount - a.remainingPrincipal;
        new NoticeDialog(this, R.drawable.ic_wallet, R.color.primary, R.color.primary_soft, "Tất toán khoản vay?",
                "Số tiền cần trả: " + Format.money(amount) + " VND (dư nợ gốc " + Format.money(a.remainingPrincipal)
                        + " + phí trả nợ trước hạn 1% là " + Format.money(fee) + "). Tiền được trừ từ TK "
                        + AccountStore.accountDisplay() + ".")
                .negative("Huỷ", null)
                .positive("Tất toán", false, () -> {
                    if (AccountStore.balance() < amount) {
                        toast("Số dư không đủ để tất toán");
                        return;
                    }
                    PinSheet.show(this, "Tất toán " + Format.money(amount) + " VND", new PinSheet.Listener() {
                        @Override
                        public void onSuccess(String pinToken) {
                            Loans.pay(LoanDetailActivity.this, code, true, pinToken, l -> {
                                ResultActivity.Spec s = new ResultActivity.Spec();
                                s.title = "Tất toán thành công";
                                s.amount = amount;
                                s.desc = "Khoản vay " + a.code + " đã được tất toán.";
                                s.row("Mã khoản vay", a.code)
                                        .row("Dư nợ gốc", Format.money(a.remainingPrincipal) + " VND")
                                        .row("Phí trả trước hạn", Format.money(fee) + " VND")
                                        .row("Từ tài khoản", AccountStore.accountDisplay())
                                        .row("Thời gian", Format.dateTime(l.closedAt));
                                s.primaryText = "Về trang Vay";
                                s.primaryAction = ResultActivity.ACTION_OPEN;
                                s.openClass = LoansActivity.class.getName();
                                ResultActivity.open(LoanDetailActivity.this, s);
                                finish();
                            });
                        }

                        @Override
                        public void onLocked(String message) {
                            toast(message);
                        }
                    });
                })
                .show();
    }

    /** Toast ngắn. */
    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
