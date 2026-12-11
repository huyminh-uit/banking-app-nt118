package vn.edu.uit.bankingapp.ui.home;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.SubScreenActivity;
import vn.edu.uit.bankingapp.ui.wallet.WalletsActivity;
import vn.edu.uit.bankingapp.data.Cards;
import vn.edu.uit.bankingapp.data.Loans;
import vn.edu.uit.bankingapp.ui.card.CardProductActivity;
import vn.edu.uit.bankingapp.ui.card.MyCardsActivity;
import vn.edu.uit.bankingapp.ui.loan.LoanProductActivity;
import vn.edu.uit.bankingapp.ui.loan.LoansActivity;
import vn.edu.uit.bankingapp.ui.account.SavingsActivity;
import vn.edu.uit.bankingapp.ui.promo.PromotionsActivity;
import vn.edu.uit.bankingapp.ui.payment.BillPaymentActivity;
import vn.edu.uit.bankingapp.ui.payment.TopUpActivity;
import vn.edu.uit.bankingapp.ui.qr.MyQrActivity;
import vn.edu.uit.bankingapp.ui.support.HelpCenterActivity;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity;
import vn.edu.uit.bankingapp.ui.transfer.TransferActivity.SimpleWatcher;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 58: tất cả dịch vụ, chia nhóm, có ô tìm kiếm. */
public class AllServicesActivity extends AppCompatActivity {

    /** Một ô dịch vụ. */
    private static class Item {
        final String label;
        final int icon, color, soft;
        final Runnable action;
        View view;

        Item(String label, int icon, int color, int soft, Runnable action) {
            this.label = label;
            this.icon = icon;
            this.color = color;
            this.soft = soft;
            this.action = action;
        }
    }

    /** Một nhóm: tiêu đề + thẻ chứa lưới 4 cột. */
    private static class Section {
        final String title;
        final List<Item> items = new ArrayList<>();
        View header, card;
        GridLayout grid;

        Section(String title) {
            this.title = title;
        }

        Section add(Item item) {
            items.add(item);
            return this;
        }
    }

    private final List<Section> sections = new ArrayList<>();

    /**
     * Khai báo các nhóm dịch vụ và các ô trong từng nhóm, rồi build() dựng giao diện. Thêm dịch vụ mới thì thêm 1
     * Item vào nhóm phù hợp ở đây.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_all_services);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.content));
        Ui.topBar(this, "Tất cả dịch vụ");

        sections.add(new Section("CHUYỂN TIỀN & THANH TOÁN")
                .add(new Item("Chuyển tiền", R.drawable.ic_send, R.color.info, R.color.info_soft,
                        () -> TransferActivity.open(this, null)))
                .add(new Item("QR của tôi", R.drawable.ic_qr_scan, R.color.primary, R.color.primary_soft,
                        () -> open(MyQrActivity.class)))
                .add(new Item("Hoá đơn", R.drawable.ic_bill, R.color.warning, R.color.warning_soft,
                        () -> open(BillPaymentActivity.class)))
                .add(new Item("Nạp ĐT", R.drawable.ic_phone, R.color.teal, R.color.teal_soft,
                        () -> open(TopUpActivity.class))));

        sections.add(new Section("THẺ")
                .add(new Item("Thẻ của tôi", R.drawable.ic_card, R.color.primary, R.color.primary_soft,
                        () -> MyCardsActivity.open(this)))
                .add(new Item("Thẻ nội địa", R.drawable.ic_card, R.color.info, R.color.info_soft,
                        () -> CardProductActivity.open(this, Cards.NAPAS)))
                .add(new Item("Thẻ Visa", R.drawable.ic_language, R.color.info, R.color.info_soft,
                        () -> CardProductActivity.open(this, Cards.VISA)))
                .add(new Item("Thẻ tín dụng", R.drawable.ic_wallet, R.color.warning, R.color.warning_soft,
                        () -> CardProductActivity.open(this, Cards.PLATINUM))));

        sections.add(new Section("VAY & TIẾT KIỆM")
                .add(new Item("Tiết kiệm", R.drawable.ic_savings, R.color.success, R.color.success_soft,
                        () -> open(SavingsActivity.class)))
                .add(new Item("Tiêu dùng", R.drawable.ic_user, R.color.primary, R.color.primary_soft,
                        () -> LoanProductActivity.open(this, Loans.CONSUMER)))
                .add(new Item("Kinh doanh", R.drawable.ic_trend, R.color.teal, R.color.teal_soft,
                        () -> LoanProductActivity.open(this, Loans.BUSINESS)))
                .add(new Item("Vay", R.drawable.ic_calendar, R.color.primary, R.color.primary_soft,
                        () -> LoansActivity.open(this))));

        sections.add(new Section("TIỆN ÍCH")
                .add(new Item("Thống kê AI", R.drawable.ic_chart, R.color.ai, R.color.ai_soft,
                        () -> SubScreenActivity.open(this, SubScreenActivity.SCREEN_STATS)))
                .add(new Item("Hỗ trợ", R.drawable.ic_help, R.color.cat_other, R.color.accent_soft,
                        () -> open(HelpCenterActivity.class)))
                .add(new Item("Ưu đãi", R.drawable.ic_gift, R.color.primary, R.color.primary_soft,
                        () -> open(PromotionsActivity.class)))
                .add(new Item("Liên kết ví", R.drawable.ic_wallet, R.color.teal, R.color.teal_soft,
                        () -> open(WalletsActivity.class))));

        build();

        TextInputEditText edtSearch = findViewById(R.id.edtSearch);
        edtSearch.addTextChangedListener(new SimpleWatcher(s -> filter(s.toString())));
    }

    /**
     * Dựng giao diện từ danh sách sections: mỗi nhóm gồm tiêu đề + thẻ chứa lưới 4 cột. Giữ lại view của từng ô và
     * từng nhóm để lúc tìm kiếm chỉ cần ẩn / hiện, không dựng lại.
     */
    private void build() {
        LinearLayout parent = findViewById(R.id.sections);
        for (Section sec : sections) {
            TextView header = new TextView(this);
            header.setText(sec.title);
            header.setTextSize(12);
            header.setLetterSpacing(0.06f);
            header.setTextColor(Ui.color(this, R.color.text_muted));
            header.setTypeface(header.getTypeface(), android.graphics.Typeface.BOLD);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = Ui.dp(this, 18);
            parent.addView(header, hlp);

            MaterialCardView card = new MaterialCardView(this, null,
                    com.google.android.material.R.attr.materialCardViewElevatedStyle);
            card.setCardBackgroundColor(Ui.color(this, R.color.surface));
            card.setRadius(Ui.dp(this, 18));
            card.setCardElevation(Ui.dp(this, 2));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.topMargin = Ui.dp(this, 8);
            parent.addView(card, clp);

            GridLayout grid = new GridLayout(this);
            grid.setColumnCount(4);
            grid.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8));
            card.addView(grid);

