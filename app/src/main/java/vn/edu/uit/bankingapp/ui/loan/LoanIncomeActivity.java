package vn.edu.uit.bankingapp.ui.loan;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.model.LoanRequest;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.utils.Docs;
import vn.edu.uit.bankingapp.utils.Files;
import vn.edu.uit.bankingapp.utils.MoneyInput;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 74: hồ sơ thu nhập khi vay tiêu dùng. */
public class LoanIncomeActivity extends AppCompatActivity {

    private LoanRequest req;
    private TextInputLayout tilJob, tilIncome, tilReference;
    private TextInputEditText edtJob, edtIncome, edtReference;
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
        setContentView(R.layout.activity_loan_income);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Đăng ký vay tiêu dùng");
        Steps.show(findViewById(R.id.main), 2, "Khoản vay", "Hồ sơ", "Xác nhận");

        req = (LoanRequest) getIntent().getSerializableExtra(LoanApplyActivity.EXTRA_REQUEST);
        if (req == null) {
            finish();
            return;
        }

        tilJob = findViewById(R.id.tilJob);
        tilIncome = findViewById(R.id.tilIncome);
        tilReference = findViewById(R.id.tilReference);
        edtJob = findViewById(R.id.edtJob);
        edtIncome = findViewById(R.id.edtIncome);
        edtReference = findViewById(R.id.edtReference);

        // AI đọc sao kê lương để điền sẵn, người dùng kiểm tra lại
        edtJob.setText("Nhân viên văn phòng");
        MoneyInput.attach(edtIncome, () -> tilIncome.setError(null));
        MoneyInput.set(edtIncome, 15_000_000L);
        edtReference.setHint("Họ tên · số điện thoại người thân");
        edtJob.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilJob.setError(null)));
        edtReference.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilReference.setError(null)));

        LinearLayout docs = findViewById(R.id.docs);
        Docs.add(docs, "Căn cước công dân", "Đã xác thực eKYC", true, null);
        Docs.add(docs, "Sao kê lương 3 tháng", "sao-ke-T7-T9.pdf · đã tải lên", true, null);
        contractRow = Docs.add(docs, "Hợp đồng lao động", "Không bắt buộc", false, () -> pickFile.launch("*/*"));

        findViewById(R.id.btnNext).setOnClickListener(v -> next());
    }

    private void next() {
        boolean ok = true;
        String job = text(edtJob), reference = text(edtReference);
        long income = MoneyInput.value(edtIncome);
        if (job.isEmpty()) {
            tilJob.setError("Nhập nghề nghiệp");
            ok = false;
        }
        if (income <= 0) {
            tilIncome.setError("Nhập thu nhập hằng tháng");
            ok = false;
        }
        if (reference.length() < 5 || Ui.digits(reference).length() < 10) {
            tilReference.setError("Nhập họ tên và số điện thoại người tham chiếu");
            ok = false;
        }
        if (!ok) return;
        req.job = job;
        req.income = income;
        req.reference = reference;
        next.launch(new Intent(this, LoanConfirmActivity.class).putExtra(LoanApplyActivity.EXTRA_REQUEST, req));
    }

    private String text(TextInputEditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }
}
