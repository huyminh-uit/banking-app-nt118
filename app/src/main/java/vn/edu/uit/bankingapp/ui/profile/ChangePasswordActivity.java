package vn.edu.uit.bankingapp.ui.profile;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Profile;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.ui.auth.OtpActivity;
import vn.edu.uit.bankingapp.ui.transfer.FaceVerifyActivity;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 54 → 55 → 56 → 57: đổi mật khẩu.
 * Nhập mật khẩu → xác thực OTP → xác thực khuôn mặt → thành công, đăng xuất mọi thiết bị.
 */
public class ChangePasswordActivity extends AppCompatActivity {

    private static final String[] RULES = {
            "Ít nhất 8 ký tự",
            "Chữ hoa và chữ thường",
            "Ít nhất 1 chữ số",
            "Khác 3 mật khẩu gần nhất"};

    private TextInputLayout tilCurrent, tilConfirm;
    private TextInputEditText edtCurrent, edtNew, edtConfirm;
    private LinearLayout rules;
    private MaterialButton btnNext;

    private final ActivityResultLauncher<Intent> face = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) done();
            });

    private final ActivityResultLauncher<Intent> otp = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) face.launch(FaceVerifyActivity.intentPassword(this));
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_change_password);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Đổi mật khẩu");
        Steps.show(findViewById(R.id.main), 1);

        tilCurrent = findViewById(R.id.tilCurrent);
        tilConfirm = findViewById(R.id.tilConfirm);
        edtCurrent = findViewById(R.id.edtCurrent);
        edtNew = findViewById(R.id.edtNew);
        edtConfirm = findViewById(R.id.edtConfirm);
        rules = findViewById(R.id.rules);
        btnNext = findViewById(R.id.btnNext);

        edtCurrent.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> {
            tilCurrent.setError(null);
            update();
        }));
        edtNew.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> update()));
        edtConfirm.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> update()));
        btnNext.setOnClickListener(v -> next());
        update();
    }

    private String text(TextInputEditText e) {
        return e.getText() == null ? "" : e.getText().toString();
    }

    private boolean update() {
        String current = text(edtCurrent);
        String p = text(edtNew);
        boolean[] met = {
                p.length() >= 8,
                p.matches(".*[a-z].*") && p.matches(".*[A-Z].*"),
                p.matches(".*\\d.*"),
                !p.isEmpty() && !p.equals(current) && !AppSettings.isRecentPassword(this, p)};

        rules.removeAllViews();
        boolean all = true;
        for (int i = 0; i < RULES.length; i++) {
            addRule(RULES[i], met[i]);
            all &= met[i];
        }

        String confirm = text(edtConfirm);
        boolean match = !confirm.isEmpty() && confirm.equals(p);
        tilConfirm.setError(!confirm.isEmpty() && !match ? "Mật khẩu nhập lại không khớp" : null);

        boolean ok = current.length() >= 6 && all && match;
        btnNext.setEnabled(ok);
        return ok;
    }

    private void next() {
        if (!update()) return;
        if (!AppSettings.checkPassword(this, text(edtCurrent))) {
            tilCurrent.setError("Mật khẩu hiện tại không đúng");
            return;
        }
        otp.launch(OtpActivity.intentSteps(this, Profile.phone(this)));
    }

    /** Màn 57: lưu mật khẩu mới, báo thành công rồi buộc đăng nhập lại. */
    private void done() {
        AppSettings.setPassword(this, text(edtNew));

        ResultActivity.Spec s = new ResultActivity.Spec();
        s.title = "Đổi mật khẩu thành công";
        s.desc = "Vì lý do bảo mật, bạn đã được đăng xuất khỏi tất cả thiết bị. "
                + "Vui lòng đăng nhập lại bằng mật khẩu mới.";
        s.row("Thời gian", new SimpleDateFormat("HH:mm · dd/MM/yyyy", Ui.VI).format(new Date()))
                .row("Thiết bị", deviceName())
                .row("Xác thực", "Mật khẩu cũ · OTP · Khuôn mặt")
                .row("Thiết bị khác đã đăng xuất", "1 thiết bị");
        s.note = "Nếu không phải bạn thực hiện thay đổi này, hãy gọi ngay 1900 1234 để khoá tài khoản.";
        s.primaryText = "Đăng nhập lại";
        s.primaryAction = ResultActivity.ACTION_LOGIN;
        ResultActivity.open(this, s);
        finish();
    }

    /** "samsung", "SM-A546E" -> "Samsung SM-A546E" */
    private static String deviceName() {
        String maker = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER;
        String model = Build.MODEL == null ? "" : Build.MODEL;
        if (model.toLowerCase(Locale.ROOT).startsWith(maker.toLowerCase(Locale.ROOT))) return model;
        if (maker.isEmpty()) return model;
        return Character.toUpperCase(maker.charAt(0)) + maker.substring(1) + " " + model;
    }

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
