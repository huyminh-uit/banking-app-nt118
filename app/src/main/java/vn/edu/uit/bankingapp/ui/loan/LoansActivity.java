package vn.edu.uit.bankingapp.ui.loan;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.text.SimpleDateFormat;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Loans;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 71: trang Vay – sản phẩm vay và khoản vay của tôi. */
public class LoansActivity extends AppCompatActivity {

    public static void open(Context c) {
        c.startActivity(new Intent(c, LoansActivity.class));
    }

    private final SimpleDateFormat date = new SimpleDateFormat("dd/MM/yyyy", Ui.VI);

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

    @Override
    protected void onResume() {
        super.onResume();
        buildMyLoans();
    }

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

    private void buildMyLoans() {
        LinearLayout list = findViewById(R.id.myLoans);
        list.removeAllViews();

        Loans.Active a = Loans.active(this);
        if (!a.closed) {
            View card = getLayoutInflater().inflate(R.layout.item_loan, list, false);
            Loans.Row next = a.next();
            ((TextView) card.findViewById(R.id.tvTitle)).setText("Vay tiêu dùng · " + a.code);
            ((TextView) card.findViewById(R.id.tvSub)).setText(next == null ? "Đã trả hết các kỳ"
                    : "Kỳ tiếp theo " + date.format(next.date.getTime()));
            ((TextView) card.findViewById(R.id.tvBalance)).setText("Dư nợ " + Format.money(a.remaining()) + " VND");
            ((TextView) card.findViewById(R.id.tvProgress)).setText(a.paid + "/" + a.months + " kỳ");
            ((LinearProgressIndicator) card.findViewById(R.id.progress)).setProgressCompat(a.paid * 100 / a.months, false);
            card.setOnClickListener(v -> startActivity(new Intent(this, LoanDetailActivity.class)));
            list.addView(card);
        }

        // Hồ sơ vay đã gửi, đang chờ thẩm định
        List<String[]> apps = Loans.applications(this);
        for (int i = apps.size() - 1; i >= 0; i--) {
            String[] p = apps.get(i);
            View card = getLayoutInflater().inflate(R.layout.item_loan, list, false);
            String name = Loans.product(Integer.parseInt(p[1])).name;
            ((TextView) card.findViewById(R.id.tvTitle)).setText(name + " · " + p[0]);
            TextView sub = card.findViewById(R.id.tvSub);
            sub.setText("Đang thẩm định · gửi lúc " + p[4]);
            sub.setTextColor(Ui.color(this, R.color.warning));
            ((TextView) card.findViewById(R.id.tvBalance)).setText(Format.money(Long.parseLong(p[2])) + " VND");
            ((TextView) card.findViewById(R.id.tvProgress)).setText(p[3] + " tháng");
            card.findViewById(R.id.progress).setVisibility(View.GONE);
            card.setClickable(false);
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
}
