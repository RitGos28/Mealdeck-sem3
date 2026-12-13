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
import com.mealdeck.web.OrderRequests.CreateOrderRequest;
import com.mealdeck.web.OrderRequests.OrderItemRequest;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** A stall can stop pre-orders from one customer: it follows their email
 * code, covers that stall only, and the stall can lift it. */
@SpringBootTest
@ActiveProfiles("demo")
@Import(FixedClockConfig.class)
@Transactional
class StallBlockTests {

    @Autowired StallBlockService stallBlocks;
    @Autowired OrderService orderService;
    @Autowired StudentRepository studentRepository;
    @Autowired StallRepository stallRepository;

    private Student student() {
        return studentRepository.save(new Student("latecomer@bennett.edu.in", "unused", "Late Comer", null));
    }

    private Order orderAs(Student student) {
        Stall stall = stallRepository.findAllWithMenuItems().stream().filter(s -> s.getName().equals("Bistro / Kathi")).findFirst().orElseThrow();
        MenuItem item = stall.getMenuItems().getFirst();
        return orderService.checkout(student.getId(), new CreateOrderRequest(List.of(new OrderItemRequest(item.getId(), 1)), Map.of(stall.getId(), LocalTime.NOON))).getFirst();
    }

    @Test
    void aBlockedCustomerCantPreOrderAtThatStallUntilItIsLifted() {
        Student student = student();
        Order first = orderAs(student);

        stallBlocks.block(first);

        assertThat(stallBlocks.blockedKeys(first.getStall().getId(), List.of(first.getCustomerEmailKey()))).containsExactly(first.getCustomerEmailKey());
        assertThatThrownBy(() -> orderAs(student))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getReason()).contains("has blocked pre-orders from this account").contains("buy at the counter");
                });

        stallBlocks.unblock(first);

        assertThat(stallBlocks.blockedKeys(first.getStall().getId(), List.of(first.getCustomerEmailKey()))).isEmpty();
        assertThat(orderAs(student)).isNotNull();
    }

    @Test
    void blockingTwiceIsHarmless() {
        Order order = orderAs(student());
        stallBlocks.block(order);
        stallBlocks.block(order);
        assertThat(stallBlocks.blockedKeys(order.getStall().getId(), Set.of(order.getCustomerEmailKey()))).hasSize(1);
    }

    @Test
    void anOrderTooOldToHaveAnEmailCodeCantBeBlockedFrom() {
        Order order = orderAs(student());
        order.setCustomerEmailKey(null);
        assertThatThrownBy(() -> stallBlocks.block(order))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }
}
