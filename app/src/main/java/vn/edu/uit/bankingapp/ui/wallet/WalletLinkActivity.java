package vn.edu.uit.bankingapp.ui.wallet;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import java.text.SimpleDateFormat;
import java.util.Date;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.Profile;
import vn.edu.uit.bankingapp.data.Wallets;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.ui.auth.OtpActivity;
import vn.edu.uit.bankingapp.utils.Chips;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Lists;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 85 → 86 → 87: xác nhận quyền của ví, chọn hạn mức, OTP, liên kết thành công. */
public class WalletLinkActivity extends AppCompatActivity {

    private static final String EXTRA_KEY = "wallet";

    /** key là ví muốn liên kết (momo, zalopay...). */
    public static Intent intent(Context c, String key) {
        return new Intent(c, WalletLinkActivity.class).putExtra(EXTRA_KEY, key);
    }

    private Wallets.Wallet wallet;
    private long limit = Wallets.LIMITS[1];

    private final ActivityResultLauncher<Intent> otp = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) link(OtpActivity.token(r.getData()));
            });

    /**
     * Màn 85: nêu rõ ví được làm gì và không được làm gì với tài khoản, cho chọn hạn mức ngày. Bấm Đồng ý thì sang
     * OTP (màn 86) với lời nhắn riêng; "%s" trong lời nhắn là chỗ màn OTP chèn email đã che.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_wallet_link);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Liên kết ví điện tử");

        String key = getIntent().getStringExtra(EXTRA_KEY);
        wallet = Wallets.get(key == null ? "momo" : key);
        WalletsActivity.tile(findViewById(R.id.tvWalletTile), wallet);
        ((TextView) findViewById(R.id.tvRequest)).setText(wallet.name + " yêu cầu liên kết với tài khoản của bạn");

        LinearLayout rows = findViewById(R.id.rows);
        Ui.addRow(getLayoutInflater(), rows, "Tài khoản liên kết", AccountStore.accountDisplay());
        Ui.addRow(getLayoutInflater(), rows, "Chủ tài khoản", AccountStore.ownerName());
        Ui.addRow(getLayoutInflater(), rows, "SĐT đăng ký ví", Profile.phone(this).replace(' ', ' '));

        String[] labels = new String[Wallets.LIMITS.length];
        for (int i = 0; i < labels.length; i++) labels[i] = (Wallets.LIMITS[i] / 1_000_000) + " triệu";
        Chips.single(findViewById(R.id.chipLimit), labels, 1, i -> limit = Wallets.LIMITS[i]);

        // Ví được làm gì / không được làm gì
        LinearLayout perms = findViewById(R.id.permissions);
        ((TextView) findViewById(R.id.tvPermTitle)).setText(wallet.name + " sẽ được");
        Lists.check(perms, "Trừ tiền tài khoản khi bạn bấm thanh toán trên ví");
        Lists.check(perms, "Nạp tiền từ tài khoản vào ví");
        Lists.cross(perms, "Không được xem số dư hay lịch sử giao dịch");
        Lists.cross(perms, "Không nhận mật khẩu, mã PIN ngân hàng");

        findViewById(R.id.btnReject).setOnClickListener(v -> finish());
        findViewById(R.id.btnAgree).setOnClickListener(v -> otp.launch(OtpActivity.intentCustom(this,
                "Xác thực liên kết",
                "Mã 6 số đã gửi đến %s để xác nhận liên kết tài khoản với " + wallet.name + ".")));
    }

    /** OTP đúng thì gọi server liên kết ví với hạn mức đã chọn. Lỗi thì bật lại nút để thử lại. */
    private void link(String verifyToken) {
        findViewById(R.id.btnAgree).setEnabled(false);
        Wallets.link(this, wallet.key, limit, verifyToken, ok -> {
            if (ok) done();
            else findViewById(R.id.btnAgree).setEnabled(true);
        });
    }

    /** Màn 87: liên kết thành công. */
    private void done() {

        ResultActivity.Spec s = new ResultActivity.Spec();
        s.title = "Liên kết thành công";
        s.desc = "Tài khoản " + AccountStore.accountDisplay() + " đã liên kết với " + wallet.name
                + ". Từ giờ bạn có thể chọn Banking App làm nguồn tiền khi thanh toán trên ví.";
        s.pairLetters = wallet.letters;
        s.pairColor = wallet.color;
        s.row("Ví điện tử", wallet.name)
                .row("Tài khoản", AccountStore.accountDisplay())
                .row("Hạn mức", Format.money(limit) + " VND/ngày")
                .row("Thời gian", new SimpleDateFormat("HH:mm · dd/MM/yyyy", Ui.VI).format(new Date()));
        s.secondaryText = "Xem ví đã liên kết";
        s.secondaryTonal = true;
        s.secondaryAction = ResultActivity.ACTION_OPEN;
        s.openClass = LinkedWalletsActivity.class.getName();
        s.primaryText = "Về trang chủ";
        s.primaryAction = ResultActivity.ACTION_HOME;
        ResultActivity.open(this, s);
        finish();
    }
}
