package com.mealdeck.service;

import com.mealdeck.repository.DealSwipeRepository;
import com.mealdeck.repository.DishVoteRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** "Most loved this week": dishes students rated Amazing or kept in Deal me
 * a dish over the last seven days. Works on menu-only stalls, since it needs
 * no orders. A dish shows only once MIN_LOVES different students loved it, and
 * never when more students said "Not worth it" than "Amazing". Totals only,
 * never who. */
@Service
public class HotService {

    static final Duration WINDOW = Duration.ofDays(7);
    static final int MIN_LOVES = 3;
    static final int LIMIT = 10;

    private final DishVoteRepository voteRepository;
    private final DealSwipeRepository swipeRepository;
    private final Clock clock;

    public HotService(DishVoteRepository voteRepository, DealSwipeRepository swipeRepository, Clock clock) {
        this.voteRepository = voteRepository;
        this.swipeRepository = swipeRepository;
        this.clock = clock;
    }

    /** amazing / notWorthIt: votes this week; keeps: students who kept it in Deal this week. */
    public record HotDish(Long menuItemId, Long stallId, long amazing, long notWorthIt, long keeps) {
    }

    @Transactional(readOnly = true)
    public List<HotDish> thisWeek() {
        Instant since = clock.instant().minus(WINDOW);
        Map<Long, HotDish> byDish = new HashMap<>();
        // Everyone who loved a dish either way. A set, so one student who
        // keeps being dealt the same dish, or also votes for it, counts once.
        Map<Long, Set<Long>> fans = new HashMap<>();
        for (Object[] row : voteRepository.countsPerDishSince(since)) {
            Long id = (Long) row[0];
            byDish.put(id, new HotDish(id, (Long) row[1], ((Number) row[2]).longValue(), ((Number) row[3]).longValue(), 0));
        }
        for (Object[] row : voteRepository.amazingVotersSince(since)) {
            fans.computeIfAbsent((Long) row[0], id -> new HashSet<>()).add((Long) row[1]);
        }
        for (Object[] row : swipeRepository.keepersSince(since)) {
            Long id = (Long) row[0];
            fans.computeIfAbsent(id, k -> new HashSet<>()).add((Long) row[2]);
            byDish.merge(id, new HotDish(id, (Long) row[1], 0, 0, 1),
                    (dish, one) -> new HotDish(id, dish.stallId(), dish.amazing(), dish.notWorthIt(), dish.keeps() + 1));
        }
        Comparator<HotDish> mostFans = Comparator.comparingInt(dish -> -fans.get(dish.menuItemId()).size());
        return byDish.values().stream()
                .filter(dish -> fans.getOrDefault(dish.menuItemId(), Set.of()).size() >= MIN_LOVES && dish.amazing() >= dish.notWorthIt())
                .sorted(mostFans.thenComparing(HotDish::menuItemId))
                .limit(LIMIT)
                .toList();
    }
}
