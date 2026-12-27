package com.mealdeck.service;

import com.mealdeck.model.MenuItem;
import com.mealdeck.model.Report;
import com.mealdeck.model.SoldOutEvent;
import com.mealdeck.model.Stall;
import com.mealdeck.model.Student;
import com.mealdeck.repository.MenuItemRepository;
import com.mealdeck.repository.ReportRepository;
import com.mealdeck.repository.StallRepository;
import com.mealdeck.repository.StudentRepository;
import com.mealdeck.web.MenuItemRequests.CreateMenuItemRequest;
import com.mealdeck.web.MenuItemRequests.UpdateMenuItemRequest;
import com.mealdeck.web.MenuItemRequests.UpdateStallRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MenuService {

    /** Same threshold mealdeck_improved uses: 3 independent reports hides an item. */
    private static final int REPORT_THRESHOLD = 3;

    /** A student can vote on the same item again after this long, so a
     * genuinely still-out-of-stock item can keep collecting fresh votes
     * even if the vendor never touches it. */
    private static final int REPORT_COOLDOWN_HOURS = 4;

    private final StallRepository stallRepository;
    private final MenuItemRepository menuItemRepository;
    private final ReportRepository reportRepository;
    private final StudentRepository studentRepository;
    private final ApplicationEventPublisher events;

    private final ActivityLogService activityLog;
    private final com.mealdeck.repository.DishVoteRepository dishVoteRepository;
    private final com.mealdeck.repository.DealSwipeRepository dealSwipeRepository;
    private final com.mealdeck.repository.SoldOutEventRepository soldOutEventRepository;
    private final com.mealdeck.repository.OrderRepository orderRepository;

    public MenuService(
            StallRepository stallRepository,
            MenuItemRepository menuItemRepository,
            ReportRepository reportRepository,
            StudentRepository studentRepository,
            ApplicationEventPublisher events,
            ActivityLogService activityLog,
            com.mealdeck.repository.DishVoteRepository dishVoteRepository,
            com.mealdeck.repository.DealSwipeRepository dealSwipeRepository,
            com.mealdeck.repository.SoldOutEventRepository soldOutEventRepository,
            com.mealdeck.repository.OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
        this.soldOutEventRepository = soldOutEventRepository;
        this.dishVoteRepository = dishVoteRepository;
        this.dealSwipeRepository = dealSwipeRepository;
        this.activityLog = activityLog;
        this.stallRepository = stallRepository;
        this.menuItemRepository = menuItemRepository;
        this.reportRepository = reportRepository;
        this.studentRepository = studentRepository;
        this.events = events;
    }

    public List<Stall> listStalls() {
        return stallRepository.findAllWithMenuItems();
    }

    /** One vote per student per item per cooldown window. Three different
     * students hide the item: a repeat vote after the cooldown still adds to
     * reportCount (the vendor's and analytics' total), but never counts
     * twice towards hiding it. Votes reset on restock and at midnight. */
    @Transactional
    public void reportOutOfStock(Long menuItemId, Long studentId) {
        // Row lock until commit, so two students' votes are counted one
        // after the other and the third can't miss the second's.
        MenuItem item = menuItemRepository.findByIdForUpdate(menuItemId).filter(dish -> !dish.isArchived())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No menu item " + menuItemId));
        Instant cutoff = Instant.now().minus(REPORT_COOLDOWN_HOURS, ChronoUnit.HOURS);
        if (reportRepository.existsByMenuItemIdAndStudentIdAndCreatedAtAfter(menuItemId, studentId, cutoff)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You already reported this item recently");
        }
        Student student = studentRepository.getReferenceById(studentId);

        reportRepository.save(new Report(item, student));
        menuItemRepository.incrementReportCount(menuItemId);
        activityLog.outOfStockReported(studentId, menuItemId, item.getName());

        MenuItem updated = menuItemRepository.findById(menuItemId).orElseThrow();
        if (reportRepository.countDistinctStudentsByMenuItemId(menuItemId) >= REPORT_THRESHOLD) {
            if (updated.isAvailable()) {
                // Remembered (anonymously) so "Often sold out by..." can learn from it.
                soldOutEventRepository.save(new SoldOutEvent(updated, Instant.now(), false));
            }
            updated.setAvailable(false);
            menuItemRepository.save(updated);
        }
    }

    /** Every item comes back in stock overnight, votes cleared, so a stale
     * "out of stock" from yesterday doesn't linger into a fresh day. */
    @Transactional
    public void resetDailyAvailability() {
        menuItemRepository.resetAllAvailability();
        reportRepository.deleteAll();
        // A pause is for a rush, so it ends with the day. "Closed today"
        // stays until it's turned off by hand.
        stallRepository.unpauseAll();
    }

    public Stall getStall(Long stallId) {
        return stallRepository.findById(stallId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No stall " + stallId));
    }

    /** Same fetch-join as findAllWithMenuItems, for callers that need one
     * stall's full item list serialized after the transaction ends. */
    @Transactional(readOnly = true)
    public Stall getStallWithItems(Long stallId) {
        return stallRepository.findByIdWithMenuItems(stallId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No stall " + stallId));
    }

    static final int MAX_SLOT_CAPACITY = 200;

    @Transactional
    public Stall updateStall(Long stallId, UpdateStallRequest request) {
        Stall stall = getStall(stallId);
        if (request.slotCapacity() != null) {
            if (request.slotCapacity() < 1 || request.slotCapacity() > MAX_SLOT_CAPACITY) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Orders per slot must be between 1 and " + MAX_SLOT_CAPACITY);
            }
            stall.setSlotCapacity(request.slotCapacity());
        }
        if (request.openTime() != null) {
            stall.setOpenTime(request.openTime());
        }
        if (request.closeTime() != null) {
            stall.setCloseTime(request.closeTime());
        }
        if (request.closedToday() != null) {
            stall.setClosedToday(request.closedToday());
        }
        if (request.ordersPaused() != null) {
            stall.setOrdersPaused(request.ordersPaused());
        }
        if (request.listingOnly() != null) {
            stall.setListingOnly(request.listingOnly());
        }
        if (request.externalOrderUrl() != null || request.externalOrderName() != null) {
            String url = request.externalOrderUrl() != null ? request.externalOrderUrl().strip() : stall.getExternalOrderUrl();
            String name = request.externalOrderName() != null ? request.externalOrderName().strip() : stall.getExternalOrderName();
            if (url == null || url.isEmpty()) {
                stall.setExternalOrder(null, null);
            } else {
                stall.setExternalOrder(checkedOrderUrl(url), checkedOrderName(name));
            }
        }
        if (stall.getExternalOrderUrl() != null && !stall.isListingOnly()) {
            // One way to order per stall: its own app, or MealDeck, not both.
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A stall with its own order link stays menu only on MealDeck. Remove the link to open pre-orders here.");
        }
        stallRepository.save(stall);
        // Capacity and closed-today both change which slots are bookable.
        events.publishEvent(new QueueChangedEvent(stallId));
        return getStallWithItems(stallId);
    }

    static final int MAX_ORDER_URL_LENGTH = 500;
    static final int MAX_ORDER_NAME_LENGTH = 60;

    /** Only a plain https link with a host: students tap it, so no
     * javascript:, http: or relative links. */
    private static String checkedOrderUrl(String url) {
        java.net.URI uri;
        try {
            uri = new java.net.URI(url);
        } catch (java.net.URISyntaxException e) {
            uri = null;
        }
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || url.length() > MAX_ORDER_URL_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The order link must be a full https:// address, up to " + MAX_ORDER_URL_LENGTH + " characters");
        }
        return url;
    }

    private static String checkedOrderName(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        if (name.length() > MAX_ORDER_NAME_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Keep the link's name under " + MAX_ORDER_NAME_LENGTH + " characters, like \"the Domino's app\"");
        }
        return name;
    }

    @Transactional
    public MenuItem addItem(Long stallId, CreateMenuItemRequest request) {
        Stall stall = getStall(stallId);
        MenuItem item = new MenuItem(stall, cleanName(request.name()), requirePrice(request.price()), request.veg());
        item.setCategory(cleanCategory(request.category()));
        item.setChoices(MenuChoices.store(request.choices()));
        return menuItemRepository.save(item);
    }

    static final int MAX_NAME_LENGTH = 100;
    static final BigDecimal MAX_PRICE = new BigDecimal("100000");

    private static String cleanName(String name) {
        String trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give the dish a name of at most " + MAX_NAME_LENGTH + " characters");
        }
        return trimmed;
    }

    private static BigDecimal requirePrice(BigDecimal price) {
        if (price == null || price.signum() < 0 || price.compareTo(MAX_PRICE) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Price must be between 0 and " + MAX_PRICE);
        }
        return price;
    }

    static final int MAX_CATEGORY_LENGTH = 40;

    /** Trims a category; blank becomes null (no category). */
    static String cleanCategory(String category) {
        if (category == null || category.isBlank()) {
            return null;
        }
        String trimmed = category.strip().replaceAll("\\s+", " ");
        if (trimmed.length() > MAX_CATEGORY_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Category names can be at most " + MAX_CATEGORY_LENGTH + " characters");
        }
        return trimmed;
    }

    @Transactional
    public MenuItem updateItem(Long stallId, Long itemId, UpdateMenuItemRequest request) {
        MenuItem item = requireItemOnStall(stallId, itemId);
        if (request.name() != null) {
            item.setName(cleanName(request.name()));
        }
        if (request.price() != null) {
            item.setPrice(requirePrice(request.price()));
        }
        if (request.veg() != null) {
            item.setVeg(request.veg());
        }
        if (request.category() != null) {
            item.setCategory(cleanCategory(request.category()));
        }
        if (request.choices() != null) {
            item.setChoices(MenuChoices.store(request.choices()));
        }
        if (request.available() != null) {
            if (!request.available() && item.isAvailable()) {
                soldOutEventRepository.save(new SoldOutEvent(item, Instant.now(), true));
            }
            item.setAvailable(request.available());
            if (request.available()) {
                item.setReportCount(0);
                // Restocking clears votes so students can report it again
                // if it runs out a second time (three-strike system resets).
                reportRepository.deleteByMenuItemId(item.getId());
            }
        }
        return menuItemRepository.save(item);
    }

    @Transactional
    public MenuItem updateItemImage(Long stallId, Long itemId, String imageUrl) {
        MenuItem item = requireItemOnStall(stallId, itemId);
        item.setImage(imageUrl);
        return menuItemRepository.save(item);
    }

    public MenuItem getItemOnStall(Long stallId, Long itemId) {
        return requireItemOnStall(stallId, itemId);
    }

    @Transactional
    public void deleteItem(Long stallId, Long itemId) {
        removeDish(requireItemOnStall(stallId, itemId));
    }

    /** Takes a dish off the menu for good, with its reports, votes, Deal
     * swipes and sold-out times. A dish on past orders is archived rather
     * than deleted, so those orders keep its name. */
    @Transactional
    public void removeDish(MenuItem item) {
        reportRepository.deleteByMenuItemId(item.getId());
        dishVoteRepository.deleteByMenuItemId(item.getId());
        dealSwipeRepository.deleteByMenuItemId(item.getId());
        soldOutEventRepository.deleteByMenuItemId(item.getId());
        if (orderRepository.anyWithMenuItem(item.getId())) {
            item.archive();
            menuItemRepository.save(item);
        } else {
            menuItemRepository.delete(item);
        }
    }

    /** Every vendor/admin mutation to one item goes through here first, so
     * "can this caller touch this item" is checked in exactly one place. */
    private MenuItem requireItemOnStall(Long stallId, Long itemId) {
        MenuItem item = menuItemRepository.findById(itemId).filter(dish -> !dish.isArchived())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No menu item " + itemId));
        if (!item.getStall().getId().equals(stallId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That item belongs to another stall");
        }
        return item;
    }
}
