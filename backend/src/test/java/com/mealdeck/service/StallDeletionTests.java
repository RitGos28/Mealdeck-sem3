package com.mealdeck.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mealdeck.FixedClockConfig;
import com.mealdeck.model.MenuItem;
import com.mealdeck.model.SoldOutEvent;
import com.mealdeck.model.Stall;
import com.mealdeck.model.Vendor;
import com.mealdeck.repository.MenuItemRepository;
import com.mealdeck.repository.SoldOutEventRepository;
import com.mealdeck.repository.StallRepository;
import com.mealdeck.repository.StudentRepository;
import com.mealdeck.repository.VendorRepository;
import com.mealdeck.web.MenuItemRequests.CreateMenuItemRequest;
import com.mealdeck.web.MenuItemRequests.CreateStallRequest;
import com.mealdeck.web.OrderRequests.CreateOrderRequest;
import com.mealdeck.web.OrderRequests.OrderItemRequest;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Deleting a stall: allowed while it has no order history (taking its menu,
 * stock reports and vendor login with it), refused once anyone has ordered. */
@SpringBootTest
@ActiveProfiles("demo")
@Import(FixedClockConfig.class)
@Transactional
class StallDeletionTests {

    @Autowired
    AdminAccountService adminAccountService;

    @Autowired
    MenuService menuService;

    @Autowired
    MenuItemRepository menuItemRepository;

    @Autowired
    OrderService orderService;

    @Autowired
    DishVoteService dishVoteService;

    @Autowired
    DealLearningService dealLearning;

    @Autowired
    SoldOutEventRepository soldOutEvents;

    @Autowired
    jakarta.persistence.EntityManager entityManager;

    @Autowired
    StallRepository stallRepository;

    @Autowired
    StudentRepository studentRepository;

    @Autowired
    VendorRepository vendorRepository;

    @Test
    void aStallNobodyOrderedFromIsDeletedWithItsMenuAndVendor() {
        Vendor vendor = adminAccountService.createStallWithVendor(
                new CreateStallRequest("Typo Stall", "typo@mealdeck.in", "secret1", null));
        Long stallId = vendor.getStall().getId();
        Long itemId = menuService.addItem(stallId, new CreateMenuItemRequest("Chai", new BigDecimal("10"), true, null)).getId();
        menuService.reportOutOfStock(itemId, studentRepository.findByEmail("student@bennett.edu.in").orElseThrow().getId());

        adminAccountService.deleteStall(stallId);

        assertThat(stallRepository.findById(stallId)).isEmpty();
        assertThat(menuItemRepository.findById(itemId)).isEmpty();
        assertThat(vendorRepository.findById(vendor.getId())).isEmpty();
    }

    @Test
    void aStallWithOrderHistoryIsKept() {
        Stall bistro = stallRepository.findAllWithMenuItems().stream()
                .filter(s -> s.getName().equals("Bistro / Kathi")).findFirst().orElseThrow();
        Long studentId = studentRepository.findByEmail("student@bennett.edu.in").orElseThrow().getId();
        orderService.checkout(studentId, new CreateOrderRequest(
                List.of(new OrderItemRequest(bistro.getMenuItems().getFirst().getId(), 1)), Map.of(bistro.getId(), LocalTime.NOON)));

        assertThatThrownBy(() -> adminAccountService.deleteStall(bistro.getId()))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getReason()).contains("1 past order");
                });
        assertThat(stallRepository.findById(bistro.getId())).isPresent();
    }

    /** One of everything a dish can collect without being ordered. */
    private void recordEverythingAbout(Long itemId) {
        Long studentId = studentRepository.findByEmail("student@bennett.edu.in").orElseThrow().getId();
        dishVoteService.vote(studentId, itemId, true);
        dealLearning.record(studentId, List.of(new DealLearningService.Swipe(itemId, true)));
        menuService.reportOutOfStock(itemId, studentId);
        soldOutEvents.save(new SoldOutEvent(menuItemRepository.findById(itemId).orElseThrow(), FixedClockConfig.NOW, true));
        // Deleting happens in a later request, which starts with nothing loaded.
        entityManager.flush();
        entityManager.clear();
    }

    private Stall bistro() {
        return stallRepository.findAllWithMenuItems().stream()
                .filter(s -> s.getName().equals("Bistro / Kathi")).findFirst().orElseThrow();
    }

    @Test
    void aStallsDishesCanHaveVotesSwipesReportsAndSoldOutTimes() {
        Long stallId = adminAccountService.createStallWithVendor(
                new CreateStallRequest("Typo Stall", "typo@mealdeck.in", "secret1", null)).getStall().getId();
        Long itemId = menuService.addItem(stallId, new CreateMenuItemRequest("Chai", new BigDecimal("10"), true, null)).getId();
        recordEverythingAbout(itemId);

        adminAccountService.deleteStall(stallId);
        entityManager.flush();

        assertThat(stallRepository.findById(stallId)).isEmpty();
        assertThat(menuItemRepository.findById(itemId)).isEmpty();
    }

    @Test
    void aDishNobodyOrderedIsDeletedWithEverythingAboutIt() {
        Stall bistro = bistro();
        Long itemId = menuService.addItem(bistro.getId(), new CreateMenuItemRequest("Chai", new BigDecimal("10"), true, null)).getId();
        recordEverythingAbout(itemId);

        menuService.deleteItem(bistro.getId(), itemId);
        entityManager.flush();

        assertThat(menuItemRepository.findById(itemId)).isEmpty();
    }

    @Test
    void anOrderedDishLeavesTheMenuForGoodButStaysOnPastOrders() {
        Stall bistro = bistro();
        Long studentId = studentRepository.findByEmail("student@bennett.edu.in").orElseThrow().getId();
        Long itemId = bistro.getMenuItems().getFirst().getId();
        String name = bistro.getMenuItems().getFirst().getName();
        CreateOrderRequest order = new CreateOrderRequest(List.of(new OrderItemRequest(itemId, 1)), Map.of(bistro.getId(), LocalTime.NOON));
        Long orderId = orderService.checkout(studentId, order).getFirst().getId();
        recordEverythingAbout(itemId);

        menuService.deleteItem(bistro.getId(), itemId);
        menuService.resetDailyAvailability(); // midnight puts dishes back in stock, but not this one
        entityManager.flush();
        entityManager.clear();

        assertThat(menuService.getStallWithItems(bistro.getId()).getMenuItems()).extracting(MenuItem::getId).isNotEmpty().doesNotContain(itemId);
        assertThat(bistro().getMenuItems()).extracting(MenuItem::getId).doesNotContain(itemId);
        assertThat(orderService.getOrder(orderId).getItems().getFirst().getMenuItem().getName()).isEqualTo(name);
        assertThatThrownBy(() -> orderService.checkout(studentId, order))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getReason()).isEqualTo(name + " is no longer on the menu"));
        assertThatThrownBy(() -> menuService.reportOutOfStock(itemId, studentId))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> menuService.deleteItem(bistro.getId(), itemId))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void deletingAMissingStallIs404() {
        assertThatThrownBy(() -> adminAccountService.deleteStall(-1L))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
