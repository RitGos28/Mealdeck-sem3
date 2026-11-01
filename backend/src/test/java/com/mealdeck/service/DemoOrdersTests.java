package com.mealdeck.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mealdeck.FixedClockConfig;
import com.mealdeck.model.MenuItem;
import com.mealdeck.model.Order;
import com.mealdeck.model.Stall;
import com.mealdeck.model.Student;
import com.mealdeck.repository.StallRepository;
import com.mealdeck.repository.StudentRepository;
import com.mealdeck.web.MenuController;
import com.mealdeck.web.OrderDto;
import com.mealdeck.web.OrderRequests.CreateOrderRequest;
import com.mealdeck.web.OrderRequests.OrderItemRequest;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The public demo login's orders never reach a stall, as on production. */
@SpringBootTest
@ActiveProfiles("demo")
@Import(FixedClockConfig.class)
@TestPropertySource(properties = "mealdeck.demo.accounts=student@bennett.edu.in")
@Transactional
class DemoOrdersTests {

    @Autowired OrderService orderService;
    @Autowired QueueService queueService;
    @Autowired DemoDataService demoData;
    @Autowired StallRepository stallRepository;
    @Autowired StudentRepository studentRepository;
    @Autowired MenuController menuController;
    @Autowired AdminAccountService accounts;
    @Autowired MenuService menuService;

    private Stall bistro() {
        Stall stall = stallRepository.findAllWithMenuItems().stream().filter(s -> s.getName().equals("Bistro / Kathi")).findFirst().orElseThrow();
        stall.setListingOnly(false);
        return stall;
    }

    private Order orderAs(Student student) {
        Stall stall = bistro();
        MenuItem item = stall.getMenuItems().getFirst();
        return orderService.checkout(student.getId(), new CreateOrderRequest(List.of(new OrderItemRequest(item.getId(), 1)), Map.of(stall.getId(), LocalTime.NOON))).getFirst();
    }

    @Test
    void theDemoLoginsOrdersNeverReachTheStall() {
        Student demo = studentRepository.findByEmail("student@bennett.edu.in").orElseThrow();
        Order order = orderAs(demo);

        assertThat(OrderDto.from(order).demo()).isTrue();
        Long stallId = order.getStall().getId();
        assertThat(orderService.todaysOrdersForStall(stallId)).extracting(Order::getId).doesNotContain(order.getId());
        assertThat(queueService.snapshot(stallId).orders()).isEmpty();
        assertThat(queueService.slots(stallId)).allMatch(slot -> slot.booked() == 0);
        assertThat(orderService.allOrders()).extracting(Order::getId).doesNotContain(order.getId());
        assertThat(demoData.demoOrders()).extracting(Order::getId).contains(order.getId());
        // The student still sees it as their own order.
        assertThat(orderService.ordersForStudent(demo.getId())).extracting(Order::getId).contains(order.getId());

        assertThat(demoData.clearAll()).isEqualTo(1);
        assertThat(demoData.demoOrders()).isEmpty();
    }

    @Test
    void realStudentsOrdersAreUnchanged() {
        Student real = studentRepository.save(new Student("real.one@bennett.edu.in", "x", "Real One", null));
        Order order = orderAs(real);
        assertThat(OrderDto.from(order).demo()).isFalse();
        assertThat(orderService.todaysOrdersForStall(order.getStall().getId())).extracting(Order::getId).contains(order.getId());
    }

    @Test
    void theDemoLoginsStockReportsArentRecorded() {
        MenuItem item = bistro().getMenuItems().getFirst();
        var auth = new UsernamePasswordAuthenticationToken("student@bennett.edu.in", null, List.of());
        assertThatThrownBy(() -> menuController.report(item.getId(), auth))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getReason()).contains("demo account"));
    }

    private Stall demoStall() {
        Long id = accounts.createStallWithVendor(new com.mealdeck.web.MenuItemRequests.CreateStallRequest("MealDeck Demo", "vendor@mealdeck.in", "vendor123", null)).getStall().getId();
        stallRepository.findById(id).orElseThrow().setListingOnly(false);
        menuService.addItem(id, new com.mealdeck.web.MenuItemRequests.CreateMenuItemRequest("Sample Veg Thali", new java.math.BigDecimal("120"), true, "Demo"));
        return stallRepository.findAllWithMenuItems().stream().filter(s -> s.getId().equals(id)).findFirst().orElseThrow();
    }

    private Order orderAt(Student student, Stall stall) {
        MenuItem item = stall.getMenuItems().getFirst();
        return orderService.checkout(student.getId(), new CreateOrderRequest(List.of(new OrderItemRequest(item.getId(), 1)), Map.of(stall.getId(), LocalTime.NOON))).getFirst();
    }

    @Test
    void theDemoStudentCanTryTheWholeFlowAtTheDemoStall() {
        Stall stall = demoStall();
        Student demo = studentRepository.findByEmail("student@bennett.edu.in").orElseThrow();
        Order order = orderAt(demo, stall);
        assertThat(order.isDemo()).isFalse();
        assertThat(orderService.todaysOrdersForStall(stall.getId())).extracting(Order::getId).contains(order.getId());
    }

    @Test
    void onlyTheDemoStudentSeesOrCanOrderFromTheDemoStall() {
        Stall stall = demoStall();
        var demoAuth = new UsernamePasswordAuthenticationToken("student@bennett.edu.in", null, List.of());
        var realAuth = new UsernamePasswordAuthenticationToken("real.two@bennett.edu.in", null, List.of());
        assertThat(menuController.stalls(demoAuth)).extracting(com.mealdeck.web.StallDto::name).contains("MealDeck Demo");
        assertThat(menuController.stalls(realAuth)).extracting(com.mealdeck.web.StallDto::name).doesNotContain("MealDeck Demo");
        assertThat(menuController.stalls(null)).extracting(com.mealdeck.web.StallDto::name).doesNotContain("MealDeck Demo");

        Student real = studentRepository.save(new Student("real.two@bennett.edu.in", "x", "Real Two", null));
        assertThatThrownBy(() -> orderAt(real, stall)).isInstanceOf(ResponseStatusException.class);
    }
}
