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
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.model.LoanRequest;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.utils.Chips;
import vn.edu.uit.bankingapp.utils.DocUpload;
import vn.edu.uit.bankingapp.utils.Docs;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.MoneyInput;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 80: bước 2 của vay kinh doanh. Khai thông tin hộ kinh doanh (tên, ngành nghề, mã số thuế, doanh thu tháng,
 * thời gian hoạt động) và tải giấy tờ: giấy đăng ký hộ kinh doanh bắt buộc, hợp đồng thuê mặt bằng không bắt buộc.
 * LoanRequest nhận từ màn trước được điền thêm rồi chuyển tiếp sang màn xác nhận.
 */
public class BusinessInfoActivity extends AppCompatActivity {

    private static final long MIN_REVENUE = 30_000_000L;
    /** Gợi ý hạn mức: vay tối đa khoảng 3 tháng doanh thu. */
    private static final int REVENUE_MONTHS = 3;

    private LoanRequest req;
    private TextInputLayout tilBizName, tilField, tilTax, tilRevenue;
    private TextInputEditText edtBizName, edtField, edtTax, edtRevenue;
    private ChipGroup chipAge;
    private TextView tvAi;

    private DocUpload licenseDoc, leaseDoc;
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
     * Gắn các ô nhập và 3 dòng giấy tờ. Dòng "Sao kê tài khoản 6 tháng" không cần tải lên vì ngân hàng tự có dữ
     * liệu giao dịch của tài khoản này.
     */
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

        // Gợi ý sẵn tên hộ kinh doanh theo tên chủ tài khoản, các ô còn lại khách tự khai
        edtBizName.setText("Hộ kinh doanh " + capitalize(AccountStore.ownerName()));
        MoneyInput.attach(edtRevenue, () -> {
            tilRevenue.setError(null);
            updateAi();
        });
        edtBizName.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilBizName.setError(null)));
        edtField.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilField.setError(null)));
        edtTax.addTextChangedListener(new TransferActivity.SimpleWatcher(s -> tilTax.setError(null)));
        Chips.single(chipAge, new String[]{"Dưới 6 tháng", "6–12 tháng", "Trên 1 năm"}, 2, null);

        LinearLayout docs = findViewById(R.id.docs);
        licenseDoc = new DocUpload(this, docs, "business_license", "Giấy đăng ký hộ kinh doanh", true, () -> pick(licenseDoc));
        Docs.add(docs, "Sao kê tài khoản 6 tháng", "Ngân hàng tự lấy từ TK " + AccountStore.accountDisplay(), true, null);
        leaseDoc = new DocUpload(this, docs, "lease", "Hợp đồng thuê mặt bằng", false, () -> pick(leaseDoc));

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

    /**
     * Dòng gợi ý dưới ô doanh thu: ước tính hạn mức hợp lý bằng 3 tháng doanh thu rồi so với số tiền đang xin vay.
     * Chỉ là phép nhân trên máy để người dùng tham khảo, kết quả duyệt thật do nhân viên thẩm định.
     */
    private void updateAi() {
        if (tvAi == null || req == null) return;
        long revenue = MoneyInput.value(edtRevenue);
        long suggest = revenue * REVENUE_MONTHS;
        if (revenue <= 0) {
            tvAi.setText("Nhập doanh thu hằng tháng để ước tính hạn mức phù hợp.");
        } else if (suggest >= req.amount) {
            tvAi.setText("Ước tính theo doanh thu khai báo (" + REVENUE_MONTHS + " tháng doanh thu): phù hợp với số tiền đề nghị "
                    + MoneyInput.shortText(req.amount) + ". Kết quả cuối cùng do ngân hàng thẩm định.");
        } else {
            tvAi.setText("Ước tính theo doanh thu khai báo: hạn mức phù hợp khoảng "
                    + MoneyInput.shortText(suggest / 10_000_000 * 10_000_000) + ", hồ sơ có thể được duyệt thấp hơn số tiền đề nghị.");
        }
    }

    /**
     * Kiểm tra các ô (mã số thuế 10 hoặc 13 số, doanh thu tối thiểu 30 triệu/tháng), điều kiện hoạt động từ 6
     * tháng, và giấy tờ bắt buộc đã tải xong. Đạt thì ghi vào LoanRequest và sang màn xác nhận.
     */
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
        if (!DocUpload.ready(this, licenseDoc, leaseDoc)) return;
        req.documentIds = DocUpload.ids(licenseDoc, leaseDoc);
        req.bizName = text(edtBizName);
        req.bizField = text(edtField);
        req.taxCode = text(edtTax);
        req.revenue = revenue;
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
