package vn.edu.uit.bankingapp.ui.loan;

import android.content.Context;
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
import vn.edu.uit.bankingapp.utils.Chips;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Lists;
import vn.edu.uit.bankingapp.utils.MoneyInput;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 72 (vay tiêu dùng), 78 (vay kinh doanh): giới thiệu và tính thử khoản vay. */
public class LoanProductActivity extends AppCompatActivity {

    static final String EXTRA_TYPE = "type";
    static final String EXTRA_KEY = "key";
    static final String EXTRA_AMOUNT = "amount";
    static final String EXTRA_TERM = "term";

    /** type: Loans.CONSUMER hoặc Loans.BUSINESS. */
    public static void open(Context c, int type) {
        c.startActivity(new Intent(c, LoanProductActivity.class).putExtra(EXTRA_TYPE, type));
    }

    /** Mở đúng 1 sản phẩm trong danh mục (từ màn Vay). */
    public static void open(Context c, Loans.Product p) {
        c.startActivity(new Intent(c, LoanProductActivity.class).putExtra(EXTRA_TYPE, p.type).putExtra(EXTRA_KEY, p.key));
    }

    private Loans.Product product;
    private TextInputLayout tilAmount;
    private TextInputEditText edtAmount;
    private ChipGroup chipTerm;
    private int term;

    private final ActivityResultLauncher<Intent> apply = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK) finish();
            });

    /**
     * Màn dùng chung cho 2 sản phẩm, chữ và màu đổi theo loại. Phần tính thử: sửa số tiền hoặc chọn kỳ hạn là
     * recalc() tính lại ngay tiền trả hằng tháng.
     * Bấm Đăng ký thì mang số tiền + kỳ hạn đang chọn sang màn đăng ký để khỏi nhập lại.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_loan_product);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));

        product = Loans.product(getIntent().getStringExtra(EXTRA_KEY), getIntent().getIntExtra(EXTRA_TYPE, Loans.CONSUMER));
        boolean business = product.type == Loans.BUSINESS;
        Ui.topBar(this, product.name);

        findViewById(R.id.hero).setBackgroundResource(business ? R.drawable.bg_gradient_teal : R.drawable.bg_gradient_orange);
        ((TextView) findViewById(R.id.tvHeroTitle)).setText(product.longName);
        ((TextView) findViewById(R.id.tvHeroSub)).setText(business ? "Dành cho hộ kinh doanh, cửa hàng nhỏ"
                : "Không cần tài sản đảm bảo · giải ngân trong 24h");

        LinearLayout benefits = findViewById(R.id.benefits);
        // Hạn mức và kỳ hạn lấy theo sản phẩm (ngân hàng đổi trên web nội bộ thì ở đây đổi theo)
        String limit = "Hạn mức đến " + Format.money(product.max) + " VND";
        String range = product.terms.length == 1 ? "Kỳ hạn " + product.terms[0] + " tháng"
                : "Kỳ hạn " + product.terms[0] + " – " + product.terms[product.terms.length - 1] + " tháng";
        String[] items = business
                ? new String[]{product.max > Loans.UNSECURED_MAX
                        ? limit + ", đến " + Format.money(Loans.UNSECURED_MAX) + " VND không cần tài sản đảm bảo" : limit,
                range + ", ân hạn gốc đến 3 tháng",
                "AI phân tích dòng tiền bán hàng để đề xuất hạn mức"}
                : new String[]{limit, range.replace("Kỳ hạn", "Kỳ hạn linh hoạt"),
                "Tất toán trước hạn từ năm thứ 2 miễn phí"};
        for (String s : items) Lists.check(benefits, s);

        findViewById(R.id.tvConditions).setVisibility(business ? View.VISIBLE : View.GONE);
        findViewById(R.id.cardConditions).setVisibility(business ? View.VISIBLE : View.GONE);
        if (business) {
            LinearLayout conditions = findViewById(R.id.conditions);
            Lists.info(conditions, "Hộ kinh doanh hoạt động từ 6 tháng trở lên");
            Lists.info(conditions, "Có giấy chứng nhận đăng ký hộ kinh doanh");
            Lists.info(conditions, "Doanh thu từ 30.000.000 VND/tháng");
        }

        tilAmount = findViewById(R.id.tilAmount);
        edtAmount = findViewById(R.id.edtAmount);
        chipTerm = findViewById(R.id.chipTerm);
        MoneyInput.attach(edtAmount, this::recalc);
        MoneyInput.set(edtAmount, product.defaultAmount);

        term = product.defaultTerm;
        String[] labels = new String[product.terms.length];
        for (int i = 0; i < labels.length; i++) labels[i] = product.terms[i] + " tháng";
        Chips.single(chipTerm, labels, term, i -> {
            term = i;
            recalc();
        });

        findViewById(R.id.btnNext).setOnClickListener(v -> {
            if (!valid()) return;
            apply.launch(new Intent(this, LoanApplyActivity.class)
                    .putExtra(EXTRA_TYPE, product.type)
                    .putExtra(EXTRA_KEY, product.key)
                    .putExtra(EXTRA_AMOUNT, MoneyInput.value(edtAmount))
                    .putExtra(EXTRA_TERM, term));
        });
        recalc();
    }

    /** Số tiền vay phải nằm trong hạn mức của sản phẩm. */
    private boolean valid() {
        long amount = MoneyInput.value(edtAmount);
        if (amount < product.min || amount > product.max) {
            tilAmount.setError("Số tiền vay từ " + Format.money(product.min) + " đến " + Format.money(product.max) + " VND");
            return false;
        }
        tilAmount.setError(null);
        return true;
    }

    /** Tính lại trả kỳ đầu, tổng lãi mỗi khi đổi số tiền hoặc kỳ hạn. */
    private void recalc() {
        if (chipTerm == null) return;
        LinearLayout calc = findViewById(R.id.calc);
        calc.removeAllViews();
        long amount = MoneyInput.value(edtAmount);
        boolean ok = amount >= product.min && amount <= product.max;
        tilAmount.setError(amount > product.max ? "Tối đa " + Format.money(product.max) + " VND" : null);

        Ui.addRow(getLayoutInflater(), calc, "Lãi suất", product.rateText());
        if (!ok) {
            Ui.addRow(getLayoutInflater(), calc, "Trả kỳ đầu", "—");
            Ui.addRow(getLayoutInflater(), calc, "Tổng lãi dự kiến", "—");
            return;
        }
        List<Loans.Row> rows = Loans.schedule(amount, product.terms[term], product.rate, false, Loans.firstDue());
        Ui.addRow(getLayoutInflater(), calc, "Trả kỳ đầu", Format.money(rows.get(0).total) + " VND")
                .setTextColor(Ui.color(this, R.color.accent));
        Ui.addRow(getLayoutInflater(), calc, "Tổng lãi dự kiến", Format.money(Loans.totalInterest(rows)) + " VND");
    }
}
