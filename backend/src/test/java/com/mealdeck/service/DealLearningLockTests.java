package com.mealdeck.service;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mealdeck.model.Student;
import com.mealdeck.repository.DealSwipeRepository;
import com.mealdeck.repository.MenuItemRepository;
import com.mealdeck.repository.StudentRepository;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** Retraining the Deal model while other students' models load for the
 * first time must never leave both waiting on each other. */
class DealLearningLockTests {

    @Test
    void retrainingAndFirstLoadsDontDeadlock() throws Exception {
        DealSwipeRepository swipes = mock(DealSwipeRepository.class);
        StudentRepository students = mock(StudentRepository.class);
        Student student = new Student("s@bennett.edu.in", "x", "S", null);
        when(students.findById(anyLong())).thenReturn(Optional.of(student));
        DealLearningService service = new DealLearningService(swipes, mock(MenuItemRepository.class), students, Clock.systemUTC());

        CompletableFuture<Void> loads = CompletableFuture.runAsync(() -> {
            for (long id = 0; id < 20_000; id++) service.scores(id, List.of());
        });
        CompletableFuture<Void> retrains = CompletableFuture.runAsync(() -> {
            while (!loads.isDone()) service.rebuild();
        });
        CompletableFuture.allOf(loads, retrains).get(60, TimeUnit.SECONDS);
    }
}
