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

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Banks;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.ui.support.CasesActivity;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.utils.Categories;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Receipts;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Chi tiết 1 giao dịch. Dùng chung cho mọi loại giao dịch (chuyển / nhận tiền, hoá đơn, nạp điện thoại,
 * ví, trả nợ...) nên các dòng thông tin thay đổi theo loại.
 * Từ đây có thể: sửa danh mục chi tiêu, chia sẻ, lưu biên lai thành ảnh, gửi yêu cầu tra soát, hoặc "Chuyển lại"
 * cho cùng người nhận.
 */
public class TransactionDetailActivity extends AppCompatActivity {

    private static final String EXTRA_TX = "extra_tx";
    private TextView tvCategory, tvAiTag;
    private Transaction tx;

    /** Gọi từ màn khác: TransactionDetailActivity.open(context, giaoDich) */
    public static void open(Context context, Transaction t) {
        Intent i = new Intent(context, TransactionDetailActivity.class);
        i.putExtra(EXTRA_TX, t);
        context.startActivity(i);
    }

    /**
     * Dựng màn từ đối tượng Transaction được truyền qua Intent (không gọi lại server).
     * isPerson = giao dịch với 1 người (có số tài khoản đối ứng); ngược lại là trả cho đơn vị (điện, nước, nhà
     * mạng...) thì trường counterpartyAccount chứa mã khách hàng hoặc số điện thoại được nạp.
     * Nút "Chuyển lại" chỉ hiện với giao dịch chuyển tiền đi cho người khác.
     */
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

        tx = (Transaction) getIntent().getSerializableExtra(EXTRA_TX);
        if (tx == null) {
            finish();
            return;
        }
        Transaction t = tx;
        boolean isPerson = t.isPerson();

        // ----- Thẻ số tiền -----
        String title;
        if (isPerson) title = (t.isIn() ? "Nhận tiền từ " : "Chuyển tiền đến ") + t.title();
        else if ("bill".equals(t.type)) title = "Thanh toán " + t.title();
        else if ("topup".equals(t.type)) title = "Nạp tiền điện thoại " + t.title();
        else title = t.title();
        String amount = Format.signedMoney(t.amount, t.isIn()) + " VND";

        ((TextView) findViewById(R.id.tvTitle)).setText(title);
        ((TextView) findViewById(R.id.tvAmount)).setText(amount);

        View iconBox = findViewById(R.id.iconBox);
        ImageView ivIcon = findViewById(R.id.ivIcon);
        iconBox.setBackgroundTintList(ColorStateList.valueOf(
                color(t.isIn() ? R.color.success_soft : R.color.danger_soft)));
        ivIcon.setImageResource(t.isIn() ? R.drawable.ic_arrow_in : R.drawable.ic_arrow_out);
        ImageViewCompat.setImageTintList(ivIcon, ColorStateList.valueOf(
                color(t.isIn() ? R.color.success : R.color.danger)));

        // ----- Các dòng thông tin -----
        String time = t.fullTime();
        String other = t.counterpartyAccount == null ? "" : Ui.groupAccount(t.counterpartyAccount)
                + (t.counterpartyBank == null ? "" : " · " + Banks.find(t.counterpartyBank).shortName);

        LinearLayout rows = findViewById(R.id.rows);
        addRow(rows, "Thời gian", time);
        if (t.isIn()) {
            addRow(rows, "Người gửi", t.title());
            if (isPerson) addRow(rows, "Số tài khoản", other);
            addRow(rows, "Đến tài khoản", AccountStore.accountDisplay());
        } else {
            addRow(rows, "Từ tài khoản", AccountStore.accountDisplay());
            addRow(rows, isPerson ? "Người nhận" : "Đơn vị nhận", t.title());
            if (isPerson) addRow(rows, "Số tài khoản", other);
            else if ("bill".equals(t.type)) addRow(rows, "Mã khách hàng", t.counterpartyAccount);
            else if ("topup".equals(t.type)) addRow(rows, "Số điện thoại", t.counterpartyAccount);
        }
        addRow(rows, "Nội dung", t.note == null || t.note.isEmpty() ? "—" : t.note);
        if (isPerson) {
            addRow(rows, "Hình thức", "napas247".equals(t.channel) ? "Chuyển nhanh Napas 247" : "Chuyển nội bộ 24/7");
        }
        addRow(rows, "Phí giao dịch", t.fee == 0 ? "Miễn phí" : Format.money(t.fee) + " VND")
                .setTextColor(color(t.fee == 0 ? R.color.success : R.color.text_primary));
        addRow(rows, "Số dư sau giao dịch", Format.money(t.balanceAfter) + " VND");
        addRow(rows, "Mã giao dịch", t.code);

