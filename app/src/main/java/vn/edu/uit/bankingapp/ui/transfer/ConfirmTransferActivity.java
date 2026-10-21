package vn.edu.uit.bankingapp.ui.transfer;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.Date;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.data.Banks;
import vn.edu.uit.bankingapp.data.MockData;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Limits;
import vn.edu.uit.bankingapp.utils.MoneyWords;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 22 / 93: xác nhận giao dịch → nhập PIN (màn 23) → (trên 10 triệu) xác thực khuôn mặt (màn 94). */
public class ConfirmTransferActivity extends AppCompatActivity {

    private static final String EXTRA_REQ = "req";
    private static final long PENDING_LIMIT = 5_000_000;

    public static Intent intent(Context c, TransferRequest req) {
        return new Intent(c, ConfirmTransferActivity.class).putExtra(EXTRA_REQ, req);
    }

    private TransferRequest req;
    private boolean needFace;

    private final ActivityResultLauncher<Intent> faceVerify = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    req.faceVerified = true;
                    done();
                } else {
                    Toast.makeText(this, "Chưa xác thực khuôn mặt, giao dịch chưa được thực hiện",
                            Toast.LENGTH_LONG).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_confirm_transfer);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Xác nhận giao dịch");

        req = (TransferRequest) getIntent().getSerializableExtra(EXTRA_REQ);
        if (req == null) {
            finish();
            return;
        }
        needFace = req.amount > TransferActivity.FACE_LIMIT;
        Banks.Bank bank = Banks.find(req.bankCode);

        ((TextView) findViewById(R.id.tvAmount)).setText(Format.money(req.amount));
        ((TextView) findViewById(R.id.tvWords)).setText(MoneyWords.read(req.amount));

        TextView avatar = findViewById(R.id.tvAvatar);
        avatar.setText(Ui.initials(req.receiverName));
        avatar.setBackgroundTintList(Ui.tint(this, Ui.avatarColor(req.receiverName)));
        ((TextView) findViewById(R.id.tvReceiver)).setText(req.receiverName);
        ((TextView) findViewById(R.id.tvReceiverSub)).setText(
                Ui.groupAccount(req.accountNo) + " · " + bank.shortName);

        LinearLayout rows = findViewById(R.id.rows);
        Ui.addRow(getLayoutInflater(), rows, "Từ tài khoản", MockData.ACCOUNT_NUMBER);
        Ui.addRow(getLayoutInflater(), rows, "Phí giao dịch", "Miễn phí")
                .setTextColor(Ui.color(this, R.color.success));
        Ui.addRow(getLayoutInflater(), rows, "Nội dung", req.note);
        Ui.addRow(getLayoutInflater(), rows, "Hình thức",
                bank.isInternal() ? "Chuyển nhanh 24/7" : "Chuyển nhanh Napas 247");

        // Hộp lưu ý: trên 10 triệu thì nhắc xác thực khuôn mặt
        LinearLayout box = findViewById(R.id.boxNote);
        ImageView ivNote = findViewById(R.id.ivNote);
        TextView tvNote = findViewById(R.id.tvNote);
        MaterialButton btnConfirm = findViewById(R.id.btnConfirm);
        if (needFace) {
            box.setBackgroundTintList(Ui.tint(this, R.color.warning_soft));
            ivNote.setImageResource(R.drawable.ic_face);
            ImageViewCompat.setImageTintList(ivNote, Ui.tint(this, R.color.warning));
            tvNote.setText("Giao dịch trên 10 triệu cần xác thực khuôn mặt theo Quyết định 2345/QĐ-NHNN. "
                    + "Nhìn thẳng vào camera ở bước tiếp theo.");
            btnConfirm.setText("Tiếp tục xác thực khuôn mặt");
        } else {
            box.setBackgroundTintList(Ui.tint(this, R.color.info_soft));
            ivNote.setImageResource(R.drawable.ic_shield);
            ImageViewCompat.setImageTintList(ivNote, Ui.tint(this, R.color.info));
            tvNote.setText("Kiểm tra kỹ tên người nhận trước khi xác nhận. "
                    + "Banking App không bao giờ yêu cầu bạn cung cấp mã PIN/OTP.");
            btnConfirm.setText("Xác nhận");
        }

        btnConfirm.setOnClickListener(v -> askPin());
    }

    private void askPin() {
        String sub = "Xác nhận chuyển " + Format.money(req.amount) + " VND đến " + req.receiverName;
        PinSheet.show(this, sub, new PinSheet.Listener() {
            @Override
            public void onSuccess() {
                if (needFace) faceVerify.launch(FaceVerifyActivity.intent(ConfirmTransferActivity.this, req));
                else done();
            }

            @Override
            public void onLocked() {
                new MaterialAlertDialogBuilder(ConfirmTransferActivity.this)
                        .setTitle("Tạm khoá giao dịch")
                        .setMessage("Bạn đã nhập sai mã PIN 3 lần. Vui lòng thử lại sau 30 phút "
                                + "hoặc gọi tổng đài 1900 1234 để được hỗ trợ.")
                        .setPositiveButton("Đã hiểu", (d, w) -> finish())
                        .setCancelable(false)
                        .show();
            }
        });
    }

    /** Xong bước xác thực: kiểm tra hạn mức rồi mở màn kết quả, báo màn Chuyển tiền đóng lại. */
    private void done() {
        // Đang chờ duyệt eKYC thì hạn mức chỉ 5 triệu/ngày (màn 16) → màn 25 thất bại
        if ("pending".equals(AppSettings.getEkycStatus(this)) && req.amount > PENDING_LIMIT) {
            fail("E61 · Vượt hạn mức ngày",
                    "Tài khoản đang chờ duyệt eKYC nên chỉ chuyển tối đa 5.000.000 VND/ngày.");
            return;
        }
        // Hạn mức đặt ở màn 43
        if (req.amount > Limits.PER_TRANSACTION) {
            fail("E62 · Vượt hạn mức giao dịch",
                    "Mỗi giao dịch tối đa " + Format.money(Limits.PER_TRANSACTION) + " VND.");
            return;
        }
        if (Limits.usedToday() + req.amount > Limits.daily(this)) {
            fail("E61 · Vượt hạn mức ngày", "Bạn đã dùng " + Format.money(Limits.usedToday()) + " / "
                    + Format.money(Limits.daily(this)) + " VND hạn mức hôm nay. "
                    + "Có thể tăng hạn mức ở Cá nhân → Hạn mức chuyển tiền.");
            return;
        }
        startActivity(TransferResultActivity.intent(this, req));
        setResult(RESULT_OK);
        finish();
    }

    /** Màn 25: chuyển tiền thất bại. */
    private void fail(String code, String reason) {
        ResultActivity.Spec s = new ResultActivity.Spec();
        s.success = false;
        s.title = "Giao dịch không thành công";
        s.desc = reason + " Tiền chưa bị trừ khỏi tài khoản của bạn.";
        s.row("Số tiền", Format.money(req.amount) + " VND")
                .row("Người nhận", req.receiverName)
                .row("Mã lỗi", code)
                .row("Thời gian", new SimpleDateFormat("HH:mm · dd/MM/yyyy", Ui.VI).format(new Date()));
        s.secondaryText = "Về trang chủ";
        s.secondaryAction = ResultActivity.ACTION_HOME;
        s.primaryText = "Thử lại";
        s.primaryAction = ResultActivity.ACTION_RETRY;
        s.retry = req;
        ResultActivity.open(this, s);
        setResult(RESULT_OK);
        finish();
    }
}
