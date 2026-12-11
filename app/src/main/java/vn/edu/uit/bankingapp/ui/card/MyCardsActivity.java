package vn.edu.uit.bankingapp.ui.card;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.Cards;
import vn.edu.uit.bankingapp.data.api.Dto;
import vn.edu.uit.bankingapp.data.AccountStore;
import vn.edu.uit.bankingapp.ui.NoticeDialog;
import vn.edu.uit.bankingapp.ui.transfer.PinSheet;
import vn.edu.uit.bankingapp.utils.Format;
import vn.edu.uit.bankingapp.utils.Ui;

/**
 * Màn 59: thẻ của tôi. Phần trên là các thẻ đang có, vuốt ngang để đổi thẻ (ViewPager2); tên, trạng thái và 4 nút
 * thao tác bên dưới đổi theo thẻ đang xem. Phần dưới cùng liệt kê các loại thẻ chưa có để mở thêm.
 * Xem số thẻ và mở khoá ở đây làm y như ở màn chi tiết thẻ (đều qua PinSheet và lớp Cards).
 */
public class MyCardsActivity extends AppCompatActivity {

    private static final long SHOW_NUMBER_MS = 30_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private List<Cards.Type> owned;
    private ViewPager2 pager;
    private LinearLayout dots;
    private Cards.Type showingFull = null;   // thẻ đang hiện đủ số

    /**
     * Tính chiều cao khung vuốt theo bề ngang màn hình, vì CardFaceView tự suy chiều cao từ chiều rộng. Vuốt sang
     * thẻ khác thì cập nhật phần thông tin bên dưới.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_my_cards);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Thẻ của tôi");

        pager = findViewById(R.id.pager);
        dots = findViewById(R.id.dots);

        // Chiều cao khung vuốt = chiều cao thẻ (theo tỉ lệ thẻ thật) + chỗ cho bóng đổ
        int cardWidth = getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 40 + 24);
        pager.getLayoutParams().height = Math.round(cardWidth / 1.586f) + Ui.dp(this, 16);
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                bindInfo();
            }
        });
    }

    /**
     * Tải lại danh sách thẻ mỗi lần màn hiện lên (vừa mở thẻ mới, vừa khoá thẻ ở màn chi tiết...). Giữ nguyên vị
     * trí thẻ đang xem nếu còn.
     */
    @Override
    protected void onResume() {
        super.onResume();
        // Thẻ, trạng thái thẻ lấy từ server mỗi lần mở lại màn
        Cards.refresh(this, () -> {
            if (isFinishing()) return;
            int keep = pager.getCurrentItem();
            owned = Cards.owned(this);
            pager.setAdapter(new PageAdapter());
            if (!owned.isEmpty()) pager.setCurrentItem(Math.min(keep, owned.size() - 1), false);
            bindInfo();
            buildProducts();
        });
    }

    /** Thẻ đang nằm giữa khung vuốt. Kẹp chỉ số trong khoảng hợp lệ phòng lúc danh sách vừa ngắn đi. */
    private Cards.Type current() {
        return owned.get(Math.max(0, Math.min(pager.getCurrentItem(), owned.size() - 1)));
    }

    /** Tên thẻ, trạng thái, 4 nút thao tác của thẻ đang xem. */
    private void bindInfo() {
        if (owned == null || owned.isEmpty()) return;
        Cards.Type t = current();
        ((TextView) findViewById(R.id.tvCardName)).setText(t.fullName);
        ((TextView) findViewById(R.id.tvCardSub)).setText("Liên kết TK " + AccountStore.accountDisplay());

        TextView status = findViewById(R.id.tvStatus);
        boolean active = !Cards.setting(this, t.key, Cards.SET_LOCKED) && !Cards.setting(this, t.key, Cards.SET_LOST);
        status.setText(Cards.statusText(this, t.key));
        status.setTextColor(Ui.color(this, active ? R.color.success : R.color.danger));
        status.setBackgroundTintList(Ui.tint(this, active ? R.color.success_soft : R.color.danger_soft));

        // Chấm trang
        dots.removeAllViews();
        if (owned.size() > 1) {
            for (int i = 0; i < owned.size(); i++) {
                View d = new View(this);
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(Ui.dp(this, 3));
                g.setColor(Ui.color(this, i == pager.getCurrentItem() ? R.color.primary : R.color.border));
                d.setBackground(g);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        Ui.dp(this, i == pager.getCurrentItem() ? 16 : 6), Ui.dp(this, 6));
                lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
                dots.addView(d, lp);
            }
        }

