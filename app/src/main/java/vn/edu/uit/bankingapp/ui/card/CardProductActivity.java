package vn.edu.uit.bankingapp.ui.card;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Cards;
import vn.edu.uit.bankingapp.utils.Lists;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 60, 61, 62: giới thiệu một loại thẻ (quyền lợi, biểu phí, điều kiện). */
public class CardProductActivity extends AppCompatActivity {

    public static final String EXTRA_KEY = "card";

    /** Mở màn giới thiệu của loại thẻ key. */
    public static void open(Context c, String key) {
        c.startActivity(new Intent(c, CardProductActivity.class).putExtra(EXTRA_KEY, key));
    }

    private Cards.Type type;

    // Mở thẻ / gửi hồ sơ xong thì đóng luôn màn giới thiệu
    private final ActivityResultLauncher<Intent> flow = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) finish();
            });

    /**
     * Đổ nội dung từ Cards.Type ra màn: hình thẻ, 2 nhãn nổi bật, quyền lợi, biểu phí, điều kiện (chỉ thẻ tín dụng
     * có).
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_card_product);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));

        String key = getIntent().getStringExtra(EXTRA_KEY);
        type = Cards.get(key == null ? Cards.NAPAS : key);
        Ui.topBar(this, type.screenTitle);
        ((CardFaceView) findViewById(R.id.cardFace)).setType(type);

        // 2 nhãn dưới hình thẻ
        LinearLayout badges = findViewById(R.id.badges);
        int[][] colors = type.key.equals(Cards.PLATINUM)
                ? new int[][]{{R.color.warning, R.color.warning_soft}, {R.color.ai, R.color.ai_soft}}
                : type.key.equals(Cards.VISA)
                ? new int[][]{{R.color.success, R.color.success_soft}, {R.color.info, R.color.info_soft}}
                : new int[][]{{R.color.success, R.color.success_soft}, {R.color.primary, R.color.primary_soft}};
        for (int i = 0; i < type.badges.length; i++) {
            TextView b = new TextView(this);
            b.setText(type.badges[i]);
            b.setTextSize(12);
            b.setTextColor(Ui.color(this, colors[i][0]));
            b.setBackgroundResource(R.drawable.bg_pill_white);
            b.setBackgroundTintList(Ui.tint(this, colors[i][1]));
            b.setPadding(Ui.dp(this, 10), Ui.dp(this, 3), Ui.dp(this, 10), Ui.dp(this, 3));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
            badges.addView(b, lp);
        }

        LinearLayout benefits = findViewById(R.id.benefits);
        for (String s : type.benefits) Lists.check(benefits, s);

        LinearLayout fees = findViewById(R.id.fees);
        for (String[] f : type.fees) {
            TextView v = Ui.addRow(getLayoutInflater(), fees, f[0], f[1]);
            if (f[1].equals("Miễn phí")) v.setTextColor(Ui.color(this, R.color.success));
        }

        boolean hasConditions = type.conditions.length > 0;
        findViewById(R.id.tvConditions).setVisibility(hasConditions ? View.VISIBLE : View.GONE);
        findViewById(R.id.cardConditions).setVisibility(hasConditions ? View.VISIBLE : View.GONE);
        LinearLayout conditions = findViewById(R.id.conditions);
        for (String s : type.conditions) Lists.info(conditions, s);
    }

    /** Trạng thái nút có thể đổi sau khi quay lại (vừa mở thẻ / vừa gửi hồ sơ). */
    @Override
    protected void onResume() {
        super.onResume();
        bindButton();
    }

    /**
     * Nút dưới cùng có 4 trường hợp: đã có thẻ → xem chi tiết; thẻ tín dụng đang có hồ sơ chờ duyệt → khoá nút;
     * thẻ tín dụng chưa đăng ký → vào luồng khai thu nhập; thẻ ghi nợ → vào luồng mở thẻ.
     */
    private void bindButton() {
        MaterialButton btn = findViewById(R.id.btnNext);
        btn.setEnabled(true);
        if (Cards.isOwned(this, type.key)) {
            btn.setText("Xem thẻ của tôi");
            btn.setOnClickListener(v -> CardDetailActivity.open(this, type.key));
        } else if (type.credit && Cards.creditApplication(this) != null) {
            btn.setText("Hồ sơ đang được thẩm định");
            btn.setEnabled(false);
        } else if (type.credit) {
            btn.setText("Đăng ký ngay");
            btn.setOnClickListener(v -> flow.launch(new Intent(this, CreditIncomeActivity.class)));
        } else {
            btn.setText("Mở thẻ ngay");
            btn.setOnClickListener(v -> flow.launch(OpenCardActivity.intent(this, type.key)));
        }
    }
}
