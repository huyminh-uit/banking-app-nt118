package vn.edu.uit.bankingapp.ui.ekyc;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import okhttp3.RequestBody;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.model.CccdInfo;
import vn.edu.uit.bankingapp.ui.transfer.FaceVerifyActivity;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.utils.Images;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 15: bước cuối của eKYC. Người dùng xem lại / sửa thông tin đọc từ CCCD, chụp 2 mặt thẻ, rồi chụp ảnh chân
 * dung và gửi cả hồ sơ lên server.
 * Thứ tự khi bấm Gửi: kiểm tra thông tin (submit) → mở màn quét khuôn mặt để chụp chân dung (FaceVerifyActivity ở
 * chế độ selfie) → nén 3 ảnh (upload) → gửi multipart lên POST /me/ekyc (send) → sang màn trạng thái hồ sơ.
 * Hồ sơ gửi xong ở trạng thái chờ duyệt, nhân viên duyệt trên web nội bộ.
 */
public class CccdConfirmActivity extends AppCompatActivity {

    private static final String EXTRA_INFO = "info";

    /** info = null nghĩa là người dùng tự nhập tay. */
    public static void open(Context c, @Nullable CccdInfo info) {
        Intent i = new Intent(c, CccdConfirmActivity.class);
        if (info != null) i.putExtra(EXTRA_INFO, info);
        c.startActivity(i);
    }

    private CccdInfo info;
    private LinearLayout fields;
    private String frontPath, backPath, selfiePath;

