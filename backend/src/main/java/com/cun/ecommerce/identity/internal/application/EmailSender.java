package com.cun.ecommerce.identity.internal.application;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

/**
 * The two emails of CUN. Sends at once and can take many seconds, so never on the thread of a request and never inside a
 * transaction. The texts contain nothing that a user has written: whoever registers a foreign address could otherwise send
 * messages in the name of CUN.
 */
@Component
class EmailSender {

    private static final Logger log = LoggerFactory.getLogger(EmailSender.class);

    private final JavaMailSender sender;
    private final IdentityProperties.Email settings;

    EmailSender(JavaMailSender sender, @Value("${spring.mail.host}") String host, IdentityProperties properties) {
        this.sender = sender;
        this.settings = properties.email();
        Assert.isTrue(
                StringUtils.hasText(host) == settings.isComplete(),
                "Set all of CUN_SMTP_HOST, CUN_MAIL_FROM and CUN_SITE_URL, or none of them");
        if (!isConfigured()) {
            log.warn("Email is not configured, so no reset link can be sent");
        }
    }

    boolean isConfigured() {
        return settings.isComplete();
    }

    void sendResetLink(String recipient, ResetToken token) {
        // After "#", because browsers do not send that part to any server. So the token is in no access log.
        send(recipient, "Đặt lại mật khẩu CUN", """
                Bạn (hoặc ai đó) vừa yêu cầu đặt lại mật khẩu cho tài khoản CUN của địa chỉ email này.

                Mở liên kết sau để chọn mật khẩu mới. Liên kết dùng được một lần, trong 30 phút:

                %s/reset-password#token=%s

                Nếu bạn không yêu cầu, hãy bỏ qua email này. Mật khẩu của bạn không thay đổi.
                Đừng chuyển tiếp email này cho ai: người có liên kết có thể đổi mật khẩu của bạn.
                """.formatted(settings.site(), token.value()));
    }

    void sendAdminCode(String recipient, String code) {
        send(recipient, "Mã xác nhận quản trị viên CUN", """
                Mã xác nhận để cấp quyền quản trị viên cho tài khoản CUN của địa chỉ email này:

                %s

                Mã dùng được trong 10 phút. Chỉ nhập mã vào cửa sổ lệnh mà chính bạn đã mở, không gửi mã cho ai.
                Nếu bạn không chạy lệnh này, có người đang dùng mật khẩu của bạn: hãy đặt lại mật khẩu ngay.
                """.formatted(code));
    }

    private void send(String recipient, String subject, String text) {
        try {
            // An address can have forms that mail programs read in another way, such as "<b@example.com>".
            var address = new InternetAddress(recipient, true);
            if (!recipient.equals(address.getAddress())) {
                throw new MessagingException("Not a plain address");
            }
            var message = sender.createMimeMessage();
            var parts = new MimeMessageHelper(message, "UTF-8");
            parts.setFrom(settings.from());
            parts.setTo(address);
            parts.setSubject(subject);
            parts.setText(text);
            sender.send(message);
        } catch (MailSendException error) {
            // Spring keeps the real reason beside the exception instead of as its cause.
            var reasons = error.getMessageExceptions();
            throw new EmailNotSentException(error.getCause() == null && reasons.length > 0 ? reasons[0] : error);
        } catch (MailException | MessagingException error) {
            throw new EmailNotSentException(error);
        }
    }
}
