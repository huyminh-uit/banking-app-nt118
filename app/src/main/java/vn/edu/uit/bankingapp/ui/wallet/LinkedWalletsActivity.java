package vn.edu.uit.bankingapp.ui.wallet;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.Wallets;
import vn.edu.uit.bankingapp.ui.NoticeDialog;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.MoneyInput;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 88: quản lý các ví đã liên kết; màn 90 là hộp thoại huỷ liên kết.
 * Mỗi ví 1 thẻ: trạng thái, đã dùng bao nhiêu trong hạn mức hôm nay, công tắc cho phép trừ tiền, và 4 nút nạp vào
 * ví / rút về / đổi hạn mức / huỷ liên kết. Bên dưới là lịch sử nạp rút qua ví.
 * Ví ở đây là mô phỏng: "nạp vào ví" là trừ tiền tài khoản và ghi 1 giao dịch loại ví trên server của mình, không
 * gọi sang MoMo / ZaloPay thật.
 */
public class LinkedWalletsActivity extends AppCompatActivity {

    /** Chỉ dựng khung, dữ liệu tải ở onResume. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_linked_wallets);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Liên kết ví điện tử");
    }

    /** Tải lại ví + giao dịch qua ví mỗi lần màn hiện lên. */
    @Override
    protected void onResume() {
        super.onResume();
        Wallets.refresh(this, this::render);
    }

