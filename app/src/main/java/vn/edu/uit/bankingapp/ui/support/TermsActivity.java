package vn.edu.uit.bankingapp.ui.support;

import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;

import vn.edu.uit.bankingapp.R;
import vn.edu.uit.bankingapp.utils.Ui;

/** Màn 49: điều khoản sử dụng. */
public class TermsActivity extends AppCompatActivity {

    /** Nội dung điều khoản: {tiêu đề mục, nội dung}. Banking App là đồ án môn học, tiền trong ứng dụng là tiền ảo. */
    private static final String[][] SECTIONS = {
            {"1. Phạm vi áp dụng",
                    "Điều khoản này áp dụng cho mọi khách hàng mở và sử dụng tài khoản trên Banking App. Khi đăng ký tài khoản, "
                            + "bạn xác nhận đã đọc, hiểu và đồng ý với toàn bộ nội dung dưới đây.\n"
                            + "Banking App là sản phẩm đồ án môn Phát triển ứng dụng trên thiết bị di động (NT118) của nhóm sinh viên "
                            + "Trường Đại học Công nghệ Thông tin – ĐHQG TP.HCM. Số dư và giao dịch trong ứng dụng là tiền ảo phục vụ học tập, "
                            + "không có giá trị quy đổi thành tiền thật."},
            {"2. Đăng ký và định danh",
                    "Mỗi số điện thoại và mỗi địa chỉ email chỉ đăng ký được một tài khoản. Bạn chịu trách nhiệm về tính chính xác "
                            + "của thông tin đã khai báo.\n"
                            + "Để dùng đầy đủ dịch vụ (hạn mức cao, thẻ quốc tế, vay, xác thực khuôn mặt), bạn cần xác thực căn cước công dân "
                            + "(eKYC) gồm ảnh hai mặt giấy tờ và ảnh chân dung. Hồ sơ do nhân viên ngân hàng xét duyệt. Tài khoản chưa xác thực "
                            + "bị giới hạn giao dịch 5.000.000 VND mỗi ngày."},
            {"3. Bảo mật tài khoản",
                    "Mật khẩu đăng nhập, mã PIN giao dịch và mã OTP là thông tin bí mật của riêng bạn. Ngân hàng không bao giờ yêu cầu "
                            + "bạn cung cấp các thông tin này qua điện thoại, tin nhắn hay email.\n"
                            + "Ứng dụng tự đăng xuất sau 5 phút không thao tác. Nhập sai mật khẩu 5 lần, tài khoản tạm khoá đăng nhập 15 phút; "
                            + "nhập sai mã PIN 3 lần, chức năng giao dịch tạm khoá 30 phút.\n"
                            + "Khi nghi ngờ bị lộ thông tin hoặc mất thiết bị, hãy đổi mật khẩu, đăng xuất các thiết bị khác trong mục "
                            + "Cài đặt bảo mật và liên hệ ngân hàng ngay."},
            {"4. Giao dịch và hạn mức",
                    "Mọi giao dịch làm thay đổi số dư đều cần mã PIN. Giao dịch chuyển tiền trên 10.000.000 VND cần thêm xác thực khuôn mặt.\n"
                            + "Mỗi giao dịch chuyển tiền tối đa 100.000.000 VND. Hạn mức trong ngày do bạn tự đặt trong mục Hạn mức chuyển tiền "
                            + "và tính chung cho chuyển tiền, nạp ví điện tử, thanh toán hoá đơn và nạp tiền điện thoại.\n"
                            + "Giao dịch đã thực hiện thành công không thể tự huỷ. Bạn cần kiểm tra kỹ tên người nhận, số tài khoản và số tiền "
                            + "trước khi xác nhận."},
            {"5. Tiết kiệm, vay và thẻ",
                    "Tiền gửi tiết kiệm hưởng lãi suất theo kỳ hạn tại thời điểm mở sổ. Tất toán trước hạn chỉ hưởng lãi không kỳ hạn "
                            + "0,1%/năm; lãi hằng tháng đã nhận sẽ bị trừ lại. Đến hạn, sổ được tái tục hoặc chuyển về tài khoản theo lựa chọn của bạn.\n"
                            + "Khoản vay và thẻ tín dụng chỉ được cấp sau khi ngân hàng thẩm định hồ sơ. Trả nợ vay chậm sẽ bị tính lãi phạt "
                            + "bằng 150% lãi suất trong hạn trên phần gốc quá hạn.\n"
                            + "Thẻ tín dụng chốt sao kê ngày 25 hằng tháng, hạn thanh toán ngày 10 tháng sau. Trả đủ dư nợ sao kê trước hạn được miễn lãi; "
                            + "trả không đủ bị tính lãi 28%/năm trên phần còn nợ; trả dưới mức tối thiểu (5% dư nợ sao kê) bị tính thêm phí chậm trả "
                            + "và thẻ tạm ngừng chi tiêu."},
            {"6. Tra soát và khiếu nại",
                    "Khi phát hiện giao dịch sai sót hoặc không do mình thực hiện, bạn gửi yêu cầu tra soát ngay trong màn Chi tiết giao dịch "
                            + "hoặc Trung tâm hỗ trợ. Ngân hàng tiếp nhận và trả lời trong 72 giờ. Tiền chỉ được hoàn khi yêu cầu được xác minh là hợp lệ."},
            {"7. Dữ liệu cá nhân",
                    "Ngân hàng thu thập họ tên, số điện thoại, email, thông tin căn cước, ảnh chân dung, giấy tờ bạn tải lên và lịch sử giao dịch "
                            + "để định danh, cung cấp dịch vụ và phòng chống gian lận.\n"
                            + "Ảnh giấy tờ và giấy tờ hồ sơ không được công khai; chỉ nhân viên có thẩm quyền mới xem được và mỗi lần xem đều được ghi "
                            + "nhật ký. Ngân hàng không bán hoặc chia sẻ dữ liệu của bạn cho bên thứ ba vì mục đích quảng cáo."},
            {"8. Tạm khoá và chấm dứt dịch vụ",
                    "Ngân hàng có quyền tạm khoá tài khoản hoặc thẻ khi phát hiện dấu hiệu gian lận, giao dịch bất thường hoặc theo yêu cầu "
                            + "của bạn. Tài khoản bị khoá được mở lại sau khi xác minh với chủ tài khoản."},
            {"9. Trách nhiệm và giới hạn",
                    "Bạn chịu trách nhiệm với các giao dịch được xác thực đúng bằng mật khẩu, mã PIN, mã OTP hoặc sinh trắc học của mình.\n"
                            + "Dịch vụ có thể gián đoạn khi hệ thống bảo trì. Chuyển tiền liên ngân hàng, liên kết ví điện tử, phát hành thẻ vật lý "
                            + "và tra cứu thông tin tín dụng trong ứng dụng là mô phỏng, không kết nối với tổ chức thật."},
            {"10. Thay đổi điều khoản và liên hệ",
                    "Nội dung điều khoản có thể được cập nhật; thay đổi quan trọng sẽ được thông báo trong ứng dụng trước khi có hiệu lực.\n"
                            + "Mọi thắc mắc xin liên hệ qua mục Trung tâm hỗ trợ trong ứng dụng hoặc tổng đài " + Support.HOTLINE + "."}
    };

