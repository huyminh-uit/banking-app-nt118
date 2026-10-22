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
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.MockData;
import vn.edu.uit.bankingapp.data.model.LoanRequest;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.utils.Chips;
import vn.edu.uit.bankingapp.utils.Docs;
import vn.edu.uit.bankingapp.utils.Files;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.MoneyInput;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 80: thông tin hộ kinh doanh khi vay kinh doanh. */
public class BusinessInfoActivity extends AppCompatActivity {

    private static final long MIN_REVENUE = 30_000_000L;
    /** Gợi ý tạm: vay tối đa khoảng 3 tháng doanh thu (sau này AI phân tích dòng tiền thật). */
    private static final int REVENUE_MONTHS = 3;

    private LoanRequest req;
    private TextInputLayout tilBizName, tilField, tilTax, tilRevenue;
    private TextInputEditText edtBizName, edtField, edtTax, edtRevenue;
    private ChipGroup chipAge;
    private TextView tvAi;
    private View leaseRow;

    private final ActivityResultLauncher<String> pickFile = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null && leaseRow != null) {
                    Docs.markDone(leaseRow, Files.describe(this, uri) + " · đã tải lên");
                }
            });

    private final ActivityResultLauncher<Intent> next = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK);
                    finish();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_business_info);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Đăng ký vay kinh doanh");
        Steps.show(findViewById(R.id.main), 2, "Khoản vay", "Kinh doanh", "Xác nhận");

        req = (LoanRequest) getIntent().getSerializableExtra(LoanApplyActivity.EXTRA_REQUEST);
        if (req == null) {
            finish();
            return;
        }

        tilBizName = findViewById(R.id.tilBizName);
        tilField = findViewById(R.id.tilField);
        tilTax = findViewById(R.id.tilTax);
        tilRevenue = findViewById(R.id.tilRevenue);
        edtBizName = findViewById(R.id.edtBizName);
        edtField = findViewById(R.id.edtField);
        edtTax = findViewById(R.id.edtTax);
        edtRevenue = findViewById(R.id.edtRevenue);
        chipAge = findViewById(R.id.chipAge);
        tvAi = findViewById(R.id.tvAi);

        edtBizName.setText("Hộ kinh doanh " + capitalize(MockData.OWNER_NAME));
        edtField.setText("Kinh doanh ăn uống");
        edtTax.setText("0318 765 432");
        MoneyInput.attach(edtRevenue, () -> {
            tilRevenue.setError(null);
            updateAi();
        });
        MoneyInput.set(edtRevenue, 80_000_000L);
        edtBizName.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilBizName.setError(null)));
        edtField.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilField.setError(null)));
        edtTax.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilTax.setError(null)));
        Chips.single(chipAge, new String[]{"Dưới 6 tháng", "6–12 tháng", "Trên 1 năm"}, 2, null);

        LinearLayout docs = findViewById(R.id.docs);
        Docs.add(docs, "Giấy đăng ký hộ kinh doanh", "gcn-dkhkd.jpg · đã tải lên", true, null);
        Docs.add(docs, "Sao kê bán hàng 6 tháng", "Lấy tự động từ TK " + MockData.ACCOUNT_NUMBER, true, null);
        leaseRow = Docs.add(docs, "Hợp đồng thuê mặt bằng", "Không bắt buộc", false, () -> pickFile.launch("*/*"));

        findViewById(R.id.btnNext).setOnClickListener(v -> next());
        updateAi();
    }

    /** "VƯƠNG HUY MINH" -> "Vương Huy Minh" */
    private static String capitalize(String upper) {
        StringBuilder sb = new StringBuilder();
        for (String w : upper.toLowerCase(Ui.VI).split("\\s+")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(w.substring(0, 1).toUpperCase(Ui.VI)).append(w.substring(1));
        }
        return sb.toString();
    }

    private void updateAi() {
        if (tvAi == null || req == null) return;
        long revenue = MoneyInput.value(edtRevenue);
        long suggest = revenue * REVENUE_MONTHS;
        if (revenue <= 0) {
            tvAi.setText("Nhập doanh thu để AI đánh giá dòng tiền bán hàng.");
        } else if (suggest >= req.amount) {
            tvAi.setText("AI phân tích dòng tiền bán hàng qua tài khoản: doanh thu ổn định, phù hợp hạn mức "
                    + MoneyInput.shortText(req.amount) + ".");
        } else {
            tvAi.setText("AI phân tích dòng tiền bán hàng qua tài khoản: doanh thu hiện tại phù hợp hạn mức khoảng "
                    + MoneyInput.shortText(suggest / 10_000_000 * 10_000_000) + ", hồ sơ có thể được duyệt thấp hơn số tiền đề nghị.");
        }
    }

    private void next() {
        boolean ok = true;
        if (text(edtBizName).isEmpty()) {
            tilBizName.setError("Nhập tên hộ kinh doanh");
            ok = false;
        }
        if (text(edtField).isEmpty()) {
            tilField.setError("Nhập ngành nghề");
            ok = false;
        }
        String tax = Ui.digits(text(edtTax));
        if (tax.length() != 10 && tax.length() != 13) {
            tilTax.setError("MST gồm 10 hoặc 13 số");
            ok = false;
        }
        long revenue = MoneyInput.value(edtRevenue);
        if (revenue < MIN_REVENUE) {
            tilRevenue.setError("Tối thiểu " + Format.money(MIN_REVENUE));
            ok = false;
        }
        if (!ok) return;
        if (Chips.selected(chipAge) == 0) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Chưa đủ điều kiện")
                    .setMessage("Vay kinh doanh yêu cầu hộ kinh doanh hoạt động từ 6 tháng trở lên. "
                            + "Bạn có thể tham khảo Vay tiêu dùng tín chấp.")
                    .setPositiveButton("Đã hiểu", null)
                    .show();
            return;
        }
        req.bizName = text(edtBizName);
        req.bizField = text(edtField);
        req.taxCode = text(edtTax);
        req.revenue = revenue;
        next.launch(new Intent(this, LoanConfirmActivity.class).putExtra(LoanApplyActivity.EXTRA_REQUEST, req));
    }

    private String text(TextInputEditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }
}
