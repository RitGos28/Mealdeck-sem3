package com.mealdeck.web;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

/** One stall's live queue, pushed to /topic/stalls/{id}/queue on every
 * change and served by GET /api/stalls/{id}/queue for the first render.
 * The topic is public, so orders carry no customer name or contact: just
 * enough for a student holding an order number to find their own place. */
public record QueueSnapshot(Long stallId, boolean ordersPaused, List<SlotDto> slots, List<QueueOrder> orders, List<Batch> batches) {

    /** A dish (with its picks) being made for a slot, summed over orders the
     * stall hasn't finished: lets a student pick that slot so the stall can
     * cook it in one go. Dish and quantity only, never who ordered. */
    public record Batch(LocalTime pickupTime, Long menuItemId, String choices, int quantity) {
    }

    /** ahead: unfinished orders at this stall that come before this one
     * (earlier pickup slot, or same slot and placed earlier). */
    public record QueueOrder(Long id, String status, LocalTime pickupTime, Instant noShowAt, int ahead) {
    }
}
