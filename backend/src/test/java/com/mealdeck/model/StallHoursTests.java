package com.mealdeck.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.mealdeck.service.SlotService;
import java.time.Clock;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Opening hours, including stalls that close after midnight. */
class StallHoursTests {

    private static final ZoneId CAMPUS = ZoneId.of("Asia/Kolkata");

    private static Stall stall(String open, String close) {
        Stall stall = new Stall("Night Stall");
        stall.setOpenTime(LocalTime.parse(open));
        stall.setCloseTime(LocalTime.parse(close));
        return stall;
    }

    private static SlotService slotsAt(String time) {
        ZonedDateTime at = ZonedDateTime.of(2026, 9, 29, 0, 0, 0, 0, CAMPUS).with(LocalTime.parse(time));
        return new SlotService(Clock.fixed(at.toInstant(), CAMPUS));
    }

    @Test
    void daytimeHoursAreOpenOnlyBetweenThem() {
        Stall stall = stall("09:00", "22:00");
        assertThat(stall.isOpenAt(LocalTime.parse("08:59"))).isFalse();
        assertThat(stall.isOpenAt(LocalTime.parse("09:00"))).isTrue();
        assertThat(stall.isOpenAt(LocalTime.parse("22:00"))).isTrue();
        assertThat(stall.isOpenAt(LocalTime.parse("22:01"))).isFalse();
    }

    @Test
    void aStallClosingAfterMidnightIsOpenAcrossIt() {
        Stall stall = stall("18:00", "02:00");
        assertThat(stall.isOpenAt(LocalTime.parse("17:59"))).isFalse();
        assertThat(stall.isOpenAt(LocalTime.parse("18:00"))).isTrue();
        assertThat(stall.isOpenAt(LocalTime.parse("23:59"))).isTrue();
        assertThat(stall.isOpenAt(LocalTime.parse("00:00"))).isTrue();
        assertThat(stall.isOpenAt(LocalTime.parse("02:00"))).isTrue();
        assertThat(stall.isOpenAt(LocalTime.parse("02:01"))).isFalse();
        assertThat(stall.isOpenAt(LocalTime.parse("12:00"))).isFalse();
    }

    @Test
    void closingAtMidnightMeansOpenUntilTheEndOfTheDay() {
        Stall stall = stall("07:00", "00:00");
        assertThat(stall.isOpenAt(LocalTime.parse("06:59"))).isFalse();
        assertThat(stall.isOpenAt(LocalTime.parse("12:00"))).isTrue();
        assertThat(stall.isOpenAt(LocalTime.parse("23:59"))).isTrue();
        assertThat(stall.isOpenAt(LocalTime.parse("00:01"))).isFalse();
    }

    @Test
    void lateNightSlotsRunUpToMidnight() {
        List<LocalTime> slots = slotsAt("23:00").upcomingSlots(stall("18:00", "02:00"));
        assertThat(slots).containsExactly(LocalTime.parse("23:15"), LocalTime.parse("23:30"), LocalTime.parse("23:45"));
    }

    @Test
    void afterMidnightSlotsRunUpToClosing() {
        List<LocalTime> slots = slotsAt("01:00").upcomingSlots(stall("18:00", "02:00"));
        assertThat(slots).startsWith(LocalTime.parse("01:15"), LocalTime.parse("01:30"), LocalTime.parse("01:45"));
        assertThat(slots).doesNotContain(LocalTime.parse("02:00"), LocalTime.parse("12:00"));
        assertThat(slots).contains(LocalTime.parse("18:00"), LocalTime.parse("23:45"));
    }
}
