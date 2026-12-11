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



import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 51: trung tâm hỗ trợ. */
public class HelpCenterActivity extends AppCompatActivity {

    private static final String[] QUESTIONS = {
            "Chuyển nhầm tiền thì phải làm sao?",
            "Làm sao để tăng hạn mức chuyển tiền?",
            "Quên mã PIN thì đặt lại thế nào?",
            "Chuyển tiền có mất phí không?"};

    /**
     * Ô hỏi và 4 câu hỏi thường gặp đều dẫn sang trợ lý AI với câu hỏi điền sẵn. Bên dưới là các lối liên hệ người
     * thật: chat nhân viên, gọi tổng đài, tra soát giao dịch, tìm ATM.
     */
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
        addRow(others, R.drawable.ic_refresh, R.color.warning, "Yêu cầu tra soát giao dịch", () -> CasesActivity.open(this));
        addRow(others, R.drawable.ic_language, R.color.teal, "Tìm chi nhánh / ATM gần nhất", () -> Support.findAtm(this));
    }

    /** 1 dòng menu. */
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
}
