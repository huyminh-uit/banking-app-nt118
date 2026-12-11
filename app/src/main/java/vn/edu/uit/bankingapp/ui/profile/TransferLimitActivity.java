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
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 43: xem và đổi hạn mức chuyển tiền mỗi ngày.
 * Hạn mức do server quản lý (GET / PUT /me/limits) và tính chung cho chuyển tiền, nạp ví, hoá đơn, nạp điện thoại.
 * Có 2 con số cần phân biệt:
 * - daily: mức người dùng tự đặt.
 * - effectiveDaily: mức đang thực sự áp dụng. Tài khoản chưa eKYC bị giới hạn thấp hơn dù đặt daily cao.
 * Đổi hạn mức phải nhập PIN.
 */
public class TransferLimitActivity extends AppCompatActivity {

    private static final long[] PRESETS = {50_000_000L, 100_000_000L, 300_000_000L, 500_000_000L};

    private TextInputLayout tilLimit;
    private TextInputEditText edtLimit;
    private ChipGroup chips;
    private boolean formatting = false;
    private Dto.Limits limits;

    /**
     * Tạo các chip mức gợi ý và ô nhập tự thêm dấu chấm. Chưa tải được hạn mức từ server thì chưa cho bấm Lưu; tải
     * lỗi thì đóng màn.
     */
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

        findViewById(R.id.btnSave).setOnClickListener(v -> save());
        findViewById(R.id.btnSave).setEnabled(false);
        Api.call(this, Api.get().limits(), l -> {
            limits = l;
            render();
            setInput(l.daily);
            findViewById(R.id.btnSave).setEnabled(true);
        }, e -> {
            Toast.makeText(this, e.message, Toast.LENGTH_LONG).show();
            finish();
        });
    }

    /**
     * Hiện đã dùng bao nhiêu hôm nay trên hạn mức đang áp dụng, và các dòng giải thích. Thanh tiến độ dùng thang
     * 1000, đã dùng dù ít vẫn hiện 1 vạch nhỏ.
     */
    private void render() {
        long daily = limits.effectiveDaily;
        long used = limits.usedToday;
        ((TextView) findViewById(R.id.tvUsed)).setText(Format.money(used) + " / " + Format.money(daily));
        LinearProgressIndicator bar = findViewById(R.id.usedBar);
        // Đã dùng ít vẫn hiện một vạch nhỏ cho dễ thấy
        int progress = (int) Math.min(1000, used * 1000 / Math.max(1, daily));
        bar.setProgressCompat(used > 0 ? Math.max(progress, 12) : 0, true);

        LinearLayout rows = findViewById(R.id.rows);
        rows.removeAllViews();
        Ui.addRow(getLayoutInflater(), rows, "Mỗi giao dịch",
                Format.money(Math.min(limits.perTransaction, daily)) + " VND");
        Ui.addRow(getLayoutInflater(), rows, "Mỗi ngày", Format.money(daily) + " VND");
        Ui.addRow(getLayoutInflater(), rows, "Tính vào hạn mức ngày", "Chuyển tiền, nạp ví, hoá đơn, nạp ĐT");
        Ui.addRow(getLayoutInflater(), rows, "Không cần quét khuôn mặt", "≤ " + Format.money(limits.faceThreshold) + " VND");
        if (!"verified".equals(limits.ekycStatus)) {
            Ui.addRow(getLayoutInflater(), rows, "Lưu ý", "Chưa xác thực CCCD: tối đa "
                    + Format.money(limits.effectiveDaily) + " VND/ngày")
                    .setTextColor(Ui.color(this, R.color.warning));
        }
    }

    /** Điền 1 mức vào ô nhập. */
    private void setInput(long value) {
        edtLimit.setText(Format.money(value));
        edtLimit.setSelection(edtLimit.length());
    }

    /** Số đang nhập. Chặn chuỗi quá 12 chữ số để không tràn kiểu long. */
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

    /**
     * Kiểm tra mức mới (trong khoảng server cho phép, tròn triệu, khác mức cũ) rồi hỏi PIN và gửi lên server.
     */
    private void save() {
        long value = input();
        if (limits == null) return;
        if (value < limits.minDaily || value > limits.maxDaily) {
            tilLimit.setError("Hạn mức từ " + Format.money(limits.minDaily) + " đến "
                    + Format.money(limits.maxDaily) + " VND");
            return;
        }
        if (value % 1_000_000 != 0) {
            tilLimit.setError("Hạn mức làm tròn đến triệu đồng");
            return;
        }
        if (value == limits.daily) {
            Toast.makeText(this, "Hạn mức không thay đổi", Toast.LENGTH_SHORT).show();
            return;
        }
        PinSheet.show(this, "Xác nhận đổi hạn mức thành " + Format.money(value) + " VND/ngày",
                new PinSheet.Listener() {
                    @Override
                    public void onSuccess(String pinToken) {
                        Api.call(TransferLimitActivity.this, Api.get().setLimits(new Dto.LimitsReq(value, pinToken)), l -> {
                            limits = l;
                            render();
                            Toast.makeText(TransferLimitActivity.this, "Đã lưu hạn mức mới",
                                    Toast.LENGTH_SHORT).show();
                        }, Api.toast(TransferLimitActivity.this));
                    }

                    @Override
                    public void onLocked(String message) {
                        new MaterialAlertDialogBuilder(TransferLimitActivity.this)
                                .setTitle("Tạm khoá")
                                .setMessage(message)
                                .setPositiveButton("Đã hiểu", (d, w) -> finish())
                                .setCancelable(false)
                                .show();
                    }
                });
    }
}
