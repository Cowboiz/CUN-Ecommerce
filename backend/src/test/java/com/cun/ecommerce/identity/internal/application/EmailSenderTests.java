package com.cun.ecommerce.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cun.ecommerce.identity.internal.application.IdentityProperties.Email;
import com.cun.fixture.MailServer;
import com.cun.fixture.MailServer.Behaviour;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** With the real mail library and a server on this computer. */
class EmailSenderTests {

    private static final String FROM = "CUN <no-reply@cun.test>";
    private static final String SITE = "https://shop.example.test";
    private static final String RECIPIENT = "canary-an@example.test";

    private MailServer server;

    @BeforeEach
    void start() throws IOException {
        server = new MailServer();
    }

    @AfterEach
    void stop() throws IOException {
        server.close();
    }

    @Test
    void resetEmailHasTheLinkOfTheConfiguredSite() throws Exception {
        var token = ResetToken.random();

        sender(server.port()).sendResetLink(RECIPIENT, token);

        var email = server.await(1);
        assertThat(email.recipient()).isEqualTo(RECIPIENT);
        assertThat(email.sender()).isEqualTo(FROM);
        assertThat(email.subject()).isEqualTo("Đặt lại mật khẩu CUN");
        // After "#", so that no server receives it when the link is opened.
        assertThat(email.text().lines().toList())
                .contains(SITE + "/reset-password#token=" + token.value())
                .anyMatch(line -> line.contains("trong 30 phút"));
        assertThat(AccountChanges.LINK_VALIDITY).isEqualTo(Duration.ofMinutes(30));
    }

    @Test
    void codeEmailHasTheCode() throws Exception {
        sender(server.port()).sendAdminCode(RECIPIENT, "01234567");

        assertThat(server.await(1).text()).contains("01234567", "10 phút").doesNotContain("http");
    }

    /** ID-14 */
    @ParameterizedTest
    @EnumSource(names = "NORMAL", mode = EnumSource.Mode.EXCLUDE)
    void everyFailureIsReportedInTimeAndWithoutTheAddress(Behaviour behaviour) {
        server.behave(behaviour);
        var token = ResetToken.random();
        var start = System.nanoTime();

        var error = catchThrowable(() -> sender(server.port()).sendResetLink(RECIPIENT, token));

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
        assertSafe(error, token);
    }

    @Test
    void serverThatIsGoneIsReportedToo() throws IOException {
        int closed;
        try (var socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closed = socket.getLocalPort();
        }
        var token = ResetToken.random();

        var error = catchThrowable(() -> sender(closed).sendResetLink(RECIPIENT, token));

        assertSafe(error, token);
        assertThat(stackTrace(error)).contains("ConnectException");
    }

    /** Registration allows them, because it checks only a simple form. Here they would mean another recipient or a new header. */
    @ParameterizedTest
    @ValueSource(
            strings = {"<other@example.test>", "an(note)@example.test", "a,b@example.test", "an@example.test\r\nBcc:b@c"
            })
    void addressWithASpecialMeaningGetsNoEmail(String recipient) {
        var error = catchThrowable(() -> sender(server.port()).sendResetLink(recipient, ResetToken.random()));

        assertThat(error).isInstanceOf(EmailNotSentException.class);
        assertThat(stackTrace(error)).doesNotContain("example.test");
        assertThat(server.emails()).isEmpty();
    }

    /** Java's default is to wait forever. */
    @ParameterizedTest
    @ValueSource(strings = {"connectiontimeout", "timeout", "writetimeout"})
    void applicationWaitsAtMostFiveSeconds(String name) throws IOException {
        var settings = new YamlPropertySourceLoader()
                .load("settings", new ClassPathResource("application.yml"))
                .getFirst();

        assertThat(settings.getProperty("spring.mail.properties.mail.smtp." + name))
                .hasToString("5000");
    }

    @ParameterizedTest
    @CsvSource({"smtp.example.test, false", "'', true"})
    void incompleteSettingsStopTheStart(String host, boolean withAddresses) {
        var settings = withAddresses ? new Email(FROM, SITE) : new Email("", "");

        assertThatThrownBy(() -> new EmailSender(new JavaMailSenderImpl(), host, properties(settings)))
                .hasMessageContaining("CUN_SMTP_HOST, CUN_MAIL_FROM and CUN_SITE_URL");
    }

    @Test
    void withoutSettingsNoEmailIsPossible() {
        assertThat(new EmailSender(new JavaMailSenderImpl(), "", properties(new Email("", ""))).isConfigured())
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://shop.example.test",
                "https://shop.example.test/",
                "https://shop.example.test/path",
                "https://user@shop.example.test",
                "http://localhost.example.test",
                "shop.example.test",
                "javascript:alert(1)"
            })
    void siteMustBeHttpsWithoutAPath(String site) {
        assertThatThrownBy(() -> new Email(FROM, site)).hasMessageContaining("site must be https://host");
    }

    @ParameterizedTest
    @ValueSource(strings = {SITE, "https://shop.example.test:8443", "http://localhost", "http://localhost:5173"})
    void usualSitesAreAccepted(String site) {
        assertThat(new Email(FROM, site).isComplete()).isTrue();
    }

    private static void assertSafe(Throwable error, ResetToken token) {
        assertThat(error).isInstanceOf(EmailNotSentException.class);
        // The reason is still there.
        assertThat(stackTrace(error))
                .contains("Caused by: ", "org.eclipse.angus.mail")
                .doesNotContain(RECIPIENT, "canary", token.value());
    }

    private static String stackTrace(Throwable error) {
        var text = new StringWriter();
        error.printStackTrace(new PrintWriter(text));
        return text.toString();
    }

    private static EmailSender sender(int port) {
        var mail = new JavaMailSenderImpl();
        mail.setHost("localhost");
        mail.setPort(port);
        for (var name : new String[] {"connectiontimeout", "timeout", "writetimeout"}) {
            mail.getJavaMailProperties().put("mail.smtp." + name, "500");
        }
        return new EmailSender(mail, "localhost", properties(new Email(FROM, SITE)));
    }

    private static IdentityProperties properties(Email email) {
        var properties = mock(IdentityProperties.class);
        when(properties.email()).thenReturn(email);
        return properties;
    }
}
