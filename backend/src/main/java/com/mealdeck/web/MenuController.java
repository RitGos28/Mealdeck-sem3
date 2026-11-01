package com.mealdeck.web;

import com.mealdeck.model.Student;
import com.mealdeck.repository.StudentRepository;
import com.mealdeck.service.MenuService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class MenuController {

    private final com.mealdeck.service.DemoAccounts demoAccounts;
    private final MenuService menuService;
    private final StudentRepository studentRepository;

    public MenuController(MenuService menuService, StudentRepository studentRepository,
com.mealdeck.service.DemoAccounts demoAccounts) {
        this.demoAccounts = demoAccounts;
        this.menuService = menuService;
        this.studentRepository = studentRepository;
    }

    /** Every stall students can see. A stall run by a demo vendor login
     * (vendor@mealdeck.in, public for Play reviewers) is never listed: it's
     * a pretend stall, not a place to order. */
    @GetMapping("/api/stalls")
    public List<StallDto> stalls(org.springframework.security.core.Authentication authentication) {
        // Demo stalls only for the demo student, so reviewers can try the
        // whole flow; nobody else ever sees them.
        boolean demoStudent = authentication != null && demoAccounts.isDemo(authentication.getName());
        java.util.Set<Long> demoStalls = demoStudent ? java.util.Set.of() : demoAccounts.demoStallIds();
        return menuService.listStalls().stream().filter(stall -> !demoStalls.contains(stall.getId())).map(StallDto::from).toList();
    }

    @PostMapping("/api/menu-items/{id}/report")
    public void report(@PathVariable Long id, Authentication authentication) {
        Student student = studentRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (demoAccounts.isDemo(student.getEmail())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This is the demo account, so reports aren't recorded");
        }
        menuService.reportOutOfStock(id, student.getId());
    }
}
