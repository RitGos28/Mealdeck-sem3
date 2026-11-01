package com.mealdeck.service;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Public demo logins (student@bennett.edu.in / student123, shared with
 * Play reviewers and anyone trying the app). They can do everything a
 * student can, but their orders are marked demo: no stall ever sees them,
 * they don't count anywhere, and they're cleared nightly. */
@Component
public class DemoAccounts {

    public static final String DEFAULT_EMAIL = "student@bennett.edu.in";

    private final List<String> emails;

    public DemoAccounts(@Value("${mealdeck.demo.accounts:" + DEFAULT_EMAIL + "}") List<String> emails) {
        this.emails = emails.stream().map(e -> e.trim().toLowerCase()).filter(e -> !e.isEmpty()).distinct().toList();
    }

    public boolean isDemo(String email) {
        return email != null && emails.contains(email.trim().toLowerCase());
    }

    public List<String> emails() {
        return emails;
    }
}
