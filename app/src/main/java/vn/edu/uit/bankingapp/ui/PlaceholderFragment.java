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

// Màn tạm: chỉ hiện tên tab, sẽ thay bằng màn thật sau
public class PlaceholderFragment extends Fragment {

    private static final String ARG_TITLE = "title";

    public static PlaceholderFragment newInstance(String title) {
        PlaceholderFragment f = new PlaceholderFragment();
        Bundle args = new Bundle();
        args.putString(ARG_TITLE, title);
        f.setArguments(args);
        return f;
    }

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