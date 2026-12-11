package vn.edu.uit.bankingapp.ui.support;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.model.Transaction;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Tra soát giao dịch: danh sách các yêu cầu của tôi, hoặc chi tiết 1 yêu cầu (khi mở kèm mã phiếu).
 * Yêu cầu mới được gửi từ màn Chi tiết giao dịch; nhân viên ngân hàng xử lý trên web quản trị.
 */
public class CasesActivity extends AppCompatActivity {

    private static final String EXTRA_CODE = "code";
    private static final String[] KEYS = {"wrong_recipient", "not_received", "double_charge", "unauthorized", "other"};
    private static final String[] LABELS = {"Chuyển nhầm người nhận", "Người nhận chưa nhận được tiền", "Bị trừ tiền 2 lần",
            "Giao dịch không do tôi thực hiện", "Vấn đề khác"};

    /** Mở danh sách các yêu cầu tra soát của tôi. */
    public static void open(Context c) {
        c.startActivity(new Intent(c, CasesActivity.class));
    }

    /**
     * Mở chi tiết 1 yêu cầu theo mã phiếu. Cùng 1 Activity, có mã thì hiện chi tiết, không có thì hiện danh sách.
     */
    public static void openCase(Context c, String code) {
        c.startActivity(new Intent(c, CasesActivity.class).putExtra(EXTRA_CODE, code));
    }

    /** Gửi yêu cầu tra soát cho 1 giao dịch: chọn loại vấn đề → mô tả → gửi lên ngân hàng. */
    public static void request(Activity a, Transaction t) {
        new MaterialAlertDialogBuilder(a)
                .setTitle("Bạn gặp vấn đề gì với giao dịch này?")
                .setItems(LABELS, (d, which) -> describe(a, t, which))
                .setNegativeButton("Huỷ", null)
                .show();
    }

    /**
     * Bước 2 của gửi yêu cầu: sau khi chọn loại vấn đề thì nhập mô tả (ít nhất 10 ký tự) và gửi lên server. Mỗi
     * giao dịch chỉ có 1 yêu cầu đang mở; gửi trùng thì server trả CASE_EXISTS và app dẫn sang danh sách yêu cầu.
     * Hàm static nhận Activity vì được gọi từ màn Chi tiết giao dịch chứ không phải từ chính màn này.
     */
    private static void describe(Activity a, Transaction t, int which) {
        View view = a.getLayoutInflater().inflate(R.layout.dialog_input, null);
        TextInputEditText edt = view.findViewById(R.id.edt);
        edt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        edt.setMaxLines(5);
        edt.setHint("Mô tả vấn đề (ít nhất 10 ký tự)");
        new MaterialAlertDialogBuilder(a)
                .setTitle(LABELS[which])
                .setMessage("Giao dịch " + t.code + " · " + Format.signedMoney(t.amount, t.isIn()) + " VND")
                .setView(view)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Gửi yêu cầu", (d, w) -> {
                    String text = edt.getText() == null ? "" : edt.getText().toString().trim();
                    if (text.length() < 10) {
                        Toast.makeText(a, "Vui lòng mô tả rõ hơn (ít nhất 10 ký tự)", Toast.LENGTH_LONG).show();
                        return;
                    }
                    Api.call(a, Api.get().createCase(new Dto.CaseReq(t.id, KEYS[which], text)), c -> {
                        Toast.makeText(a, "Đã gửi yêu cầu tra soát " + c.code, Toast.LENGTH_LONG).show();
                        openCase(a, c.code);
                    }, e -> {
                        if (e.is("CASE_EXISTS")) {
                            new MaterialAlertDialogBuilder(a).setTitle("Giao dịch đang được tra soát").setMessage(e.message)
                                    .setNegativeButton("Đóng", null)
                                    .setPositiveButton("Xem yêu cầu của tôi", (x, y) -> open(a)).show();
                        } else {
                            Toast.makeText(a, e.message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .show();
    }

    private String code;

    /** Đổi tiêu đề và câu hướng dẫn theo chế độ danh sách / chi tiết. */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_cases);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        code = getIntent().getStringExtra(EXTRA_CODE);
        Ui.topBar(this, code == null ? "Tra soát giao dịch" : "Yêu cầu " + code);
        ((TextView) findViewById(R.id.tvSection)).setText(code == null ? "YÊU CẦU CỦA TÔI" : "THÔNG TIN YÊU CẦU");
        ((TextView) findViewById(R.id.tvIntro)).setText(code == null
                ? "Để gửi yêu cầu mới: vào Lịch sử, mở giao dịch cần tra soát rồi bấm \"Yêu cầu tra soát giao dịch này\"."
                : "Ngân hàng phản hồi trong thời hạn xử lý ghi bên dưới. Kết quả cũng được gửi qua mục Thông báo.");
    }

    /** Tải lại mỗi lần màn hiện lên (nhân viên có thể vừa phản hồi). */
    @Override
    protected void onResume() {
        super.onResume();
        if (code == null) loadList();
        else loadCase();
    }

    /** Màu theo trạng thái: đã giải quyết xanh, từ chối đỏ, đang xử lý cam. */
    private int statusColor(String status) {
        if ("resolved".equals(status)) return R.color.success;
        if ("rejected".equals(status)) return R.color.danger;
        return R.color.warning;
    }

    /** Tải và vẽ danh sách yêu cầu, bấm 1 dòng mở chi tiết. */
    private void loadList() {
        Api.call(this, Api.get().cases(), r -> {
            LinearLayout rows = findViewById(R.id.rows);
            rows.removeAllViews();
            if (r.items == null || r.items.isEmpty()) {
                TextView tv = new TextView(this);
                tv.setText("Bạn chưa có yêu cầu tra soát nào.");
                tv.setTextColor(Ui.color(this, R.color.text_secondary));
                tv.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
                rows.addView(tv);
                return;
            }
            for (Dto.Case c : r.items) {
                View row = getLayoutInflater().inflate(R.layout.item_account_row, rows, false);
                int color = statusColor(c.status);
                row.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, R.color.bg_app));
                ImageView iv = row.findViewById(R.id.ivIcon);
                iv.setImageResource(R.drawable.ic_refresh);
                ImageViewCompat.setImageTintList(iv, Ui.tint(this, color));
                ((TextView) row.findViewById(R.id.tvTitle)).setText(c.categoryName);
                ((TextView) row.findViewById(R.id.tvSub)).setText(c.code + " · " + Format.dateTime(c.createdAt));
                TextView status = row.findViewById(R.id.tvAmount);
                status.setText(c.statusName);
                status.setTextSize(12);
                status.setTextColor(Ui.color(this, color));
                row.setOnClickListener(v -> openCase(this, c.code));
                rows.addView(row);
            }
        }, Api.toast(this));
    }

