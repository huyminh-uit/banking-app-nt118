package vn.edu.uit.bankingapp.ui.loan;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Loans;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 71: trang Vay – sản phẩm vay và khoản vay của tôi. */
public class LoansActivity extends AppCompatActivity {

    /** Mở trang Vay. */
    public static void open(Context c) {
        c.startActivity(new Intent(c, LoansActivity.class));
    }

    /** Phần trên: 2 sản phẩm vay cố định. Phần "khoản vay của tôi" tải ở onResume. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_loans);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Vay");

        LinearLayout products = findViewById(R.id.products);
        addProduct(products, R.drawable.ic_user, R.color.primary, R.color.primary_soft, "Vay tiêu dùng tín chấp",
                "Đến 300 triệu · lãi từ 12%/năm · không cần tài sản", Loans.CONSUMER);
        addProduct(products, R.drawable.ic_trend, R.color.teal, R.color.teal_soft, "Vay vốn kinh doanh",
                "Đến 1 tỷ · lãi từ 10,5%/năm · cho hộ kinh doanh", Loans.BUSINESS);
    }

    /** Tải lại danh sách hồ sơ + khoản vay (vừa gửi hồ sơ mới, vừa trả nợ...). */
    @Override
    protected void onResume() {
        super.onResume();
        Loans.refresh(this, this::buildMyLoans);
    }

    /** 1 dòng sản phẩm vay, bấm vào mở màn giới thiệu + tính thử. */
    private void addProduct(LinearLayout parent, int icon, int color, int soft, String title, String sub, int type) {
        View row = getLayoutInflater().inflate(R.layout.item_account_row, parent, false);
        row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, soft));
        ImageView iv = row.findViewById(R.id.ivIcon);
        iv.setImageResource(icon);
        ImageViewCompat.setImageTintList(iv, Ui.tint(this, color));
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        ((TextView) row.findViewById(R.id.tvSub)).setText(sub);
        TextView arrow = row.findViewById(R.id.tvAmount);
        arrow.setText("›");
        arrow.setTextSize(22);
        arrow.setTextColor(Ui.color(this, R.color.text_muted));
        row.setOnClickListener(v -> LoanProductActivity.open(this, type));
        parent.addView(row);
    }

    /**
     * Danh sách hồ sơ và khoản vay của mình, mỗi trạng thái hiện một kiểu:
     * - Đang vay: dư nợ, kỳ tiếp theo (đỏ nếu quá hạn), thanh tiến độ; bấm vào mở chi tiết.
     * - Chờ thẩm định / bị từ chối: số tiền đề nghị và trạng thái; bấm vào xem hồ sơ (có lý do từ chối, có nút huỷ
     * hồ sơ).
     * - Đã tất toán: bấm vào vẫn xem lại được chi tiết.
     * Hồ sơ đã huỷ thì không hiện.
     */
    private void buildMyLoans() {
        LinearLayout list = findViewById(R.id.myLoans);
        list.removeAllViews();

        for (Dto.Loan l : Loans.list()) {
            if ("cancelled".equals(l.status)) continue;
            View card = getLayoutInflater().inflate(R.layout.item_loan, list, false);
            ((TextView) card.findViewById(R.id.tvTitle)).setText(l.productName + " · " + l.code);
            TextView sub = card.findViewById(R.id.tvSub);
            TextView balance = card.findViewById(R.id.tvBalance);
            TextView progress = card.findViewById(R.id.tvProgress);
            LinearProgressIndicator bar = card.findViewById(R.id.progress);
            if ("active".equals(l.status)) {
                sub.setText(l.next == null ? "Đã trả hết các kỳ"
                        : (l.overdue ? "Quá hạn kỳ " : "Kỳ tiếp theo ") + Loans.dateText(l.next.dueDate));
                if (l.overdue) sub.setTextColor(Ui.color(this, R.color.danger));
                balance.setText("Dư nợ " + Format.money(l.remainingPrincipal) + " VND");
                progress.setText(l.paidPeriods + "/" + l.months + " kỳ");
                bar.setProgressCompat(l.paidPeriods * 100 / Math.max(1, l.months), false);
                card.setOnClickListener(v -> LoanDetailActivity.open(this, l.code));
            } else {
                bar.setVisibility(View.GONE);
                balance.setText(Format.money(l.amount) + " VND");
                progress.setText(l.months + " tháng");
                int color = "pending".equals(l.status) ? R.color.warning
                        : "rejected".equals(l.status) ? R.color.danger : R.color.text_secondary;
                sub.setText(Loans.statusText(l) + ("pending".equals(l.status) ? " · gửi lúc " + Format.dateTime(l.createdAt) : ""));
                sub.setTextColor(Ui.color(this, color));
                if ("closed".equals(l.status)) card.setOnClickListener(v -> LoanDetailActivity.open(this, l.code));
                else card.setOnClickListener(v -> showApplication(l));
            }
            list.addView(card);
        }

        if (list.getChildCount() == 0) {
            TextView tv = new TextView(this);
            tv.setText("Bạn chưa có khoản vay nào.");
            tv.setTextColor(Ui.color(this, R.color.text_secondary));
            tv.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), 0, Ui.dp(this, 4));
            list.addView(tv);
        }
    }

    /** Hồ sơ chưa giải ngân: đang thẩm định thì cho huỷ, bị từ chối thì xem lý do. */
    private void showApplication(Dto.Loan l) {
        String msg = "Số tiền: " + Format.money(l.amount) + " VND\nKỳ hạn: " + l.months + " tháng\nLãi suất: "
                + Loans.rateText(l.rate) + (l.collateral != null ? "\nTài sản đảm bảo: " + l.collateral : "");
        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(this).setTitle("Hồ sơ " + l.code);
        if ("rejected".equals(l.status)) {
            b.setMessage(msg + "\n\nLý do từ chối: " + (l.reason == null ? "—" : l.reason)
                    + "\n\nBạn có thể bổ sung thông tin và gửi hồ sơ mới.").setPositiveButton("Đóng", null);
        } else {
            b.setMessage(msg + "\n\nHồ sơ đang được thẩm định trong 1–2 ngày làm việc.")
                    .setNegativeButton("Huỷ hồ sơ", (d, w) -> Loans.cancel(this, l.code, x -> {
                        Toast.makeText(this, "Đã huỷ hồ sơ " + l.code, Toast.LENGTH_SHORT).show();
                        Loans.refresh(this, this::buildMyLoans);
                    }))
                    .setPositiveButton("Đóng", null);
        }
        b.show();
    }
}
