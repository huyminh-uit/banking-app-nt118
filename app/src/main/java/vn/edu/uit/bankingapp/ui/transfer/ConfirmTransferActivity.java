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
import java.util.UUID;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.data.Banks;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.MoneyWords;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 22 / 93: xác nhận giao dịch. Đây là màn duy nhất thật sự gửi lệnh chuyển tiền (POST /transfers).
 * Thứ tự: bấm Xác nhận → nhập PIN (PinSheet, màn 23) → nếu trên 10 triệu thì quét khuôn mặt (FaceVerifyActivity,
 * màn 94) → submit().
 * Màn TransferActivity trước đó chỉ thu thập thông tin vào TransferRequest rồi mở màn này; chưa có gì bị trừ cho
 * tới khi server trả 201.
 */
public class ConfirmTransferActivity extends AppCompatActivity {

    private static final String EXTRA_REQ = "req";

    /** Các màn khác mở màn này qua hàm intent() để khỏi phải nhớ tên extra. */
    public static Intent intent(Context c, TransferRequest req) {
        return new Intent(c, ConfirmTransferActivity.class).putExtra(EXTRA_REQ, req);
    }

    private TransferRequest req;
    private boolean needFace;
    /**
     * Vé "đã nhập đúng PIN" do server cấp (hạn 5 phút, dùng 1 lần). App không bao giờ gửi mã PIN kèm lệnh chuyển
     * tiền, chỉ gửi vé này.
     */
    private String pinToken;
    /** Vé "đã khớp khuôn mặt" do server cấp sau khi so ảnh với ảnh eKYC. Chỉ có khi chuyển trên 10 triệu. */
    private String faceToken;
    /**
     * Mã duy nhất cho lần xác nhận này. Gửi lại lệnh với cùng mã thì server trả về giao dịch cũ chứ không tạo giao
     * dịch mới, nhờ vậy mất mạng rồi bấm Thử lại không bị trừ tiền 2 lần.
     */
    private String idempotencyKey;
    private MaterialButton btnConfirm;

