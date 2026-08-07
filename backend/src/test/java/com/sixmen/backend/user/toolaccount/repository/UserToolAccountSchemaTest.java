package com.sixmen.backend.user.toolaccount.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class UserToolAccountSchemaTest {

    @Autowired
    UserToolAccountRepository repository;

    @Test
    void repositoryStartsWithEmptySchema() {
        assertThat(repository.count()).isZero();
    }
}
