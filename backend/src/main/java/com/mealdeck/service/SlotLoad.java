package com.mealdeck.service;

import com.mealdeck.model.Order;
import com.mealdeck.model.OrderItem;
import com.mealdeck.model.OrderStatus;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** How many food items and drinks each pickup slot already holds. A
 * slot's limit is per item, not per order: 3 biryanis take 3 places. Every
 * order but a cancelled one counts (a no-show still used the kitchen). */
public record SlotLoad(Map<LocalTime, int[]> bySlot) {

    public static SlotLoad of(List<Order> orders) {
        Map<LocalTime, int[]> bySlot = new HashMap<>();
        for (Order order : orders) {
            if (order.getStatus() == OrderStatus.CANCELLED) continue;
            int[] counts = bySlot.computeIfAbsent(order.getPickupTime(), t -> new int[2]);
            add(counts, order.getItems());
        }
        return new SlotLoad(bySlot);
    }

    /** [food, drinks] for these lines. */
    public static int[] count(List<OrderItem> items) {
        int[] counts = new int[2];
        add(counts, items);
        return counts;
    }

    private static void add(int[] counts, List<OrderItem> items) {
        for (OrderItem line : items) {
            counts[line.getMenuItem().isDrink() ? 1 : 0] += line.getQuantity();
        }
    }

    public int food(LocalTime slot) {
        return bySlot.getOrDefault(slot, new int[2])[0];
    }

    public int drinks(LocalTime slot) {
        return bySlot.getOrDefault(slot, new int[2])[1];
    }
}
