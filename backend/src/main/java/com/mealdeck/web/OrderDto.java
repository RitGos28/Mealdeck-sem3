package com.mealdeck.web;

import com.mealdeck.model.Order;
import com.mealdeck.model.OrderItem;
import com.mealdeck.model.OrderStatus;
import com.mealdeck.service.OrderService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** id is the order number shown at the counter; code is the order's key in
 * links and API calls (see OrderCode). */
public record OrderDto(
        Long id,
        String code,
        Long stallId,
        String stallName,
        String customerName,
        String customerContact,
        String status,
        Instant createdAt,
        LocalDate pickupDate,
        LocalTime pickupTime,
        Instant readyAt,
        /** When a READY order turns NO_SHOW if nobody collects it. */
        Instant noShowAt,
        BigDecimal total,
        List<Item> items,
        /** Vendor screen only: this student's uncollected pre-orders in the last
         * 30 days (any stall), or null where it isn't shown. */
        Integer recentNoShows,
        /** Optional "Hostel + room" the student gave at checkout, or null. */
        String hostelRoom,
        /** Vendor screen only: this stall has blocked the customer from
         * pre-ordering, or null where it isn't shown. */
        Boolean blockedHere) {

    /** A copy carrying the vendor's no-show tag. */
    public OrderDto withRecentNoShows(int count) {
        return new OrderDto(id, code, stallId, stallName, customerName, customerContact, status, createdAt, pickupDate,
                pickupTime, readyAt, noShowAt, total, items, count, hostelRoom, blockedHere);
    }

    /** A copy carrying whether this stall has blocked the customer. */
    public OrderDto withBlockedHere(boolean blocked) {
        return new OrderDto(id, code, stallId, stallName, customerName, customerContact, status, createdAt, pickupDate,
                pickupTime, readyAt, noShowAt, total, items, recentNoShows, hostelRoom, blocked);
    }

    /** choices: the student's picks as the stall reads them, or null. */
    public record Item(Long menuItemId, String menuItemName, int quantity, BigDecimal priceAtOrder, String choices) {

        static Item from(OrderItem item) {
            return new Item(item.getMenuItem().getId(), item.getMenuItem().getName(), item.getQuantity(), item.getPriceAtOrder(), item.getChoices());
        }
    }

    public static OrderDto from(Order order) {
        List<Item> items = order.getItems().stream().map(Item::from).toList();
        BigDecimal total = items.stream()
                .map(item -> item.priceAtOrder().multiply(BigDecimal.valueOf(item.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new OrderDto(
                order.getId(),
                order.getPublicCode(),
                order.getStall().getId(),
                order.getStall().getName(),
                order.getCustomerName(),
                order.getCustomerContact(),
                order.getStatus().name(),
                order.getCreatedAt(),
                order.getPickupDate(),
                order.getPickupTime(),
                order.getReadyAt(),
                order.getStatus() == OrderStatus.READY && order.getReadyAt() != null
                        ? order.getReadyAt().plus(OrderService.NO_SHOW_AFTER)
                        : null,
                total,
                items,
                null,
                order.getHostelRoom(),
                null);
    }
}
