package vn.edu.uit.bankingapp.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.ui.history.HistoryFragment;
import vn.edu.uit.bankingapp.ui.stats.StatsFragment;

/** Mở một màn của tab (Lịch sử, Thống kê) thành màn riêng có nút quay lại. */
public class SubScreenActivity extends AppCompatActivity {

    public static final String SCREEN_HISTORY = "history";
    public static final String SCREEN_STATS = "stats";

    private static final String EXTRA_SCREEN = "screen";
    private static final String ARG_STANDALONE = "standalone";

    /** screen là SCREEN_HISTORY hoặc SCREEN_STATS. */
    public static void open(Context context, String screen) {
        Intent i = new Intent(context, SubScreenActivity.class);
        i.putExtra(EXTRA_SCREEN, screen);
        context.startActivity(i);
    }

    /**
     * Đặt Fragment tương ứng vào khung, kèm tham số standalone = true để Fragment biết mình đang đứng riêng và
     * hiện nút Back. Chỉ thêm ở lần tạo đầu; xoay màn hình thì hệ thống tự khôi phục Fragment.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_sub_screen);

        // Chừa chỗ cho thanh điều hướng của máy ở dưới
        View container = findViewById(R.id.container);
        ViewCompat.setOnApplyWindowInsetsListener(container, (v, insets) -> {
            Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
            v.setPadding(0, 0, 0, nav.bottom);
            return insets;
        });

        if (savedInstanceState == null) {
            Fragment f = SCREEN_STATS.equals(getIntent().getStringExtra(EXTRA_SCREEN))
                    ? new StatsFragment() : new HistoryFragment();
            Bundle args = new Bundle();
            args.putBoolean(ARG_STANDALONE, true);
            f.setArguments(args);
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.container, f)
                    .commit();
        }
    }

    /** Gọi trong onViewCreated của fragment: nếu đang mở dạng màn riêng thì thêm nút ← vào đầu tiêu đề. */
    public static void addBackIfStandalone(Fragment f, View header) {
        Bundle args = f.getArguments();
        if (args == null || !args.getBoolean(ARG_STANDALONE) || !(header instanceof ViewGroup)) return;

        Context c = f.requireContext();
        float d = c.getResources().getDisplayMetrics().density;

        ImageButton back = new ImageButton(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (40 * d), (int) (40 * d));
        lp.setMarginStart((int) (-10 * d));
        lp.setMarginEnd((int) (4 * d));
        back.setLayoutParams(lp);
        back.setImageResource(R.drawable.ic_back);
        ImageViewCompat.setImageTintList(back,
                ColorStateList.valueOf(ContextCompat.getColor(c, R.color.text_primary)));
        TypedValue tv = new TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
        back.setBackgroundResource(tv.resourceId);
        back.setContentDescription("Quay lại");
        back.setOnClickListener(v -> f.requireActivity().finish());

        ((ViewGroup) header).addView(back, 0);
    }
}