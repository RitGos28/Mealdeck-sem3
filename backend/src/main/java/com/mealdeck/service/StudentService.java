package com.mealdeck.service;

import com.mealdeck.model.EmailCode.Purpose;
import com.mealdeck.model.Student;
import com.mealdeck.security.LoginSessions;
import com.mealdeck.repository.OrderRepository;
import com.mealdeck.repository.StudentRepository;
import com.mealdeck.repository.ReportRepository;
import com.mealdeck.web.StudentRequests.PasswordResetRequest;
import com.mealdeck.web.StudentRequests.SignupRequest;
import com.mealdeck.web.AdminUserRequests.CreateStudentRequest;
import com.mealdeck.web.AdminUserRequests.UpdateStudentRequest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StudentService {

    private static final int MIN_PASSWORD_LENGTH = 6;

    private final StudentRepository studentRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailStandingService emailStanding;
    private final ReportRepository reportRepository;
    private final SignupCodeService signupCodeService;
    private final OrderRepository orderRepository;
    private final ActivityLogService activityLog;
    private final com.mealdeck.repository.MessFlagRepository messFlagRepository;
    private final com.mealdeck.repository.MessMealRepository messMealRepository;
    private final com.mealdeck.repository.PreorderRequestRepository preorderRequestRepository;
    private final com.mealdeck.repository.SurveyResponseRepository surveyResponseRepository;
    private final com.mealdeck.repository.DishVoteRepository dishVoteRepository;
    private final DealLearningService dealLearning;
    private final LoginSessions loginSessions;

    public StudentService(StudentRepository studentRepository, PasswordEncoder passwordEncoder, ReportRepository reportRepository, SignupCodeService signupCodeService, OrderRepository orderRepository, EmailStandingService emailStanding, ActivityLogService activityLog,
            com.mealdeck.repository.MessFlagRepository messFlagRepository, com.mealdeck.repository.MessMealRepository messMealRepository,
            com.mealdeck.repository.PreorderRequestRepository preorderRequestRepository,
            com.mealdeck.repository.SurveyResponseRepository surveyResponseRepository,
            com.mealdeck.repository.DishVoteRepository dishVoteRepository, DealLearningService dealLearning, LoginSessions loginSessions) {
        this.loginSessions = loginSessions;
        this.surveyResponseRepository = surveyResponseRepository;
        this.dishVoteRepository = dishVoteRepository;
        this.dealLearning = dealLearning;
        this.preorderRequestRepository = preorderRequestRepository;
        this.messFlagRepository = messFlagRepository;
        this.messMealRepository = messMealRepository;
        this.activityLog = activityLog;
        this.emailStanding = emailStanding;
        this.orderRepository = orderRepository;
        this.studentRepository = studentRepository;
        this.passwordEncoder = passwordEncoder;
        this.reportRepository = reportRepository;
        this.signupCodeService = signupCodeService;
    }

    /** Order matters: the emailed code is checked before "does this
     * address already have an account", and existing accounts are never
     * sent a code, so a guessed code can't reveal who has signed up.
     * noRollbackFor keeps a wrong guess's attempt count (SignupCodeService
     * .consume) even though the signup itself fails. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Student signup(SignupRequest request) {
        String email = SignupCodeService.normalize(request.email());
        if (!EmailDomains.isStudentEmail(email)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, EmailDomains.studentEmailProblem(email));
        }
        emailStanding.requireCanSignUp(email);
        if (request.password() == null || request.password().length() < MIN_PASSWORD_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
        if (!request.password().equals(request.confirmPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Passwords do not match");
        }
        if (request.name() == null || request.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name is required");
        }
        signupCodeService.consume(email, request.code(), Purpose.SIGNUP);
        if (studentRepository.findByEmail(email).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with that email already exists");
        }

        Student student = new Student(email, passwordEncoder.encode(request.password()), request.name().trim(), blankToNull(request.phone()));
        student = studentRepository.save(student);
        activityLog.accountCreated(student.getId());
        return student;
    }

    /** Forgot password: the emailed reset code proves the inbox, then the
     * new password replaces the old. Codes are only sent to addresses with
     * an account, so a missing account here means it was deleted since. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Student resetPassword(PasswordResetRequest request) {
        String email = SignupCodeService.normalize(request.email());
        if (request.password() == null || request.password().length() < MIN_PASSWORD_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
        if (!request.password().equals(request.confirmPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Passwords do not match");
        }
        signupCodeService.consume(email, request.code(), Purpose.PASSWORD_RESET);
        Student student = studentRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "That code has expired. Ask for a new one"));
        student.setPasswordHash(passwordEncoder.encode(request.password()));
        loginSessions.endAll(student.getEmail());
        return studentRepository.save(student);
    }

    /** The student's own "I only eat veg" setting (null/false = no preference). */
    @Transactional
    public boolean setVegOnly(Long studentId, boolean vegOnly) {
        Student student = get(studentId);
        student.setVegOnly(vegOnly);
        return studentRepository.save(student).isVegOnly();
    }

    public List<Student> list() { return studentRepository.findAll(); }

    public java.util.Optional<Student> findByEmail(String email) { return studentRepository.findByEmail(email); }

    @Transactional
    public Student createByAdmin(CreateStudentRequest request) {
        validateEmail(request.email(), null);
        validatePassword(request.password());
        requireName(request.name());
        Student created = studentRepository.save(new Student(request.email().trim().toLowerCase(), passwordEncoder.encode(request.password()), request.name().trim(), blankToNull(request.phone())));
        activityLog.record(com.mealdeck.model.ActivityLog.Type.ACCOUNT_CREATED, created.getId(), null, "had an account created by an admin");
        return created;
    }

    @Transactional
    public Student updateByAdmin(Long id, UpdateStudentRequest request) {
        Student student = get(id);
        boolean newPassword = request.password() != null && !request.password().isBlank();
        boolean newEmail = request.email() != null && !request.email().trim().equalsIgnoreCase(student.getEmail());
        // Sessions are filed under the email, so end them before it changes.
        if (newPassword || newEmail) loginSessions.endAll(student.getEmail());
        if (request.email() != null) { validateEmail(request.email(), id); student.setEmail(request.email().trim().toLowerCase()); }
        if (newPassword) { validatePassword(request.password()); student.setPasswordHash(passwordEncoder.encode(request.password())); }
        if (request.name() != null) { requireName(request.name()); student.setName(request.name().trim()); }
        if (request.phone() != null) student.setPhone(blankToNull(request.phone()));
        return studentRepository.save(student);
    }

    @Transactional
    public void deleteByAdmin(Long id) {
        delete(id, "deleted by an admin");
    }

    /** The final delete. `how` goes into the activity log: an admin's action,
     * or the end of the student's own 24-hour grace period. */
    @Transactional
    public void delete(Long id, String how) {
        Student student = get(id);
        reportRepository.deleteByStudentId(id);
        // Mess: their "isn't correct" flags go; menus they added stay, anonymously.
        messFlagRepository.deleteByStudentId(id);
        messMealRepository.clearSubmitter(id);
        preorderRequestRepository.deleteByStudentId(id);
        surveyResponseRepository.deleteByStudentId(id);
        // Their Amazing / Not worth it votes go, and so does everything the
        // Deal model learned from them (it retrains without their swipes).
        dishVoteRepository.deleteByStudentId(id);
        dealLearning.forget(id);
        orderRepository.detachStudent(id);
        studentRepository.delete(student);
        loginSessions.endAll(student.getEmail());
        activityLog.accountDeleted(id, how);
    }

    private Student get(Long id) {
        return studentRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No student " + id));
    }

    private void validateEmail(String email, Long currentId) {
        if (!EmailDomains.isStudentEmail(email)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, EmailDomains.studentEmailProblem(email));
        studentRepository.findByEmail(email.trim().toLowerCase()).filter(student -> !student.getId().equals(currentId))
                .ifPresent(student -> { throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with that email already exists"); });
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
    }

    private void requireName(String name) {
        if (name == null || name.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name is required");
    }

    private static String blankToNull(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
