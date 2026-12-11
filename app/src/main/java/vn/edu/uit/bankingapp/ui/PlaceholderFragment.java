package vn.edu.uit.bankingapp.ui;

import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import vn.edu.uit.bankingapp.R;

/**
 * Fragment tạm chỉ hiện 1 dòng tên tab, dùng lúc mới dựng khung 4 tab. Hiện cả 4 tab đều đã có màn thật nên không
 * còn nơi nào gọi lớp này.
 */
public class PlaceholderFragment extends Fragment {

    private static final String ARG_TITLE = "title";

    /**
     * Tạo Fragment kèm tiêu đề cần hiện. Truyền qua arguments để còn giữ được khi hệ thống dựng lại Fragment.
     */
    public static PlaceholderFragment newInstance(String title) {
        PlaceholderFragment f = new PlaceholderFragment();
        Bundle args = new Bundle();
        args.putString(ARG_TITLE, title);
        f.setArguments(args);
        return f;
    }

    /** Chỉ có 1 dòng chữ ở giữa màn. */
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        TextView tv = new TextView(requireContext());
        String title = getArguments() != null ? getArguments().getString(ARG_TITLE) : "";
        tv.setText(title + "\n(đang làm)");
        tv.setGravity(Gravity.CENTER);
        tv.setTextAppearance(R.style.BankText_H2);
        return tv;
    }
}