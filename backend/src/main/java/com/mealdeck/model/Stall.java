package com.mealdeck.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.SQLRestriction;

@Entity
public class Stall {

    public static final int DEFAULT_SLOT_CAPACITY = 15;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    @OneToMany(mappedBy = "stall")
    @SQLRestriction("(archived is null or archived = false)")
    private List<MenuItem> menuItems = new ArrayList<>();

    private LocalTime openTime;

    private LocalTime closeTime;

    @Column(nullable = false)
    private boolean closedToday = false;

    /** Most orders the stall takes for one pickup slot. Nullable, not an
     * int column: ddl-auto=update would backfill existing rows with 0 and
     * make every slot full; null reads as DEFAULT_SLOT_CAPACITY instead. */
    private Integer slotCapacity;

    /** Vendor's "pause orders" switch: the stall stays open and keeps
     * working through orders it has, but takes no new ones. Nullable for
     * the same ddl-auto=update reason as slotCapacity; null means not
     * paused. Cleared at midnight; closedToday is not, it stays until
     * turned off by hand. */
    private Boolean ordersPaused;

    /** Admin-only: the menu is shown but the stall takes no pre-orders.
     * Only stalls whose owner has agreed take orders, so a stall is menu
     * only until an admin sets this to false: null (every existing row
     * after ddl-auto=update, and every new stall) means menu only. Unlike
     * ordersPaused it never resets by itself. */
    private Boolean listingOnly;

    /** Admin-only: a stall that takes orders on its own app or site
     * (Domino's, Subway, Greenox). MealDeck shows its menu for reference and
     * sends students to this link to order. Null means no link. */
    @Column(length = 500)
    private String externalOrderUrl;

    /** Where the link goes, as students should read it: "the Domino's app".
     * Null shows "its own app". */
    @Column(length = 60)
    private String externalOrderName;

    protected Stall() {
    }

    public Stall(String name) {
        this.name = name;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public List<MenuItem> getMenuItems() {
        return menuItems;
    }

    public LocalTime getOpenTime() {
        return openTime;
    }

    public void setOpenTime(LocalTime openTime) {
        this.openTime = openTime;
    }

    public LocalTime getCloseTime() {
        return closeTime;
    }

    public void setCloseTime(LocalTime closeTime) {
        this.closeTime = closeTime;
    }

    public boolean isClosedToday() {
        return closedToday;
    }

    public void setClosedToday(boolean closedToday) {
        this.closedToday = closedToday;
    }

    public int getSlotCapacity() {
        return slotCapacity != null ? slotCapacity : DEFAULT_SLOT_CAPACITY;
    }

    public void setSlotCapacity(Integer slotCapacity) {
        this.slotCapacity = slotCapacity;
    }

    public boolean isListingOnly() {
        return !Boolean.FALSE.equals(listingOnly);
    }

    public void setListingOnly(boolean listingOnly) {
        this.listingOnly = listingOnly;
    }

    public String getExternalOrderUrl() {
        return externalOrderUrl;
    }

    public String getExternalOrderName() {
        return externalOrderName;
    }

    /** Null url removes the link and its name. */
    public void setExternalOrder(String url, String name) {
        this.externalOrderUrl = url;
        this.externalOrderName = url == null ? null : name;
    }

    public boolean isOrdersPaused() {
        return Boolean.TRUE.equals(ordersPaused);
    }

    public void setOrdersPaused(boolean ordersPaused) {
        this.ordersPaused = ordersPaused;
    }

    /** No hours set means "always open" (today's early stalls don't set any).
     * A close time earlier than the open time means the stall closes after
     * midnight: open 18:00, close 02:00 is open from 18:00 to 02:00. */
    public boolean isOpenAt(LocalTime now) {
        if (closedToday) {
            return false;
        }
        if (openTime == null || closeTime == null) {
            return true;
        }
        if (closeTime.isBefore(openTime)) {
            return !now.isBefore(openTime) || !now.isAfter(closeTime);
        }
        return !now.isBefore(openTime) && !now.isAfter(closeTime);
    }
}
