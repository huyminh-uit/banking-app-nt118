package vn.edu.uit.bankingapp.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.api.TokenStore;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 11: đặt mật khẩu mới sau khi qua OTP quên mật khẩu. Có thanh độ mạnh và danh sách 4 điều kiện đổi màu theo
 * từng ký tự gõ vào.
 */
public class NewPasswordActivity extends AppCompatActivity {

    private static final String EXTRA_TOKEN = "verify_token";

    /** verifyToken: nhận được sau khi xác thực OTP quên mật khẩu. */
    public static Intent intent(Context c, String verifyToken) {
        return new Intent(c, NewPasswordActivity.class).putExtra(EXTRA_TOKEN, verifyToken);
    }

    private static final String[] RULES = {
            "Ít nhất 8 ký tự",
            "Có chữ hoa và chữ thường",
            "Có ít nhất 1 chữ số",
            "Có ký tự đặc biệt (!@#...)"};
    private static final String[] LEVELS = {"Rất yếu", "Yếu", "Trung bình", "Khá tốt", "Mạnh"};
    private static final int[] LEVEL_COLORS = {
            R.color.danger, R.color.danger, R.color.warning, R.color.success, R.color.success};

    private TextInputEditText edtPassword, edtConfirm;
    private TextInputLayout tilConfirm;
    private LinearProgressIndicator strengthBar;
    private TextView tvStrength;
    private LinearLayout rules;
    private MaterialButton btnSave;

    /** Mỗi lần gõ ở 1 trong 2 ô đều chấm lại độ mạnh (update). */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_new_password);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Đặt mật khẩu mới");

        edtPassword = findViewById(R.id.edtPassword);
        edtConfirm = findViewById(R.id.edtConfirm);
        tilConfirm = findViewById(R.id.tilConfirm);
        strengthBar = findViewById(R.id.strengthBar);
        tvStrength = findViewById(R.id.tvStrength);
        rules = findViewById(R.id.rules);
        btnSave = findViewById(R.id.btnSave);

        edtPassword.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> update()));
        edtConfirm.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> update()));
        btnSave.setOnClickListener(v -> save());
        update();
    }

    /**
     * Gửi mật khẩu mới kèm verifyToken lên POST /auth/password/reset. Server đổi mật khẩu và thu hồi toàn bộ phiên
     * đăng nhập cũ, nên xoá luôn token trên máy này.
     * Lỗi OTP_REQUIRED nghĩa là verifyToken hết hạn (để quá 10 phút): đóng màn để người dùng xin mã lại.
     */
    private void save() {
        String token = getIntent().getStringExtra(EXTRA_TOKEN);
        btnSave.setEnabled(false);
        btnSave.setText("Đang lưu…");
        Api.call(this, Api.get().resetPassword(new Dto.ResetPasswordReq(token, text(edtPassword))), ok -> {
            // Mọi phiên cũ đã bị đăng xuất ở backend
            TokenStore.clear();
            setResult(RESULT_OK);
            finish();
        }, e -> {
            btnSave.setText("Lưu mật khẩu");
            update();
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Chưa đổi được mật khẩu")
                    .setMessage(e.message)
                    .setPositiveButton("Đã hiểu", (d, w) -> {
                        if (e.is("OTP_REQUIRED")) finish();
                    })
                    .show();
        });
    }

    /** Lấy nguyên chữ trong ô, không cắt khoảng trắng vì mật khẩu được phép có dấu cách. */
    private String text(TextInputEditText e) {
        return e.getText() == null ? "" : e.getText().toString();
    }

    /**
     * Chấm điểm mật khẩu: mỗi điều kiện đạt được 1 điểm (0–4), điểm dùng luôn làm vị trí trong LEVELS và
     * LEVEL_COLORS.
     * Nút Lưu chỉ bật khi đủ 8 ký tự, có chữ số, đạt từ 3 điểm trở lên và 2 ô nhập khớp nhau.
     */
    private void update() {
        String p = text(edtPassword);
        boolean[] met = {
                p.length() >= 8,
                p.matches(".*[a-z].*") && p.matches(".*[A-Z].*"),
                p.matches(".*\\d.*"),
                p.matches(".*[^A-Za-z0-9].*")};

        int score = 0;
        rules.removeAllViews();
        for (int i = 0; i < RULES.length; i++) {
            if (met[i]) score++;
            addRule(RULES[i], met[i]);
        }

        strengthBar.setProgressCompat(score, true);
        strengthBar.setIndicatorColor(Ui.color(this, LEVEL_COLORS[score]));
        tvStrength.setText(p.isEmpty() ? "" : "Độ mạnh: " + LEVELS[score]);
        tvStrength.setTextColor(Ui.color(this, LEVEL_COLORS[score]));

        String confirm = text(edtConfirm);
        boolean match = !confirm.isEmpty() && confirm.equals(p);
        tilConfirm.setError(!confirm.isEmpty() && !match ? "Mật khẩu nhập lại không khớp" : null);

        // Bắt buộc đủ 8 ký tự + có số, và đạt ít nhất mức "Khá tốt"
        btnSave.setEnabled(met[0] && met[2] && score >= 3 && match);
    }

    /** 1 dòng điều kiện: chấm tròn xanh có dấu ✓ nếu đạt, xám nếu chưa. */
    private void addRule(String text, boolean ok) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));

        TextView mark = new TextView(this);
        mark.setText(ok ? "✓" : "");
        mark.setGravity(Gravity.CENTER);
        mark.setTextSize(11);
        mark.setTextColor(Ui.color(this, R.color.white));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Ui.color(this, ok ? R.color.success : R.color.border));
        mark.setBackground(circle);
        row.addView(mark, new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));

        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(14);
        label.setTextColor(Ui.color(this, ok ? R.color.text_primary : R.color.text_muted));
        label.setPadding(Ui.dp(this, 10), 0, 0, 0);
        row.addView(label);

        rules.addView(row);
    }
}
