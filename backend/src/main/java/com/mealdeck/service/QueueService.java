package com.mealdeck.service;

import com.mealdeck.model.Order;
import com.mealdeck.model.OrderStatus;
import com.mealdeck.model.Stall;
import com.mealdeck.repository.OrderRepository;
import com.mealdeck.repository.StallRepository;
import com.mealdeck.web.QueueSnapshot;
import com.mealdeck.web.QueueSnapshot.QueueOrder;
import com.mealdeck.web.SlotDto;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class QueueService {

    private final StallRepository stallRepository;
    private final OrderRepository orderRepository;
    private final SlotService slotService;
    private final java.time.Clock clock;

    public QueueService(StallRepository stallRepository, OrderRepository orderRepository, SlotService slotService, java.time.Clock clock) {
        this.stallRepository = stallRepository;
        this.orderRepository = orderRepository;
        this.slotService = slotService;
        this.clock = clock;
    }

    /** Today's remaining pickup slots with how many food items and drinks
     * each holds. Orders still in their grace period count: they hold
     * their place from the moment they're placed. */
    @Transactional(readOnly = true)
    public List<SlotDto> slots(Long stallId) {
        Stall stall = stallRepository.findById(stallId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No stall " + stallId));
        SlotLoad load = SlotLoad.of(orderRepository.findByStallIdAndPickupDateWithItems(stallId, slotService.today()));
        int food = stall.getFoodPerSlot();
        int drinks = stall.getDrinksPerSlot();
        // A paused stall's slots all read as full: nothing can be booked.
        boolean paused = stall.isOrdersPaused();
        return slotService.upcomingSlots(stall).stream()
                .map(time -> new SlotDto(time, load.food(time), food, load.drinks(time), drinks,
                        paused || (load.food(time) >= food && load.drinks(time) >= drinks)))
                .toList();
    }

    @Transactional(readOnly = true)
    public QueueSnapshot snapshot(Long stallId) {
        List<SlotDto> slots = slots(stallId);
        // Already sorted by pickup slot, then time placed: queue order.
        List<Order> today = orderRepository.findByStallIdAndPickupDateWithItems(stallId, slotService.today());
        List<QueueOrder> orders = new ArrayList<>();
        int ahead = 0;
        for (Order order : today) {
            if (order.getStatus().isFinal() || order.inGrace(clock.instant())) {
                continue;
            }
            orders.add(new QueueOrder(
                    order.getId(),
                    order.getStatus().name(),
                    order.getPickupTime(),
                    order.getStatus() == OrderStatus.READY && order.getReadyAt() != null
                            ? order.getReadyAt().plus(OrderService.NO_SHOW_AFTER)
                            : null,
                    ahead));
            ahead++;
        }
        boolean paused = stallRepository.findById(stallId).map(Stall::isOrdersPaused).orElse(false);
        return new QueueSnapshot(stallId, paused, slots, orders, batches(today));
    }

    /** Dishes still to be made (orders placed or being prepared), summed
     * per slot, dish and picks. */
    private List<QueueSnapshot.Batch> batches(List<Order> today) {
        Map<String, QueueSnapshot.Batch> byKey = new java.util.LinkedHashMap<>();
        for (Order order : today) {
            if (order.getStatus() != OrderStatus.PLACED && order.getStatus() != OrderStatus.ACCEPTED) continue;
            if (order.inGrace(clock.instant())) continue;
            for (com.mealdeck.model.OrderItem line : order.getItems()) {
                String key = order.getPickupTime() + "|" + line.getMenuItem().getId() + "|" + line.getChoices();
                QueueSnapshot.Batch seen = byKey.get(key);
                int quantity = (seen == null ? 0 : seen.quantity()) + line.getQuantity();
                byKey.put(key, new QueueSnapshot.Batch(order.getPickupTime(), line.getMenuItem().getId(), line.getChoices(), quantity));
            }
        }
        return List.copyOf(byKey.values());
    }
}
