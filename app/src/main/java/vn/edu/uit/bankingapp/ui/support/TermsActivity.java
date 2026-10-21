package vn.edu.uit.bankingapp.ui.support;

import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 49: điều khoản sử dụng. */
public class TermsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_terms);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Điều khoản sử dụng");

        LinearLayout sections = findViewById(R.id.sections);
        TextView body = new TextView(this);
        body.setText("bla bla....");
        body.setTextSize(14);
        body.setTextColor(Ui.color(this, R.color.text_secondary));
        sections.addView(body);

        findViewById(R.id.btnOk).setOnClickListener(v -> {
            setResult(RESULT_OK);
            finish();
        });
    }
}
