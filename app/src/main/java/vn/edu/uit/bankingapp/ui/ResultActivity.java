package vn.edu.uit.bankingapp.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.io.Serializable;
import java.util.ArrayList;

import vn.edu.uit.bankingapp.MainActivity;
import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Cards;
import vn.edu.uit.bankingapp.data.model.TransferRequest;
import vn.edu.uit.bankingapp.ui.card.CardFaceView;
import vn.edu.uit.bankingapp.utils.Timeline;
import vn.edu.uit.bankingapp.data.api.Api;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.ui.auth.LoginActivity;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Receipts;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn kết quả dùng chung cho cả app, để khỏi phải làm chục màn "thành công / thất bại" gần giống nhau:
 * - Màn 34: thanh toán hoá đơn / nạp tiền thành công
 * - Màn 25: chuyển tiền thất bại
 * - Màn 57: đổi mật khẩu thành công
 * - Màn 66: mở thẻ thành công; 69, 77: đã gửi hồ sơ thẻ tín dụng / hồ sơ vay
 * Cách dùng: màn gọi tạo 1 Spec, điền những phần muốn hiện (tiêu đề, số tiền, các dòng chi tiết, 2 nút...) rồi gọi
 * ResultActivity.open(this, spec). Phần nào không điền thì màn này tự ẩn.
 * Spec đi qua Intent nên chỉ chứa được dữ liệu Serializable (chuỗi, số). Vì vậy muốn bấm nút mở màn khác thì
 * truyền TÊN LỚP dạng chuỗi (openClass) chứ không truyền được Intent hay callback.
 */
public class ResultActivity extends AppCompatActivity {

    public static final int ACTION_BACK = 0;   // đóng màn này, quay lại màn trước
    public static final int ACTION_HOME = 1;   // về Trang chủ
    public static final int ACTION_RETRY = 2;  // mở lại màn Chuyển tiền với thông tin cũ
    public static final int ACTION_LOGIN = 3;  // đã đăng xuất: về màn Đăng nhập, xoá các màn cũ
    public static final int ACTION_OPEN = 4;   // mở màn openClass (kèm 1 extra chuỗi nếu có)

    public static final int ICON_CHECK = 0;    // dấu tích xanh
    public static final int ICON_PENDING = 1;  // đồng hồ cam: hồ sơ đang chờ duyệt

    /** Nội dung màn kết quả. */
    public static class Spec implements Serializable {
        public boolean success = true;
        public String title = "";
        public long amount = 0;                                   // 0 = không hiện số tiền
        public String desc = "";
        public final ArrayList<String> rows = new ArrayList<>();  // nhãn, giá trị, nhãn, giá trị...
        public String autoPayKey = null;                          // != null thì hiện công tắc tự động thanh toán
        public String shareText = "";                             // rỗng = ẩn nút Chia sẻ / Tải biên lai
        public String note = "";                                  // hộp lưu ý màu cam (bấm để gọi tổng đài)
        public boolean noteInfo = false;                          // true: hộp lưu ý màu xanh, không bấm được
        public int icon = ICON_CHECK;
        public String cardKey = null;                             // != null thì hiện hình thẻ
        public final ArrayList<String> timeline = new ArrayList<>(); // tiêu đề, mô tả, trạng thái...
        public boolean secondaryTonal = false;                    // nút phụ nền hồng nhạt thay vì viền
        public String openClass = null;                           // dùng với ACTION_OPEN
        public String openKey = null, openValue = null;
        public String pairLetters = null;                         // != null: hiện ô ví ⟷ Banking App thay vòng tròn
        public int pairColor = 0;
        public String secondaryText = "";
        public int secondaryAction = ACTION_BACK;
        public String primaryText = "Về trang chủ";
        public int primaryAction = ACTION_HOME;
        public TransferRequest retry = null;

        /** Thêm 1 dòng "nhãn: giá trị". Trả lại this để viết nối tiếp: s.row(...).row(...). */
        public Spec row(String label, String value) {
            rows.add(label);
            rows.add(value);
            return this;
        }

        /** state: Timeline.TODO / DOING / DONE */
        public Spec step(String title, String sub, int state) {
            timeline.add(title);
            timeline.add(sub);
            timeline.add(String.valueOf(state));
            return this;
        }
    }

    private static final String EXTRA_SPEC = "spec";

    /** Mở màn kết quả với nội dung trong spec. */
    public static void open(Context c, Spec spec) {
        c.startActivity(new Intent(c, ResultActivity.class).putExtra(EXTRA_SPEC, spec));
    }

    private Spec spec;

