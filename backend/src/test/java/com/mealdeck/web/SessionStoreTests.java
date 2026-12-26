package com.mealdeck.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.mealdeck.FixedClockConfig;
import com.mealdeck.RecordingCodeMailer;
import com.mealdeck.model.Student;
import com.mealdeck.model.Vendor;
import com.mealdeck.repository.StudentRepository;
import com.mealdeck.service.AdminAccountService;
import com.mealdeck.web.AdminUserRequests.UpdateVendorRequest;
import com.mealdeck.web.MenuItemRequests.CreateStallRequest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

/** Logins live in the SPRING_SESSION table, not in the server's memory, so
 * a restart keeps them. Over real HTTP on a random port, since MockMvc
 * skips the session filter. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("demo")
@Import(FixedClockConfig.class)
class SessionStoreTests {

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StudentRepository students;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    RecordingCodeMailer mailer;

    @Autowired
    AdminAccountService adminAccounts;

    private final HttpClient http = HttpClient.newHttpClient();

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from SPRING_SESSION");
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI url(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    @Test
    void loginIsStoredInTheDatabaseAndKeepsWorking() throws Exception {
        HttpResponse<String> login = send(HttpRequest.newBuilder(url("/api/auth/student/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"student@bennett.edu.in\",\"password\":\"student123\"}")));
        assertThat(login.statusCode()).isEqualTo(200);
        String cookie = login.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
        assertThat(cookie).startsWith("SESSION=");

        assertThat(jdbc.queryForObject("select count(*) from SPRING_SESSION where PRINCIPAL_NAME = ?", Integer.class,
                "student@bennett.edu.in")).isEqualTo(1);

        HttpResponse<String> me = send(HttpRequest.newBuilder(url("/api/auth/me")).header("Cookie", cookie));
        assertThat(me.body()).contains("\"role\":\"STUDENT\"");

        // Logging out removes the stored login, not just the cookie.
        send(HttpRequest.newBuilder(url("/api/auth/logout")).header("Cookie", cookie).POST(HttpRequest.BodyPublishers.noBody()));
        assertThat(jdbc.queryForObject("select count(*) from SPRING_SESSION", Integer.class)).isZero();
        assertThat(send(HttpRequest.newBuilder(url("/api/auth/me")).header("Cookie", cookie)).body()).contains("\"role\":null");
    }

    private HttpRequest.Builder post(String path, String json) {
        return HttpRequest.newBuilder(url(path)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json));
    }

    private static String cookieOf(HttpResponse<String> response) {
        return response.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
    }

    private String login(String role, String email, String password) throws Exception {
        HttpResponse<String> response = send(post("/api/auth/" + role + "/login", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
        assertThat(response.statusCode()).isEqualTo(200);
        return cookieOf(response);
    }

    private String whoIs(String cookie) throws Exception {
        return send(HttpRequest.newBuilder(url("/api/auth/me")).header("Cookie", cookie)).body();
    }

    @Test
    void theCookieIsSecureOnlyWhenTheVisitorCameOverHttps() throws Exception {
        String body = "{\"email\":\"student@bennett.edu.in\",\"password\":\"student123\"}";
        String https = send(post("/api/auth/student/login", body).header("X-Forwarded-Proto", "https")).headers().firstValue("Set-Cookie").orElseThrow();
        String http = send(post("/api/auth/student/login", body).header("X-Forwarded-Proto", "http")).headers().firstValue("Set-Cookie").orElseThrow();

        assertThat(https).contains("Secure", "HttpOnly", "SameSite=Lax");
        assertThat(http).contains("HttpOnly", "SameSite=Lax").doesNotContain("Secure");
    }

    @Test
    void loggingInOverAnOldSessionGetsANewId() throws Exception {
        String old = login("student", "student@bennett.edu.in", "student123");
        HttpResponse<String> second = send(post("/api/auth/vendor/login", "{\"email\":\"bistro@mealdeck.in\",\"password\":\"vendor123\"}").header("Cookie", old));

        assertThat(cookieOf(second)).isNotEqualTo(old);
        assertThat(whoIs(cookieOf(second))).contains("\"role\":\"VENDOR\"");
        assertThat(whoIs(old)).contains("\"role\":null");
    }

    @Test
    void resettingAPasswordLogsOutEveryOtherDevice() throws Exception {
        String email = "reset.session@bennett.edu.in";
        Student student = students.save(new Student(email, passwordEncoder.encode("old-secret"), "Reset", null));
        try {
            String otherDevice = login("student", email, "old-secret");
            String thisDevice = login("student", email, "old-secret");
            send(post("/api/auth/student/password-reset/code", "{\"email\":\"" + email + "\"}"));

            HttpResponse<String> reset = send(post("/api/auth/student/password-reset", "{\"email\":\"" + email + "\",\"code\":\""
                    + mailer.lastCodeFor(email) + "\",\"password\":\"new-secret\",\"confirmPassword\":\"new-secret\"}").header("Cookie", thisDevice));

            assertThat(reset.statusCode()).isEqualTo(200);
            assertThat(whoIs(cookieOf(reset))).contains(email);
            assertThat(whoIs(otherDevice)).contains("\"role\":null");
            assertThat(whoIs(thisDevice)).contains("\"role\":null");
        } finally {
            students.deleteById(student.getId());
            jdbc.update("delete from email_code");
            mailer.clear();
        }
    }

    @Test
    void anAdminChangingAVendorsPasswordLogsTheVendorOut() throws Exception {
        Vendor vendor = adminAccounts.createStallWithVendor(new CreateStallRequest("Session Stall", "session@mealdeck.in", "old-secret", null));
        try {
            String cookie = login("vendor", "session@mealdeck.in", "old-secret");
            adminAccounts.updateVendor(vendor.getId(), new UpdateVendorRequest(null, null, "real@example.com"));
            assertThat(whoIs(cookie)).contains("VENDOR"); // nothing about the login changed

            adminAccounts.updateVendor(vendor.getId(), new UpdateVendorRequest(null, "new-secret", null));
            assertThat(whoIs(cookie)).contains("\"role\":null");

            String again = login("vendor", "session@mealdeck.in", "new-secret");
            adminAccounts.deleteVendor(vendor.getId());
            assertThat(whoIs(again)).contains("\"role\":null");
        } finally {
            adminAccounts.deleteStall(vendor.getStall().getId());
        }
    }
}
