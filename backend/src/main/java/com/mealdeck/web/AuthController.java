package com.mealdeck.web;

import com.mealdeck.repository.VendorRepository;
import com.mealdeck.model.Student;
import com.mealdeck.security.RequestLimits;
import com.mealdeck.service.SignupCodeService;
import com.mealdeck.service.StudentService;
import com.mealdeck.web.AuthDtos.LoginRequest;
import com.mealdeck.web.AuthDtos.MeResponse;
import com.mealdeck.web.AuthDtos.MessageResponse;
import com.mealdeck.web.StudentRequests.PasswordResetRequest;
import com.mealdeck.web.StudentRequests.SignupCodeRequest;
import com.mealdeck.web.StudentRequests.SignupRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Duration;
import java.util.function.Consumer;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    static final int MAX_WRONG_PASSWORDS = 20;
    static final Duration WRONG_PASSWORD_WINDOW = Duration.ofMinutes(15);
    static final int MAX_CODES_PER_INBOX = 5;
    static final int MAX_CODES_PER_VISITOR = 60;

    private final AuthenticationManager authenticationManager;
    private final VendorRepository vendorRepository;
    private final StudentService studentService;
    private final SignupCodeService signupCodeService;
    private final RequestLimits limits;
    private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

    private final org.springframework.security.core.userdetails.UserDetailsService userDetailsService;
    private final boolean adminPasswordLogin;

    public AuthController(AuthenticationManager authenticationManager, VendorRepository vendorRepository, StudentService studentService, SignupCodeService signupCodeService, RequestLimits limits,
            org.springframework.security.core.userdetails.UserDetailsService userDetailsService,
            @org.springframework.beans.factory.annotation.Value("${mealdeck.admin.password-login:false}") boolean adminPasswordLogin) {
        this.limits = limits;
        this.userDetailsService = userDetailsService;
        this.adminPasswordLogin = adminPasswordLogin;
        this.authenticationManager = authenticationManager;
        this.vendorRepository = vendorRepository;
        this.studentService = studentService;
        this.signupCodeService = signupCodeService;
    }

    @PostMapping("/vendor/login")
    public MeResponse vendorLogin(@RequestBody LoginRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        return login(request, "ROLE_VENDOR", httpRequest, httpResponse);
    }

    /** Admin login, step 1: emails a 6-digit code to the admin's real inbox. */
    @PostMapping("/admin/login/code")
    public MessageResponse requestAdminLoginCode(@RequestBody SignupCodeRequest request, HttpServletRequest httpRequest) {
        sendCode(request, httpRequest, signupCodeService::requestAdminLoginCode);
        return new MessageResponse("If that's an admin login, we've emailed its inbox a 6-digit code. It expires in "
                + SignupCodeService.CODE_TTL.toMinutes() + " minutes.");
    }

    /** Step 2: the emailed code logs the admin in. Admins have no usable
     * password outside the demo profile (local runs and tests), where the
     * public demo password still works. */
    @PostMapping("/admin/login")
    public MeResponse adminLogin(@RequestBody AuthDtos.AdminLoginRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        if (request.code() == null || request.code().isBlank()) {
            if (!adminPasswordLogin) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Admins log in with an emailed code");
            }
            return login(new LoginRequest(request.email(), request.password()), "ROLE_ADMIN", httpRequest, httpResponse);
        }
        signupCodeService.consumeAdminLogin(request.email(), request.code());
        org.springframework.security.core.userdetails.UserDetails user = userDetailsService.loadUserByUsername(SignupCodeService.normalize(request.email()));
        if (user.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_ADMIN"))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "That code isn't right");
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
        SecurityContextHolder.setContext(context);
        startFreshSession(httpRequest);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);
        return me();
    }

    /** Step 1 of signup: checks the address is @bennett.edu.in, then emails
     * a code. The same answer whether or not the address already has an
     * account (see SignupCodeService.requestCode). */
    @PostMapping("/student/signup/code")
    public MessageResponse requestSignupCode(@RequestBody SignupCodeRequest request, HttpServletRequest httpRequest) {
        sendCode(request, httpRequest, signupCodeService::requestCode);
        return new MessageResponse("If that address can sign up, we've emailed it a 6-digit code. It expires in "
                + SignupCodeService.CODE_TTL.toMinutes() + " minutes.");
    }

    /** Step 2: the emailed code plus the account details. */
    @PostMapping("/student/signup")
    public MeResponse studentSignup(@RequestBody SignupRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        Student student = studentService.signup(request);
        return login(new LoginRequest(student.getEmail(), request.password()), "ROLE_STUDENT", httpRequest, httpResponse);
    }

    /** Forgot password, step 1: emails a reset code if the address has an
     * account. The same answer either way (see SignupCodeService). */
    @PostMapping("/student/password-reset/code")
    public MessageResponse requestPasswordResetCode(@RequestBody SignupCodeRequest request, HttpServletRequest httpRequest) {
        sendCode(request, httpRequest, signupCodeService::requestPasswordResetCode);
        return new MessageResponse("If that address has an account, we've emailed it a 6-digit code. It expires in "
                + SignupCodeService.CODE_TTL.toMinutes() + " minutes.");
    }

    /** Step 2: the emailed code plus the new password; logs the student in. */
    @PostMapping("/student/password-reset")
    public MeResponse resetStudentPassword(@RequestBody PasswordResetRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        Student student = studentService.resetPassword(request);
        return login(new LoginRequest(student.getEmail(), request.password()), "ROLE_STUDENT", httpRequest, httpResponse);
    }

    /** Who is asking: Cloudflare's visitor address, or the direct one on the
     * LAN and Tailscale. Many students can share one address (campus Wi-Fi),
     * so limits on an address alone are generous. */
    private static String visitor(HttpServletRequest request) {
        String address = request.getHeader("CF-Connecting-IP");
        return address != null ? address : request.getRemoteAddr();
    }

    /** Sends a code within this visitor's limits. They come on top of the
     * per-inbox ones in SignupCodeService, which are higher, so one visitor
     * can't use up someone else's codes for the day. */
    private void sendCode(SignupCodeRequest request, HttpServletRequest httpRequest, Consumer<String> send) {
        String forInbox = "code|" + visitor(httpRequest) + "|" + SignupCodeService.normalize(request.email());
        String forVisitor = "codes|" + visitor(httpRequest);
        if (limits.usedUp(forInbox, MAX_CODES_PER_INBOX)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many codes today. Try again tomorrow");
        }
        if (limits.usedUp(forVisitor, MAX_CODES_PER_VISITOR)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many codes asked for from this network. Try again in an hour");
        }
        send.accept(request.email());
        limits.count(forInbox, Duration.ofDays(1));
        limits.count(forVisitor, Duration.ofHours(1));
    }

    /** Every login gets a new session id, so an id planted in someone's
     * browser before they log in is worth nothing afterwards. */
    private static void startFreshSession(HttpServletRequest request) {
        HttpSession old = request.getSession(false);
        if (old != null) old.invalidate();
    }

    @PostMapping("/student/login")
    public MeResponse studentLogin(@RequestBody LoginRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        return login(request, "ROLE_STUDENT", httpRequest, httpResponse);
    }

    @PostMapping("/logout")
    public void logout(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    @GetMapping("/me")
    public MeResponse me() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated() || "anonymousUser".equals(authentication.getPrincipal())) {
            return new MeResponse(null, null, null);
        }
        String role = authentication.getAuthorities().iterator().next().getAuthority().replace("ROLE_", "");
        Long stallId = "VENDOR".equals(role)
                ? vendorRepository.findByEmail(authentication.getName()).map(v -> v.getStall().getId()).orElse(null)
                : null;
        var student = "STUDENT".equals(role) ? studentService.findByEmail(authentication.getName()) : java.util.Optional.<com.mealdeck.model.Student>empty();
        String name = student.map(s -> s.getName()).orElse(null);
        Boolean vegOnly = student.map(s -> s.isVegOnly()).orElse(null);
        Boolean dealLearning = student.map(s -> s.isDealLearning()).orElse(null);
        return new MeResponse(role, authentication.getName(), stallId, name, vegOnly, dealLearning);
    }

    /** Authenticates against the shared UserDetailsService, then rejects the
     * login if the account's role doesn't match this endpoint -- a vendor's
     * password must not work on the admin login form and vice versa, even
     * though both are checked by the same service. */
    private MeResponse login(LoginRequest request, String requiredRole, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        String attempts = "login|" + visitor(httpRequest) + "|" + SignupCodeService.normalize(request.email());
        if (limits.usedUp(attempts, MAX_WRONG_PASSWORDS)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many wrong passwords. Wait "
                    + WRONG_PASSWORD_WINDOW.toMinutes() + " minutes and try again");
        }
        Authentication authenticated;
        try {
            authenticated = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.email(), request.password()));
        } catch (BadCredentialsException e) {
            limits.count(attempts, WRONG_PASSWORD_WINDOW);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        boolean hasRequiredRole = authenticated.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals(requiredRole));
        if (!hasRequiredRole) {
            limits.count(attempts, WRONG_PASSWORD_WINDOW);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        limits.forget(attempts);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authenticated);
        SecurityContextHolder.setContext(context);
        startFreshSession(httpRequest);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);

        return me();
    }
}
