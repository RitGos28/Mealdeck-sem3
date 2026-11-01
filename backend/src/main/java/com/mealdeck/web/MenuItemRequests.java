package com.mealdeck.web;

import java.math.BigDecimal;

/** Requests for vendor/admin menu-item management. Grouped in one file,
 * same reasoning as AuthDtos. */
public class MenuItemRequests {

    /** `category` is optional: null or blank means no category. `choices`
     * (free choices like Bread or Dry/Gravy) is optional too. */
    public record CreateMenuItemRequest(String name, BigDecimal price, boolean veg, String category, java.util.List<ChoiceGroup> choices, Boolean drink) {
        public CreateMenuItemRequest(String name, BigDecimal price, boolean veg, String category) {
            this(name, price, veg, category, null, null);
        }

        public CreateMenuItemRequest(String name, BigDecimal price, boolean veg, String category, java.util.List<ChoiceGroup> choices) {
            this(name, price, veg, category, choices, null);
        }
    }

    /** Any field left null on an update is left unchanged; a blank
     * `category` clears it, and an empty `choices` list removes them. */
    public record UpdateMenuItemRequest(String name, BigDecimal price, Boolean veg, Boolean available, String category, java.util.List<ChoiceGroup> choices, Boolean drink) {
        public UpdateMenuItemRequest(String name, BigDecimal price, Boolean veg, Boolean available, String category) {
            this(name, price, veg, available, category, null, null);
        }

        public UpdateMenuItemRequest(String name, BigDecimal price, Boolean veg, Boolean available, String category, java.util.List<ChoiceGroup> choices) {
            this(name, price, veg, available, category, choices, null);
        }
    }

    /** listingOnly is admin-only; the vendor endpoint refuses it. */
    /** foodPerSlot / drinksPerSlot: items (not orders) one pickup slot
     * takes. slotCapacity is the old orders-per-slot limit, no longer used. */
    /** listingOnly and hidden are admin-only (the vendor endpoint refuses
     * them). Opening a stall (listingOnly false) also clears the vendor's
     * own pause: the admin's call wins. */
    public record UpdateStallRequest(java.time.LocalTime openTime, java.time.LocalTime closeTime, Boolean closedToday, Integer slotCapacity, Boolean ordersPaused, Boolean listingOnly, Integer foodPerSlot, Integer drinksPerSlot, Boolean hidden) {
        public UpdateStallRequest(java.time.LocalTime openTime, java.time.LocalTime closeTime, Boolean closedToday, Integer slotCapacity, Boolean ordersPaused) {
            this(openTime, closeTime, closedToday, slotCapacity, ordersPaused, null, null, null, null);
        }

        public UpdateStallRequest(java.time.LocalTime openTime, java.time.LocalTime closeTime, Boolean closedToday, Integer slotCapacity, Boolean ordersPaused, Boolean listingOnly) {
            this(openTime, closeTime, closedToday, slotCapacity, ordersPaused, listingOnly, null, null, null);
        }

        public UpdateStallRequest(java.time.LocalTime openTime, java.time.LocalTime closeTime, Boolean closedToday, Integer slotCapacity, Boolean ordersPaused, Boolean listingOnly, Integer foodPerSlot, Integer drinksPerSlot) {
            this(openTime, closeTime, closedToday, slotCapacity, ordersPaused, listingOnly, foodPerSlot, drinksPerSlot, null);
        }
    }

    /** Vendor moves an order to a later pickup slot. */
    public record RescheduleRequest(java.time.LocalTime pickupTime) {
    }

    public record CreateStallRequest(String stallName, String vendorEmail, String vendorPassword, String vendorRealEmail) {
    }

    private MenuItemRequests() {
    }
}
