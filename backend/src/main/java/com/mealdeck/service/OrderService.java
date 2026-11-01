package com.mealdeck.service;

import com.mealdeck.model.MenuItem;
import com.mealdeck.model.Order;
import com.mealdeck.model.OrderCode;
import com.mealdeck.model.OrderItem;
import com.mealdeck.model.OrderStatus;
import com.mealdeck.model.Stall;
import com.mealdeck.model.Student;
import com.mealdeck.repository.MenuItemRepository;
import com.mealdeck.repository.OrderRepository;
import com.mealdeck.repository.StallRepository;
import com.mealdeck.repository.StudentRepository;
import com.mealdeck.web.OrderRequests.CreateOrderRequest;
import com.mealdeck.web.OrderRequests.OrderItemRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {

    /** How long a READY order waits to be collected before it's a no-show. */
    public static final Duration NO_SHOW_AFTER = Duration.ofMinutes(15);

    private final OrderRepository orderRepository;
    private final MenuItemRepository menuItemRepository;
    private final StallRepository stallRepository;
    private final StudentRepository studentRepository;
    private final SlotService slotService;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final AccountDeletionService accountDeletion;
    private final EmailStandingService emailStanding;
    private final org.springframework.scheduling.TaskScheduler taskScheduler;

    public OrderService(
            OrderRepository orderRepository,
            MenuItemRepository menuItemRepository,
            StallRepository stallRepository,
            StudentRepository studentRepository,
            SlotService slotService,
            ApplicationEventPublisher events,
            Clock clock,
            AccountDeletionService accountDeletion,
            EmailStandingService emailStanding, org.springframework.scheduling.TaskScheduler taskScheduler) {
        this.taskScheduler = taskScheduler;
        this.emailStanding = emailStanding;
        this.orderRepository = orderRepository;
        this.stallRepository = stallRepository;
        this.studentRepository = studentRepository;
        this.events = events;
        this.menuItemRepository = menuItemRepository;
        this.slotService = slotService;
        this.clock = clock;
        this.accountDeletion = accountDeletion;
    }

    /** A cart can hold items from several stalls; each vendor must only ever
     * see their own orders, so checkout splits the cart into one Order per
     * stall here and returns all of them together for one confirmation.
     * Each stall's order gets its own pickup slot, from pickupTimes. */
    @Transactional
    public List<Order> checkout(Long studentId, CreateOrderRequest request) {
        if (request.items() == null || request.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cart is empty");
        }
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Log in as a student to order"));
        Map<Long, LocalTime> pickupTimes = request.pickupTimes() != null ? request.pickupTimes() : Map.of();
        LocalDate today = slotService.today();
        accountDeletion.requireCanOrder(student, pickupTimes.values(), today);
        emailStanding.requireCanOrder(student);
        String emailKey = emailStanding.keyFor(student.getEmail());

        Map<Long, Order> ordersByStall = new LinkedHashMap<>();
        for (OrderItemRequest line : request.items()) {
            if (line.quantity() <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quantity must be positive");
            }
            MenuItem item = menuItemRepository.findById(line.menuItemId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "No menu item " + line.menuItemId()));
            if (!item.isAvailable()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, item.getName() + " is out of stock");
            }
            if (item.getStall().isListingOnly() || item.getStall().isHidden()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        item.getStall().getName() + " isn't taking pre-orders yet. Order at the counter for now");
            }

            Order order = ordersByStall.computeIfAbsent(item.getStall().getId(), stallId -> {
                LocalTime pickupTime = pickupTimes.get(stallId);
                slotService.requireBookable(item.getStall(), pickupTime);
                Order created = new Order(item.getStall(), student, today, pickupTime);
                created.setCreatedAt(Instant.now(clock));
                created.setCustomerEmailKey(emailKey);
                return created;
            });
            // Free choices are checked against the dish's own options, so an
            // order only ever carries picks the stall actually offers.
            String choices = MenuChoices.describe(item.getChoices(), line.choices(), item.getName());
            order.addItem(new OrderItem(order, item, line.quantity(), item.getPrice(), choices));
        }

        // Lock in ascending stall id, so two carts spanning the same stalls
        // can't each hold one lock while waiting on the other's.
        for (Long stallId : new TreeSet<>(ordersByStall.keySet())) {
            requireRoomInSlot(stallId, ordersByStall.get(stallId), today);
        }

        List<Order> orders = orderRepository.saveAll(new ArrayList<>(ordersByStall.values()));
        ordersByStall.keySet().forEach(stallId -> events.publishEvent(new QueueChangedEvent(stallId)));
        // The stall sees new orders once their grace period is over: refresh
        // its screens then (a second later, so the order is surely out of it).
        Instant visible = Instant.now().plus(Order.GRACE).plusSeconds(1);
        ordersByStall.keySet().forEach(stallId -> taskScheduler.schedule(() -> events.publishEvent(new QueueChangedEvent(stallId)), visible));
        return orders;
    }

    /** The stall row stays locked until checkout commits, so the count and
     * the insert can't interleave with another checkout for the same stall:
     * of two students racing for the last spot, the second one sees it
     * taken. */
    private void requireRoomInSlot(Long stallId, Order order, LocalDate date) {
        Stall stall = stallRepository.findByIdForUpdate(stallId).orElseThrow();
        if (stall.isOrdersPaused()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    stall.getName() + " has paused pre-orders. Try again in a bit");
        }
        // Limits are per item, food and drinks apart (SlotLoad).
        LocalTime pickupTime = order.getPickupTime();
        SlotLoad load = SlotLoad.of(orderRepository.findByStallIdAndPickupDateWithItems(stallId, date));
        int[] wanted = SlotLoad.count(order.getItems());
        int foodLeft = Math.max(0, stall.getFoodPerSlot() - load.food(pickupTime));
        int drinksLeft = Math.max(0, stall.getDrinksPerSlot() - load.drinks(pickupTime));
        if (wanted[0] > foodLeft || wanted[1] > drinksLeft) {
            String room = wanted[0] > foodLeft
                    ? (foodLeft == 0 ? "no more food" : "room for " + foodLeft + " more food item" + (foodLeft == 1 ? "" : "s"))
                    : (drinksLeft == 0 ? "no more drinks" : "room for " + drinksLeft + " more drink" + (drinksLeft == 1 ? "" : "s"));
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The " + pickupTime + " slot at " + stall.getName() + " has " + room + ". Pick a later time or fewer items");
        }
    }

    /** The vendor's working list: today's orders, in pickup-slot order.
     * Orders still in their grace period aren't sent yet. */
    public List<Order> todaysOrdersForStall(Long stallId) {
        return ordersForStallOn(stallId, slotService.today());
    }

    /** Order history: one day's orders for a stall. Future dates have none
     * (orders are only ever for today), so they're refused rather than
     * quietly returning an empty list. */
    public List<Order> ordersForStallOn(Long stallId, LocalDate date) {
        if (date.isAfter(slotService.today())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No orders exist for future dates");
        }
        Instant now = Instant.now(clock);
        return orderRepository.findByStallIdAndPickupDateWithItems(stallId, date).stream()
                .filter(order -> !order.inGrace(now))
                .toList();
    }

    /** The kitchen moves an order to a later slot (too many orders). Over
     * the slot's limit is allowed: it's the stall's own call. */
    @Transactional
    public Order reschedule(Long stallId, String code, LocalTime pickupTime) {
        Order order = getOrderByCode(code);
        if (!order.getStall().getId().equals(stallId) || order.inGrace(Instant.now(clock))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such order");
        }
        if (order.getStatus() != OrderStatus.PLACED && order.getStatus() != OrderStatus.ACCEPTED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only orders not yet ready can be moved");
        }
        slotService.requireBookable(order.getStall(), pickupTime);
        if (!pickupTime.isAfter(order.getPickupTime())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick a later slot than " + order.getPickupTime());
        }
        order.moveTo(pickupTime);
        events.publishEvent(new QueueChangedEvent(stallId));
        return order;
    }

    /** A student cancels their own order: during the grace period after
     * placing it, or when the stall moved it to a time they didn't choose.
     * Not once it's ready. */
    @Transactional
    public Order cancelByStudent(Long studentId, String code) {
        Order order = getOrderByCode(code);
        if (order.getStudent() == null || !order.getStudent().getId().equals(studentId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such order");
        }
        boolean live = order.getStatus() == OrderStatus.PLACED || order.getStatus() == OrderStatus.ACCEPTED;
        if (!live || !(order.inGrace(Instant.now(clock)) || order.getMovedFrom() != null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This order can't be cancelled now. Talk to the stall at pickup");
        }
        order.setStatus(OrderStatus.CANCELLED);
        events.publishEvent(new QueueChangedEvent(order.getStall().getId()));
        return order;
    }

    public List<Order> allOrders() {
        return orderRepository.findAllWithItems();
    }

    public Order getOrder(Long id) {
        return orderRepository.findByIdWithItems(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No order " + id));
    }

    public List<Order> ordersForStudent(Long studentId) {
        return orderRepository.findByStudentIdWithItems(studentId);
    }

    @Transactional
    public int fillMissingCodes() {
        List<Order> missing = orderRepository.findByPublicCodeIsNull();
        missing.forEach(order -> order.setPublicCode(OrderCode.next()));
        return missing.size();
    }

    /** Links and API calls name an order by its public code, not its id. */
    public Order getOrderByCode(String code) {
        return (OrderCode.looksValid(code) ? orderRepository.findByPublicCodeWithItems(code) : Optional.<Order>empty())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such order"));
    }

    @Transactional
    public Order advanceStatus(Long stallId, Long orderId, OrderStatus next) {
        Order order = getOrder(orderId);
        if (!order.getStall().getId().equals(stallId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "That order belongs to another stall");
        }
        if (order.inGrace(Instant.now(clock))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That order isn't sent to the stall yet");
        }
        if (!order.getStatus().canTransitionTo(next)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Can't move an order from " + order.getStatus() + " to " + next);
        }
        order.setStatus(next);
        if (next == OrderStatus.READY) {
            order.setReadyAt(Instant.now(clock));
        }
        events.publishEvent(new QueueChangedEvent(stallId));
        return order;
    }

    /** Every READY order older than NO_SHOW_AFTER becomes NO_SHOW. Returns
     * how many were changed. Run by NoShowScheduler. */
    @Transactional
    public int expireUncollected() {
        int expired = orderRepository.markUncollectedAsNoShow(Instant.now(clock).minus(NO_SHOW_AFTER));
        if (expired > 0) {
            // The bulk UPDATE doesn't say which stalls it touched; there are
            // only a handful, so refresh every stall with orders today.
            orderRepository.findStallIdsWithOrdersOn(slotService.today())
                    .forEach(stallId -> events.publishEvent(new QueueChangedEvent(stallId)));
        }
        return expired;
    }
}
