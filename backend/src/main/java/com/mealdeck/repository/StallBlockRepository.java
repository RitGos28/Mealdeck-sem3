package com.mealdeck.repository;

import com.mealdeck.model.StallBlock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StallBlockRepository extends JpaRepository<StallBlock, Long> {

    Optional<StallBlock> findByStallIdAndEmailKey(Long stallId, String emailKey);

    /** Blocks still in force for these email codes at this stall. */
    List<StallBlock> findByStallIdAndEmailKeyInAndBlockedUntilAfter(Long stallId, Collection<String> emailKeys, Instant now);

    // Derived deletes, deliberately without @Modifying(clearAutomatically).
    void deleteByStallId(Long stallId);

    void deleteByBlockedUntilBefore(Instant cutoff);
}