    /** Tải chi tiết 1 yêu cầu, lỗi (mã không tồn tại) thì đóng màn. */
    private void loadCase() {
        Api.call(this, Api.get().caseDetail(code), this::showCase, e -> {
            Toast.makeText(this, e.message, Toast.LENGTH_LONG).show();
            finish();
        });
    }

    /**
     * Chi tiết yêu cầu: thông tin chung, số tiền đã hoàn (nếu có) và dòng trao đổi qua lại giữa khách với ngân
     * hàng. Yêu cầu còn mở thì hiện nút gửi bổ sung thông tin.
     */
    private void showCase(Dto.Case c) {
        LinearLayout rows = findViewById(R.id.rows);
        rows.removeAllViews();
        rows.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        Ui.addRow(getLayoutInflater(), rows, "Trạng thái", c.statusName).setTextColor(Ui.color(this, statusColor(c.status)));
        Ui.addRow(getLayoutInflater(), rows, "Vấn đề", c.categoryName);
        if (c.txCode != null) {
            Ui.addRow(getLayoutInflater(), rows, "Giao dịch", c.txCode);
            Ui.addRow(getLayoutInflater(), rows, "Số tiền giao dịch", Format.money(c.txAmount) + " VND");
        }
        Ui.addRow(getLayoutInflater(), rows, "Gửi lúc", Format.dateTime(c.createdAt));
        if (c.open) Ui.addRow(getLayoutInflater(), rows, "Hạn xử lý", Format.dateTime(c.dueAt));
        else Ui.addRow(getLayoutInflater(), rows, "Đóng lúc", Format.dateTime(c.resolvedAt));
        if (c.refundAmount > 0) {
            Ui.addRow(getLayoutInflater(), rows, "Đã hoàn tiền", Format.money(c.refundAmount) + " VND").setTextColor(Ui.color(this, R.color.success));
        }

        findViewById(R.id.tvSection2).setVisibility(View.VISIBLE);
        findViewById(R.id.cardEvents).setVisibility(View.VISIBLE);
        LinearLayout events = findViewById(R.id.events);
        events.removeAllViews();
        if (c.events != null) {
            for (Dto.CaseEvent e : c.events) {
                boolean mine = "customer".equals(e.actor);
                TextView who = new TextView(this);
                who.setText((mine ? "Bạn" : "Ngân hàng") + " · " + Format.dateTime(e.createdAt));
                who.setTextSize(12);
                who.setTextColor(Ui.color(this, mine ? R.color.text_muted : R.color.primary));
                TextView body = new TextView(this);
                body.setText(e.body);
                body.setTextSize(14);
                body.setTextColor(Ui.color(this, R.color.text_primary));
                body.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 12));
                events.addView(who);
                events.addView(body);
            }
        }

        View btn = findViewById(R.id.btnAction);
        btn.setVisibility(c.open ? View.VISIBLE : View.GONE);
        btn.setOnClickListener(v -> reply());
    }

    /** Bổ sung thông tin cho ngân hàng khi phiếu còn mở. */
    private void reply() {
        View view = getLayoutInflater().inflate(R.layout.dialog_input, null);
        TextInputEditText edt = view.findViewById(R.id.edt);
        edt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        edt.setMaxLines(5);
        edt.setHint("Nội dung bổ sung");
        new MaterialAlertDialogBuilder(this)
                .setTitle("Bổ sung thông tin")
                .setView(view)
                .setNegativeButton("Huỷ", null)
                .setPositiveButton("Gửi", (d, w) -> {
                    String text = edt.getText() == null ? "" : edt.getText().toString().trim();
                    if (text.isEmpty()) return;
                    Api.call(this, Api.get().replyCase(code, new Dto.ChatReq(text)), ok -> loadCase(), Api.toast(this));
                })
                .show();
    }
}
