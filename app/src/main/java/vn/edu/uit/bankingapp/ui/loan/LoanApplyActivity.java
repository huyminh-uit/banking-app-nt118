package vn.edu.uit.bankingapp.ui.loan;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Loans;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.model.LoanRequest;
import vn.edu.uit.bankingapp.utils.Chips;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.MoneyInput;
import vn.edu.uit.bankingapp.utils.Options;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 73 (vay tiêu dùng), 79 (vay kinh doanh): bước 1 đăng ký vay. Chọn mục đích, số tiền, kỳ hạn; vay tiêu dùng
 * chọn thêm cách trả (dư nợ giảm dần / trả đều), vay kinh doanh chọn tài sản đảm bảo.
 * Màn này tạo ra đối tượng LoanRequest. Nó được chuyền qua các màn sau (thu nhập hoặc thông tin kinh doanh → xác
 * nhận), mỗi màn điền thêm phần của mình, tới màn xác nhận mới gửi lên server.
 */
public class LoanApplyActivity extends AppCompatActivity {

    static final String EXTRA_REQUEST = "request";

    private static final String[] PURPOSE_CONSUMER = {"Học tập", "Mua sắm", "Sửa nhà", "Du lịch", "Khác"};
    private static final String[] PURPOSE_BUSINESS = {"Nhập hàng", "Mở rộng cửa hàng", "Mua thiết bị", "Khác"};

    private Loans.Product product;
    private boolean business;
    private TextInputLayout tilAmount;
    private TextInputEditText edtAmount;
    private ChipGroup chipPurpose, chipTerm;
    private Options options;
    private int term;

    private final ActivityResultLauncher<Intent> next = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK);
                    finish();
                }
            });

    /**
     * Dùng chung 1 layout cho 2 loại vay. Khối lựa chọn bên dưới (Options) đổi nội dung theo loại: cách trả hoặc
     * tài sản đảm bảo. Số tiền và kỳ hạn lấy sẵn từ màn tính thử.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_loan_apply);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));

        product = Loans.product(getIntent().getStringExtra(LoanProductActivity.EXTRA_KEY),
                getIntent().getIntExtra(LoanProductActivity.EXTRA_TYPE, Loans.CONSUMER));
        business = product.type == Loans.BUSINESS;
        Ui.topBar(this, business ? "Đăng ký vay kinh doanh" : "Đăng ký vay tiêu dùng");
        Steps.show(findViewById(R.id.main), 1, "Khoản vay", business ? "Kinh doanh" : "Hồ sơ", "Xác nhận");

        chipPurpose = findViewById(R.id.chipPurpose);
        Chips.single(chipPurpose, business ? PURPOSE_BUSINESS : PURPOSE_CONSUMER, 0, null);

        tilAmount = findViewById(R.id.tilAmount);
        edtAmount = findViewById(R.id.edtAmount);
        chipTerm = findViewById(R.id.chipTerm);
        term = getIntent().getIntExtra(LoanProductActivity.EXTRA_TERM, product.defaultTerm);
        String[] labels = new String[product.terms.length];
        for (int i = 0; i < labels.length; i++) labels[i] = product.terms[i] + " tháng";
        Chips.single(chipTerm, labels, term, i -> {
            term = i;
            updateOptions();
        });

        LinearLayout optionsBox = findViewById(R.id.options);
        if (business) {
            ((TextView) findViewById(R.id.tvOptionsLabel)).setText("Tài sản đảm bảo");
            options = new Options(optionsBox,
                    new String[]{"Không cần (tín chấp)", "Sổ tiết kiệm tại Banking App", "Bất động sản"},
                    new String[]{"Áp dụng cho khoản vay đến 300 triệu",
                            "Lãi suất ưu đãi hơn " + Loans.rateText(Loans.SAVINGS_DISCOUNT),
                            "Thẩm định tại nơi, vay đến 1 tỷ"}, 0);
            options.onChange(i -> tilAmount.setError(null));
            findViewById(R.id.tvAccountLabel).setVisibility(View.GONE);
            findViewById(R.id.tilAccount).setVisibility(View.GONE);
        } else {
            options = new Options(optionsBox, new String[]{"Dư nợ giảm dần", "Trả đều hằng tháng"},
                    new String[]{"", ""}, 0);
            ((TextView) findViewById(R.id.edtAccount)).setText(AccountStore.accountDisplay() + " · " + AccountStore.ownerName());
        }

        MoneyInput.attach(edtAmount, () -> {
            tilAmount.setError(null);
            updateOptions();
        });
        MoneyInput.set(edtAmount, getIntent().getLongExtra(LoanProductActivity.EXTRA_AMOUNT, product.defaultAmount));

        findViewById(R.id.btnNext).setOnClickListener(v -> next());
    }

    /** Vay tiêu dùng: cập nhật số tiền trả ở 2 ô "Cách trả nợ". */
    private void updateOptions() {
        if (business || options == null) return;
        long amount = MoneyInput.value(edtAmount);
        if (amount < product.min || amount > product.max) {
            options.setSub(0, "Kỳ đầu cao nhất, giảm dần mỗi tháng");
            options.setSub(1, "Mỗi tháng trả cùng một số tiền");
            return;
        }
        int months = product.terms[term];
        List<Loans.Row> rows = Loans.schedule(amount, months, product.rate, false, Loans.firstDue());
        options.setSub(0, "Kỳ đầu " + Format.money(rows.get(0).total) + " VND, giảm dần mỗi tháng");
        long equal = Math.round(Loans.payment(amount, months, product.rate) / 1000) * 1000;
        options.setSub(1, "Mỗi tháng " + Format.money(equal) + " VND");
    }

    /**
     * Kiểm tra hạn mức rồi tạo LoanRequest. Hai quy tắc riêng của vay kinh doanh: vay tín chấp (không tài sản đảm
     * bảo) tối đa 300 triệu, và thế chấp bằng sổ tiết kiệm thì lãi suất được giảm 1,5%/năm.
     */
    private void next() {
        long amount = MoneyInput.value(edtAmount);
        if (amount < product.min || amount > product.max) {
            tilAmount.setError("Số tiền vay từ " + Format.money(product.min) + " đến " + Format.money(product.max) + " VND");
            return;
        }
        if (business && options.selected() == 0 && amount > Loans.UNSECURED_MAX) {
            tilAmount.setError("Vay tín chấp tối đa " + Format.money(Loans.UNSECURED_MAX)
                    + " VND. Chọn tài sản đảm bảo để vay cao hơn.");
            return;
        }

        LoanRequest req = new LoanRequest();
        req.type = product.type;
        req.productKey = product.key;
        String[] purposes = business ? PURPOSE_BUSINESS : PURPOSE_CONSUMER;
        req.purpose = purposes[Math.max(0, Chips.selected(chipPurpose))];
        req.amount = amount;
        req.months = product.terms[term];
        if (business) {
            req.collateral = options.selected();
            req.equalPayment = false;
            req.rate = product.rate - (req.collateral == 1 ? Loans.SAVINGS_DISCOUNT : 0);
            next.launch(new Intent(this, BusinessInfoActivity.class).putExtra(EXTRA_REQUEST, req));
        } else {
            req.equalPayment = options.selected() == 1;
            req.rate = product.rate;
            next.launch(new Intent(this, LoanIncomeActivity.class).putExtra(EXTRA_REQUEST, req));
        }
    }
}
