package com.mealdeck.web;

import java.time.LocalTime;

/** One pickup slot and how full it is, for the checkout picker and the
 * live queue. Limits are per item, food and drinks apart; `full` means
 * neither has room left (or the stall paused orders). */
public record SlotDto(LocalTime time, int foodBooked, int foodCapacity, int drinksBooked, int drinksCapacity, boolean full) {
}
