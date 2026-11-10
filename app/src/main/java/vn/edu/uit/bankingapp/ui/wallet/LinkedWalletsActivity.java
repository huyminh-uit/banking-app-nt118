package vn.edu.uit.bankingapp.ui.wallet;

import android.os.Bundle;
import android.view.View;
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
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 88: ví đã liên kết; màn 90: hộp thoại huỷ liên kết. */
public class LinkedWalletsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_linked_wallets);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Liên kết ví điện tử");
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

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
            row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, R.color.danger_soft));
            ImageView iv = row.findViewById(R.id.ivIcon);
            iv.setImageResource(R.drawable.ic_arrow_out);
            ImageViewCompat.setImageTintList(iv, Ui.tint(this, R.color.danger));
            ((TextView) row.findViewById(R.id.tvTitle)).setText(Wallets.get(t.walletKey).name + " · " + t.shortMerchant);
            ((TextView) row.findViewById(R.id.tvSub)).setText(t.time + " · " + t.day);
            TextView amount = row.findViewById(R.id.tvAmount);
            amount.setText(Format.signedMoney(t.amount, false));
            amount.setTextColor(Ui.color(this, R.color.danger));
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
            Wallets.setEnabled(this, w.key, on);
            Toast.makeText(this, on ? "Đã cho phép " + w.name + " thanh toán"
                    : "Đã tạm khoá " + w.name + " trừ tiền", Toast.LENGTH_SHORT).show();
            render();
        });
        card.findViewById(R.id.btnLimit).setOnClickListener(v -> changeLimit(w));
        card.findViewById(R.id.btnUnlink).setOnClickListener(v -> confirmUnlink(w));
        return card;
    }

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
                                    Wallets.setLimit(LinkedWalletsActivity.this, w.key, value);
                                    Toast.makeText(LinkedWalletsActivity.this, "Đã đổi hạn mức", Toast.LENGTH_SHORT).show();
                                    render();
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

    /** Màn 90: xác nhận huỷ liên kết. */
    private void confirmUnlink(Wallets.Wallet w) {
        new NoticeDialog(this, R.drawable.ic_wallet, R.color.danger, R.color.danger_soft, "Huỷ liên kết " + w.name + "?",
                "Ví sẽ không thể trừ tiền từ tài khoản của bạn nữa. Bạn có thể liên kết lại bất cứ lúc nào.")
                .negative("Giữ lại", null)
                .positive("Huỷ liên kết", true, () -> {
                    Wallets.unlink(this, w.key);
                    Toast.makeText(this, "Đã huỷ liên kết " + w.name, Toast.LENGTH_SHORT).show();
                    render();
                })
                .show();
    }
}
