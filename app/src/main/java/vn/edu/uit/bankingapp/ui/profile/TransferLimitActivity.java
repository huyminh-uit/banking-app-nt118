package vn.edu.uit.bankingapp.ui.profile;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Limits;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 43: xem và đổi hạn mức chuyển tiền mỗi ngày. */
public class TransferLimitActivity extends AppCompatActivity {

    private static final long[] PRESETS = {50_000_000L, 100_000_000L, 300_000_000L, 500_000_000L};

    private TextInputLayout tilLimit;
    private TextInputEditText edtLimit;
    private ChipGroup chips;
    private boolean formatting = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_transfer_limit);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Hạn mức chuyển tiền");

        tilLimit = findViewById(R.id.tilLimit);
        edtLimit = findViewById(R.id.edtLimit);
        chips = findViewById(R.id.chips);

        for (long value : PRESETS) {
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_filter_chip, chips, false);
            chip.setId(android.view.View.generateViewId());
            chip.setText((value / 1_000_000) + " tr");
            chip.setTag(value);
            chip.setOnClickListener(v -> {
                if (chip.isChecked()) setInput(value);
            });
            chips.addView(chip);
        }

        edtLimit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (formatting) return;
                tilLimit.setError(null);
                String d = Ui.digits(s);
                formatting = true;
                if (d.isEmpty()) {
                    s.clear();
                } else {
                    String f = Format.money(Long.parseLong(d));
                    if (!f.equals(s.toString())) {
                        s.replace(0, s.length(), f);
                    }
                }
                formatting = false;
                syncChips();
            }
        });

        render();
        setInput(Limits.daily(this));
        findViewById(R.id.btnSave).setOnClickListener(v -> save());
    }

    private void render() {
        long daily = Limits.daily(this);
        long used = Limits.usedToday();
        ((TextView) findViewById(R.id.tvUsed)).setText(Format.money(used) + " / " + Format.money(daily));
        LinearProgressIndicator bar = findViewById(R.id.usedBar);
        // Đã dùng ít vẫn hiện một vạch nhỏ cho dễ thấy
        int progress = (int) Math.min(1000, used * 1000 / Math.max(1, daily));
        bar.setProgressCompat(used > 0 ? Math.max(progress, 12) : 0, true);

        LinearLayout rows = findViewById(R.id.rows);
        rows.removeAllViews();
        Ui.addRow(getLayoutInflater(), rows, "Mỗi giao dịch",
                Format.money(Math.min(Limits.PER_TRANSACTION, daily)) + " VND");
        Ui.addRow(getLayoutInflater(), rows, "Mỗi ngày", Format.money(daily) + " VND");
        Ui.addRow(getLayoutInflater(), rows, "Không cần quét khuôn mặt", "≤ " + Format.money(Limits.NO_FACE) + " VND");
    }

    private void setInput(long value) {
        edtLimit.setText(Format.money(value));
        edtLimit.setSelection(edtLimit.length());
    }

    private long input() {
        String d = Ui.digits(edtLimit.getText());
        if (d.isEmpty() || d.length() > 12) return 0;
        return Long.parseLong(d);
    }

    /** Chọn chip trùng với số đang nhập (nếu có). */
    private void syncChips() {
        long value = input();
        int match = -1;
        for (int i = 0; i < chips.getChildCount(); i++) {
            if ((long) chips.getChildAt(i).getTag() == value) match = chips.getChildAt(i).getId();
        }
        if (match == -1) chips.clearCheck();
        else chips.check(match);
    }

    private void save() {
        long value = input();
        if (value < Limits.MIN_DAILY || value > Limits.MAX_DAILY) {
            tilLimit.setError("Hạn mức từ " + Format.money(Limits.MIN_DAILY) + " đến "
                    + Format.money(Limits.MAX_DAILY) + " VND");
            return;
        }
        if (value == Limits.daily(this)) {
            Toast.makeText(this, "Hạn mức không thay đổi", Toast.LENGTH_SHORT).show();
            return;
        }
        PinSheet.show(this, "Xác nhận đổi hạn mức thành " + Format.money(value) + " VND/ngày",
                new PinSheet.Listener() {
                    @Override
                    public void onSuccess() {
                        Limits.setDaily(TransferLimitActivity.this, value);
                        render();
                        Toast.makeText(TransferLimitActivity.this, "Đã lưu hạn mức mới",
                                Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onLocked() {
                        new MaterialAlertDialogBuilder(TransferLimitActivity.this)
                                .setTitle("Tạm khoá")
                                .setMessage("Bạn đã nhập sai mã PIN 3 lần. Vui lòng thử lại sau 30 phút.")
                                .setPositiveButton("Đã hiểu", (d, w) -> finish())
                                .setCancelable(false)
                                .show();
                    }
                });
    }
}
