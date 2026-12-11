package vn.edu.uit.bankingapp.ui.wallet;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.Wallets;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 84: danh sách ví hỗ trợ liên kết. */
public class WalletsActivity extends AppCompatActivity {

    /** Dựng khung và câu giới thiệu. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_wallets);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Liên kết ví điện tử");
        ((TextView) findViewById(R.id.tvIntro)).setText("Liên kết một lần. Khi bạn thanh toán trên ví, tiền được trừ "
                + "thẳng từ tài khoản " + AccountStore.accountDisplay() + " trong hạn mức bạn đặt.");
    }

    /** Tải lại trạng thái liên kết (vừa liên kết / huỷ ở màn khác). */
    @Override
    protected void onResume() {
        super.onResume();
        Wallets.refresh(this, this::render);
    }

    /**
     * Liệt kê 6 ví hỗ trợ. Ví đã liên kết hiện hạn mức và nút Quản lý, ví chưa liên kết hiện nút Liên kết.
     */
    private void render() {
        LinearLayout list = findViewById(R.id.wallets);
        list.removeAllViews();
        for (Wallets.Wallet w : Wallets.ALL) {
            View row = getLayoutInflater().inflate(R.layout.item_wallet, list, false);
            tile(row.findViewById(R.id.tvTile), w);
            ((TextView) row.findViewById(R.id.tvName)).setText(w.name);
            TextView status = row.findViewById(R.id.tvStatus);
            MaterialButton btn = row.findViewById(R.id.btnAction);
            if (Wallets.isLinked(this, w.key)) {
                status.setText("Đã liên kết · " + Format.money(Wallets.limit(this, w.key) / 1_000_000) + " triệu/ngày");
                status.setTextColor(Ui.color(this, R.color.success));
                btn.setText("Quản lý");
                btn.setOnClickListener(v -> startActivity(new Intent(this, LinkedWalletsActivity.class)));
            } else {
                status.setText("Chưa liên kết");
                status.setTextColor(Ui.color(this, R.color.text_muted));
                btn.setText("Liên kết");
                btn.setOnClickListener(v -> startActivity(WalletLinkActivity.intent(this, w.key)));
            }
            list.addView(row);
        }
    }

    /** Ô vuông màu có chữ cái đầu của ví (không dùng logo thật). */
    static void tile(TextView tv, Wallets.Wallet w) {
        tv.setText(w.letters);
        tv.setBackgroundTintList(ColorStateList.valueOf(w.color));
    }
}
