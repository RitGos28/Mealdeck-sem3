package com.mealdeck.security;

import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;

/** Logs an account out everywhere: after its password changes, so whoever
 * knew the old one is out too, and when the account is removed. */
@Component
public class LoginSessions {

    private final FindByIndexNameSessionRepository<? extends Session> sessions;

    public LoginSessions(FindByIndexNameSessionRepository<? extends Session> sessions) {
        this.sessions = sessions;
    }

    public void endAll(String email) {
        sessions.findByPrincipalName(email).keySet().forEach(sessions::deleteById);
    }
}
