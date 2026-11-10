package vn.edu.uit.bankingapp.ui.profile;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.Patterns;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.Profile;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.ui.auth.OtpActivity;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 40: thông tin cá nhân. Chỉ đổi được ảnh đại diện, số điện thoại và email. */
public class ProfileInfoActivity extends AppCompatActivity {

    private LinearLayout rows;
    private ImageView ivAvatar;

    // Giá trị mới đang chờ xác thực OTP
    private boolean pendingIsEmail;
    private String pendingValue;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickAvatar = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri == null) return;
                if (saveAvatar(uri)) {
                    showAvatar();
                    toast("Đã cập nhật ảnh đại diện");
                } else {
                    toast("Không đọc được ảnh, vui lòng chọn ảnh khác");
                }
            });

    private final ActivityResultLauncher<Intent> otp = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || pendingValue == null) return;
                Dto.VerifyTokenReq body = new Dto.VerifyTokenReq(OtpActivity.token(result.getData()));
                boolean email = pendingIsEmail;
                Api.call(this, email ? Api.get().changeEmail(body) : Api.get().changePhone(body), p -> {
                    AccountStore.save(p);
                    toast(email ? "Đã cập nhật email" : "Đã cập nhật số điện thoại");
                    renderRows();
                }, Api.toast(this));
                pendingValue = null;
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_profile_info);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Thông tin cá nhân");

        if (savedInstanceState != null) {
            pendingIsEmail = savedInstanceState.getBoolean("pendingIsEmail");
            pendingValue = savedInstanceState.getString("pendingValue");
        }

        rows = findViewById(R.id.rows);
        ivAvatar = findViewById(R.id.ivAvatar);

        findViewById(R.id.avatarBox).setOnClickListener(v -> chooseAvatar());
        findViewById(R.id.btnUpdate).setOnClickListener(v -> chooseField());

        showAvatar();
        renderRows();
        Api.call(this, Api.get().me(), p -> {
            AccountStore.save(p);
            renderRows();
        }, Api.toast(this));
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("pendingIsEmail", pendingIsEmail);
        out.putString("pendingValue", pendingValue);
    }

    private String or(String v) {
        return v == null || v.isEmpty() ? "Chưa xác thực CCCD" : v;
    }

    private void renderRows() {
        Dto.Profile p = AccountStore.profile();
        rows.removeAllViews();
        Ui.addRow(getLayoutInflater(), rows, "Họ và tên", AccountStore.ownerName());
        Ui.addRow(getLayoutInflater(), rows, "Ngày sinh", or(p == null ? null : p.dob));
        Ui.addRow(getLayoutInflater(), rows, "Giới tính", or(p == null ? null : p.gender));
        Ui.addRow(getLayoutInflater(), rows, "Số CCCD", or(p == null ? null : p.idNumberMasked));
        Ui.addRow(getLayoutInflater(), rows, "Ngày cấp", or(p == null ? null : p.idIssued));

        View line = new View(this);
        line.setBackgroundColor(Ui.color(this, R.color.divider));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
        lp.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        rows.addView(line, lp);

        Ui.addRow(getLayoutInflater(), rows, "Số điện thoại", AccountStore.phoneDisplay());
        Ui.addRow(getLayoutInflater(), rows, "Email", AccountStore.email());
        Ui.addRow(getLayoutInflater(), rows, "Địa chỉ", or(p == null ? null : p.address));
    }

    // ---------------- Ảnh đại diện ----------------

    private void chooseAvatar() {
        File f = Profile.avatarFile(this);
        if (!f.exists()) {
            launchPicker();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("Ảnh đại diện")
                .setItems(new String[]{"Chọn ảnh khác", "Xoá ảnh"}, (d, which) -> {
                    if (which == 0) {
                        launchPicker();
                    } else {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                        showAvatar();
                    }
                })
                .show();
    }

    private void launchPicker() {
        pickAvatar.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
    }

    /** Thu nhỏ ảnh rồi lưu vào bộ nhớ riêng của app (quyền đọc Uri sẽ mất khi đóng app). */
    private boolean saveAvatar(Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 400) sample *= 2;

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) return false;
            try (OutputStream out = new FileOutputStream(Profile.avatarFile(this))) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 90, out);
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void showAvatar() {
        File f = Profile.avatarFile(this);
        Bitmap bmp = f.exists() ? BitmapFactory.decodeFile(f.getAbsolutePath()) : null;
        ivAvatar.setImageBitmap(bmp);
        ivAvatar.setVisibility(bmp == null ? View.GONE : View.VISIBLE);
    }

    // ---------------- Đổi SĐT / email ----------------

    private void chooseField() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Bạn muốn cập nhật")
                .setItems(new String[]{"Số điện thoại", "Email"}, (d, which) -> askValue(which == 1))
                .show();
    }

    private void askValue(boolean isEmail) {
        View view = getLayoutInflater().inflate(R.layout.dialog_input, null);
        TextInputLayout til = view.findViewById(R.id.til);
        TextInputEditText edt = view.findViewById(R.id.edt);
        if (isEmail) {
            edt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            edt.setHint("Email mới");
        } else {
            edt.setInputType(InputType.TYPE_CLASS_PHONE);
            edt.setHint("Số điện thoại mới");
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(isEmail ? "Cập nhật email" : "Cập nhật số điện thoại")
                .setMessage(isEmail ? "Mã OTP sẽ được gửi tới email mới để xác thực."
                        : "Mã OTP sẽ được gửi tới email " + AccountStore.email() + " để xác nhận đổi số.")
                .setView(view)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Gửi mã OTP", null)
                .show();

        // Tự xử lý nút để không đóng hộp thoại khi nhập sai
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String raw = edt.getText() == null ? "" : edt.getText().toString().trim();
            String value;
            if (isEmail) {
                if (!Patterns.EMAIL_ADDRESS.matcher(raw).matches()) {
                    til.setError("Email không hợp lệ");
                    return;
                }
                if (raw.equalsIgnoreCase(AccountStore.email())) {
                    til.setError("Email này đang được sử dụng");
                    return;
                }
                value = raw;
            } else {
                String d = Ui.digits(raw);
                if (d.length() != 10 || d.charAt(0) != '0') {
                    til.setError("Số điện thoại phải có 10 số, bắt đầu bằng 0");
                    return;
                }
                value = d;
                if (value.equals(AccountStore.phone())) {
                    til.setError("Số điện thoại này đang được sử dụng");
                    return;
                }
            }
            dialog.dismiss();
            pendingIsEmail = isEmail;
            pendingValue = value;
            otp.launch(isEmail ? OtpActivity.changeEmail(this, value) : OtpActivity.changePhone(this, value));
        });
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
