package vn.edu.uit.bankingapp.ui.account;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import java.util.ArrayList;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.Savings;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.ui.SubScreenActivity;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 18: tài khoản của tôi — thẻ, tổng tài sản, các tài khoản/sổ. */
public class AccountActivity extends AppCompatActivity {

    /**
     * 2 danh sách đi song song: ô hiện số tiền và số tiền tương ứng. Nhờ vậy bấm con mắt là ẩn / hiện được tất cả
     * số tiền trên màn trong 1 vòng lặp (xem render).
     */
    private final List<TextView> amountViews = new ArrayList<>();
    private final List<Long> amounts = new ArrayList<>();
    private boolean hidden;
    private ImageButton btnEye;

    /** Dựng khung và lấy cài đặt "ẩn số dư" làm trạng thái ban đầu của con mắt. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_account);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Tài khoản của tôi");

        // Chip vàng trên thẻ
        GradientDrawable chip = new GradientDrawable();
        chip.setColor(Color.parseColor("#F4C66B"));
        chip.setCornerRadius(Ui.dp(this, 6));
        findViewById(R.id.cardChip).setBackground(chip);


        findViewById(R.id.btnOpenSavings).setOnClickListener(v ->
                startActivity(new Intent(this, OpenSavingsActivity.class)));

        btnEye = findViewById(R.id.btnEye);
        btnEye.setOnClickListener(v -> {
            hidden = !hidden;
            render();
        });
        hidden = AppSettings.isHideBalance(this);
        buildAccounts();
    }

    /**
     * Tải số dư trước, xong mới tải danh sách sổ tiết kiệm, rồi dựng lại danh sách. Lỗi tải sổ thì vẫn dựng với dữ
     * liệu đang có.
     */
    @Override
    protected void onResume() {
        super.onResume();
        // Số dư và danh sách sổ tiết kiệm mới nhất
        AccountStore.refresh(this, () -> Api.call(this, Api.get().savings(), list -> {
            Savings.set(list);
            buildAccounts();
        }, e -> buildAccounts()));
    }

    /**
     * Dựng lại toàn bộ: thẻ minh hoạ, tổng tài sản (= số dư thanh toán + tổng tiền gửi các sổ), rồi từng dòng tài
     * khoản / sổ tiết kiệm.
     */
    private void buildAccounts() {
        amountViews.clear();
        amounts.clear();
        ((TextView) findViewById(R.id.tvHolder)).setText(AccountStore.ownerName());
        String no = AccountStore.accountNo();
        ((TextView) findViewById(R.id.tvCardNo)).setText("••••  ••••  ••••  "
                + (no.length() >= 4 ? no.substring(no.length() - 4) : no));

        // Tổng tài sản
        amountViews.add(findViewById(R.id.tvTotal));
        amounts.add(AccountStore.balance() + Savings.total(this));

        // Danh sách tài khoản
        LinearLayout list = findViewById(R.id.accounts);
        list.removeAllViews();
        addAccount(list, R.drawable.ic_card, R.color.primary, R.color.primary_soft,
                "Tài khoản thanh toán", AccountStore.accountDisplay() + " · Mặc định", AccountStore.balance(),
                v -> SubScreenActivity.open(this, SubScreenActivity.SCREEN_HISTORY));
        for (Savings.Book b : Savings.list(this)) {
            addAccount(list, R.drawable.ic_savings, R.color.teal, R.color.teal_soft,
                    b.name(), String.format(Ui.VI, "%s · %.1f%%/năm", b.code, b.rate), b.amount,
                    v -> SavingsDetailActivity.open(this, b.code));
        }
        render();
    }

    /**
     * 1 dòng tài khoản hoặc sổ. Ghi ô số tiền và số tiền vào 2 danh sách song song để render() xử lý ẩn / hiện.
     */
    private void addAccount(LinearLayout list, int icon, int color, int soft, String title, String sub,
                            long amount, View.OnClickListener click) {
        View row = getLayoutInflater().inflate(R.layout.item_account_row, list, false);
        row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, soft));
        ImageView iv = row.findViewById(R.id.ivIcon);
        iv.setImageResource(icon);
        ImageViewCompat.setImageTintList(iv, Ui.tint(this, color));
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        ((TextView) row.findViewById(R.id.tvSub)).setText(sub);
        amountViews.add(row.findViewById(R.id.tvAmount));
        amounts.add(amount);
        row.setOnClickListener(click);
        list.addView(row);
    }

    /** Hiện hoặc che tất cả số tiền. */
    private void render() {
        for (int i = 0; i < amountViews.size(); i++) {
            amountViews.get(i).setText(hidden ? "••••••" : Format.money(amounts.get(i)));
        }
        btnEye.setImageResource(hidden ? R.drawable.ic_eye_off : R.drawable.ic_eye);
    }

    /** Toast ngắn. */
    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
