package com.mealdeck.service;

import com.mealdeck.model.MenuItem;
import com.mealdeck.model.Stall;
import com.mealdeck.model.Vendor;
import com.mealdeck.repository.MenuItemRepository;
import com.mealdeck.repository.OrderRepository;
import com.mealdeck.repository.StallRepository;
import com.mealdeck.repository.VendorRepository;
import com.mealdeck.security.LoginSessions;
import com.mealdeck.web.MenuItemRequests.CreateStallRequest;
import com.mealdeck.web.AdminUserRequests.UpdateVendorRequest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Admin-only: creating a new stall also means creating the vendor login
 * that owns it, so that pairing lives here rather than in MenuService
 * (which only ever touches stalls that already exist). */
@Service
public class AdminAccountService {

    private final StallRepository stallRepository;
    private final VendorRepository vendorRepository;
    private final MenuItemRepository menuItemRepository;
    private final MenuService menuService;
    private final OrderRepository orderRepository;
    private final PasswordEncoder passwordEncoder;
    private final com.mealdeck.repository.PreorderRequestRepository preorderRequestRepository;
    private final com.mealdeck.repository.StallBlockRepository stallBlockRepository;
    private final LoginSessions loginSessions;

    public AdminAccountService(StallRepository stallRepository, VendorRepository vendorRepository, MenuItemRepository menuItemRepository,
            MenuService menuService, OrderRepository orderRepository, PasswordEncoder passwordEncoder,
            com.mealdeck.repository.PreorderRequestRepository preorderRequestRepository,
            com.mealdeck.repository.StallBlockRepository stallBlockRepository, LoginSessions loginSessions) {
        this.loginSessions = loginSessions;
        this.stallBlockRepository = stallBlockRepository;
        this.preorderRequestRepository = preorderRequestRepository;
        this.stallRepository = stallRepository;
        this.vendorRepository = vendorRepository;
        this.menuItemRepository = menuItemRepository;
        this.menuService = menuService;
        this.orderRepository = orderRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /** Removes a stall that was never ordered from (set up by mistake, or a
     * placeholder), with its menu, its dishes' reports and votes, and vendor login. A stall
     * with any order history is refused: deleting it would take students'
     * past orders with it, so close it or remove its vendor instead. */
    @Transactional
    public void deleteStall(Long id) {
        Stall stall = stallRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No stall " + id));
        long orders = orderRepository.countByStallId(id);
        if (orders > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, stall.getName() + " has " + orders + " past order"
                    + (orders == 1 ? "" : "s") + ". Mark it closed or remove its vendor login instead of deleting it.");
        }
        for (MenuItem item : menuItemRepository.findByStallId(id)) {
            menuService.removeDish(item);
        }
        vendorRepository.findByStallId(id).ifPresent(this::removeVendor);
        preorderRequestRepository.deleteByStallId(id);
        stallBlockRepository.deleteByStallId(id);
        stallRepository.delete(stall);
    }

    @Transactional
    public Vendor createStallWithVendor(CreateStallRequest request) {
        if (!EmailDomains.isStaffEmail(request.vendorEmail())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Vendor login email must be a " + EmailDomains.STAFF_DOMAIN + " address");
        }
        Passwords.requireValid(request.vendorPassword());
        String name = request.stallName() == null ? "" : request.stallName().trim();
        if (name.isEmpty() || name.length() > MenuService.MAX_NAME_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give the stall a name of at most " + MenuService.MAX_NAME_LENGTH + " characters");
        }
        if (stallRepository.existsByName(name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "There's already a stall called " + name);
        }
        String email = request.vendorEmail().trim().toLowerCase();
        if (vendorRepository.findByEmail(email).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with that email already exists");
        }
        Stall stall = stallRepository.save(new Stall(name));
        Vendor vendor = new Vendor(email, passwordEncoder.encode(request.vendorPassword()), request.vendorRealEmail(), stall);
        return vendorRepository.save(vendor);
    }

    public List<Vendor> listVendors() { return vendorRepository.findAll(); }

    @Transactional
    public Vendor updateVendor(Long id, UpdateVendorRequest request) {
        Vendor vendor = vendorRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No vendor " + id));
        boolean newPassword = request.password() != null && !request.password().isBlank();
        boolean newEmail = request.email() != null && !request.email().trim().equalsIgnoreCase(vendor.getEmail());
        // Sessions are filed under the email, so end them before it changes.
        if (newPassword || newEmail) loginSessions.endAll(vendor.getEmail());
        if (request.email() != null) {
            if (!EmailDomains.isStaffEmail(request.email())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vendor login email must be a " + EmailDomains.STAFF_DOMAIN + " address");
            vendorRepository.findByEmail(request.email().trim().toLowerCase()).filter(other -> !other.getId().equals(id))
                    .ifPresent(other -> { throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with that email already exists"); });
            vendor.setEmail(request.email().trim().toLowerCase());
        }
        if (request.realEmail() != null) vendor.setRealEmail(request.realEmail().isBlank() ? null : request.realEmail().trim());
        if (newPassword) {
            Passwords.requireValid(request.password());
            vendor.setPasswordHash(passwordEncoder.encode(request.password()));
        }
        return vendorRepository.save(vendor);
    }

    private void removeVendor(Vendor vendor) {
        vendorRepository.delete(vendor);
        loginSessions.endAll(vendor.getEmail());
    }

    @Transactional
    public void deleteVendor(Long id) {
        Vendor vendor = vendorRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No vendor " + id));
        removeVendor(vendor);
    }
}
