package com.mealdeck.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.mealdeck.FixedClockConfig;
import com.mealdeck.RecordingCodeMailer;
import com.mealdeck.model.Stall;
import com.mealdeck.model.Student;
import com.mealdeck.repository.OrderRepository;
import com.mealdeck.repository.StallRepository;
import com.mealdeck.repository.StudentRepository;
import com.mealdeck.web.OrderRequests.CreateOrderRequest;
import com.mealdeck.web.OrderRequests.OrderItemRequest;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

/** Limits that must hold when requests arrive at the same moment. H2 and
 * MySQL isolate transactions differently, and H2 hides mistakes that MySQL
 * (production) doesn't, so CI runs this class on both. */
@SpringBootTest
@ActiveProfiles("demo")
@Import(FixedClockConfig.class)
class ConcurrencyTests {

    private static final String ADMIN = "admin@mealdeck.in";
    private static final int THREADS = 4;

    @Autowired
    OrderService orderService;

    @Autowired
    SignupCodeService signupCodeService;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    StallRepository stallRepository;

    @Autowired
    StudentRepository studentRepository;

    @Autowired
    RecordingCodeMailer mailer;

    @Autowired
    JdbcTemplate jdbc;

    private final ExecutorService pool = Executors.newFixedThreadPool(THREADS);
    private final List<Student> racers = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        pool.shutdownNow();
        orderRepository.deleteAll();
        studentRepository.deleteAll(racers);
        Stall stall = bistro();
        stall.setSlotCapacity(null);
        stallRepository.save(stall);
        jdbc.update("delete from email_code");
        mailer.clear();
    }

    private Stall bistro() {
        return stallRepository.findAllWithMenuItems().stream()
                .filter(s -> s.getName().equals("Bistro / Kathi")).findFirst().orElseThrow();
    }

    /** Runs the calls together and returns how many weren't refused. */
    private int accepted(List<Callable<Object>> calls) throws Exception {
        CyclicBarrier start = new CyclicBarrier(calls.size());
        List<Future<Boolean>> results = new ArrayList<>();
        for (Callable<Object> call : calls) {
            results.add(pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                try {
                    call.call();
                    return true;
                } catch (ResponseStatusException refused) {
                    return false;
                }
            }));
        }
        int count = 0;
        for (Future<Boolean> result : results) if (result.get(30, TimeUnit.SECONDS)) count++;
        return count;
    }

    private Object order(Long studentId, Stall stall, int hour) {
        return orderService.checkout(studentId, new CreateOrderRequest(
                List.of(new OrderItemRequest(stall.getMenuItems().getFirst().getId(), 1)),
                Map.of(stall.getId(), LocalTime.of(hour, 0))));
    }

    @Test
    void aSlotNeverTakesMoreOrdersThanItsCapacity() throws Exception {
        Stall stall = bistro();
        stall.setSlotCapacity(1);
        stallRepository.save(stall);
        for (int i = 0; i < THREADS; i++) {
            racers.add(studentRepository.save(new Student("racer" + i + "@bennett.edu.in", "x", "Racer " + i, null)));
        }
        for (int round = 0; round < 10; round++) {
            orderRepository.deleteAll();
            List<Callable<Object>> calls = new ArrayList<>();
            for (Student racer : racers) calls.add(() -> order(racer.getId(), stall, 14));
            assertThat(accepted(calls)).as("round %d", round).isEqualTo(1);
        }
    }

    @Test
    void oneStudentCantRacePastTheOpenOrderCap() throws Exception {
        Stall stall = bistro();
        Student racer = studentRepository.save(new Student("racer@bennett.edu.in", "x", "Racer", null));
        racers.add(racer);
        for (int round = 0; round < 10; round++) {
            orderRepository.deleteAll();
            List<Callable<Object>> calls = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                int hour = 13 + i;
                calls.add(() -> order(racer.getId(), stall, hour));
            }
            assertThat(accepted(calls)).as("round %d", round).isEqualTo(2);
        }
    }

    @Test
    void parallelWrongGuessesStillUseUpTheCode() throws Exception {
        signupCodeService.requestAdminLoginCode(ADMIN);
        for (int round = 0; round < 2; round++) {
            List<Callable<Object>> guesses = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                guesses.add(() -> {
                    signupCodeService.consumeAdminLogin(ADMIN, "wrong");
                    return null;
                });
            }
            accepted(guesses);
        }
        // Eight guesses arrived, but only the first five were checked.
        assertThat(jdbc.queryForObject("select attempts from email_code where email = ?", Integer.class, ADMIN))
                .isEqualTo(SignupCodeService.MAX_WRONG_GUESSES);
    }
}
