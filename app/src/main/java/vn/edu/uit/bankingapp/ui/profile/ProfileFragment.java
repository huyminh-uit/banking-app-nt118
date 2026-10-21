package vn.edu.uit.bankingapp.ui.profile;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;

import java.io.File;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.data.MockData;
import vn.edu.uit.bankingapp.data.Profile;
import vn.edu.uit.bankingapp.ui.NoticeDialog;
import vn.edu.uit.bankingapp.ui.support.HelpCenterActivity;
import vn.edu.uit.bankingapp.ui.account.SavingsActivity;
import vn.edu.uit.bankingapp.ui.auth.CreatePinActivity;
import vn.edu.uit.bankingapp.ui.auth.LoginActivity;

public class ProfileFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        View header = view.findViewById(R.id.header);
        int baseTop = header.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(header, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.statusBars());
            v.setPadding(v.getPaddingLeft(), baseTop + bars.top, v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });
        ViewCompat.requestApplyInsets(view);

        ((TextView) view.findViewById(R.id.tvName)).setText(MockData.OWNER_NAME);

        LinearLayout groupAccount = view.findViewById(R.id.groupAccount);
        addRow(groupAccount, R.drawable.ic_user, R.color.info, "Thông tin cá nhân",
                () -> open(ProfileInfoActivity.class));
        addRow(groupAccount, R.drawable.ic_wallet, R.color.teal, "Hạn mức chuyển tiền",
                () -> open(TransferLimitActivity.class));
        addRow(groupAccount, R.drawable.ic_savings, R.color.success, "Sổ tiết kiệm",
                () -> startActivity(new Intent(requireContext(), SavingsActivity.class)));

        LinearLayout groupSecurity = view.findViewById(R.id.groupSecurity);
        addRow(groupSecurity, R.drawable.ic_shield, R.color.primary, "Bảo mật & cài đặt",
                this::openSecurity);
        addRow(groupSecurity, R.drawable.ic_lock, R.color.warning, "Đổi mã PIN",
                () -> CreatePinActivity.openChange(requireContext()));
        addRow(groupSecurity, R.drawable.ic_help, R.color.accent, "Trung tâm hỗ trợ",
                () -> open(HelpCenterActivity.class));

        view.findViewById(R.id.btnSettings).setOnClickListener(v -> openSecurity());
        view.findViewById(R.id.cardProfile).setOnClickListener(v -> open(ProfileInfoActivity.class));
        view.findViewById(R.id.btnLogout).setOnClickListener(v -> confirmLogout());
    }

    /** Cập nhật lại SĐT và ảnh đại diện khi quay về từ màn Thông tin cá nhân. */
    @Override
    public void onResume() {
        super.onResume();
        View view = getView();
        if (view == null) return;
        ((TextView) view.findViewById(R.id.tvInfo)).setText(
                Profile.phone(requireContext()).replace(' ', '\u00A0') + " · " + MockData.ACCOUNT_NUMBER);
        ImageView iv = view.findViewById(R.id.ivAvatar);
        File f = Profile.avatarFile(requireContext());
        Bitmap bmp = f.exists() ? BitmapFactory.decodeFile(f.getAbsolutePath()) : null;
        iv.setImageBitmap(bmp);
        iv.setVisibility(bmp == null ? View.GONE : View.VISIBLE);
    }

    private void open(Class<?> screen) {
        startActivity(new Intent(requireContext(), screen));
    }

    private void openSecurity() {
        startActivity(new Intent(requireContext(), SecuritySettingsActivity.class));
    }

    private void addRow(LinearLayout group, @DrawableRes int icon, @ColorRes int color,
                        String title, Runnable onClick) {
        View row = getLayoutInflater().inflate(R.layout.item_menu_row, group, false);
        ImageView iv = row.findViewById(R.id.ivIcon);
        iv.setImageResource(icon);
        ImageViewCompat.setImageTintList(iv,
                ColorStateList.valueOf(ContextCompat.getColor(requireContext(), color)));
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        row.setOnClickListener(v -> onClick.run());
        group.addView(row);
    }

    /** Màn 44: xác nhận đăng xuất. */
    private void confirmLogout() {
        new NoticeDialog(requireContext(), R.drawable.ic_logout, R.color.danger, R.color.danger_soft,
                "Đăng xuất?", "Lần sau bạn cần nhập mật khẩu hoặc dùng vân tay để đăng nhập lại.")
                .negative("Huỷ", null)
                .positive("Đăng xuất", true, () -> {
                    Intent i = new Intent(requireContext(), LoginActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(i);
                })
                .show();
    }
}