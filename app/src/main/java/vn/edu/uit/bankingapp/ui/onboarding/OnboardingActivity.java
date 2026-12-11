package vn.edu.uit.bankingapp.ui.onboarding;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.button.MaterialButton;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.auth.LoginActivity;
import vn.edu.uit.bankingapp.ui.auth.RegisterActivity;
import vn.edu.uit.bankingapp.utils.AppSettings;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 02–04: giới thiệu app, chỉ hiện ở lần mở đầu tiên. Vuốt ngang để chuyển trang. */
public class OnboardingActivity extends AppCompatActivity {

    private static final int[] MAIN_ICONS = {R.drawable.ic_send, R.drawable.ic_qr_scan, R.drawable.ic_fingerprint};
    private static final int[] BADGE_ICONS = {R.drawable.ic_arrow_out, R.drawable.ic_check, R.drawable.ic_face};
    private static final String[] COINS = {"đ", "QR", "✓"};
    private static final String[] TITLES = {
            "Chuyển tiền miễn phí\nnhanh trong vài giây",
            "Quét QR\nthanh toán mọi nơi",
            "Bảo mật bằng\nvân tay, khuôn mặt"};
    private static final String[] DESCS = {
            "Chuyển cho bạn bè, gia đình 24/7 chỉ với số tài khoản hoặc mã QR.",
            "Quét mã để chuyển tiền, tạo QR riêng để nhận tiền không cần nhập số tài khoản.",
            "Đăng nhập và xác nhận giao dịch bằng sinh trắc học, an toàn hơn mật khẩu."};

    private ViewPager2 pager;
    private LinearLayout dots;
    private MaterialButton btnNext;
    private View tvHaveAccount;

    /**
     * 3 trang giới thiệu vuốt ngang, nội dung lấy từ các mảng ở trên theo vị trí trang. Tới trang cuối nút đổi
     * thành "Bắt đầu" và hiện thêm dòng "Đã có tài khoản".
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_onboarding);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));

        pager = findViewById(R.id.pager);
        dots = findViewById(R.id.dots);
        btnNext = findViewById(R.id.btnNext);
        tvHaveAccount = findViewById(R.id.tvHaveAccount);

        pager.setAdapter(new PageAdapter());
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                renderDots(position);
                boolean last = position == TITLES.length - 1;
                btnNext.setText(last ? "Bắt đầu" : "Tiếp tục");
                tvHaveAccount.setVisibility(last ? View.VISIBLE : View.INVISIBLE);
            }
        });

        btnNext.setOnClickListener(v -> {
            int pos = pager.getCurrentItem();
            if (pos < TITLES.length - 1) pager.setCurrentItem(pos + 1);
            else finishOnboarding(true);
        });
        findViewById(R.id.btnSkip).setOnClickListener(v -> finishOnboarding(false));
        tvHaveAccount.setOnClickListener(v -> finishOnboarding(false));
    }

    /** Dải chấm: trang đang xem là thanh dài màu hồng. */
    private void renderDots(int selected) {
        dots.removeAllViews();
        for (int i = 0; i < TITLES.length; i++) {
            View dot = new View(this);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(Ui.dp(this, 4));
            bg.setColor(Ui.color(this, i == selected ? R.color.primary : R.color.border));
            dot.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    Ui.dp(this, i == selected ? 22 : 8), Ui.dp(this, 8));
            lp.setMarginEnd(Ui.dp(this, 6));
            dots.addView(dot, lp);
        }
    }

    /** register = true: đi thẳng tới màn Mở tài khoản (Đăng nhập nằm phía sau để bấm Back quay về). */
    private void finishOnboarding(boolean register) {
        AppSettings.set(this, AppSettings.KEY_ONBOARDED, true);
        Intent login = new Intent(this, LoginActivity.class);
        if (register) startActivities(new Intent[]{login, new Intent(this, RegisterActivity.class)});
        else startActivity(login);
        finish();
    }

    private class PageAdapter extends RecyclerView.Adapter<PageAdapter.Holder> {

        class Holder extends RecyclerView.ViewHolder {
            final ImageView ivMain, ivBadge;
            final TextView tvCoin, tvTitle, tvDesc;

            Holder(View v) {
                super(v);
                ivMain = v.findViewById(R.id.ivMain);
                ivBadge = v.findViewById(R.id.ivBadge);
                tvCoin = v.findViewById(R.id.tvCoin);
                tvTitle = v.findViewById(R.id.tvTitle);
                tvDesc = v.findViewById(R.id.tvDesc);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_onboarding, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            h.ivMain.setImageResource(MAIN_ICONS[position]);
            h.ivBadge.setImageResource(BADGE_ICONS[position]);
            h.tvCoin.setText(COINS[position]);
            h.tvTitle.setText(TITLES[position]);
            h.tvDesc.setText(DESCS[position]);
        }

        @Override
        public int getItemCount() {
            return TITLES.length;
        }
    }
}
