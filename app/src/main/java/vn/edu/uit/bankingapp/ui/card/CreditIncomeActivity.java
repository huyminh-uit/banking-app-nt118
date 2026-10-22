package vn.edu.uit.bankingapp.ui.card;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Cards;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.utils.Chips;
import vn.edu.uit.bankingapp.utils.Docs;
import vn.edu.uit.bankingapp.utils.Files;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.MoneyInput;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 67: thông tin tài chính khi đăng ký thẻ tín dụng. */
public class CreditIncomeActivity extends AppCompatActivity {

    private TextInputLayout tilJob, tilCompany, tilIncome;
    private TextInputEditText edtJob, edtCompany, edtIncome;
    private ChipGroup chipSalary;
    private View contractRow;

    private final ActivityResultLauncher<String> pickFile = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null && contractRow != null) {
                    Docs.markDone(contractRow, Files.describe(this, uri) + " · đã tải lên");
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
        setContentView(R.layout.activity_credit_income);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Đăng ký thẻ tín dụng");
        Steps.show(findViewById(R.id.main), 1, "Thu nhập", "Hạn mức", "Hoàn tất");

        tilJob = findViewById(R.id.tilJob);
        tilCompany = findViewById(R.id.tilCompany);
        tilIncome = findViewById(R.id.tilIncome);
        edtJob = findViewById(R.id.edtJob);
        edtCompany = findViewById(R.id.edtCompany);
        edtIncome = findViewById(R.id.edtIncome);
        chipSalary = findViewById(R.id.chipSalary);

        // Điền sẵn từ lịch sử nhận lương trong tài khoản, người dùng sửa lại nếu cần
        edtJob.setText("Nhân viên văn phòng");
        edtCompany.setText("Công ty TNHH Minh Phát");
        MoneyInput.attach(edtIncome, () -> tilIncome.setError(null));
        MoneyInput.set(edtIncome, 15_000_000L);
        edtJob.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilJob.setError(null)));
        edtCompany.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilCompany.setError(null)));
        Chips.single(chipSalary, new String[]{"Chuyển khoản", "Tiền mặt"}, 0, null);

        LinearLayout docs = findViewById(R.id.docs);
        Docs.add(docs, "sao-ke-luong-T7-T9.pdf", "1,2 MB · đã tải lên", true, null);
        contractRow = Docs.add(docs, "Hợp đồng lao động", "Không bắt buộc", false, () -> pickFile.launch("*/*"));

        findViewById(R.id.btnNext).setOnClickListener(v -> next());
    }

    private void next() {
        boolean ok = true;
        if (text(edtJob).isEmpty()) {
            tilJob.setError("Nhập nghề nghiệp");
            ok = false;
        }
        if (text(edtCompany).isEmpty()) {
            tilCompany.setError("Nhập nơi làm việc");
            ok = false;
        }
        long income = MoneyInput.value(edtIncome);
        if (income < Cards.MIN_CREDIT_INCOME) {
            tilIncome.setError("Thu nhập tối thiểu " + Format.money(Cards.MIN_CREDIT_INCOME) + " VND/tháng");
            ok = false;
        }
        if (!ok) return;
        next.launch(CreditLimitActivity.intent(this, income));
    }

    private String text(TextInputEditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }
}
