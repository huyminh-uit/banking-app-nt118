package vn.edu.uit.bankingapp.ui.support;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;
import java.util.Locale;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 51: trung tâm hỗ trợ. */
public class HelpCenterActivity extends AppCompatActivity {

    private static final String[] QUESTIONS = {
            "Chuyển nhầm tiền thì phải làm sao?",
            "Làm sao để tăng hạn mức chuyển tiền?",
            "Quên mã PIN thì đặt lại thế nào?",
            "Chuyển tiền có mất phí không?"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_help_center);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Trung tâm hỗ trợ");

        EditText edtAsk = findViewById(R.id.edtAsk);
        Runnable ask = () -> {
            String q = edtAsk.getText().toString().trim();
            if (q.isEmpty()) return;
            edtAsk.setText("");
            AssistantActivity.open(this, q);
        };
        findViewById(R.id.btnAsk).setOnClickListener(v -> ask.run());
        edtAsk.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_SEND) {
                ask.run();
                return true;
            }
            return false;
        });

        LinearLayout questions = findViewById(R.id.questions);
        for (String q : QUESTIONS) {
            addRow(questions, R.drawable.ic_sparkle, R.color.ai, q, () -> AssistantActivity.open(this, q));
        }

        findViewById(R.id.cardChat).setOnClickListener(v -> startActivity(new Intent(this, ChatActivity.class)));
        findViewById(R.id.cardCall).setOnClickListener(v -> Support.call(this));

        LinearLayout others = findViewById(R.id.others);
        addRow(others, R.drawable.ic_refresh, R.color.warning, "Yêu cầu tra soát giao dịch", this::requestCheck);
        addRow(others, R.drawable.ic_language, R.color.teal, "Tìm chi nhánh / ATM gần nhất", () -> Support.findAtm(this));
    }

    private void addRow(LinearLayout parent, int icon, int color, String title, Runnable action) {
        View row = getLayoutInflater().inflate(R.layout.item_menu_row, parent, false);
        row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, R.color.bg_app));
        ImageView iv = row.findViewById(R.id.ivIcon);
        iv.setImageResource(icon);
        ImageViewCompat.setImageTintList(iv, Ui.tint(this, color));
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        row.setOnClickListener(v -> action.run());
        parent.addView(row);
    }

    /** Chọn giao dịch cần tra soát → gửi yêu cầu. */
    private void requestCheck() {
        List<Transaction> list = AccountStore.recent();
        String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            Transaction t = list.get(i);
            items[i] = t.title() + "  " + Format.signedMoney(t.amount, t.isIn());
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("Chọn giao dịch cần tra soát")
                .setItems(items, (d, which) -> {
                    Transaction t = list.get(which);
                    String code = String.format(Locale.US, "TS%06d", System.currentTimeMillis() % 1_000_000);
                    new MaterialAlertDialogBuilder(this)
                            .setTitle("Đã gửi yêu cầu tra soát")
                            .setMessage("Mã yêu cầu: " + code + "\nGiao dịch: " + t.title() + " "
                                    + Format.signedMoney(t.amount, t.isIn()) + " VND\n\n"
                                    + "Ngân hàng sẽ phản hồi trong 3–5 ngày làm việc qua mục Thông báo.")
                            .setPositiveButton("Đã hiểu", null)
                            .show();
                })
                .show();
    }
}
