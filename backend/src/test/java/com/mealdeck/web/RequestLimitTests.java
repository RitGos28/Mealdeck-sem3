package com.mealdeck.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.mealdeck.FixedClockConfig;
import com.mealdeck.RecordingCodeMailer;
import com.mealdeck.security.RequestLimits;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** One visitor can't guess passwords without end, or use up someone else's
 * emailed codes. Visitors are told apart by Cloudflare's address header. */
@SpringBootTest
@ActiveProfiles("demo")
@Import(FixedClockConfig.class)
class RequestLimitTests {

    private static final String STRANGER = "203.0.113.9";
    private static final String OWNER = "198.51.100.4";

    @Autowired
    WebApplicationContext context;

    @Autowired
    RequestLimits limits;

    @Autowired
    RecordingCodeMailer mailer;

    @Autowired
    JdbcTemplate jdbc;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
        limits.clear();
    }

    @AfterEach
    void cleanUp() {
        limits.clear();
        jdbc.update("delete from email_code");
        mailer.clear();
    }

    private int send(String path, String from, String json) throws Exception {
        return mvc.perform(post(path).header("CF-Connecting-IP", from).contentType(MediaType.APPLICATION_JSON).content(json))
                .andReturn().getResponse().getStatus();
    }

    private int login(String from, String password) throws Exception {
        return send("/api/auth/vendor/login", from, "{\"email\":\"bistro@mealdeck.in\",\"password\":\"" + password + "\"}");
    }

    private int askForAdminCode(String from) throws Exception {
        // Skips the one-a-minute wait by moving the last send back.
        jdbc.update("update email_code set last_sent_at = ?", Timestamp.from(FixedClockConfig.NOW.minusSeconds(120)));
        return send("/api/auth/admin/login/code", from, "{\"email\":\"admin@mealdeck.in\"}");
    }

    @Test
    void wrongPasswordsAreCutOffForThatVisitorOnly() throws Exception {
        for (int i = 0; i < AuthController.MAX_WRONG_PASSWORDS; i++) assertThat(login(STRANGER, "guess" + i)).isEqualTo(401);

        assertThat(login(STRANGER, "vendor123")).isEqualTo(429);
        assertThat(login(OWNER, "vendor123")).isEqualTo(200);
    }

    @Test
    void aRightPasswordClearsTheCount() throws Exception {
        for (int i = 0; i < AuthController.MAX_WRONG_PASSWORDS - 1; i++) login(OWNER, "typo");
        assertThat(login(OWNER, "vendor123")).isEqualTo(200);
        assertThat(login(OWNER, "typo")).isEqualTo(401);
        assertThat(login(OWNER, "vendor123")).isEqualTo(200);
    }

    @Test
    void aStrangerCantUseUpTheAdminsCodesForTheDay() throws Exception {
        for (int i = 0; i < AuthController.MAX_CODES_PER_INBOX; i++) assertThat(askForAdminCode(STRANGER)).isEqualTo(200);

        assertThat(askForAdminCode(STRANGER)).isEqualTo(429);
        assertThat(askForAdminCode(OWNER)).isEqualTo(200);
    }

    @Test
    void oneVisitorCantEmailCodesToEndlessStrangers() throws Exception {
        for (int i = 0; i < AuthController.MAX_CODES_PER_VISITOR; i++) {
            assertThat(send("/api/auth/student/signup/code", STRANGER, "{\"email\":\"stranger" + i + "@bennett.edu.in\"}")).isEqualTo(200);
        }
        assertThat(send("/api/auth/student/signup/code", STRANGER, "{\"email\":\"one.more@bennett.edu.in\"}")).isEqualTo(429);
        assertThat(mailer.sentTo("one.more@bennett.edu.in")).isFalse();
        assertThat(send("/api/auth/student/signup/code", OWNER, "{\"email\":\"one.more@bennett.edu.in\"}")).isEqualTo(200);
    }

    @Test
    void countsStartOverWhenTheWindowEnds() {
        Instant[] now = {FixedClockConfig.NOW};
        RequestLimits own = new RequestLimits(new Clock() {
            @Override public ZoneId getZone() { return ZoneId.of("Asia/Kolkata"); }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return now[0]; }
        });
        own.count("key", Duration.ofMinutes(15));
        assertThat(own.usedUp("key", 1)).isTrue();

        now[0] = now[0].plus(Duration.ofMinutes(15));
        assertThat(own.usedUp("key", 1)).isFalse();
        own.count("key", Duration.ofMinutes(15));
        assertThat(own.usedUp("key", 2)).isFalse();
    }
}