        // ----- Danh mục -----
        tvCategory = findViewById(R.id.tvCategory);
        tvAiTag = findViewById(R.id.tvAiTag);
        showCategory();
        findViewById(R.id.rowCategory).setOnClickListener(v -> editCategory());

        // ----- Nút -----
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnShare).setOnClickListener(v -> {
            String text = title + "\nSố tiền: " + amount
                    + "\nThời gian: " + time
                    + "\nMã giao dịch: " + t.code;
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(send, "Chia sẻ giao dịch"));
        });
        View actions = (View) findViewById(R.id.btnReceipt).getParent();
        findViewById(R.id.btnReceipt).setOnClickListener(v ->
                Receipts.save(this, findViewById(R.id.content), "BienLai_" + t.code, actions, findViewById(R.id.rowCategory),
                        findViewById(R.id.btnDispute)));
        // Tra soát: gửi yêu cầu cho ngân hàng kiểm tra giao dịch này
        findViewById(R.id.btnDispute).setOnClickListener(v -> CasesActivity.request(this, t));
        View btnRepeat = findViewById(R.id.btnRepeat);
        btnRepeat.setVisibility(isPerson && !t.isIn() ? View.VISIBLE : View.GONE);
        btnRepeat.setOnClickListener(v -> {
            TransferRequest again = new TransferRequest();
            again.bankCode = t.counterpartyBank;
            again.accountNo = t.counterpartyAccount;
            again.amount = t.amount;
            again.note = t.note;
            TransferActivity.open(this, again);
        });
    }

    /** Dòng danh mục. Nhãn bên cạnh cho biết danh mục do hệ thống tự đoán hay người dùng đã tự sửa. */
    private void showCategory() {
        tvCategory.setText(Categories.of(tx));
        tvAiTag.setText(tx.categoryByUser ? "Bạn đã sửa" : "Tự phân loại");
    }

    /**
     * Chọn lại danh mục rồi lưu lên server (PATCH giao dịch), để màn Thống kê tính theo danh mục mới. Server trả
     * về giao dịch đã cập nhật.
     */
    private void editCategory() {
        int checked = Arrays.asList(Categories.ALL).indexOf(Categories.of(tx));
        new MaterialAlertDialogBuilder(this)
                .setTitle("Chọn danh mục")
                .setSingleChoiceItems(Categories.ALL, checked, (dialog, which) -> {
                    dialog.dismiss();
                    Api.call(this, Api.get().setCategory(tx.id, new Dto.CategoryReq(Categories.ALL[which])), updated -> {
                        tx = updated;
                        showCategory();
                    }, Api.toast(this));
                })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    /** Thêm 1 dòng "nhãn: giá trị", trả lại ô giá trị để đổi màu nếu cần. */
    private TextView addRow(LinearLayout parent, String label, String value) {
        View row = getLayoutInflater().inflate(R.layout.item_detail_row, parent, false);
        ((TextView) row.findViewById(R.id.tvLabel)).setText(label);
        TextView tv = row.findViewById(R.id.tvValue);
        tv.setText(value);
        parent.addView(row);
        return tv;
    }

    /** Viết tắt cho ContextCompat.getColor. */
    private int color(int res) {
        return ContextCompat.getColor(this, res);
    }

    /** Toast ngắn. */
    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}