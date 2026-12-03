package com.kittyp.notification.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.PageRequest;

@DataJpaTest
class PracticeMessageRepositoryPaginationTest {
    @Autowired
    private PracticeMessageRepository repository;

    @Test
    void combinedCommunicationHistorySupportsDatabasePagination() {
        var page = repository.findCommunicationHistory(42L, PageRequest.of(0, 20));

        assertTrue(page.getContent().isEmpty());
        assertEquals(0L, page.getTotalElements());
        assertEquals(0, page.getNumber());
        assertEquals(20, page.getSize());
    }
}