    /**
     * Nhận kết quả từ màn quét khuôn mặt. Quét đạt thì gửi lệnh luôn (PIN đã nhập trước đó), người dùng bỏ ngang
     * thì ở lại màn này và không có gì được gửi.
     */
    private final ActivityResultLauncher<Intent> faceVerify = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    req.faceVerified = true;
                    faceToken = FaceVerifyActivity.faceToken(result.getData());
                    submit();
                } else {
                    Toast.makeText(this, "Chưa xác thực khuôn mặt, giao dịch chưa được thực hiện",
                            Toast.LENGTH_LONG).show();
                }
            });

    /**
     * Hiện lại toàn bộ thông tin lệnh chuyển cho người dùng soát lần cuối (số tiền bằng số và bằng chữ, người
     * nhận, phí, nội dung) và chuẩn bị mã chống gửi trùng cho lệnh này.
     */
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
        // Xoay màn hình thì Activity bị tạo lại: phải lấy lại đúng mã cũ, nếu tạo mã mới thì mất tác dụng chống
        // trừ tiền 2 lần
        idempotencyKey = savedInstanceState != null ? savedInstanceState.getString("idem") : null;
        if (idempotencyKey == null) idempotencyKey = UUID.randomUUID().toString();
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
        Ui.addRow(getLayoutInflater(), rows, "Từ tài khoản", AccountStore.accountDisplay());
        Ui.addRow(getLayoutInflater(), rows, "Phí giao dịch", "Miễn phí")
                .setTextColor(Ui.color(this, R.color.success));
        Ui.addRow(getLayoutInflater(), rows, "Nội dung", req.note);
        Ui.addRow(getLayoutInflater(), rows, "Hình thức",
                bank.isInternal() ? "Chuyển nhanh 24/7" : "Chuyển nhanh Napas 247");

        // Hộp lưu ý: trên 10 triệu thì nhắc xác thực khuôn mặt
        LinearLayout box = findViewById(R.id.boxNote);
        ImageView ivNote = findViewById(R.id.ivNote);
        TextView tvNote = findViewById(R.id.tvNote);
        btnConfirm = findViewById(R.id.btnConfirm);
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

    /** Giữ idempotencyKey qua lần xoay màn hình (xem chỗ đọc lại trong onCreate). */
    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("idem", idempotencyKey);
    }

    /**
     * Mở bảng nhập PIN. Đúng PIN mới đi tiếp; sai 3 lần thì server khoá giao dịch 30 phút, khi đó báo cho người
     * dùng và đóng luôn màn xác nhận.
     */
    private void askPin() {
        String sub = "Xác nhận chuyển " + Format.money(req.amount) + " VND đến " + req.receiverName;
        PinSheet.show(this, sub, new PinSheet.Listener() {
            @Override
            public void onSuccess(String pinToken) {
                ConfirmTransferActivity.this.pinToken = pinToken;
                // Đã quét mặt đạt rồi (trường hợp server đòi nhập lại PIN) thì không bắt quét lại
                if (needFace && !req.faceVerified) {
                    faceVerify.launch(FaceVerifyActivity.intent(ConfirmTransferActivity.this, req));
                } else {
                    submit();
                }
            }

            @Override
            public void onLocked(String message) {
                new MaterialAlertDialogBuilder(ConfirmTransferActivity.this)
                        .setTitle("Tạm khoá giao dịch")
                        .setMessage(message)
                        .setPositiveButton("Đã hiểu", (d, w) -> finish())
                        .setCancelable(false)
                        .show();
            }
        });
    }

    /**
     * Gửi lệnh chuyển tiền. Thành công: cập nhật số dư trên máy bằng con số server trả về rồi sang màn biên lai.
     * Thất bại chia 4 loại:
     * - mất mạng: KHÔNG biết server đã nhận lệnh hay chưa, nên chỉ cho Thử lại với đúng idempotencyKey cũ;
     * - PIN_REQUIRED / FACE_REQUIRED: vé hết hạn hoặc đã dùng, mở lại bước tương ứng;
     * - còn lại (không đủ số dư, vượt hạn mức, tài khoản khoá...): sang màn thất bại, tiền chưa bị trừ.
     */
    private void submit() {
        Dto.TransferReq body = new Dto.TransferReq();
        body.bankCode = req.bankCode;
        body.accountNo = req.accountNo;
        body.amount = req.amount;
        body.note = req.note;
        body.faceVerified = req.faceVerified;
        body.pinToken = pinToken;
        body.faceToken = faceToken;
        body.idempotencyKey = idempotencyKey;

        setBusy(true);
        Api.call(this, Api.get().transfer(body), r -> {
            AccountStore.setBalance(r.balance);
            startActivity(TransferResultActivity.intent(this, req, r.transaction));
            setResult(RESULT_OK);
            finish();
        }, e -> {
            setBusy(false);
            if (e.isNetwork()) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Mất kết nối")
                        .setMessage("Chưa nhận được kết quả từ ngân hàng. Bấm Thử lại để gửi lại lệnh, "
                                + "giao dịch sẽ không bị trừ tiền 2 lần.")
                        .setNegativeButton("Huỷ", null)
                        .setPositiveButton("Thử lại", (d, w) -> submit())
                        .show();
            } else if (e.is("PIN_REQUIRED")) {
                askPin();
            } else if (e.is("FACE_REQUIRED")) {
                faceVerify.launch(FaceVerifyActivity.intent(this, req));
            } else {
                fail(e.code, e.message);
            }
        });
    }

    /** Khoá nút trong lúc chờ server để không bấm được 2 lần. */
    private void setBusy(boolean busy) {
        btnConfirm.setEnabled(!busy);
        btnConfirm.setText(busy ? "Đang chuyển tiền…" : (needFace ? "Tiếp tục xác thực khuôn mặt" : "Xác nhận"));
    }

    /**
     * Màn 25: chuyển tiền thất bại. Dùng màn kết quả chung (ResultActivity); nút "Thử lại" mở lại TransferActivity
     * với thông tin đã nhập (s.retry).
     */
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