    /**
     * Dựng màn theo spec, lần lượt từ trên xuống: biểu tượng (tích xanh / X đỏ / đồng hồ cam / cặp ô ví), hình
     * thẻ, các bước tiến trình, tiêu đề + số tiền, hộp lưu ý, các dòng chi tiết, công tắc tự động thanh toán, nút
     * chia sẻ / biên lai, 2 nút dưới cùng.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_payment_success);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.content), findViewById(R.id.bottomBar));

        spec = (Spec) getIntent().getSerializableExtra(EXTRA_SPEC);
        if (spec == null) {
            finish();
            return;
        }

        if (!spec.success) {
            findViewById(R.id.resultCircle).setBackgroundTintList(Ui.tint(this, R.color.danger_soft));
            ImageView iv = findViewById(R.id.ivResult);
            iv.setImageResource(R.drawable.ic_close);
            ImageViewCompat.setImageTintList(iv, Ui.tint(this, R.color.danger));
            findViewById(R.id.shareRow).setVisibility(View.GONE);
            View support = findViewById(R.id.boxSupport);
            support.setVisibility(View.VISIBLE);
            support.setOnClickListener(v ->
                    startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:19001234"))));
        }

        if (spec.success && spec.icon == ICON_PENDING) {
            findViewById(R.id.resultCircle).setBackgroundTintList(Ui.tint(this, R.color.warning_soft));
            ImageView iv = findViewById(R.id.ivResult);
            iv.setImageResource(R.drawable.ic_history);
            ImageViewCompat.setImageTintList(iv, Ui.tint(this, R.color.warning));
        }
        if (spec.pairLetters != null) {
            findViewById(R.id.resultCircle).setVisibility(View.GONE);
            findViewById(R.id.linkPair).setVisibility(View.VISIBLE);
            TextView tile = findViewById(R.id.tvWalletTile);
            tile.setText(spec.pairLetters);
            tile.setBackgroundTintList(android.content.res.ColorStateList.valueOf(spec.pairColor));
            findViewById(R.id.pairMid).setBackgroundTintList(Ui.tint(this, R.color.success));
            ImageView ivPair = findViewById(R.id.ivPair);
            ivPair.setImageResource(R.drawable.ic_check);
            ImageViewCompat.setImageTintList(ivPair, Ui.tint(this, R.color.white));
        }
        if (spec.cardKey != null) {
            CardFaceView card = findViewById(R.id.cardFace);
            card.setType(Cards.get(spec.cardKey));
            card.setVisibility(View.VISIBLE);
        }
        if (!spec.timeline.isEmpty()) {
            findViewById(R.id.cardTimeline).setVisibility(View.VISIBLE);
            LinearLayout timeline = findViewById(R.id.timeline);
            for (int i = 0; i + 2 < spec.timeline.size(); i += 3) {
                Timeline.add(timeline, Integer.parseInt(spec.timeline.get(i + 2)), spec.timeline.get(i),
                        spec.timeline.get(i + 1), i + 3 >= spec.timeline.size());
            }
        }

        ((TextView) findViewById(R.id.tvTitle)).setText(spec.title);
        TextView tvAmount = findViewById(R.id.tvAmount);
        tvAmount.setText(Format.money(spec.amount) + " VND");
        tvAmount.setVisibility(spec.success && spec.amount > 0 ? View.VISIBLE : View.GONE);
        if (spec.success && spec.shareText.isEmpty()) findViewById(R.id.shareRow).setVisibility(View.GONE);
        if (!spec.note.isEmpty()) {
            View box = findViewById(R.id.boxSupport);
            box.setVisibility(View.VISIBLE);
            ((TextView) findViewById(R.id.tvSupport)).setText(spec.note);
            ImageView ivSupport = findViewById(R.id.ivSupport);
            if (spec.noteInfo) {
                box.setBackgroundTintList(Ui.tint(this, R.color.info_soft));
                ivSupport.setImageResource(R.drawable.ic_shield);
                ImageViewCompat.setImageTintList(ivSupport, Ui.tint(this, R.color.info));
            } else {
                ivSupport.setImageResource(R.drawable.ic_alert);
                box.setOnClickListener(v ->
                        startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:19001234"))));
            }
        }

        // Đã bị đăng xuất thì nút Back cũng phải về màn Đăng nhập
        if (spec.primaryAction == ACTION_LOGIN) {
            getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    act(ACTION_LOGIN);
                }
            });
        }
        ((TextView) findViewById(R.id.tvDesc)).setText(spec.desc);

        LinearLayout rows = findViewById(R.id.rows);
        for (int i = 0; i + 1 < spec.rows.size(); i += 2) {
            TextView value = Ui.addRow(getLayoutInflater(), rows, spec.rows.get(i), spec.rows.get(i + 1));
            if (spec.rows.get(i).startsWith("Mã lỗi")) value.setTextColor(Ui.color(this, R.color.danger));
            String v = spec.rows.get(i + 1);
            if (v.equals("Đã kích hoạt") || v.equals("Miễn phí")) value.setTextColor(Ui.color(this, R.color.success));
        }

        if (spec.autoPayKey != null) {
            // autoPayKey = "dịch vụ|mã khách hàng". Trạng thái bật / tắt lưu ở máy chủ: máy chủ là nơi tự trích tiền khi có hoá đơn mới.
            findViewById(R.id.cardAutoPay).setVisibility(View.VISIBLE);
            MaterialSwitch sw = findViewById(R.id.swAutoPay);
            String[] key = spec.autoPayKey.split("\\|", 2);
            sw.setEnabled(false);
            Api.call(this, Api.get().autopay(), list -> {
                if (list != null) {
                    for (Dto.Autopay a : list) {
                        if (a.service.equals(key[0]) && a.customerCode.equalsIgnoreCase(key[1])) sw.setChecked(a.enabled);
                    }
                }
                sw.setEnabled(true);
            }, e -> sw.setEnabled(true));
            sw.setOnCheckedChangeListener((b, on) -> {
                if (!b.isPressed()) return;   // chỉ xử lý khi người dùng tự gạt, không phải lúc nạp trạng thái ban đầu
                sw.setEnabled(false);
                Api.call(this, Api.get().setAutopay(new Dto.AutopayReq(key[0], key[1], on)), r -> {
                    sw.setEnabled(true);
                    Toast.makeText(this, on ? "Đã bật tự động thanh toán. Hoá đơn kỳ sau sẽ được tự trích từ tài khoản."
                            : "Đã tắt tự động thanh toán", Toast.LENGTH_LONG).show();
                }, e -> {
                    sw.setChecked(!on);
                    sw.setEnabled(true);
                    Toast.makeText(this, e.message, Toast.LENGTH_LONG).show();
                });
            });
        }

        findViewById(R.id.btnShare).setOnClickListener(v -> {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, spec.shareText);
            startActivity(Intent.createChooser(send, "Chia sẻ"));
        });
        findViewById(R.id.btnReceipt).setOnClickListener(v -> Receipts.save(this, findViewById(R.id.content),
                "BienLai_" + System.currentTimeMillis(), findViewById(R.id.shareRow), findViewById(R.id.cardAutoPay)));

        MaterialButton secondary = findViewById(R.id.btnSecondary);
        MaterialButton primary = findViewById(R.id.btnPrimary);
        secondary.setText(spec.secondaryText);
        if (spec.secondaryTonal) {
            secondary.setBackgroundTintList(Ui.tint(this, R.color.primary_soft));
            secondary.setStrokeWidth(0);
            secondary.setTextColor(Ui.color(this, R.color.primary_dark));
        }
        secondary.setVisibility(spec.secondaryText.isEmpty() ? View.GONE : View.VISIBLE);
        primary.setText(spec.primaryText);
        secondary.setOnClickListener(v -> act(spec.secondaryAction));
        primary.setOnClickListener(v -> act(spec.primaryAction));
    }

    /**
     * Xử lý 2 nút dưới cùng theo mã ACTION_*.
     * - HOME: quay về MainActivity đang có sẵn, CLEAR_TOP sẽ đóng hết các màn nằm trên nó.
     * - LOGIN: xoá sạch mọi màn rồi mở Đăng nhập (dùng sau khi đổi mật khẩu vì phiên đã bị thu hồi).
     * - OPEN: mở màn có tên lớp trong spec.openClass, tên sai thì về Trang chủ.
     * - RETRY: mở lại màn Chuyển tiền với thông tin cũ.
     * Cuối cùng luôn đóng màn kết quả.
     */
    private void act(int action) {
        if (action == ACTION_HOME) {
            Intent home = new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(home);
        } else if (action == ACTION_LOGIN) {
            startActivity(new Intent(this, LoginActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        } else if (action == ACTION_OPEN && spec.openClass != null) {
            try {
                Intent i = new Intent(this, Class.forName(spec.openClass))
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                if (spec.openKey != null) i.putExtra(spec.openKey, spec.openValue);
                startActivity(i);
            } catch (ClassNotFoundException e) {
                startActivity(new Intent(this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            }
        } else if (action == ACTION_RETRY) {
            TransferActivity.open(this, spec.retry);
        }
        finish();
    }
}
