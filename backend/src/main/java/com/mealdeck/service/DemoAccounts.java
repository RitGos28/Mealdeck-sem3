package com.mealdeck.service;

import com.mealdeck.repository.VendorRepository;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Public demo logins, shared with Play reviewers and anyone trying the app:
 * the demo student (student@bennett.edu.in / student123) and the demo
 * vendor (vendor@mealdeck.in / vendor123), whose "MealDeck Demo" stall
 * only the demo student can see. The demo student's orders at that stall
 * are ordinary orders, so the whole flow can be tried; at any real stall
 * they're demo orders that no stall ever sees. */
@Component
public class DemoAccounts {

    public static final String DEFAULT_EMAIL = "student@bennett.edu.in";

    private final List<String> students;
    private final List<String> vendors;
    private final VendorRepository vendorRepository;

    public DemoAccounts(@Value("${mealdeck.demo.accounts:" + DEFAULT_EMAIL + "}") List<String> students,
            @Value("${mealdeck.demo.vendor-accounts:vendor@mealdeck.in}") List<String> vendors,
            VendorRepository vendorRepository) {
        this.students = clean(students);
        this.vendors = clean(vendors);
        this.vendorRepository = vendorRepository;
    }

    private static List<String> clean(List<String> emails) {
        return emails.stream().map(e -> e.trim().toLowerCase()).filter(e -> !e.isEmpty()).distinct().toList();
    }

    /** A demo student login. */
    public boolean isDemo(String email) {
        return email != null && students.contains(email.trim().toLowerCase());
    }

    public List<String> emails() {
        return students;
    }

    /** Stalls run by a demo vendor login. */
    public Set<Long> demoStallIds() {
        return vendorRepository.findAll().stream()
                .filter(vendor -> vendor.getStall() != null && vendors.contains(vendor.getEmail().toLowerCase()))
                .map(vendor -> vendor.getStall().getId())
                .collect(Collectors.toSet());
    }
}
