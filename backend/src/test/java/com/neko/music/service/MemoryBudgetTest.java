package com.neko.music.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemoryBudgetTest {

    @Test
    void admitsTasksUntilAvailableMemoryIsExhausted() {
        long gib = 1024L * 1024 * 1024;
        MemoryBudget budget = new MemoryBudget(() -> 8 * gib, 4 * gib);

        assertTrue(budget.allows(0, 0));
        assertTrue(budget.allows(1, 0));
        assertFalse(budget.allows(2, 0));
        assertTrue(budget.allows(2, 4 * gib));
        assertFalse(budget.allows(2, 3 * gib));
    }

    @Test
    void unknownMemoryDoesNotBlockParallelTasks() {
        MemoryBudget budget = new MemoryBudget(() -> Long.MAX_VALUE, 4L * 1024 * 1024 * 1024);

        assertTrue(budget.allows(1000, 0));
    }
}
