package com.mealdeck.service;

import com.mealdeck.model.Order;
import com.mealdeck.model.Student;
import com.mealdeck.repository.OrderRepository;
import com.mealdeck.repository.StudentRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The public demo logins' data (DemoAccounts): their orders for the admin
 * "Demo data" tab, cleared nightly or by hand. Also makes sure the demo
 * student login exists on production (the seeder is demo-profile only),
 * so the Play reviewers' instructions keep working after any wipe. */
@Service
public class DemoDataService {

    private static final Logger log = LoggerFactory.getLogger(DemoDataService.class);
    private static final ZoneId CAMPUS = ZoneId.of("Asia/Kolkata");

    private final OrderRepository orderRepository;
    private final StudentRepository studentRepository;
    private final PasswordEncoder passwordEncoder;
    private final DemoAccounts demoAccounts;
    private final Clock clock;
    private final String demoStudentPassword;

    public DemoDataService(OrderRepository orderRepository, StudentRepository studentRepository, PasswordEncoder passwordEncoder,
            DemoAccounts demoAccounts, Clock clock, @Value("${mealdeck.demo.student-password:student123}") String demoStudentPassword) {
        this.orderRepository = orderRepository;
        this.studentRepository = studentRepository;
        this.passwordEncoder = passwordEncoder;
        this.demoAccounts = demoAccounts;
        this.clock = clock;
        this.demoStudentPassword = demoStudentPassword;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void ensureDemoStudent() {
        if (studentRepository.findByEmail(DemoAccounts.DEFAULT_EMAIL).isEmpty()) {
            studentRepository.save(new Student(DemoAccounts.DEFAULT_EMAIL, passwordEncoder.encode(demoStudentPassword), "Demo Student", null));
            log.info("Created the demo student login {}.", DemoAccounts.DEFAULT_EMAIL);
        }
    }

    @Transactional(readOnly = true)
    public List<Order> demoOrders() {
        return orderRepository.findDemoWithItems();
    }

    public List<String> accounts() {
        return demoAccounts.emails();
    }

    /** Every demo order, now. */
    @Transactional
    public int clearAll() {
        List<Order> orders = orderRepository.findDemoWithItems();
        orderRepository.deleteAll(orders);
        return orders.size();
    }

    /** Nightly: demo orders from before today go. */
    @Scheduled(cron = "0 15 3 * * *", zone = "Asia/Kolkata")
    @Transactional
    public void clearOld() {
        List<Order> old = orderRepository.findDemoBefore(LocalDate.now(clock.withZone(CAMPUS)));
        orderRepository.deleteAll(old);
        if (!old.isEmpty()) log.info("Cleared {} old demo orders", old.size());
    }
}