            for (Item item : sec.items) {
                View v = getLayoutInflater().inflate(R.layout.item_quick_action, grid, false);
                ImageView iv = v.findViewById(R.id.ivIcon);
                iv.setImageResource(item.icon);
                ImageViewCompat.setImageTintList(iv, Ui.tint(this, item.color));
                v.findViewById(R.id.iconBox).setBackgroundTintList(Ui.tint(this, item.soft));
                ((TextView) v.findViewById(R.id.tvLabel)).setText(item.label);
                v.setBackgroundResource(rippleRes());
                v.setOnClickListener(x -> item.action.run());
                item.view = v;
                grid.addView(v, cell());
            }
            sec.header = header;
            sec.card = card;
            sec.grid = grid;
        }
    }

    /** LayoutParams cho 1 ô chiếm đều 1/4 bề ngang lưới. */
    private GridLayout.LayoutParams cell() {
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        lp.width = 0;
        return lp;
    }

    /** Lấy hiệu ứng gợn khi bấm của theme hiện tại. */
    private int rippleRes() {
        android.util.TypedValue tv = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
        return tv.resourceId;
    }

    /** Lọc theo tên dịch vụ hoặc tên nhóm, không phân biệt dấu. */
    private void filter(String query) {
        String q = Ui.norm(query);
        boolean any = false;
        for (Section sec : sections) {
            boolean sectionMatch = !q.isEmpty() && Ui.norm(sec.title).contains(q);
            sec.grid.removeAllViews();
            int shown = 0;
            for (Item item : sec.items) {
                if (q.isEmpty() || sectionMatch || Ui.norm(item.label).contains(q)) {
                    sec.grid.addView(item.view, cell());
                    shown++;
                }
            }
            // Giữ đủ 4 cột để ô không bị kéo giãn khi còn ít kết quả
            for (int i = shown; i > 0 && i < 4; i++) sec.grid.addView(new View(this), cell());
            int vis = shown > 0 ? View.VISIBLE : View.GONE;
            sec.header.setVisibility(vis);
            sec.card.setVisibility(vis);
            any |= shown > 0;
        }
        findViewById(R.id.tvEmpty).setVisibility(any ? View.GONE : View.VISIBLE);
    }

    /** Mở 1 màn không cần tham số. */
    private void open(Class<?> screen) {
        startActivity(new Intent(this, screen));
    }

}