    // Ảnh chân dung (kiểm tra người thật rồi chụp) để server đối chiếu với ảnh trên CCCD
    private final ActivityResultLauncher<Intent> captureSelfie = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK && r.getData() != null) {
                    selfiePath = r.getData().getStringExtra(FaceVerifyActivity.EXTRA_PATH);
                    upload();
                }
            });

    // Màn 14: chụp mặt trước / mặt sau
    private final ActivityResultLauncher<Intent> captureFront = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK && r.getData() != null) {
                    frontPath = r.getData().getStringExtra(CccdCaptureActivity.EXTRA_PATH);
                    showPhoto(R.id.ivFront, R.id.tvFront, frontPath, "Mặt trước");
                }
            });

    private final ActivityResultLauncher<Intent> captureBack = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK && r.getData() != null) {
                    backPath = r.getData().getStringExtra(CccdCaptureActivity.EXTRA_PATH);
                    showPhoto(R.id.ivBack, R.id.tvBack, backPath, "Mặt sau");
                }
            });

    /**
     * info khác null là đi từ màn quét QR (hiện băng xanh "đã đọc từ mã QR"), null là người dùng chọn nhập tay
     * (băng hướng dẫn).
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_cccd_confirm);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Xác nhận thông tin");

        info = (CccdInfo) getIntent().getSerializableExtra(EXTRA_INFO);
        boolean fromQr = info != null;
        if (info == null) info = new CccdInfo();

        // Thông báo đầu trang
        View banner = findViewById(R.id.banner);
        ImageView ivBanner = findViewById(R.id.ivBanner);
        TextView tvBanner = findViewById(R.id.tvBanner);
        banner.setBackgroundTintList(Ui.tint(this, fromQr ? R.color.success_soft : R.color.info_soft));
        ivBanner.setImageResource(fromQr ? R.drawable.ic_check : R.drawable.ic_info);
        ImageViewCompat.setImageTintList(ivBanner, Ui.tint(this, fromQr ? R.color.success : R.color.info));
        tvBanner.setText(fromQr ? "Đã đọc thông tin từ mã QR trên CCCD"
                : "Nhập thông tin đúng như trên CCCD của bạn");

        findViewById(R.id.tileFront).setOnClickListener(v ->
                captureFront.launch(CccdCaptureActivity.intent(this, false)));
        findViewById(R.id.tileBack).setOnClickListener(v ->
                captureBack.launch(CccdCaptureActivity.intent(this, true)));

        fields = findViewById(R.id.fields);
        render();

        findViewById(R.id.btnSubmit).setOnClickListener(v -> submit());
    }

    /**
     * Vẽ lại 6 dòng thông tin. Mỗi dòng nhận 1 hàm setter để biết sửa xong thì ghi vào trường nào của info.
     */
    private void render() {
        fields.removeAllViews();
        addField("Số CCCD", info.id, InputType.TYPE_CLASS_NUMBER, 12, s -> info.id = s);
        addField("Họ và tên", info.name, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, 50,
                s -> info.name = s.toUpperCase(Ui.VI));
        addField("Ngày sinh", info.dob, InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE, 10,
                s -> info.dob = s);
        addField("Giới tính", info.gender, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, 5,
                s -> info.gender = s);
        addField("Nơi thường trú", info.address, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, 120,
                s -> info.address = s);
        addField("Ngày cấp", info.issueDate, InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE, 10,
                s -> info.issueDate = s);
    }

    private interface Setter {
        void set(String value);
    }

    /**
     * 1 dòng thông tin, bấm vào (hoặc bấm cây bút) thì mở hộp thoại sửa. Lưu xong gọi render() vẽ lại cả danh sách
     * cho đơn giản.
     */
    private void addField(String label, String value, int inputType, int maxLength, Setter setter) {
        View row = getLayoutInflater().inflate(R.layout.item_cccd_field, fields, false);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(label);
        TextView tvValue = row.findViewById(R.id.tvValue);
        boolean empty = value == null || value.isEmpty();
        tvValue.setText(empty ? "Chưa có, bấm bút để nhập" : value);
        tvValue.setTextColor(Ui.color(this, empty ? R.color.text_muted : R.color.text_primary));

        View.OnClickListener edit = v -> {
            EditText input = new EditText(this);
            input.setInputType(inputType);
            input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
            input.setText(value);
            if (label.startsWith("Ngày")) input.setHint("dd/mm/yyyy");
            FrameLayout box = new FrameLayout(this);
            int pad = Ui.dp(this, 24);
            box.setPadding(pad, Ui.dp(this, 8), pad, 0);
            box.addView(input);

            new MaterialAlertDialogBuilder(this)
                    .setTitle(label)
                    .setView(box)
                    .setNegativeButton("Huỷ", null)
                    .setPositiveButton("Lưu", (d, w) -> {
                        setter.set(input.getText().toString().trim());
                        render();
                    })
                    .show();
        };
        row.findViewById(R.id.btnEdit).setOnClickListener(edit);
        row.setOnClickListener(edit);
        fields.addView(row);
    }

    /**
     * Kiểm tra định dạng từng trường và đủ 2 ảnh thẻ. Hợp lệ thì mới sang chụp chân dung, tránh bắt người dùng
     * quét mặt xong mới báo thiếu thông tin.
     */
    private void submit() {
        String error = null;
        if (!info.id.matches("\\d{12}")) error = "Số CCCD phải gồm 12 chữ số";
        else if (info.name.trim().split("\\s+").length < 2) error = "Họ và tên chưa đầy đủ";
        else if (!info.dob.matches("\\d{2}/\\d{2}/\\d{4}")) error = "Ngày sinh theo dạng dd/mm/yyyy";
        else if (info.gender.isEmpty()) error = "Chưa nhập giới tính";
        else if (!info.issueDate.matches("\\d{2}/\\d{2}/\\d{4}")) error = "Ngày cấp theo dạng dd/mm/yyyy";

        if (error == null && (frontPath == null || backPath == null)) error = "Chụp đủ 2 mặt CCCD (bấm vào 2 ô ở trên)";

        if (error != null) {
            Toast.makeText(this, error, Toast.LENGTH_SHORT).show();
            return;
        }

        // Bước cuối: chụp ảnh chân dung rồi gửi cả hồ sơ
        captureSelfie.launch(FaceVerifyActivity.intentSelfie(this));
    }

    /** Gửi thông tin + 3 ảnh (multipart). Ảnh được thu nhỏ trên luồng phụ cho khỏi giật màn hình. */
    private void upload() {
        MaterialButton btn = findViewById(R.id.btnSubmit);
        btn.setEnabled(false);
        btn.setText("Đang gửi hồ sơ…");
        new Thread(() -> {
            byte[] front = Images.jpeg(frontPath, 1600);
            byte[] back = Images.jpeg(backPath, 1600);
            byte[] selfie = Images.jpeg(selfiePath, 1024);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (front == null || back == null || selfie == null) {
                    btn.setEnabled(true);
                    btn.setText("Gửi xác thực");
                    Toast.makeText(this, "Không đọc được ảnh đã chụp, vui lòng chụp lại", Toast.LENGTH_LONG).show();
                    return;
                }
                send(front, back, selfie, btn);
            });
        }).start();
    }

    /**
     * Gửi form multipart: 6 trường chữ + 3 ảnh. Thành công thì lưu trạng thái eKYC mới và giờ gửi (để màn trạng
     * thái hiện "đã gửi lúc...").
     * Lỗi NO_FACE là server không tìm thấy khuôn mặt trong ảnh chân dung: xoá ảnh đó để lần bấm Gửi sau chụp lại.
     */
    private void send(byte[] front, byte[] back, byte[] selfie, MaterialButton btn) {
        Map<String, RequestBody> f = new HashMap<>();
        f.put("idNumber", Images.text(info.id));
        f.put("fullName", Images.text(info.name.trim()));
        f.put("dob", Images.text(info.dob));
        f.put("gender", Images.text(info.gender));
        f.put("issuedDate", Images.text(info.issueDate));
        f.put("address", Images.text(info.address));
        Api.call(this, Api.get().submitEkyc(f, Images.part("front", front), Images.part("back", back),
                Images.part("selfie", selfie)), r -> {
            AccountStore.setEkycStatus(r.ekycStatus);
            AppSettings.setString(this, EkycStatusActivity.KEY_SENT_AT,
                    new SimpleDateFormat("HH:mm · dd/MM/yyyy", Ui.VI).format(new Date()));
            startActivity(new Intent(this, EkycStatusActivity.class));
            finish();
        }, e -> {
            btn.setEnabled(true);
            btn.setText("Gửi xác thực");
            if (e.is("NO_FACE")) selfiePath = null;
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Hồ sơ chưa hợp lệ")
                    .setMessage(e.message)
                    .setPositiveButton("Sửa lại", null)
                    .show();
        });
    }

    /** Hiện ảnh vừa chụp thay cho icon trong ô. */
    private void showPhoto(int imageId, int labelId, String path, String label) {
        if (path == null) return;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 8; // ảnh nhỏ cho nhẹ
        Bitmap bmp = BitmapFactory.decodeFile(path, o);
        if (bmp == null) return;

        ImageView iv = findViewById(imageId);
        ImageViewCompat.setImageTintList(iv, null);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.getLayoutParams().width = LinearLayout.LayoutParams.MATCH_PARENT;
        iv.getLayoutParams().height = Ui.dp(this, 56);
        iv.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        iv.requestLayout();

        TextView tv = findViewById(labelId);
        tv.setText("✓  " + label);
        tv.setTextColor(Ui.color(this, R.color.success));
    }
}
