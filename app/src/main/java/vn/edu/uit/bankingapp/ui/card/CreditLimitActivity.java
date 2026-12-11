package vn.edu.uit.bankingapp.ui.card;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.ChipGroup;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Cards;
import vn.edu.uit.bankingapp.data.Loans;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.utils.Chips;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Timeline;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 68 → 69: hạn mức đề xuất rồi gửi hồ sơ thẻ tín dụng.
 * Hạn mức đề xuất = 2 tháng thu nhập, làm tròn xuống bội số 10 triệu (10–100 triệu).
 */
public class CreditLimitActivity extends AppCompatActivity {

    private static final String EXTRA_INCOME = "income";
    private static final String EXTRA_JOB = "job";
    private static final String EXTRA_SOURCE = "income_source";
    private static final String EXTRA_DOCS = "document_ids";
    private static final long STEP = 10_000_000L;
    private static final long MAX_LIMIT = 100_000_000L;

    /** Nhận dữ liệu đã khai ở màn 67. */
    public static Intent intent(Context c, long income, String job, String incomeSource, java.util.ArrayList<Long> documentIds) {
        return new Intent(c, CreditLimitActivity.class).putExtra(EXTRA_INCOME, income)
                .putExtra(EXTRA_JOB, job).putExtra(EXTRA_SOURCE, incomeSource).putExtra(EXTRA_DOCS, documentIds);
    }

    private final List<Long> choices = new ArrayList<>();
    private long chosen;

    /**
     * Tính hạn mức đề xuất và cho chọn tối đa 3 mức thấp dần từ mức đó.
     * Phép tính income * 2 / STEP * STEP là chia nguyên rồi nhân lại để làm tròn XUỐNG bội số 10 triệu. Ví dụ thu
     * nhập 18 triệu: 36 triệu → 30 triệu. Sau đó kẹp trong khoảng 10–100 triệu.
     * Đây chỉ là mức người dùng đề nghị, hạn mức thật do nhân viên quyết định lúc duyệt. Phải tick đủ 2 ô đồng ý
     * (tra cứu CIC và điều khoản) mới gửi được.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_credit_limit);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Đăng ký thẻ tín dụng");
        Steps.show(findViewById(R.id.main), 2, "Thu nhập", "Hạn mức", "Hoàn tất");

        long income = getIntent().getLongExtra(EXTRA_INCOME, 15_000_000L);
        long proposed = Math.max(STEP, Math.min(MAX_LIMIT, income * 2 / STEP * STEP));
        chosen = proposed;
        ((TextView) findViewById(R.id.tvProposed)).setText(Format.money(proposed));
        ((TextView) findViewById(R.id.tvBasis)).setText("Dựa trên thu nhập " + (income / 1_000_000)
                + " triệu/tháng và lịch sử giao dịch");

        // 3 mức gần nhất, không vượt hạn mức đề xuất
        for (long v = Math.max(STEP, proposed - 2 * STEP); v <= proposed; v += STEP) choices.add(v);
        String[] labels = new String[choices.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = (choices.get(i) / 1_000_000) + " triệu";
        ChipGroup chipLimit = findViewById(R.id.chipLimit);
        Chips.single(chipLimit, labels, labels.length - 1, i -> chosen = choices.get(i));

        LinearLayout rows = findViewById(R.id.rows);
        Ui.addRow(getLayoutInflater(), rows, "Lãi suất", "28%/năm");
        Ui.addRow(getLayoutInflater(), rows, "Miễn lãi", "Tối đa 45 ngày");
        Ui.addRow(getLayoutInflater(), rows, "Ngày sao kê", "Ngày 25 hằng tháng");
        Ui.addRow(getLayoutInflater(), rows, "Hạn thanh toán", "Ngày 10 tháng sau");
        Ui.addRow(getLayoutInflater(), rows, "Thanh toán tối thiểu", "5% dư nợ");

        MaterialCheckBox cic = findViewById(R.id.chkCic);
        MaterialCheckBox terms = findViewById(R.id.chkTerms);
        MaterialButton btn = findViewById(R.id.btnNext);
        btn.setEnabled(false);
        cic.setOnCheckedChangeListener((b, on) -> btn.setEnabled(on && terms.isChecked()));
        terms.setOnCheckedChangeListener((b, on) -> btn.setEnabled(on && cic.isChecked()));
        btn.setOnClickListener(v -> submit());
    }

    /** Màn 69: đã gửi hồ sơ. */
    private void submit() {
        MaterialButton btn = findViewById(R.id.btnNext);
        btn.setEnabled(false);
        long income = getIntent().getLongExtra(EXTRA_INCOME, 0);
        @SuppressWarnings("unchecked")
        java.util.ArrayList<Long> docs = (java.util.ArrayList<Long>) getIntent().getSerializableExtra(EXTRA_DOCS);
        String job = getIntent().getStringExtra(EXTRA_JOB);
        if (job != null && job.length() > 100) job = job.substring(0, 100);
        Cards.submitCredit(this, income, chosen, job, getIntent().getStringExtra(EXTRA_SOURCE), docs, app -> showSent(app.code), e -> {
            btn.setEnabled(true);
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Chưa gửi được hồ sơ")
                    .setMessage(e.message)
                    .setPositiveButton("Đã hiểu", null)
                    .show();
        });
    }

    /**
     * Màn kết quả "Đã gửi hồ sơ" với biểu tượng đồng hồ chờ duyệt và 4 bước tiến trình. setResult(RESULT_OK) để
     * các màn đăng ký phía sau tự đóng.
     */
    private void showSent(String code) {
        String now = new SimpleDateFormat("HH:mm · dd/MM/yyyy", Ui.VI).format(new Date());

        ResultActivity.Spec s = new ResultActivity.Spec();
        s.icon = ResultActivity.ICON_PENDING;
        s.title = "Đã gửi hồ sơ";
        s.desc = "Hồ sơ mở Thẻ tín dụng Visa Platinum đang được thẩm định. Kết quả sẽ gửi qua thông báo và SMS.";
        s.row("Mã hồ sơ", code)
                .row("Hạn mức đề xuất", Format.money(chosen) + " VND")
                .row("Thời gian gửi", now);
        s.step("Đã nhận hồ sơ", now, Timeline.DONE)
                .step("Đang thẩm định", "Dự kiến 1–2 ngày làm việc", Timeline.DOING)
                .step("Phát hành thẻ", "Thẻ phi vật lý dùng ngay", Timeline.TODO)
                .step("Giao thẻ vật lý", "5–7 ngày làm việc", Timeline.TODO);
        s.secondaryText = "Về Thẻ của tôi";
        s.secondaryAction = ResultActivity.ACTION_OPEN;
        s.openClass = MyCardsActivity.class.getName();
        s.primaryText = "Về trang chủ";
        s.primaryAction = ResultActivity.ACTION_HOME;
        ResultActivity.open(this, s);

        setResult(RESULT_OK);
        finish();
    }
}
