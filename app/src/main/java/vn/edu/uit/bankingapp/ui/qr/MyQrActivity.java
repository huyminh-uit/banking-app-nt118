package vn.edu.uit.bankingapp.ui.qr;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.OutputStream;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.QrCodes;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 26: mã QR nhận tiền của tôi. Mã tạo ngay trên máy theo chuẩn VietQR (QrCodes.payload) rồi vẽ thành ảnh bằng
 * thư viện ZXing, không cần gọi server.
 * Có thể gắn thêm số tiền và lời nhắn vào mã, người quét sẽ được điền sẵn 2 thông tin đó.
 */
public class MyQrActivity extends AppCompatActivity {


    private long amount = 0;
    private String note = "";
    private Bitmap qr;

    private ImageView ivQr;
    private TextView tvRequest;
    private Chip chipAmount, chipNote;

    /**
     * Hiện tên + số tài khoản và gắn các nút. 2 chip số tiền / lời nhắn: bấm vào để nhập, bấm dấu x để bỏ.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_my_qr);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(false);

        ivQr = findViewById(R.id.ivQr);
        tvRequest = findViewById(R.id.tvRequest);
        chipAmount = findViewById(R.id.chipAmount);
        chipNote = findViewById(R.id.chipNote);

        ((TextView) findViewById(R.id.tvAvatar)).setText(Ui.initials(AccountStore.ownerName()));
        ((TextView) findViewById(R.id.tvName)).setText(AccountStore.ownerName());
        ((TextView) findViewById(R.id.tvAccount)).setText(AccountStore.accountDisplay());

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnCopy).setOnClickListener(v -> copyAccount());
        findViewById(R.id.btnShareTop).setOnClickListener(v -> share());
        findViewById(R.id.btnShare).setOnClickListener(v -> share());
        findViewById(R.id.btnSave).setOnClickListener(v -> saveImage());
        findViewById(R.id.btnScan).setOnClickListener(v -> {
            startActivity(new Intent(this, ScanQrActivity.class));
            finish();
        });

        chipAmount.setOnClickListener(v -> askAmount());
        chipAmount.setOnCloseIconClickListener(v -> { amount = 0; render(); });
        chipNote.setOnClickListener(v -> askNote());
        chipNote.setOnCloseIconClickListener(v -> { note = ""; render(); });

        render();
    }

    /** Tạo lại mã QR mỗi khi đổi số tiền / lời nhắn. */
    private void render() {
        String payload = QrCodes.payload(AccountStore.accountNo(), AccountStore.ownerName(), amount, note);
        qr = QrCodes.bitmap(payload, 600, Ui.color(this, R.color.text_primary));
        ivQr.setImageBitmap(qr);

        chipAmount.setText(amount > 0 ? Format.money(amount) + " VND" : "+ Thêm số tiền");
        chipAmount.setCloseIconVisible(amount > 0);
        chipNote.setText(note.isEmpty() ? "+ Lời nhắn" : note);
        chipNote.setCloseIconVisible(!note.isEmpty());

        String request = (amount > 0 ? Format.money(amount) + " VND" : "")
                + (amount > 0 && !note.isEmpty() ? " · " : "") + note;
        tvRequest.setText(request);
        tvRequest.setVisibility(request.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Hộp thoại nhập số tiền muốn nhận. Để trống = bỏ số tiền khỏi mã. */
    private void askAmount() {
        EditText input = dialogInput(InputType.TYPE_CLASS_NUMBER, 12);
        input.setHint("Ví dụ: 45000");
        if (amount > 0) input.setText(String.valueOf(amount));
        new MaterialAlertDialogBuilder(this)
                .setTitle("Số tiền muốn nhận")
                .setView(wrap(input))
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Xong", (d, w) -> {
                    String digits = Ui.digits(input.getText());
                    amount = digits.isEmpty() ? 0 : Long.parseLong(digits);
                    render();
                })
                .show();
    }

    /** Hộp thoại nhập lời nhắn, tối đa 50 ký tự (giới hạn của trường nội dung trong VietQR). */
    private void askNote() {
        EditText input = dialogInput(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 50);
        input.setHint("Ví dụ: tra sua");
        input.setText(note);
        new MaterialAlertDialogBuilder(this)
                .setTitle("Lời nhắn")
                .setView(wrap(input))
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Xong", (d, w) -> {
                    note = input.getText().toString().trim();
                    render();
                })
                .show();
    }

    /** Ô nhập 1 dòng dùng cho 2 hộp thoại trên. */
    private EditText dialogInput(int type, int maxLength) {
        EditText input = new EditText(this);
        input.setInputType(type);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
        input.setSingleLine(true);
        return input;
    }

    /** Bọc ô nhập trong khung có lề 24dp, không thì nó dính sát mép hộp thoại. */
    private View wrap(View v) {
        FrameLayout box = new FrameLayout(this);
        int pad = Ui.dp(this, 24);
        box.setPadding(pad, Ui.dp(this, 8), pad, 0);
        box.addView(v);
        return box;
    }

    /** Chép số tài khoản (dạng liền, không dấu cách) vào bộ nhớ tạm. */
    private void copyAccount() {
        ClipboardManager cb = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cb.setPrimaryClip(ClipData.newPlainText("Số tài khoản", AccountStore.accountNo()));
        Toast.makeText(this, "Đã sao chép số tài khoản", Toast.LENGTH_SHORT).show();
    }

    /** Chia sẻ thông tin nhận tiền dạng chữ qua Zalo, Messenger... */
    private void share() {
        String text = "Chuyển tiền cho " + AccountStore.ownerName()
                + "\nSố tài khoản: " + AccountStore.accountDisplay() + " · Banking App"
                + (amount > 0 ? "\nSố tiền: " + Format.money(amount) + " VND" : "")
                + (note.isEmpty() ? "" : "\nNội dung: " + note);
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, "Chia sẻ thông tin nhận tiền"));
    }

    /**
     * Lưu ảnh QR vào thư viện ảnh, thư mục Pictures/BankingApp. Vẽ thêm viền trắng 60px quanh mã vì mã QR sát mép
     * ảnh thì nhiều app quét không ra.
     * Ghi qua MediaStore nên không cần xin quyền bộ nhớ, nhưng cách này chỉ có từ Android 10.
     */
    private void saveImage() {
        if (qr == null) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Toast.makeText(this, "Cần Android 10 trở lên để lưu ảnh", Toast.LENGTH_SHORT).show();
            return;
        }

        int border = 60;
        Bitmap out = Bitmap.createBitmap(qr.getWidth() + border * 2, qr.getHeight() + border * 2,
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawColor(Color.WHITE);
        canvas.drawBitmap(qr, border, border, null);

        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, "QR_" + System.currentTimeMillis() + ".png");
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/BankingApp");

        Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            Toast.makeText(this, "Không lưu được ảnh", Toast.LENGTH_SHORT).show();
            return;
        }
        try (OutputStream os = getContentResolver().openOutputStream(uri)) {
            if (os != null) out.compress(Bitmap.CompressFormat.PNG, 100, os);
            Toast.makeText(this, "Đã lưu ảnh QR vào thư viện ảnh", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Không lưu được ảnh", Toast.LENGTH_SHORT).show();
        }
    }
}
