package vn.edu.uit.bankingapp.ui.account;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.text.SimpleDateFormat;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.Savings;
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 38: chi tiết một sổ tiết kiệm, có tất toán trước hạn. */
public class SavingsDetailActivity extends AppCompatActivity {

    private static final String EXTRA_CODE = "code";

    /** code là mã sổ. Sổ phải có sẵn trong danh sách Savings đang nhớ. */
    public static void open(Context c, String code) {
        c.startActivity(new Intent(c, SavingsDetailActivity.class).putExtra(EXTRA_CODE, code));
    }

    private Savings.Book book;

    /**
     * Hiện thông tin sổ lấy từ Savings.find: tiến độ gửi, ngày mở / đáo hạn, lãi, hình thức nhận lãi, cách xử lý
     * khi đến hạn.
     * Dòng cảnh báo cuối màn nêu rõ nếu tất toán hôm nay thì nhận bao nhiêu (earlyPayout, con số do server tính
     * sẵn: gốc + lãi không kỳ hạn − lãi hằng tháng đã nhận).
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_savings_detail);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Chi tiết sổ tiết kiệm");

        book = Savings.find(this, getIntent().getStringExtra(EXTRA_CODE));
        if (book == null) {
            finish();
            return;
        }

        SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy", Ui.VI);
        int passed = book.daysPassed();
        int left = Math.max(0, book.daysTotal() - passed);

        ((TextView) findViewById(R.id.tvName)).setText(book.name());
        ((TextView) findViewById(R.id.tvCode)).setText(book.code);
        ((TextView) findViewById(R.id.tvAmount)).setText(Format.money(book.amount));
        ((TextView) findViewById(R.id.tvPassed)).setText("Đã gửi " + passed + " ngày");
        ((TextView) findViewById(R.id.tvLeft)).setText("Còn " + left + " ngày");
        ((LinearProgressIndicator) findViewById(R.id.progress))
                .setProgress(Math.min(100, passed * 100 / book.daysTotal()));

        LinearLayout rows = findViewById(R.id.rows);
        Ui.addRow(getLayoutInflater(), rows, "Ngày mở sổ", df.format(book.openedAt));
        Ui.addRow(getLayoutInflater(), rows, "Ngày đáo hạn", df.format(book.maturityAt()));
        Ui.addRow(getLayoutInflater(), rows, "Lãi suất", String.format(Ui.VI, "%.1f%%/năm", book.rate));
        Ui.addRow(getLayoutInflater(), rows, "Lãi dự kiến cuối kỳ", "+" + Format.money(book.interest()) + " VND")
                .setTextColor(Ui.color(this, R.color.success));
        Ui.addRow(getLayoutInflater(), rows, "Hình thức nhận lãi", book.monthly ? "Hằng tháng" : "Cuối kỳ");
        if (book.monthly) {
            Ui.addRow(getLayoutInflater(), rows, "Lãi đã nhận", Format.money(book.interestPaid) + " VND (" + book.monthsPaid + "/" + book.months + " tháng)");
        }
        Ui.addRow(getLayoutInflater(), rows, "Khi đến hạn", book.renew ? (book.monthly ? "Tái tục gốc" : "Tái tục gốc + lãi") : "Chuyển về tài khoản");
        if (book.renewals > 0) Ui.addRow(getLayoutInflater(), rows, "Đã tái tục", book.renewals + " lần");

        ((TextView) findViewById(R.id.tvEarly)).setText("Tất toán trước hạn chỉ được hưởng lãi không kỳ hạn 0,1%/năm"
                + (book.interestPaid > 0 ? ", phần lãi hằng tháng đã nhận sẽ bị trừ lại" : "")
                + ". Nếu tất toán hôm nay, bạn nhận " + Format.money(book.earlyPayout()) + " VND.");

        findViewById(R.id.btnClose).setOnClickListener(v -> confirmClose());
    }

    /**
     * Tất toán trước hạn: cảnh báo mất lãi, đồng ý thì nhập PIN rồi gọi server. Tiền về tài khoản thanh toán, cập
     * nhật số dư rồi đóng màn.
     */
    private void confirmClose() {
        long payout = book.earlyPayout();
        new MaterialAlertDialogBuilder(this)
                .setTitle("Tất toán sổ " + book.code + "?")
                .setMessage("Bạn sẽ mất lãi kỳ hạn " + Format.money(book.interest()) + " VND và nhận "
                        + Format.money(payout) + " VND về tài khoản thanh toán.")
                .setNegativeButton("Giữ sổ", null)
                .setPositiveButton("Tất toán", (d, w) ->
                        PinSheet.show(this, "Xác nhận tất toán sổ " + book.code, new PinSheet.Listener() {
                            @Override
                            public void onSuccess(String pinToken) {
                                Api.call(SavingsDetailActivity.this,
                                        Api.get().closeSavings(book.code, new Dto.PinTokenReq(pinToken)), r -> {
                                    AccountStore.setBalance(r.balance);
                                    Toast.makeText(SavingsDetailActivity.this, "Đã tất toán. "
                                            + Format.money(r.transaction.amount) + " VND đã về tài khoản",
                                            Toast.LENGTH_LONG).show();
                                    finish();
                                }, Api.toast(SavingsDetailActivity.this));
                            }

                            @Override
                            public void onLocked(String message) {
                                Toast.makeText(SavingsDetailActivity.this, message, Toast.LENGTH_LONG).show();
                            }
                        }))
                .show();
    }
}
