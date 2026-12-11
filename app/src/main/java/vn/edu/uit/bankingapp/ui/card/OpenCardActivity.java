package vn.edu.uit.bankingapp.ui.card;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Cards;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.Profile;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Options;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 63: bước 1 mở thẻ ghi nợ. Chọn loại thẻ, hình thức phát hành (có thẻ nhựa hay chỉ thẻ phi vật lý), tên in
 * trên thẻ và địa chỉ nhận thẻ.
 * Màn này chưa gọi server, chỉ gom thông tin rồi chuyển sang màn xác nhận. Thẻ tín dụng đi luồng khác
 * (CreditIncomeActivity) vì phải thẩm định.
 */
public class OpenCardActivity extends AppCompatActivity {

    /** key là loại thẻ muốn mở. */
    public static Intent intent(Context c, String key) {
        return new Intent(c, OpenCardActivity.class).putExtra(CardProductActivity.EXTRA_KEY, key);
    }

    private Cards.Type type;
    private Options options;
    private TextInputLayout tilName, tilAddress;
    private TextInputEditText edtName, edtAddress;

    private final ActivityResultLauncher<Intent> confirm = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK);
                    finish();
                }
            });

    /**
     * Điền sẵn tên in trên thẻ (tên chủ tài khoản viết hoa không dấu, tối đa 21 ký tự cho vừa mặt thẻ) và địa chỉ
     * trong hồ sơ. Chọn "Chỉ thẻ phi vật lý" thì ẩn phần địa chỉ.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_open_card);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Mở thẻ ghi nợ");
        Steps.show(findViewById(R.id.main), 1, "Thông tin", "Xác nhận", "Hoàn tất");

        String key = getIntent().getStringExtra(CardProductActivity.EXTRA_KEY);
        bindType(Cards.get(key == null ? Cards.VISA : key));
        findViewById(R.id.tvChange).setOnClickListener(v -> changeType());

        options = new Options(findViewById(R.id.options),
                new String[]{"Thẻ phi vật lý + thẻ vật lý", "Chỉ thẻ phi vật lý"},
                new String[]{"Dùng ngay trên điện thoại, thẻ cứng giao tận nhà sau 5–7 ngày làm việc",
                        "Dùng ngay để thanh toán online và chạm điện thoại"}, 0);

        tilName = findViewById(R.id.tilName);
        tilAddress = findViewById(R.id.tilAddress);
        edtName = findViewById(R.id.edtName);
        edtAddress = findViewById(R.id.edtAddress);
        edtName.setFilters(new InputFilter[]{new InputFilter.AllCaps(), new InputFilter.LengthFilter(21)});
        edtName.setText(Ui.norm(AccountStore.ownerName()).toUpperCase(Ui.VI));
        edtAddress.setText(Profile.address());
        ((TextView) findViewById(R.id.edtAccount)).setText(
                AccountStore.accountDisplay() + " · " + Format.money(AccountStore.balance()) + " VND");

        // Chỉ thẻ phi vật lý thì không cần địa chỉ nhận thẻ
        options.onChange(i -> {
            int vis = i == 0 ? View.VISIBLE : View.GONE;
            findViewById(R.id.tvAddressLabel).setVisibility(vis);
            tilAddress.setVisibility(vis);
        });
        edtName.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilName.setError(null)));
        edtAddress.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilAddress.setError(null)));

        findViewById(R.id.btnNext).setOnClickListener(v -> next());
    }

    /** Hiện loại thẻ đang chọn: hình thu nhỏ, tên, phí thường niên. */
    private void bindType(Cards.Type t) {
        type = t;
        CardFaceView mini = findViewById(R.id.cardMini);
        mini.setMini(true);
        mini.setType(t);
        ((TextView) findViewById(R.id.tvCardName)).setText(t.fullName);
        ((TextView) findViewById(R.id.tvCardFee)).setText(t.annualFee == 0 ? "Miễn phí thường niên"
                : "Phí thường niên " + t.annualFeeText());
    }

    /** "Đổi": chọn loại thẻ ghi nợ khác mà người dùng chưa có. */
    private void changeType() {
        List<Cards.Type> others = new ArrayList<>();
        for (Cards.Type t : Cards.ALL) {
            if (!t.credit && !t.key.equals(type.key) && !Cards.isOwned(this, t.key)) others.add(t);
        }
        if (others.isEmpty()) {
            Toast.makeText(this, "Bạn đã có các loại thẻ ghi nợ còn lại", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[others.size()];
        for (int i = 0; i < names.length; i++) names[i] = others.get(i).fullName;
        new MaterialAlertDialogBuilder(this)
                .setTitle("Chọn loại thẻ")
                .setItems(names, (d, which) -> bindType(others.get(which)))
                .show();
    }

    /** Kiểm tra tên và địa chỉ (địa chỉ chỉ bắt buộc khi có thẻ nhựa) rồi sang màn xác nhận. */
    private void next() {
        String name = Ui.norm(text(edtName)).toUpperCase(Ui.VI).replaceAll("\\s+", " ").trim();
        if (name.length() < 3) {
            tilName.setError("Nhập tên in trên thẻ");
            return;
        }
        boolean physical = options.selected() == 0;
        String address = text(edtAddress).trim();
        if (physical && address.length() < 5) {
            tilAddress.setError("Nhập địa chỉ nhận thẻ");
            return;
        }
        confirm.launch(OpenCardConfirmActivity.intent(this, type.key, physical, name, physical ? address : ""));
    }

    /** Chữ trong ô nhập. */
    private String text(TextInputEditText e) {
        return e.getText() == null ? "" : e.getText().toString();
    }
}
