package vn.edu.uit.bankingapp.ui.loan;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Loans;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.ui.NoticeDialog;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 82: khoản vay của tôi – dư nợ, kỳ trả tiếp theo, lịch trả nợ. */
public class LoanDetailActivity extends AppCompatActivity {

    private final SimpleDateFormat date = new SimpleDateFormat("dd/MM/yyyy", Ui.VI);
    private boolean showAll = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_loan_detail);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Khoản vay của tôi");

        MaterialSwitch sw = findViewById(R.id.swAuto);
        sw.setChecked(Loans.active(this).autoDebit);
        sw.setOnCheckedChangeListener((b, on) -> {
            Loans.setAutoDebit(this, on);
            toast(on ? "Đã bật tự động trích nợ" : "Đã tắt tự động trích nợ. Nhớ trả trước ngày " + Loans.PAY_DAY);
        });
        ((TextView) findViewById(R.id.tvAutoSub)).setText("Từ TK " + AccountStore.accountDisplay() + " vào ngày " + Loans.PAY_DAY);
        findViewById(R.id.btnPay).setOnClickListener(v -> payNext());
        findViewById(R.id.btnSettle).setOnClickListener(v -> settle());
        findViewById(R.id.tvToggleAll).setOnClickListener(v -> {
            showAll = !showAll;
            render();
        });
        render();
    }

    private void render() {
        Loans.Active a = Loans.active(this);
        Loans.Row next = a.next();

        ((TextView) findViewById(R.id.tvProduct)).setText("Vay tiêu dùng");
        ((TextView) findViewById(R.id.tvCode)).setText(a.code);
        ((TextView) findViewById(R.id.tvBalanceLabel)).setText(a.closed ? "Đã tất toán" : "Dư nợ còn lại");
        ((TextView) findViewById(R.id.tvBalance)).setText(Format.money(a.remaining()));
        ((LinearProgressIndicator) findViewById(R.id.progress)).setProgressCompat(
                a.closed ? 100 : a.paid * 100 / a.months, true);
        ((TextView) findViewById(R.id.tvPaid)).setText(a.closed ? "Đã tất toán khoản vay"
                : "Đã trả " + a.paid + "/" + a.months + " kỳ");
        ((TextView) findViewById(R.id.tvOriginal)).setText("Gốc ban đầu " + Format.money(a.amount));

        View cardNext = findViewById(R.id.cardNext);
        cardNext.setVisibility(next == null ? View.GONE : View.VISIBLE);
        if (next != null) {
            ((TextView) findViewById(R.id.tvNextLabel)).setText("Kỳ " + next.index + " · hạn " + date.format(next.date.getTime()));
            ((TextView) findViewById(R.id.tvNextAmount)).setText(Format.money(next.total) + " VND");
            TextView days = findViewById(R.id.tvDays);
            long left = daysUntil(next.date);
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
        List<Loans.Row> rows = a.rows();
        int current = a.closed ? rows.size() : a.paid;
        int from = showAll ? 0 : Math.max(0, current - 2);
        int to = showAll ? rows.size() - 1 : Math.min(rows.size() - 1, from + 4);
        for (int i = from; i <= to; i++) {
            Loans.Row r = rows.get(i);
            String status;
            int color;
            if (a.closed || i < a.paid) {
                status = "Đã trả";
                color = R.color.success;
            } else if (i == a.paid) {
                status = "Sắp đến hạn";
                color = R.color.warning;
            } else {
                status = "Chưa đến hạn";
                color = R.color.text_secondary;
            }
            Table.row(table, new String[]{String.valueOf(r.index), date.format(r.date.getTime()), status,
                    Format.money(r.total)}, new int[]{0, 0, color, 0}, true);
        }
        ((TextView) findViewById(R.id.tvToggleAll)).setText(showAll ? "Thu gọn" : "Xem đủ " + rows.size() + " kỳ");
    }

    private long daysUntil(Calendar due) {
        Calendar today = Calendar.getInstance();
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);
        Calendar d = (Calendar) due.clone();
        d.set(Calendar.HOUR_OF_DAY, 0);
        return Math.round((d.getTimeInMillis() - today.getTimeInMillis()) / (double) TimeUnit.DAYS.toMillis(1));
    }

    private void payNext() {
        Loans.Row next = Loans.active(this).next();
        if (next == null) return;
        PinSheet.show(this, "Trả kỳ " + next.index + ": " + Format.money(next.total) + " VND", new PinSheet.Listener() {
            @Override
            public void onSuccess(String pinToken) {
                Loans.payNext(LoanDetailActivity.this);
                toast("Đã trả kỳ " + next.index);
                render();
            }

            @Override
            public void onLocked(String message) {
                toast("Nhập sai PIN quá 3 lần, thử lại sau");
            }
        });
    }

    /** Tất toán: trả hết dư nợ gốc + lãi của kỳ đang tính. */
    private void settle() {
        Loans.Active a = Loans.active(this);
        Loans.Row next = a.next();
        if (next == null) return;
        long amount = a.remaining() + next.interest;
        new NoticeDialog(this, R.drawable.ic_wallet, R.color.primary, R.color.primary_soft, "Tất toán khoản vay?",
                "Số tiền cần trả: " + Format.money(amount) + " VND (dư nợ gốc " + Format.money(a.remaining())
                        + " + lãi kỳ này " + Format.money(next.interest) + "). Tiền được trừ từ TK "
                        + AccountStore.accountDisplay() + ".")
                .negative("Huỷ", null)
                .positive("Tất toán", false, () -> PinSheet.show(this, "Tất toán " + Format.money(amount) + " VND",
                        new PinSheet.Listener() {
                            @Override
                            public void onSuccess(String pinToken) {
                                Loans.close(LoanDetailActivity.this);
                                ResultActivity.Spec s = new ResultActivity.Spec();
                                s.title = "Tất toán thành công";
                                s.amount = amount;
                                s.desc = "Khoản vay " + a.code + " đã được tất toán.";
                                s.row("Mã khoản vay", a.code)
                                        .row("Từ tài khoản", AccountStore.accountDisplay())
                                        .row("Thời gian", new SimpleDateFormat("HH:mm · dd/MM/yyyy", Ui.VI).format(new Date()));
                                s.primaryText = "Về trang Vay";
                                s.primaryAction = ResultActivity.ACTION_OPEN;
                                s.openClass = LoansActivity.class.getName();
                                ResultActivity.open(LoanDetailActivity.this, s);
                                finish();
                            }

                            @Override
                            public void onLocked(String message) {
                                toast("Nhập sai PIN quá 3 lần, thử lại sau");
                            }
                        }))
                .show();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