    /** Vẽ lại các thẻ ví và lịch sử. Huỷ liên kết hết thì đóng màn để quay về danh sách ví. */
    private void render() {
        List<Wallets.Wallet> linked = Wallets.linked(this);
        if (linked.isEmpty()) {
            finish();   // không còn ví nào thì quay về danh sách ví
            return;
        }

        LinearLayout box = findViewById(R.id.linked);
        box.removeAllViews();
        for (Wallets.Wallet w : linked) box.addView(walletCard(box, w));

        LinearLayout txs = findViewById(R.id.txs);
        txs.removeAllViews();
        List<Wallets.Tx> list = Wallets.transactions(this);
        for (Wallets.Tx t : list) {
            View row = getLayoutInflater().inflate(R.layout.item_account_row, txs, false);
            int fg = t.in ? R.color.success : R.color.danger;
            row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, t.in ? R.color.success_soft : R.color.danger_soft));
            ImageView iv = row.findViewById(R.id.ivIcon);
            iv.setImageResource(t.in ? R.drawable.ic_arrow_in : R.drawable.ic_arrow_out);
            ImageViewCompat.setImageTintList(iv, Ui.tint(this, fg));
            ((TextView) row.findViewById(R.id.tvTitle)).setText(Wallets.get(t.walletKey).name + " · " + t.shortMerchant);
            ((TextView) row.findViewById(R.id.tvSub)).setText(t.time + " · " + t.day);
            TextView amount = row.findViewById(R.id.tvAmount);
            amount.setText(Format.signedMoney(t.amount, t.in));
            amount.setTextColor(Ui.color(this, fg));
            row.setOnClickListener(v -> startActivity(WalletTxActivity.intent(this, t)));
            txs.addView(row);
        }
        if (list.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText("Chưa có giao dịch nào qua ví.");
            tv.setTextColor(Ui.color(this, R.color.text_secondary));
            tv.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
            txs.addView(tv);
        }
    }

    /**
     * 1 thẻ ví. Thanh tiến độ dùng thang 1000 (không phải 100) cho mịn; đã dùng 1 chút thì vẫn cho hiện tối thiểu
     * 1 đoạn ngắn để người dùng thấy là có dùng.
     */
    private View walletCard(LinearLayout parent, Wallets.Wallet w) {
        View card = getLayoutInflater().inflate(R.layout.item_linked_wallet, parent, false);
        WalletsActivity.tile(card.findViewById(R.id.tvTile), w);
        ((TextView) card.findViewById(R.id.tvName)).setText(w.name);
        ((TextView) card.findViewById(R.id.tvSince)).setText("Từ " + Wallets.since(this, w.key) + " · TK "
                + AccountStore.accountDisplay());

        boolean enabled = Wallets.isEnabled(this, w.key);
        TextView status = card.findViewById(R.id.tvStatus);
        status.setText(enabled ? "Hoạt động" : "Tạm khoá");
        status.setTextColor(Ui.color(this, enabled ? R.color.success : R.color.warning));
        status.setBackgroundTintList(Ui.tint(this, enabled ? R.color.success_soft : R.color.warning_soft));

        long limit = Wallets.limit(this, w.key);
        long used = Wallets.usedToday(w.key);
        ((TextView) card.findViewById(R.id.tvUsed)).setText(Format.money(used) + " / " + Format.money(limit) + " VND");
        int p = (int) Math.min(1000, used * 1000 / Math.max(1, limit));
        ((LinearProgressIndicator) card.findViewById(R.id.progress)).setProgressCompat(used > 0 ? Math.max(p, 12) : 0, false);

        MaterialSwitch sw = card.findViewById(R.id.swEnabled);
        sw.setChecked(enabled);
        sw.setOnCheckedChangeListener((b, on) -> {
            sw.setEnabled(false);
            Wallets.setEnabled(this, w.key, on, ok -> {
                if (ok) Toast.makeText(this, on ? "Đã cho phép " + w.name + " thanh toán"
                        : "Đã tạm khoá " + w.name + " trừ tiền", Toast.LENGTH_SHORT).show();
                render();
            });
        });
        card.findViewById(R.id.btnTopup).setOnClickListener(v -> askAmount(w, true));
        card.findViewById(R.id.btnWithdraw).setOnClickListener(v -> askAmount(w, false));
        card.findViewById(R.id.btnLimit).setOnClickListener(v -> changeLimit(w));
        card.findViewById(R.id.btnUnlink).setOnClickListener(v -> confirmUnlink(w));
        return card;
    }

    /**
     * Đổi hạn mức ngày: chọn 1 trong các mức cố định, khác mức cũ thì phải nhập PIN mới lưu. pinToken nhận được sau
     * khi nhập đúng PIN được gửi kèm lên server, server kiểm tra lại token đó chứ không tin là app đã hỏi PIN.
     * Biến chosen là mảng 1 phần tử vì lambda trong Java chỉ dùng được biến không đổi, muốn ghi lại lựa chọn thì
     * phải bọc trong mảng.
     */
    private void changeLimit(Wallets.Wallet w) {
        String[] labels = new String[Wallets.LIMITS.length];
        int checked = 0;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = Format.money(Wallets.LIMITS[i]) + " VND/ngày";
            if (Wallets.LIMITS[i] == Wallets.limit(this, w.key)) checked = i;
        }
        final int[] chosen = {checked};
        new MaterialAlertDialogBuilder(this)
                .setTitle("Hạn mức " + w.name)
                .setSingleChoiceItems(labels, checked, (d, which) -> chosen[0] = which)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Lưu", (d, which) -> {
                    long value = Wallets.LIMITS[chosen[0]];
                    if (value == Wallets.limit(this, w.key)) return;
                    PinSheet.show(this, "Đổi hạn mức " + w.name + " thành " + Format.money(value) + " VND/ngày",
                            new PinSheet.Listener() {
                                @Override
                                public void onSuccess(String pinToken) {
                                    Wallets.setLimit(LinkedWalletsActivity.this, w.key, value, pinToken, ok -> {
                                        if (ok) Toast.makeText(LinkedWalletsActivity.this, "Đã đổi hạn mức",
                                                Toast.LENGTH_SHORT).show();
                                        render();
                                    });
                                }

                                @Override
                                public void onLocked(String message) {
                                    Toast.makeText(LinkedWalletsActivity.this, "Nhập sai PIN quá 3 lần, thử lại sau",
                                            Toast.LENGTH_LONG).show();
                                }
                            });
                })
                .show();
    }

    /** Nạp tiền từ tài khoản vào ví (topup) hoặc rút tiền từ ví về tài khoản. */
    private void askAmount(Wallets.Wallet w, boolean topup) {
        if (topup && !Wallets.isEnabled(this, w.key)) {
            Toast.makeText(this, w.name + " đang tạm khoá, hãy bật \"Cho phép thanh toán\" trước", Toast.LENGTH_LONG).show();
            return;
        }
        EditText edt = new EditText(this);
        edt.setInputType(InputType.TYPE_CLASS_NUMBER);
        edt.setHint("Số tiền (VND)");
        MoneyInput.attach(edt, null);
        FrameLayout box = new FrameLayout(this);
        int pad = Ui.dp(this, 20);
        box.setPadding(pad, Ui.dp(this, 8), pad, 0);
        box.addView(edt);
        long left = Math.max(0, Wallets.limit(this, w.key) - Wallets.usedToday(w.key));
        new MaterialAlertDialogBuilder(this)
                .setTitle(topup ? "Nạp tiền vào " + w.name : "Rút tiền từ " + w.name)
                .setMessage(topup ? "Số dư tài khoản: " + Format.money(AccountStore.balance()) + " VND\nHạn mức còn lại hôm nay: "
                        + Format.money(left) + " VND" : "Tiền sẽ về tài khoản " + AccountStore.accountDisplay())
                .setView(box)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Tiếp tục", (d, which) -> {
                    long amount = MoneyInput.value(edt);
                    if (amount < 10_000) {
                        Toast.makeText(this, "Số tiền tối thiểu 10.000 VND", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (topup && amount > left) {
                        Toast.makeText(this, "Vượt hạn mức còn lại hôm nay của ví", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (topup && amount > AccountStore.balance()) {
                        Toast.makeText(this, "Số dư không đủ", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    PinSheet.show(this, (topup ? "Nạp " : "Rút ") + Format.money(amount) + " VND " + (topup ? "vào " : "từ ") + w.name,
                            new PinSheet.Listener() {
                                @Override
                                public void onSuccess(String pinToken) {
                                    move(w, topup, amount, pinToken);
                                }

                                @Override
                                public void onLocked(String message) {
                                    Toast.makeText(LinkedWalletsActivity.this, message, Toast.LENGTH_LONG).show();
                                }
                            });
                })
                .show();
    }

    /** Thực hiện nạp / rút sau khi đã có PIN, xong thì mở màn kết quả với hình cặp ô "ví ⟷ Banking App". */
    private void move(Wallets.Wallet w, boolean topup, long amount, String pinToken) {
        Wallets.move(this, w.key, topup, amount, pinToken, res -> {
            ResultActivity.Spec s = new ResultActivity.Spec();
            s.title = topup ? "Nạp tiền vào ví thành công" : "Rút tiền về tài khoản thành công";
            s.desc = Format.signedMoney(amount, !topup) + " VND";
            s.pairLetters = w.letters;
            s.pairColor = w.color;
            s.row("Ví điện tử", w.name)
                    .row("Tài khoản", AccountStore.accountDisplay())
                    .row("Số dư sau giao dịch", Format.money(res.balance) + " VND")
                    .row("Thời gian", res.transaction.fullTime())
                    .row("Mã giao dịch", res.transaction.code);
            s.secondaryText = "";
            s.primaryText = "Xong";
            s.primaryAction = ResultActivity.ACTION_BACK;
            ResultActivity.open(this, s);
        }, e -> Toast.makeText(this, e.message, Toast.LENGTH_LONG).show());
    }

    /** Màn 90: xác nhận huỷ liên kết. */
    private void confirmUnlink(Wallets.Wallet w) {
        new NoticeDialog(this, R.drawable.ic_wallet, R.color.danger, R.color.danger_soft, "Huỷ liên kết " + w.name + "?",
                "Ví sẽ không thể trừ tiền từ tài khoản của bạn nữa. Bạn có thể liên kết lại bất cứ lúc nào.")
                .negative("Giữ lại", null)
                .positive("Huỷ liên kết", true, () -> {
                    Wallets.unlink(this, w.key, ok -> {
                        if (ok) Toast.makeText(this, "Đã huỷ liên kết " + w.name, Toast.LENGTH_SHORT).show();
                        render();
                    });
                })
                .show();
    }
}