    /**
     * Vẽ từng mục điều khoản từ mảng SECTIONS (tiêu đề đậm + nội dung). Sửa điều khoản thì chỉ cần sửa mảng. Bấm
     * "Tôi đã hiểu" trả RESULT_OK cho màn gọi.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_terms);
        Ui.applyInsets(findViewById(R.id.main), findViewById(R.id.topBar), findViewById(R.id.bottomBar));
        Ui.topBar(this, "Điều khoản sử dụng");

        LinearLayout sections = findViewById(R.id.sections);
        for (String[] sec : SECTIONS) {
            TextView title = new TextView(this);
            title.setText(sec[0]);
            title.setTextSize(15);
            title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
            title.setTextColor(Ui.color(this, R.color.text_primary));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, sections.getChildCount() == 0 ? 0 : 18);
            sections.addView(title, lp);

            TextView body = new TextView(this);
            body.setText(sec[1]);
            body.setTextSize(14);
            body.setLineSpacing(Ui.dp(this, 3), 1f);
            body.setTextColor(Ui.color(this, R.color.text_secondary));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            bp.topMargin = Ui.dp(this, 6);
            sections.addView(body, bp);
        }

        findViewById(R.id.btnOk).setOnClickListener(v -> {
            setResult(RESULT_OK);
            finish();
        });
    }
}
