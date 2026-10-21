package vn.edu.uit.bankingapp.ui.history;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Arrays;
import java.util.Locale;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Banks;
import vn.edu.uit.bankingapp.data.MockData;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.utils.Format;

public class TransactionDetailActivity extends AppCompatActivity {

    private static final String EXTRA_TX = "extra_tx";
    private static final Locale VI = Locale.forLanguageTag("vi-VN");
    private static final String[] CATEGORIES = {
            "Ăn uống", "Mua sắm", "Hoá đơn", "Di chuyển", "Chuyển tiền", "Thu nhập", "Khác"};

    private TextView tvCategory, tvAiTag;

    /** Gọi từ màn khác: TransactionDetailActivity.open(context, giaoDich) */
    public static void open(Context context, Transaction t) {
        Intent i = new Intent(context, TransactionDetailActivity.class);
        i.putExtra(EXTRA_TX, t);
        context.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_transaction_detail);

        View topBar = findViewById(R.id.topBar);
        View content = findViewById(R.id.content);
        int contentBottom = content.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            topBar.setPadding(0, bars.top, 0, 0);
            content.setPadding(content.getPaddingLeft(), content.getPaddingTop(),
                    content.getPaddingRight(), contentBottom + bars.bottom);
            return insets;
        });

        Transaction t = (Transaction) getIntent().getSerializableExtra(EXTRA_TX);
        if (t == null) {
            finish();
            return;
        }

        boolean isPerson = t.name.equals(t.name.toUpperCase(VI)); // tên người viết hoa toàn bộ
        int seed = Math.abs(t.name.hashCode() + (int) t.amount);

        // ----- Thẻ số tiền -----
        String title;
        if (isPerson) title = (t.isIn ? "Nhận tiền từ " : "Chuyển tiền đến ") + t.name;
        else title = t.isIn ? t.name : "Thanh toán " + t.name;
        String amount = Format.signedMoney(t.amount, t.isIn) + " VND";

        ((TextView) findViewById(R.id.tvTitle)).setText(title);
        ((TextView) findViewById(R.id.tvAmount)).setText(amount);

        View iconBox = findViewById(R.id.iconBox);
        ImageView ivIcon = findViewById(R.id.ivIcon);
        iconBox.setBackgroundTintList(ColorStateList.valueOf(
                color(t.isIn ? R.color.success_soft : R.color.danger_soft)));
        ivIcon.setImageResource(t.isIn ? R.drawable.ic_arrow_in : R.drawable.ic_arrow_out);
        ImageViewCompat.setImageTintList(ivIcon, ColorStateList.valueOf(
                color(t.isIn ? R.color.success : R.color.danger)));

        // ----- Các dòng thông tin -----
        String date = t.dateLabel.substring(t.dateLabel.indexOf(',') + 1).trim() + "/2026";
        String time = String.format(VI, "%02d:%02d", 7 + seed % 14, seed % 60);
        String code = String.format(VI, "FT26%03d %04d %02d", seed % 1000, seed % 10000, seed % 100);

        LinearLayout rows = findViewById(R.id.rows);
        addRow(rows, "Thời gian", time + " · " + date);
        if (t.isIn) {
            addRow(rows, "Người gửi", t.name);
            if (isPerson) addRow(rows, "Số tài khoản", accountOf(t.name));
            addRow(rows, "Đến tài khoản", MockData.ACCOUNT_NUMBER);
        } else {
            addRow(rows, "Từ tài khoản", MockData.ACCOUNT_NUMBER);
            addRow(rows, isPerson ? "Người nhận" : "Đơn vị nhận", t.name);
            if (isPerson) addRow(rows, "Số tài khoản", accountOf(t.name));
        }
        addRow(rows, "Nội dung", t.note);
        addRow(rows, "Phí giao dịch", "Miễn phí").setTextColor(color(R.color.success));
        addRow(rows, "Mã giao dịch", code);

        // ----- Danh mục -----
        tvCategory = findViewById(R.id.tvCategory);
        tvAiTag = findViewById(R.id.tvAiTag);
        tvCategory.setText(classify(t, isPerson));
        findViewById(R.id.rowCategory).setOnClickListener(v -> editCategory());

        // ----- Nút -----
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnShare).setOnClickListener(v -> {
            String text = title + "\nSố tiền: " + amount
                    + "\nThời gian: " + time + " " + date
                    + "\nMã giao dịch: " + code;
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(send, "Chia sẻ giao dịch"));
        });
        findViewById(R.id.btnReceipt).setOnClickListener(v -> toast("Tải biên lai: đang làm"));
        findViewById(R.id.btnRepeat).setOnClickListener(v -> {
            if (!isPerson) {
                toast("Chỉ chuyển lại được giao dịch chuyển tiền cho người khác");
                return;
            }
            TransferRequest again = new TransferRequest();
            again.bankCode = Banks.INTERNAL_CODE;
            again.accountNo = accountOf(t.name).replace(" ", "");
            again.amount = t.amount;
            TransferActivity.open(this, again);
        });
    }

    /** Phân loại tạm theo từ khoá. Sau này thay bằng gọi Gemini qua backend. */
    private String classify(Transaction t, boolean isPerson) {
        String s = (t.name + " " + t.note).toLowerCase(VI);
        if (t.isIn) return s.contains("lương") ? "Thu nhập" : "Chuyển tiền";
        if (s.contains("tra sua") || s.contains("trà sữa") || s.contains("cafe")
                || s.contains("an trua") || s.contains("ăn")) return "Ăn uống";
        if (s.contains("evn") || s.contains("điện") || s.contains("nước")
                || s.contains("nạp đt") || s.contains("viettel")) return "Hoá đơn";
        if (s.contains("siêu thị") || s.contains("cửa hàng") || s.contains("shopee")) return "Mua sắm";
        if (s.contains("grab") || s.contains("xăng")) return "Di chuyển";
        return isPerson ? "Chuyển tiền" : "Khác";
    }

    private void editCategory() {
        int checked = Arrays.asList(CATEGORIES).indexOf(tvCategory.getText().toString());
        new MaterialAlertDialogBuilder(this)
                .setTitle("Chọn danh mục")
                .setSingleChoiceItems(CATEGORIES, checked, (dialog, which) -> {
                    tvCategory.setText(CATEGORIES[which]);
                    tvAiTag.setText("Bạn đã sửa");
                    dialog.dismiss();
                })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    private String accountOf(String name) {
        if (name.contains("NHI")) return "1122 3344 55";
        if (name.contains("DUY")) return "5566 7788 90";
        return "0123 4567 89";
    }

    private TextView addRow(LinearLayout parent, String label, String value) {
        View row = getLayoutInflater().inflate(R.layout.item_detail_row, parent, false);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(label);
        TextView tv = row.findViewById(R.id.tvValue);
        tv.setText(value);
        parent.addView(row);
        return tv;
    }

    private int color(int res) {
        return ContextCompat.getColor(this, res);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}