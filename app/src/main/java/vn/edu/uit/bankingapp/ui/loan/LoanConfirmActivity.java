package vn.edu.uit.bankingapp.ui.loan;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Loans;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.Profile;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.LoanRequest;
import vn.edu.uit.bankingapp.ui.ResultActivity;
import vn.edu.uit.bankingapp.ui.auth.OtpActivity;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Steps;
import vn.edu.uit.bankingapp.utils.Timeline;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 75 / 81 → 76 → 77: bước cuối đăng ký vay. Xem lại toàn bộ khoản vay và lịch trả nợ dự kiến, tick đồng ý, ký
 * hợp đồng bằng OTP (màn 76) rồi mới gửi hồ sơ lên server (màn 77 là kết quả).
 * OTP ở đây đóng vai trò chữ ký điện tử: server chỉ nhận hồ sơ khi có verifyToken của lần OTP này.
 */
public class LoanConfirmActivity extends AppCompatActivity {

    private static final String[] COLLATERAL = {"Không (tín chấp)", "Sổ tiết kiệm", "Bất động sản"};

    private LoanRequest req;
    private final SimpleDateFormat date = new SimpleDateFormat("dd/MM/yyyy", Ui.VI);

    private final ActivityResultLauncher<Intent> otp = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) submit(OtpActivity.token(r.getData()));
            });

    /**
     * Tính lịch trả nợ xem trước bằng Loans.schedule rồi hiện tổng lãi, tổng phải trả. Bảng lịch chỉ hiện 3 kỳ đầu
     * và kỳ cuối cho gọn.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_loan_confirm);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Xác nhận khoản vay");

        req = (LoanRequest) getIntent().getSerializableExtra(LoanApplyActivity.EXTRA_REQUEST);
        if (req == null) {
            finish();
            return;
        }
        boolean business = req.type == Loans.BUSINESS;
        Steps.show(findViewById(R.id.main), 3, "Khoản vay", business ? "Kinh doanh" : "Hồ sơ", "Xác nhận");

        List<Loans.Row> rows = Loans.schedule(req.amount, req.months, req.rate, req.equalPayment, Loans.firstDue());
        long interest = Loans.totalInterest(rows);
        long total = 0;
        for (Loans.Row r : rows) total += r.total;

        LinearLayout box = findViewById(R.id.rows);
        if (business) {
            String name = req.bizName.replaceFirst("(?i)^hộ kinh doanh\\s+", "");
            Ui.addRow(getLayoutInflater(), box, "Hộ kinh doanh", name);
        }
        Ui.addRow(getLayoutInflater(), box, "Số tiền vay", Format.money(req.amount) + " VND");
        if (business) Ui.addRow(getLayoutInflater(), box, "Mục đích", req.purpose);
        Ui.addRow(getLayoutInflater(), box, "Kỳ hạn", req.months + " tháng");
        Ui.addRow(getLayoutInflater(), box, "Lãi suất", Loans.rateText(req.rate));
        if (business) {
            Ui.addRow(getLayoutInflater(), box, "Tài sản đảm bảo", COLLATERAL[req.collateral]);
        } else {
            Ui.addRow(getLayoutInflater(), box, "Cách trả", req.equalPayment ? "Trả đều hằng tháng" : "Dư nợ giảm dần");
            Ui.addRow(getLayoutInflater(), box, "Ngày trả hằng tháng", "Ngày " + Loans.PAY_DAY);
        }
        Ui.addRow(getLayoutInflater(), box, "Giải ngân vào", AccountStore.accountDisplay());
        divider(box);
        Ui.addRow(getLayoutInflater(), box, "Tổng lãi dự kiến", Format.money(interest) + " VND");
        Ui.addRow(getLayoutInflater(), box, "Tổng phải trả", Format.money(total) + " VND")
                .setTextColor(Ui.color(this, R.color.accent));

        // Lịch trả nợ: 3 kỳ đầu, "…", kỳ cuối
        LinearLayout table = findViewById(R.id.table);
        Table.header(table, "Kỳ", "Ngày", "Lãi", "Tổng trả");
        for (int i = 0; i < rows.size(); i++) {
            if (i == 3 && rows.size() > 4) {
                Table.gap(table);
                i = rows.size() - 1;
            }
            Loans.Row r = rows.get(i);
            Table.row(table, new String[]{String.valueOf(r.index), date.format(r.date.getTime()),
                    Format.money(r.interest), Format.money(r.total)}, null, true);
        }

        MaterialCheckBox agree = findViewById(R.id.chkAgree);
        MaterialButton btn = findViewById(R.id.btnNext);
        btn.setEnabled(false);
        agree.setOnCheckedChangeListener((b, on) -> btn.setEnabled(on));
        btn.setOnClickListener(v -> otp.launch(OtpActivity.intentContract(this)));
    }

    /** Đường kẻ mảnh ngăn phần thông tin và phần tổng tiền. */
    private void divider(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(Ui.color(this, R.color.divider));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
        lp.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        parent.addView(line, lp);
    }

    /**
     * OTP đúng thì gửi hồ sơ. Lỗi (thiếu giấy tờ, vượt hạn mức, OTP hết hạn...) thì bật lại nút để gửi lại.
     */
    private void submit(String verifyToken) {
        MaterialButton btn = findViewById(R.id.btnNext);
        btn.setEnabled(false);
        btn.setText("Đang gửi hồ sơ…");
        Loans.submit(this, req, verifyToken, this::sent, e -> {
            btn.setEnabled(true);
            btn.setText("Ký hợp đồng & gửi hồ sơ");
            Toast.makeText(this, e.message, Toast.LENGTH_LONG).show();
        });
    }

    /** Màn 77: đã gửi hồ sơ vay. */
    private void sent(Dto.Loan loan) {
        String code = loan.code;
        String now = new SimpleDateFormat("HH:mm · dd/MM/yyyy", Ui.VI).format(new Date());

        ResultActivity.Spec s = new ResultActivity.Spec();
        s.icon = ResultActivity.ICON_PENDING;
        s.title = "Đã gửi hồ sơ vay";
        s.desc = "Hợp đồng đã được ký điện tử. Banking App đang thẩm định hồ sơ, kết quả gửi qua thông báo và SMS.";
        s.row("Mã hồ sơ", code)
                .row("Số tiền vay", Format.money(req.amount) + " VND")
                .row("Thời gian gửi", now)
                .row("Giải ngân vào", AccountStore.accountDisplay());
        s.step("Đã nhận hồ sơ & ký hợp đồng", now, Timeline.DONE)
                .step("Đang thẩm định", "Dự kiến 1–2 ngày làm việc", Timeline.DOING)
                .step("Phê duyệt", "Thông báo kết quả qua app", Timeline.TODO)
                .step("Giải ngân", "Tiền vào tài khoản trong 24h", Timeline.TODO);
        s.secondaryText = "Về trang Vay";
        s.secondaryAction = ResultActivity.ACTION_OPEN;
        s.openClass = LoansActivity.class.getName();
        s.primaryText = "Về trang chủ";
        s.primaryAction = ResultActivity.ACTION_HOME;
        ResultActivity.open(this, s);

        setResult(RESULT_OK);
        finish();
    }
}
