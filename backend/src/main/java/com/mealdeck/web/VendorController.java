package com.mealdeck.web;

import com.mealdeck.model.MenuItem;
import com.mealdeck.model.Order;
import com.mealdeck.model.OrderStatus;
import com.mealdeck.model.Stall;
import com.mealdeck.model.Vendor;
import com.mealdeck.repository.VendorRepository;
import com.mealdeck.service.MenuService;
import com.mealdeck.service.OrderService;
import com.mealdeck.service.ImageStorageService;
import com.mealdeck.web.MenuItemRequests.CreateMenuItemRequest;
import com.mealdeck.web.MenuItemRequests.UpdateMenuItemRequest;
import com.mealdeck.web.MenuItemRequests.UpdateStallRequest;
import com.mealdeck.web.OrderRequests.UpdateOrderStatusRequest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Everything here is scoped to the caller's own stall, resolved fresh from
 * the authenticated email on every request -- a vendor can never act on
 * another stall by guessing an id, because the id used for every lookup
 * comes from here, not from the request. */
@RestController
@RequestMapping("/api/vendor")
public class VendorController {

    private final VendorRepository vendorRepository;
    private final MenuService menuService;
    private final OrderService orderService;
    private final ImageStorageService imageStorageService;
    private final com.mealdeck.service.EmailStandingService emailStanding;
    private final com.mealdeck.service.StallBlockService stallBlocks;

    public VendorController(VendorRepository vendorRepository, MenuService menuService, OrderService orderService, ImageStorageService imageStorageService, com.mealdeck.service.EmailStandingService emailStanding,
            com.mealdeck.service.StallBlockService stallBlocks) {
        this.emailStanding = emailStanding;
        this.stallBlocks = stallBlocks;
        this.vendorRepository = vendorRepository;
        this.menuService = menuService;
        this.orderService = orderService;
        this.imageStorageService = imageStorageService;
    }

    @GetMapping("/stall")
    public StallDto stall(Authentication authentication) {
        return StallDto.from(menuService.getStallWithItems(ownStall(authentication).getId()));
    }

    @PatchMapping("/stall")
    public StallDto updateStall(Authentication authentication, @RequestBody UpdateStallRequest request) {
        Stall stall = ownStall(authentication);
        if (request.listingOnly() != null) {
            // Which stalls take pre-orders is decided by MealDeck, not the stall.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an admin can change whether a stall takes pre-orders");
        }
        if (request.externalOrderUrl() != null || request.externalOrderName() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only an admin can change a stall's own order link");
        }
        return StallDto.from(menuService.updateStall(stall.getId(), request));
    }

    @PostMapping("/menu-items")
    public MenuItemDto addItem(Authentication authentication, @RequestBody CreateMenuItemRequest request) {
        MenuItem item = menuService.addItem(ownStall(authentication).getId(), request);
        return MenuItemDto.from(item);
    }

    @PatchMapping("/menu-items/{id}")
    public MenuItemDto updateItem(Authentication authentication, @PathVariable Long id, @RequestBody UpdateMenuItemRequest request) {
        MenuItem item = menuService.updateItem(ownStall(authentication).getId(), id, request);
        return MenuItemDto.from(item);
    }

    @PostMapping(value = "/menu-items/{id}/image", consumes = "multipart/form-data")
    public MenuItemDto uploadItemImage(Authentication authentication, @PathVariable Long id, @RequestParam("image") MultipartFile image) {
        Stall stall = ownStall(authentication);
        MenuItem existing = menuService.getItemOnStall(stall.getId(), id);
        String oldImage = existing.getImage();
        MenuItem updated = menuService.updateItemImage(stall.getId(), id, imageStorageService.store(image));
        imageStorageService.delete(oldImage);
        return MenuItemDto.from(updated);
    }

    @DeleteMapping("/menu-items/{id}")
    public void deleteItem(Authentication authentication, @PathVariable Long id) {
        menuService.deleteItem(ownStall(authentication).getId(), id);
    }

    /** Today's orders, or any past day's with ?date=2026-10-15 (order history). */
    @GetMapping("/orders")
    public List<OrderDto> orders(Authentication authentication,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        Long stallId = ownStall(authentication).getId();
        List<Order> orders = date == null ? orderService.todaysOrdersForStall(stallId) : orderService.ordersForStallOn(stallId, date);
        return withNoShowCounts(orders);
    }

    /** The stall sees how many pre-orders each customer recently left
     * uncollected, and whether it has blocked them from pre-ordering. */
    private List<OrderDto> withNoShowCounts(List<Order> orders) {
        List<String> keys = orders.stream().map(Order::getCustomerEmailKey).toList();
        var counts = emailStanding.recentNoShows(keys);
        var blocked = orders.isEmpty() ? java.util.Set.<String>of() : stallBlocks.blockedKeys(orders.getFirst().getStall().getId(), keys);
        return orders.stream().map(order -> OrderDto.from(order)
                .withRecentNoShows(counts.getOrDefault(order.getCustomerEmailKey(), 0))
                .withBlockedHere(blocked.contains(order.getCustomerEmailKey()))).toList();
    }

    /** Stop pre-orders from this order's customer at this stall for 30 days.
     * The counter still works for them, and the stall can lift it any time. */
    @PostMapping("/orders/{code}/block")
    public OrderDto blockCustomer(Authentication authentication, @PathVariable String code) {
        Order order = ownOrder(authentication, code);
        stallBlocks.block(order);
        return withNoShowCounts(List.of(order)).getFirst();
    }

    @DeleteMapping("/orders/{code}/block")
    public OrderDto unblockCustomer(Authentication authentication, @PathVariable String code) {
        Order order = ownOrder(authentication, code);
        stallBlocks.unblock(order);
        return withNoShowCounts(List.of(order)).getFirst();
    }

    private Order ownOrder(Authentication authentication, String code) {
        Order order = orderService.getOrderByCode(code);
        if (!order.getStall().getId().equals(ownStall(authentication).getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That order belongs to another stall");
        }
        return order;
    }

    @PatchMapping("/orders/{code}/status")
    public OrderDto updateOrderStatus(Authentication authentication, @PathVariable String code, @RequestBody UpdateOrderStatusRequest request) {
        OrderStatus next = parseStatus(request.status());
        Order order = orderService.advanceStatus(ownStall(authentication).getId(), orderService.getOrderByCode(code).getId(), next);
        return withNoShowCounts(List.of(order)).getFirst();
    }

    private Stall ownStall(Authentication authentication) {
        Vendor vendor = vendorRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return vendor.getStall();
    }

    private OrderStatus parseStatus(String value) {
        try {
            return OrderStatus.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown status " + value);
        }
    }
}
