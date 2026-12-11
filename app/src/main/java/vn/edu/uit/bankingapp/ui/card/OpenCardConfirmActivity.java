package vn.edu.uit.bankingapp.ui.card;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Cards;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 64 → 65 → 66: xem lại thông tin thẻ sắp mở, tick đồng ý điều khoản, nhập PIN rồi gọi server mở thẻ (POST
 * /cards). Thành công thì sang màn kết quả có hình thẻ mới.
 */
public class OpenCardConfirmActivity extends AppCompatActivity {

    private static final String EXTRA_PHYSICAL = "physical";
    private static final String EXTRA_NAME = "name";
    private static final String EXTRA_ADDRESS = "address";

    /** Nhận thông tin đã nhập ở màn 63. */
    public static Intent intent(Context c, String key, boolean physical, String name, String address) {
        return new Intent(c, OpenCardConfirmActivity.class)
                .putExtra(CardProductActivity.EXTRA_KEY, key)
                .putExtra(EXTRA_PHYSICAL, physical)
                .putExtra(EXTRA_NAME, name)
                .putExtra(EXTRA_ADDRESS, address);
    }

    private Cards.Type type;
    private boolean physical;
    private String address;

    /** Hiện thẻ mẫu với tên vừa nhập và các dòng xác nhận. Nút Xác nhận chỉ bật khi đã tick đồng ý. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_open_card_confirm);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Xác nhận mở thẻ");
        Steps.show(findViewById(R.id.main), 2, "Thông tin", "Xác nhận", "Hoàn tất");

        type = Cards.get(getIntent().getStringExtra(CardProductActivity.EXTRA_KEY));
        physical = getIntent().getBooleanExtra(EXTRA_PHYSICAL, true);
        String name = getIntent().getStringExtra(EXTRA_NAME);
        address = getIntent().getStringExtra(EXTRA_ADDRESS);

        CardFaceView face = findViewById(R.id.cardFace);
        face.setType(type);
        face.setHolder(name);

        LinearLayout rows = findViewById(R.id.rows);
        Ui.addRow(getLayoutInflater(), rows, "Loại thẻ", type.name);
        Ui.addRow(getLayoutInflater(), rows, "Hình thức", physical ? "Phi vật lý + vật lý" : "Chỉ phi vật lý");
        Ui.addRow(getLayoutInflater(), rows, "Tên in trên thẻ", name);
        Ui.addRow(getLayoutInflater(), rows, "Tài khoản liên kết", AccountStore.accountDisplay());
        if (physical) Ui.addRow(getLayoutInflater(), rows, "Nhận thẻ tại", address);
        Ui.addRow(getLayoutInflater(), rows, "Phí phát hành", "Miễn phí").setTextColor(Ui.color(this, R.color.success));
        Ui.addRow(getLayoutInflater(), rows, "Phí thường niên", type.annualFeeText());

        MaterialCheckBox agree = findViewById(R.id.chkAgree);
        MaterialButton btn = findViewById(R.id.btnNext);
        btn.setEnabled(false);
        agree.setOnCheckedChangeListener((b, on) -> btn.setEnabled(on));
        btn.setOnClickListener(v -> askPin());
    }

    /** Nhập đúng PIN thì mở thẻ. Lỗi từ server đã được Cards.open hiện Toast. */
    private void askPin() {
        PinSheet.show(this, "Xác nhận mở " + type.fullName, new PinSheet.Listener() {
            @Override
            public void onSuccess(String pinToken) {
                btnBusy(true);
                Cards.open(OpenCardConfirmActivity.this, type.key, physical, pinToken, ok -> {
                    btnBusy(false);
                    if (ok) done();
                });
            }

            @Override
            public void onLocked(String message) {
                new MaterialAlertDialogBuilder(OpenCardConfirmActivity.this)
                        .setTitle("Tạm khoá xác thực")
                        .setMessage("Bạn đã nhập sai mã PIN 3 lần. Vui lòng thử lại sau 30 phút.")
                        .setPositiveButton("Đã hiểu", null)
                        .show();
            }
        });
    }

    /** Khoá nút trong lúc chờ server. */
    private void btnBusy(boolean busy) {
        MaterialButton btn = findViewById(R.id.btnNext);
        btn.setEnabled(!busy);
        btn.setText(busy ? "Đang mở thẻ…" : "Xác nhận");
    }

    /**
     * Màn 66: mở thẻ thành công. Dùng ResultActivity với hình thẻ; nút phụ mở thẳng màn chi tiết thẻ (truyền tên
     * lớp qua openClass).
     * setResult(RESULT_OK) để màn 63 và màn giới thiệu thẻ phía sau tự đóng theo.
     */
    private void done() {

        ResultActivity.Spec s = new ResultActivity.Spec();
        s.title = "Mở thẻ thành công";
        String city = address == null ? "" : address.split(",")[0].trim();
        s.desc = physical
                ? "Thẻ phi vật lý đã sẵn sàng để thanh toán online. Thẻ vật lý sẽ được giao đến "
                + city + " trong 5–7 ngày làm việc."
                : "Thẻ phi vật lý đã sẵn sàng để thanh toán online và chạm điện thoại.";
        s.cardKey = type.key;
        s.row("Số thẻ", type.number(false))
                .row("Hiệu lực đến", Cards.expiry(type.key))
                .row("Trạng thái", "Đã kích hoạt");
        s.note = "Đặt mã PIN thẻ tại ATM hoặc trong mục Chi tiết thẻ trước khi rút tiền.";
        s.noteInfo = true;
        s.secondaryText = "Xem chi tiết thẻ";
        s.secondaryTonal = true;
        s.secondaryAction = ResultActivity.ACTION_OPEN;
        s.openClass = CardDetailActivity.class.getName();
        s.openKey = CardProductActivity.EXTRA_KEY;
        s.openValue = type.key;
        s.primaryText = "Về trang chủ";
        s.primaryAction = ResultActivity.ACTION_HOME;
        ResultActivity.open(this, s);

        setResult(RESULT_OK);
        finish();
    }
}
