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

import android.widget.Toast;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.api.TokenStore;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.ui.auth.OtpActivity;
import vn.edu.uit.bankingapp.ui.transfer.FaceVerifyActivity;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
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

    private String verifyToken;
    // faceToken server cấp sau bước quét mặt. null nếu tài khoản chưa eKYC (khi đó server không đòi)
    private String faceToken;

    private final ActivityResultLauncher<Intent> face = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() != RESULT_OK) return;
                faceToken = FaceVerifyActivity.faceToken(r.getData());
                submit();
            });

    private final ActivityResultLauncher<Intent> otp = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() != RESULT_OK) return;
                verifyToken = OtpActivity.token(r.getData());
                face.launch(FaceVerifyActivity.intentPassword(this));
            });

    /** Bước 1: nhập mật khẩu hiện tại và mật khẩu mới. Gõ tới đâu danh sách điều kiện đổi màu tới đó. */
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

    /** Chữ trong ô, không cắt khoảng trắng. */
    private String text(TextInputEditText e) {
        return e.getText() == null ? "" : e.getText().toString();
    }

    /**
     * Chấm lại 4 điều kiện của mật khẩu mới và bật nút Tiếp tục khi đạt hết + 2 ô nhập khớp nhau. Điều kiện thứ 4
     * trên máy chỉ so được với mật khẩu hiện tại đang gõ.
     */
    private boolean update() {
        String current = text(edtCurrent);
        String p = text(edtNew);
        boolean[] met = {
                p.length() >= 8,
                p.matches(".*[a-z].*") && p.matches(".*[A-Z].*"),
                p.matches(".*\\d.*"),
                !p.isEmpty() && !p.equals(current)};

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

    /**
     * Kiểm tra mật khẩu hiện tại với server TRƯỚC khi gửi OTP, để người gõ sai không phải đi hết OTP + quét mặt
     * rồi mới biết.
     */
    private void next() {
        if (!update()) return;
        btnNext.setEnabled(false);
        Api.call(this, Api.get().checkPassword(new Dto.PasswordCheckReq(text(edtCurrent))), ok -> {
            btnNext.setEnabled(true);
            otp.launch(OtpActivity.changePassword(this));
        }, e -> {
            btnNext.setEnabled(true);
            if (e.is("WRONG_PASSWORD")) tilCurrent.setError(e.message);
            else Toast.makeText(this, e.message, Toast.LENGTH_LONG).show();
        });
    }

    /**
     * Gửi mật khẩu mới lên backend, kèm verifyToken của bước OTP và faceToken của bước quét mặt. Server kiểm tra cả
     * hai token; tài khoản đã eKYC mà thiếu faceToken thì bị từ chối (FACE_REQUIRED), nên không bỏ qua bước quét mặt
     * bằng cách gọi thẳng API được.
     */
    private void submit() {
        Api.call(this, Api.get().changePassword(
                new Dto.ChangePasswordReq(verifyToken, faceToken, text(edtCurrent), text(edtNew))), r -> done(r.otherDevicesLoggedOut), e -> {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Chưa đổi được mật khẩu")
                    .setMessage(e.message)
                    .setPositiveButton("Đã hiểu", null)
                    .show();
        });
    }

    /** Màn 57: báo thành công rồi buộc đăng nhập lại (backend đã đăng xuất mọi thiết bị). */
    private void done(int others) {
        TokenStore.clear();

        ResultActivity.Spec s = new ResultActivity.Spec();
        s.title = "Đổi mật khẩu thành công";
        s.desc = "Vì lý do bảo mật, bạn đã được đăng xuất khỏi tất cả thiết bị. "
                + "Vui lòng đăng nhập lại bằng mật khẩu mới.";
        s.row("Thời gian", new SimpleDateFormat("HH:mm · dd/MM/yyyy", Ui.VI).format(new Date()))
                .row("Thiết bị", deviceName())
                .row("Xác thực", "Mật khẩu cũ · OTP · Khuôn mặt")
                .row("Thiết bị khác đã đăng xuất", others + " thiết bị");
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

    /** 1 dòng điều kiện với chấm tròn xanh / xám (giống màn Đặt mật khẩu mới). */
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
