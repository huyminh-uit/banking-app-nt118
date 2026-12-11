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
import vn.edu.uit.bankingapp.utils.DocUpload;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.MoneyInput;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 67: bước 1 đăng ký thẻ tín dụng. Khai nghề nghiệp, nơi làm việc, thu nhập, cách nhận lương và tải lên giấy
 * tờ chứng minh thu nhập (sao kê lương bắt buộc, hợp đồng lao động không bắt buộc).
 * Giấy tờ được tải lên server ngay khi chọn (DocUpload), màn này chỉ chuyển các mã giấy tờ sang bước sau.
 */
public class CreditIncomeActivity extends AppCompatActivity {

    private TextInputLayout tilJob, tilCompany, tilIncome;
    private TextInputEditText edtJob, edtCompany, edtIncome;
    private ChipGroup chipSalary;

    private DocUpload salaryDoc, contractDoc;
    private DocUpload picking;   // dòng giấy tờ đang chờ người dùng chọn file

    /**
     * Trình chọn file của Android. Màn có 2 dòng giấy tờ nhưng chỉ dùng chung 1 launcher, nên biến picking nhớ
     * dòng nào đang chờ để trả file về đúng dòng.
     */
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

    /** Gắn các ô nhập (gõ lại thì xoá lỗi đỏ) và tạo 2 dòng giấy tờ. */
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

        MoneyInput.attach(edtIncome, () -> tilIncome.setError(null));
        edtJob.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilJob.setError(null)));
        edtCompany.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilCompany.setError(null)));
        Chips.single(chipSalary, new String[]{"Chuyển khoản", "Tiền mặt"}, 0, null);

        LinearLayout docs = findViewById(R.id.docs);
        salaryDoc = new DocUpload(this, docs, "salary", "Sao kê lương 3 tháng gần nhất", true, () -> pick(salaryDoc));
        contractDoc = new DocUpload(this, docs, "contract", "Hợp đồng lao động", false, () -> pick(contractDoc));

        findViewById(R.id.btnNext).setOnClickListener(v -> next());
    }

    /**
     * Kiểm tra đủ thông tin, thu nhập đạt mức tối thiểu 5 triệu/tháng và giấy tờ bắt buộc đã tải xong, rồi sang
     * bước chọn hạn mức.
     */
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
        if (!ok || !DocUpload.ready(this, salaryDoc, contractDoc)) return;
        String source = Chips.selected(chipSalary) == 0 ? "Chuyển khoản" : "Tiền mặt";
        next.launch(CreditLimitActivity.intent(this, income, text(edtJob) + " · " + text(edtCompany), source,
                DocUpload.ids(salaryDoc, contractDoc)));
    }

    /** Ghi nhớ dòng đang chọn rồi mở trình chọn file (chỉ hiện PDF và ảnh). */
    private void pick(DocUpload doc) {
        picking = doc;
        pickFile.launch(DocUpload.MIME_TYPES);
    }

    /** Chữ trong ô nhập, đã cắt khoảng trắng. */
    private String text(TextInputEditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }
}
