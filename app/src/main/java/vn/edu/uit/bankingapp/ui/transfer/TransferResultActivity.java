package vn.edu.uit.bankingapp.ui.transfer;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.materialswitch.MaterialSwitch;

import java.time.format.DateTimeFormatter;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Banks;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Receipts;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 24 / 95: chuyển tiền thành công. Hiện biên nhận từ giao dịch server vừa trả về (mã giao dịch, số dư sau giao
 * dịch) và cho lưu người nhận vào danh bạ.
 * Chuyển thất bại thì không vào màn này mà vào ResultActivity.
 */
public class TransferResultActivity extends AppCompatActivity {

    private static final String EXTRA_REQ = "req";
    private static final String EXTRA_TX = "tx";

    /** req là thông tin người dùng đã nhập, tx là giao dịch server ghi nhận. */
    public static Intent intent(Context c, TransferRequest req, Transaction tx) {
        return new Intent(c, TransferResultActivity.class).putExtra(EXTRA_REQ, req).putExtra(EXTRA_TX, tx);
    }

    private TransferRequest req;
    private View cardSave;
    private MaterialSwitch swSave;
    private boolean saved = false;

    /**
     * Hiện biên nhận và gắn các nút. Ô "Lưu người nhận" chỉ hiện khi người này chưa có trong danh bạ (phải hỏi
     * server nên ban đầu ẩn).
     * Việc lưu danh bạ không làm ngay lúc gạt công tắc mà đợi tới khi rời màn (saveIfNeeded), vì người dùng có thể
     * gạt bật rồi lại tắt. Có 3 lối rời màn: nút Chuyển tiếp, nút Về trang chủ và phím Back, cả 3 đều phải gọi
     * saveIfNeeded.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_transfer_result);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.content), findViewById(R.id.bottomBar));

        req = (TransferRequest) getIntent().getSerializableExtra(EXTRA_REQ);
        Transaction tx = (Transaction) getIntent().getSerializableExtra(EXTRA_TX);
        if (req == null || tx == null) {
            finish();
            return;
        }
        Banks.Bank bank = Banks.find(req.bankCode);

        String time = tx.time().format(DateTimeFormatter.ofPattern("HH:mm · EEEE, dd/MM/yyyy", Ui.VI));
        String txCode = tx.code;
        String amount = Format.money(tx.amount) + " VND";

        ((TextView) findViewById(R.id.tvAmount)).setText(amount);
        ((TextView) findViewById(R.id.tvTime)).setText(time);

        LinearLayout rows = findViewById(R.id.rows);
        Ui.addRow(getLayoutInflater(), rows, "Người nhận", req.receiverName);
        Ui.addRow(getLayoutInflater(), rows, "Số tài khoản", Ui.groupAccount(req.accountNo));
        Ui.addRow(getLayoutInflater(), rows, "Ngân hàng", bank.shortName);
        Ui.addRow(getLayoutInflater(), rows, "Nội dung", tx.note);
        Ui.addRow(getLayoutInflater(), rows, "Mã giao dịch", txCode);
        Ui.addRow(getLayoutInflater(), rows, "Số dư sau giao dịch", Format.money(tx.balanceAfter) + " VND");

        findViewById(R.id.cardFace).setVisibility(req.faceVerified ? View.VISIBLE : View.GONE);

        cardSave = findViewById(R.id.cardSave);
        swSave = findViewById(R.id.swSave);
        // Đã có trong danh bạ thì ẩn ô "Lưu người nhận"
        cardSave.setVisibility(View.GONE);
        Api.call(this, Api.get().recipients(), list -> {
            for (Dto.Recipient r : list) {
                if (r.accountNo.equals(req.accountNo) && r.bankCode.equals(req.bankCode)) return;
            }
            cardSave.setVisibility(View.VISIBLE);
        }, e -> { });

        findViewById(R.id.btnShare).setOnClickListener(v -> {
            String text = "Chuyển tiền thành công " + amount
                    + "\nNgười nhận: " + req.receiverName + " (" + bank.shortName + ")"
                    + "\nNội dung: " + tx.note
                    + "\nMã giao dịch: " + txCode
                    + "\nThời gian: " + time;
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(send, "Chia sẻ giao dịch"));
        });
        View actions = (View) findViewById(R.id.btnShare).getParent();
        findViewById(R.id.btnReceipt).setOnClickListener(v ->
                Receipts.save(this, findViewById(R.id.content), "BienLai_" + txCode, cardSave, actions));

        findViewById(R.id.btnNew).setOnClickListener(v -> {
            saveIfNeeded();
            TransferActivity.open(this, null);
            finish();
        });
        findViewById(R.id.btnHome).setOnClickListener(v -> {
            saveIfNeeded();
            finish();
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                saveIfNeeded();
                finish();
            }
        });
    }

    /**
     * Thêm người nhận vào danh bạ nếu công tắc đang bật. Gọi API không gắn với màn hình (màn này sắp đóng), và
     * dùng ApplicationContext cho Toast vì lúc có kết quả thì Activity đã bị huỷ.
     */
    private void saveIfNeeded() {
        if (saved || cardSave.getVisibility() != View.VISIBLE || !swSave.isChecked()) return;
        saved = true;
        String name = req.receiverName;
        Api.call(Api.get().saveRecipient(new Dto.Recipient(req.accountNo, req.bankCode)),
                r -> Toast.makeText(getApplicationContext(), "Đã lưu " + name + " vào danh bạ", Toast.LENGTH_SHORT).show(),
                Api.toast(this));
    }
}
