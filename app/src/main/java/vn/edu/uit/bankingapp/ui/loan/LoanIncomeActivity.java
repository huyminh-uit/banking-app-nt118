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
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.model.LoanRequest;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.utils.DocUpload;
import vn.edu.uit.bankingapp.utils.Docs;
import vn.edu.uit.bankingapp.utils.MoneyInput;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 74: bước 2 của vay tiêu dùng. Khai nghề nghiệp, thu nhập, người tham chiếu và tải giấy tờ chứng minh thu
 * nhập (sao kê lương bắt buộc, hợp đồng lao động không bắt buộc).
 */
public class LoanIncomeActivity extends AppCompatActivity {

    private LoanRequest req;
    private TextInputLayout tilJob, tilIncome, tilReference;
    private TextInputEditText edtJob, edtIncome, edtReference;
    private DocUpload salaryDoc, contractDoc;
    private DocUpload picking;   // dòng giấy tờ đang chờ người dùng chọn file

    /** Trình chọn file dùng chung cho 2 dòng giấy tờ, biến picking nhớ dòng nào đang chờ. */
    private final ActivityResultLauncher<String[]> pickFile = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null && picking != null) picking.onPicked(uri);
            });

    private final ActivityResultLauncher<Intent> next = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK);
                    finish();
                }
            });

    /**
     * Gắn các ô nhập và danh sách giấy tờ. Dòng CCCD chỉ báo tình trạng eKYC của tài khoản, không tải file ở đây.
     */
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

        MoneyInput.attach(edtIncome, () -> tilIncome.setError(null));
        edtReference.setHint("Họ tên · số điện thoại người thân");
        edtJob.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilJob.setError(null)));
        edtReference.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilReference.setError(null)));

        LinearLayout docs = findViewById(R.id.docs);
        boolean verified = "verified".equals(AccountStore.ekycStatus());
        Docs.add(docs, "Căn cước công dân", verified ? "Đã xác thực eKYC" : "Chưa xác thực · làm ở Cá nhân → Xác thực CCCD", verified, null);
        salaryDoc = new DocUpload(this, docs, "salary", "Sao kê lương 3 tháng gần nhất", true, () -> pick(salaryDoc));
        contractDoc = new DocUpload(this, docs, "contract", "Hợp đồng lao động", false, () -> pick(contractDoc));

        findViewById(R.id.btnNext).setOnClickListener(v -> next());
    }

    /**
     * Kiểm tra thông tin (người tham chiếu phải có cả tên lẫn số điện thoại 10 số) và giấy tờ, ghi vào LoanRequest
     * rồi sang màn xác nhận.
     */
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
        if (!ok || !DocUpload.ready(this, salaryDoc, contractDoc)) return;
        req.documentIds = DocUpload.ids(salaryDoc, contractDoc);
        req.job = job;
        req.income = income;
        req.reference = reference;
        next.launch(new Intent(this, LoanConfirmActivity.class).putExtra(LoanApplyActivity.EXTRA_REQUEST, req));
    }

    /** Ghi nhớ dòng đang chọn rồi mở trình chọn file. */
    private void pick(DocUpload doc) {
        picking = doc;
        pickFile.launch(DocUpload.MIME_TYPES);
    }

    /** Chữ trong ô nhập, đã cắt khoảng trắng. */
    private String text(TextInputEditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }
}
