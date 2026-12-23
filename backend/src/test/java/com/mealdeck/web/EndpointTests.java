package com.mealdeck.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mealdeck.FixedClockConfig;
import com.mealdeck.RecordingCodeMailer;
import com.mealdeck.model.Stall;
import com.mealdeck.repository.StallRepository;
import java.nio.charset.StandardCharsets;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** Endpoints SecurityRulesTests doesn't call: who may reach them, that they
 * answer, and that bad input gets a message instead of a 500. */
@SpringBootTest
@ActiveProfiles("demo")
@Import(FixedClockConfig.class)
@Transactional
class EndpointTests {

    private static final RequestPostProcessor VENDOR = user("bistro@mealdeck.in").roles("VENDOR");
    private static final RequestPostProcessor ADMIN = user("admin@mealdeck.in").roles("ADMIN");
    private static final RequestPostProcessor STUDENT = user("student@bennett.edu.in").roles("STUDENT");
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 0, 0};

    @Autowired
    WebApplicationContext context;

    @Autowired
    StallRepository stallRepository;

    @Autowired
    RecordingCodeMailer mailer;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    @AfterEach
    void cleanUp() {
        mailer.clear();
    }

    private Stall bistro() {
        return stallRepository.findAllWithMenuItems().stream().filter(s -> s.getName().equals("Bistro / Kathi")).findFirst().orElseThrow();
    }

    private ResultActions send(MockHttpServletRequestBuilder request, RequestPostProcessor who, String json) throws Exception {
        return mvc.perform(request.with(who).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @ParameterizedTest
    @ValueSource(strings = {"students", "vendors", "flagged-emails", "activity", "pitch", "analytics", "stalls", "orders"})
    void adminPagesAreForAdminsOnly(String page) throws Exception {
        String url = "/api/admin/" + page;
        mvc.perform(get(url)).andExpect(status().isForbidden());
        mvc.perform(get(url).with(STUDENT)).andExpect(status().isForbidden());
        mvc.perform(get(url).with(VENDOR)).andExpect(status().isForbidden());
        mvc.perform(get(url).with(ADMIN)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"deletion", "votes"})
    void accountPagesAreForStudentsOnly(String page) throws Exception {
        String url = "/api/account/" + page;
        mvc.perform(get(url)).andExpect(status().isForbidden());
        mvc.perform(get(url).with(VENDOR)).andExpect(status().isForbidden());
        mvc.perform(get(url).with(STUDENT)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/hot", "/api/sold-out-times", "/api/votes", "/api/stalls"})
    void menuExtrasNeedNoLogin(String url) throws Exception {
        mvc.perform(get(url)).andExpect(status().isOk());
    }

    @Test
    void aStudentCanAskForDeletionAndTakeItBack() throws Exception {
        // 409, not 403: a 403 would send a logged-in student to the login page.
        send(post("/api/account/deletion"), STUDENT, "{\"password\":\"wrong\"}").andExpect(status().isConflict());
        send(post("/api/account/deletion"), STUDENT, "{\"password\":\"student123\"}").andExpect(status().isOk()).andExpect(jsonPath("$.scheduledFor").isNotEmpty());
        mvc.perform(delete("/api/account/deletion").with(STUDENT)).andExpect(status().isOk()).andExpect(jsonPath("$.scheduledFor").isEmpty());
    }

    @Test
    void signingUpChecksEverythingBeforeTheDatabaseDoes() throws Exception {
        String email = "endpoint.signup@bennett.edu.in";
        send(post("/api/auth/student/signup/code"), user("nobody"), "{\"email\":\"" + email + "\"}").andExpect(status().isOk());
        String form = "{\"email\":\"" + email + "\",\"code\":\"" + mailer.lastCodeFor(email) + "\",\"password\":\"%1$s\",\"confirmPassword\":\"%1$s\",\"name\":\"%2$s\"}";

        send(post("/api/auth/student/signup"), user("nobody"), form.formatted("p".repeat(73), "New")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("That password is too long. Use at most 72 characters"));
        send(post("/api/auth/student/signup"), user("nobody"), form.formatted("secret1", "n".repeat(300))).andExpect(status().isBadRequest());
        send(post("/api/auth/student/signup"), user("nobody"), form.formatted("p".repeat(72), "New")).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("STUDENT"));
    }

    @Test
    void aVeryLongPasswordAtLoginIsJustWrong() throws Exception {
        send(post("/api/auth/student/login"), user("nobody"), "{\"email\":\"student@bennett.edu.in\",\"password\":\"" + "p".repeat(200) + "\"}")
                .andExpect(status().isUnauthorized());
    }

    @Test
    void badStallAndDishDetailsAreRefusedWithAMessage() throws Exception {
        String stall = "{\"stallName\":\"%s\",\"vendorEmail\":\"%s\",\"vendorPassword\":\"%s\"}";
        send(post("/api/admin/stalls"), ADMIN, stall.formatted("New", "new@mealdeck.in", "x")).andExpect(status().isBadRequest());
        send(post("/api/admin/stalls"), ADMIN, "{\"stallName\":\"New\",\"vendorEmail\":\"new@mealdeck.in\"}").andExpect(status().isBadRequest());
        send(post("/api/admin/stalls"), ADMIN, stall.formatted(" ", "new@mealdeck.in", "secret1")).andExpect(status().isBadRequest());
        send(post("/api/admin/stalls"), ADMIN, stall.formatted("Quench", "new@mealdeck.in", "secret1")).andExpect(status().isConflict());
        send(post("/api/admin/stalls"), ADMIN, stall.formatted("New", "bistro@mealdeck.in", "secret1")).andExpect(status().isConflict());

        Stall bistro = bistro();
        send(post("/api/vendor/menu-items"), VENDOR, "{\"name\":\" \",\"price\":10,\"veg\":true}").andExpect(status().isBadRequest());
        send(post("/api/vendor/menu-items"), VENDOR, "{\"name\":\"Chai\",\"veg\":true}").andExpect(status().isBadRequest());
        send(patch("/api/vendor/menu-items/" + bistro.getMenuItems().getFirst().getId()), VENDOR, "{\"price\":-5}").andExpect(status().isBadRequest());
    }

    @Test
    void theLongestMessMenuFitsAndALongerOneSaysSo() throws Exception {
        String dish = "d".repeat(50);
        String fits = String.join(",", IntStream.range(10, 25).mapToObj(i -> dish + i).toList()); // 15 x 52 + 14 line breaks = 794
        String tooLong = fits + "," + dish + "99";
        send(post("/api/mess/today/lunch"), STUDENT, "{\"items\":\"" + tooLong + "\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("That menu is too long. Shorten some of the dish names"));
        send(post("/api/mess/today/lunch"), STUDENT, "{\"items\":\"" + fits + "\"}").andExpect(status().isOk());
    }

    @Test
    void onlyRealImagesAreStoredAndOnlyOnTheVendorsOwnDishes() throws Exception {
        Stall bistro = bistro();
        String url = "/api/vendor/menu-items/" + bistro.getMenuItems().getFirst().getId() + "/image";
        MockMultipartFile page = new MockMultipartFile("image", "photo.png", "image/png", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
        // The name and type are ignored: this really is a PNG.
        MockMultipartFile photo = new MockMultipartFile("image", "photo.html", "text/html", PNG);

        mvc.perform(multipart(url).file(page).with(VENDOR)).andExpect(status().isBadRequest());
        mvc.perform(multipart(url).file(photo).with(STUDENT)).andExpect(status().isForbidden());
        String stored = mvc.perform(multipart(url).file(photo).with(VENDOR)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(stored).containsPattern("/uploads/[0-9a-f-]{36}\\.png");

        Long someoneElses = stallRepository.findAllWithMenuItems().stream().filter(s -> !s.getId().equals(bistro.getId()))
                .findFirst().orElseThrow().getMenuItems().getFirst().getId();
        mvc.perform(multipart("/api/vendor/menu-items/" + someoneElses + "/image").file(photo).with(VENDOR)).andExpect(status().isConflict());
    }

    @Test
    void settingsAreSaved() throws Exception {
        send(put("/api/account/diet"), STUDENT, "{\"vegOnly\":true}").andExpect(status().isOk());
        send(put("/api/account/deal-learning"), STUDENT, "{\"on\":false}").andExpect(status().isOk());
        send(put("/api/account/diet"), VENDOR, "{\"vegOnly\":true}").andExpect(status().isForbidden());
    }

    @Test
    void estimatesAndMessGuessesArePublic() throws Exception {
        String eta = "/api/stalls/" + bistro().getId() + "/eta";
        mvc.perform(get("/api/stalls/waits")).andExpect(status().isOk());
        mvc.perform(get("/api/mess/predicted")).andExpect(status().isOk());
        mvc.perform(post(eta).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNoContent());
        mvc.perform(post(eta).contentType(MediaType.APPLICATION_JSON).content("{\"items\":[null],\"pickupTime\":\"soon\"}")).andExpect(status().isBadRequest());
    }
}
