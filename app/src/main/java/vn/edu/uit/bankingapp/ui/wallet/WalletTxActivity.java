package vn.edu.uit.bankingapp.ui.wallet;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.Wallets;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 89: chi tiết một giao dịch qua ví (nạp vào ví / rút về tài khoản). */
public class WalletTxActivity extends AppCompatActivity {

    private static final String EXTRA_TX = "tx";

    /** Truyền nguyên giao dịch qua Intent (Wallets.Tx là Serializable), màn này không gọi server. */
    public static Intent intent(Context c, Wallets.Tx tx) {
        return new Intent(c, WalletTxActivity.class).putExtra(EXTRA_TX, tx);
    }

    /**
     * Hiện các dòng chi tiết. Dòng ghi chú cuối giải thích vì sao giao dịch không cần OTP, và cho biết ngày hôm đó
     * đã dùng bao nhiêu trong hạn mức ví.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_wallet_tx);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Chi tiết giao dịch");

        Wallets.Tx t = (Wallets.Tx) getIntent().getSerializableExtra(EXTRA_TX);
        if (t == null) {
            finish();
            return;
        }
        Wallets.Wallet w = Wallets.get(t.walletKey);
        ((TextView) findViewById(R.id.tvTitle)).setText((t.in ? "Rút tiền từ " : "Nạp tiền vào ") + w.name);
        ((TextView) findViewById(R.id.tvAmount)).setText(Format.signedMoney(t.amount, t.in) + " VND");

        LinearLayout rows = findViewById(R.id.rows);
        Ui.addRow(getLayoutInflater(), rows, "Thời gian", t.time + " · " + t.day);
        Ui.addRow(getLayoutInflater(), rows, t.in ? "Tài khoản nhận tiền" : "Tài khoản trừ tiền", AccountStore.accountDisplay());
        Ui.addRow(getLayoutInflater(), rows, "Ví điện tử", w.name);
        Ui.addRow(getLayoutInflater(), rows, "Loại giao dịch", t.merchant);
        if (t.content != null && !t.content.isEmpty()) Ui.addRow(getLayoutInflater(), rows, "Nội dung", t.content);
        Ui.addRow(getLayoutInflater(), rows, "Hình thức", "Liên kết ví điện tử");
        Ui.addRow(getLayoutInflater(), rows, "Số dư sau giao dịch", Format.money(t.balanceAfter) + " VND");
        Ui.addRow(getLayoutInflater(), rows, "Mã giao dịch", t.code);

        long limit = Wallets.limit(this, t.walletKey);
        ((TextView) findViewById(R.id.tvNote)).setText(t.in
                ? "Tiền rút từ ví về được cộng ngay vào tài khoản, không tính vào hạn mức ví."
                : "Giao dịch trong hạn mức đã đăng ký nên ví được trừ tiền trực tiếp, không cần OTP. Ngày " + t.day
                + " đã dùng " + Format.money(Wallets.usedOn(t.walletKey, t.day)) + " / " + Format.money(limit) + " VND.");

        // Mở từ màn Ví đã liên kết nên chỉ cần quay lại
        findViewById(R.id.btnNext).setOnClickListener(v -> finish());
    }
}