        boolean locked = Cards.setting(this, t.key, Cards.SET_LOCKED);
        GridLayout grid = findViewById(R.id.gridActions);
        grid.removeAllViews();
        addAction(grid, R.drawable.ic_lock, locked ? "Mở khoá" : "Khoá thẻ", () -> toggleLock(t));
        addAction(grid, showingFull == t ? R.drawable.ic_eye_off : R.drawable.ic_eye,
                showingFull == t ? "Ẩn số thẻ" : "Xem số thẻ", () -> toggleNumber(t));
        Dto.Card card = Cards.card(t.key);
        String limitText = t.credit && card != null
                ? "Hạn mức tín dụng " + Format.money(card.creditLimit) + " VND, còn được chi tiêu "
                        + Format.money(card.creditAvailable) + " VND. Sao kê ngày 25, hạn thanh toán ngày 10 tháng sau."
                : "Thanh toán và rút tiền tối đa " + Format.money(Cards.DEBIT_DAILY_LIMIT)
                        + " VND/ngày, trừ vào số dư tài khoản " + AccountStore.accountDisplay() + ".";
        addAction(grid, R.drawable.ic_wallet, "Hạn mức", () -> new MaterialAlertDialogBuilder(this)
                .setTitle("Hạn mức thẻ")
                .setMessage(limitText)
                .setPositiveButton("Đóng", null)
                .show());
        addAction(grid, R.drawable.ic_settings, "Cài đặt", () -> CardDetailActivity.open(this, t.key));
    }

    /** 1 trong 4 nút thao tác (khoá, xem số, hạn mức, cài đặt), chia đều 4 cột. */
    private void addAction(GridLayout grid, int icon, String label, Runnable action) {
        View item = getLayoutInflater().inflate(R.layout.item_quick_action, grid, false);
        ImageView iv = item.findViewById(R.id.ivIcon);
        iv.setImageResource(icon);
        ImageViewCompat.setImageTintList(iv, Ui.tint(this, R.color.primary));
        item.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, R.color.primary_soft));
        ((TextView) item.findViewById(R.id.tvLabel)).setText(label);
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        lp.width = 0;
        item.setLayoutParams(lp);
        item.setOnClickListener(v -> action.run());
        grid.addView(item);
    }

    /**
     * Nút Khoá thẻ / Mở khoá. Khoá thì chỉ hỏi lại 1 câu; mở khoá phải nhập PIN; thẻ đã báo mất hoặc bị ngân hàng
     * khoá thì không tự mở được.
     */
    private void toggleLock(Cards.Type t) {
        if (Cards.setting(this, t.key, Cards.SET_LOST)) {
            Toast.makeText(this, "Thẻ đã báo mất, không mở khoá được", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Cards.setting(this, t.key, Cards.SET_LOCKED)) {
            if (Cards.lockedByBank(t.key)) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Thẻ bị ngân hàng tạm khoá")
                        .setMessage("Vui lòng gọi tổng đài 1900 1234 hoặc nhắn tin cho nhân viên hỗ trợ để mở khoá.")
                        .setPositiveButton("Đóng", null)
                        .show();
                return;
            }
            PinSheet.show(this, "Mở khoá " + t.fullName, new PinSheet.Listener() {
                @Override
                public void onSuccess(String pinToken) {
                    Cards.update(MyCardsActivity.this, t.key, Cards.SET_LOCKED, false, pinToken, ok -> {
                        if (ok) Toast.makeText(MyCardsActivity.this, "Đã mở khoá thẻ", Toast.LENGTH_SHORT).show();
                        refresh();
                    });
                }

                @Override
                public void onLocked(String message) {
                    Toast.makeText(MyCardsActivity.this, "Nhập sai PIN quá 3 lần, thử lại sau",
                            Toast.LENGTH_LONG).show();
                }
            });
            return;
        }
        new NoticeDialog(this, R.drawable.ic_lock, R.color.warning, R.color.warning_soft, "Khoá thẻ tạm thời?",
                "Thẻ sẽ không thanh toán hay rút tiền được cho tới khi bạn mở khoá lại trên app.")
                .negative("Huỷ", null)
                .positive("Khoá thẻ", false, () -> Cards.update(this, t.key, Cards.SET_LOCKED, true, null, ok -> {
                    if (ok) Toast.makeText(this, "Đã khoá thẻ", Toast.LENGTH_SHORT).show();
                    refresh();
                }))
                .show();
    }

    /** Xem đủ số thẻ sau khi nhập PIN, tự ẩn lại sau 30 giây. */
    private void toggleNumber(Cards.Type t) {
        if (showingFull == t) {
            showingFull = null;
            Cards.hideNumber(t.key);
            refresh();
            return;
        }
        PinSheet.show(this, "Xem số thẻ " + t.fullName, new PinSheet.Listener() {
            @Override
            public void onSuccess(String pinToken) {
                Cards.reveal(MyCardsActivity.this, t.key, pinToken, ok -> {
                    if (!ok) return;
                    showingFull = t;
                    refresh();
                    handler.removeCallbacksAndMessages(null);
                    handler.postDelayed(() -> {
                        showingFull = null;
                        Cards.hideNumber(t.key);
                        refresh();
                    }, SHOW_NUMBER_MS);
                });
            }

            @Override
            public void onLocked(String message) {
                Toast.makeText(MyCardsActivity.this, "Nhập sai PIN quá 3 lần, thử lại sau", Toast.LENGTH_LONG).show();
            }
        });
    }

    /** Vẽ lại hình thẻ trong khung vuốt và phần thông tin bên dưới (không gọi server). */
    private void refresh() {
        if (pager.getAdapter() != null) pager.getAdapter().notifyDataSetChanged();
        bindInfo();
    }

    /** Mục "Mở thẻ mới": các loại thẻ chưa có. */
    private void buildProducts() {
        LinearLayout list = findViewById(R.id.products);
        list.removeAllViews();
        String[] credit = Cards.creditApplication(this);
        for (Cards.Type t : Cards.ALL) {
            if (Cards.isOwned(this, t.key)) continue;
            View row = getLayoutInflater().inflate(R.layout.item_card_product, list, false);
            CardFaceView mini = row.findViewById(R.id.cardMini);
            mini.setMini(true);
            mini.setType(t);
            ((TextView) row.findViewById(R.id.tvTitle)).setText(t.fullName);
            TextView sub = row.findViewById(R.id.tvSub);
            Dto.CreditApplication last = Cards.lastCreditApplication();
            if (t.credit && credit != null) {
                sub.setText("Hồ sơ " + credit[0] + " đang thẩm định");
                sub.setTextColor(Ui.color(this, R.color.warning));
            } else if (t.credit && last != null && "rejected".equals(last.status)) {
                sub.setText("Hồ sơ " + last.code + " chưa được duyệt: " + last.reason);
                sub.setTextColor(Ui.color(this, R.color.danger));
            } else {
                sub.setText(t.listSub);
            }
            row.setOnClickListener(v -> CardProductActivity.open(this, t.key));
            list.addView(row);
        }
        if (list.getChildCount() == 0) {
            TextView tv = new TextView(this);
            tv.setText("Bạn đã có đủ các loại thẻ của Banking App.");
            tv.setTextColor(Ui.color(this, R.color.text_secondary));
            tv.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
            list.addView(tv);
        }
    }

    /** Cấp từng trang cho khung vuốt, mỗi trang là 1 hình thẻ. Bấm vào hình thẻ mở màn chi tiết. */
    private class PageAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_card_page, parent, false);
            return new RecyclerView.ViewHolder(v) {};
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            Cards.Type t = owned.get(position);
            CardFaceView face = h.itemView.findViewById(R.id.cardFace);
            face.setType(t);
            face.setShowFull(showingFull == t);
            face.setLocked(Cards.setting(MyCardsActivity.this, t.key, Cards.SET_LOCKED)
                    || Cards.setting(MyCardsActivity.this, t.key, Cards.SET_LOST));
            face.setOnClickListener(v -> CardDetailActivity.open(MyCardsActivity.this, t.key));
        }

        @Override
        public int getItemCount() {
            return owned.size();
        }
    }

    /** Huỷ hẹn giờ tự ẩn số thẻ. */
    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** Mở màn Thẻ của tôi. */
    public static void open(android.content.Context c) {
        c.startActivity(new Intent(c, MyCardsActivity.class));
    }
}
