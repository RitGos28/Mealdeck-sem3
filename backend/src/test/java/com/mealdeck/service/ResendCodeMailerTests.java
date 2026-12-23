package com.mealdeck.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What we send to Resend, against a local server standing in for it. */
class ResendCodeMailerTests {

    private record Sent(String path, String authorization, String body) {
    }

    private final List<Sent> sent = new CopyOnWriteArrayList<>();
    private volatile int answer = 200;
    private HttpServer server;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            sent.add(new Sent(exchange.getRequestURI().getPath(), exchange.getRequestHeaders().getFirst("Authorization"), body));
            exchange.sendResponseHeaders(answer, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private ResendCodeMailer mailer(String apiKey) {
        String url = "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort();
        return new ResendCodeMailer(apiKey, "MealDeck <noreply@mealdeck.in>", url);
    }

    @Test
    void sendsTheCodeToThePersonWhoAsked() {
        mailer(" key-1 ").sendPasswordResetCode("asha@bennett.edu.in", "482913");

        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).path()).isEqualTo("/emails");
        assertThat(sent.get(0).authorization()).isEqualTo("Bearer key-1");
        assertThat(sent.get(0).body()).contains("asha@bennett.edu.in", "482913", "password reset", "noreply@mealdeck.in");
    }

    @Test
    void deletionNoticeGivesTheCampusTime() {
        mailer("key-1").sendDeletionScheduled("asha@bennett.edu.in", Instant.parse("2026-09-30T04:30:00Z"), 24);

        assertThat(sent.get(0).body()).contains("30 Sep").containsIgnoringCase("10:00 am").contains("24 hours");
    }

    @Test
    void aRefusalIsReportedNotSwallowed() {
        answer = 429;

        assertThatThrownBy(() -> mailer("key-1").sendSignupCode("asha@bennett.edu.in", "482913"))
                .isInstanceOf(CodeMailer.MailFailedException.class);
    }

    @Test
    void withoutARealKeyNothingIsSent() {
        for (String key : new String[] {null, "", "<resend api key>"}) {
            assertThatCode(() -> mailer(key).sendAdminLoginCode("admin@mealdeck.in", "482913")).doesNotThrowAnyException();
        }
        assertThat(sent).isEmpty();
    }
}
