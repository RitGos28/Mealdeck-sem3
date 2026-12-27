package com.mealdeck.service;

import com.mealdeck.model.Order;
import com.mealdeck.model.Stall;
import com.mealdeck.model.StallBlock;
import com.mealdeck.repository.StallBlockRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** A stall's own "no more pre-orders from this person" list. It only ever
 * affects that stall, lasts BLOCK_DAYS unless lifted sooner, and is found
 * through the one-way email code on an order, so the stall never handles
 * anyone's email. */
@Service
public class StallBlockService {

    private static final Logger log = LoggerFactory.getLogger(StallBlockService.class);

    /** How long a block lasts before it ends by itself. */
    public static final int BLOCK_DAYS = 30;

    private final StallBlockRepository blocks;
    private final Clock clock;

    public StallBlockService(StallBlockRepository blocks, Clock clock) {
        this.blocks = blocks;
        this.clock = clock;
    }

    /** Called by checkout, per stall, before an order is created. A 409 (not
     * 403: the student is logged in, and 403 sends checkout to the login page). */
    @Transactional(readOnly = true)
    public void requireNotBlocked(Stall stall, String emailKey) {
        if (emailKey == null) return;
        boolean blocked = blocks.findByStallIdAndEmailKey(stall.getId(), emailKey)
                .filter(block -> block.getBlockedUntil().isAfter(clock.instant()))
                .isPresent();
        if (blocked) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    stall.getName() + " has blocked pre-orders from this account. You can still buy at the counter.");
        }
    }

    /** Which of these orders belong to someone this stall has blocked. */
    @Transactional(readOnly = true)
    public Set<String> blockedKeys(Long stallId, Collection<String> emailKeys) {
        Set<String> real = emailKeys.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (real.isEmpty()) return Set.of();
        return blocks.findByStallIdAndEmailKeyInAndBlockedUntilAfter(stallId, real, clock.instant()).stream()
                .map(StallBlock::getEmailKey)
                .collect(Collectors.toSet());
    }

    /** Blocks the person behind this order, at the order's own stall. */
    @Transactional
    public void block(Order order) {
        String key = requireKey(order);
        Instant until = clock.instant().plus(Duration.ofDays(BLOCK_DAYS));
        StallBlock block = blocks.findByStallIdAndEmailKey(order.getStall().getId(), key)
                .orElseGet(() -> new StallBlock(order.getStall().getId(), key, until));
        block.setBlockedUntil(until);
        blocks.save(block);
        log.info("Stall {} blocked a customer for {} days", order.getStall().getId(), BLOCK_DAYS);
    }

    @Transactional
    public void unblock(Order order) {
        String key = requireKey(order);
        blocks.findByStallIdAndEmailKey(order.getStall().getId(), key).ifPresent(blocks::delete);
    }

    /** Orders older than the no-show window have lost their email code (see
     * EmailStandingService.forgetOldEmailKeys), so there is nothing to block by. */
    private static String requireKey(Order order) {
        if (order.getCustomerEmailKey() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This order is too old to block from. Use a more recent one.");
        }
        return order.getCustomerEmailKey();
    }

    /** Daily: blocks that have ended are removed. */
    @Scheduled(cron = "0 40 3 * * *", zone = "Asia/Kolkata")
    @Transactional
    public void forgetEndedBlocks() {
        blocks.deleteByBlockedUntilBefore(clock.instant());
    }
}
