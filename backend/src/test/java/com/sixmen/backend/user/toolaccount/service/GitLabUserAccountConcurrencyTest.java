package com.sixmen.backend.user.toolaccount.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient.GitLabUser;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class GitLabUserAccountConcurrencyTest {

    @Autowired private GitLabUserAccountService service;
    @Autowired private UserRepository userRepository;
    @Autowired private UserToolAccountRepository userToolAccountRepository;

    @Test
    void findOrCreate_concurrentSameGitLabId_createsExactlyOneUserAndMapping() throws Exception {
        GitLabUser gitLabUser = new GitLabUser(30128L, "11kkh19", "강기호", "11kkh19@naver.com", "https://avatar");
        CountDownLatch latch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        Callable<User> task = () -> {
            latch.await();
            return service.findOrCreate(gitLabUser);
        };

        Future<User> first = executor.submit(task);
        Future<User> second = executor.submit(task);
        latch.countDown();

        List<User> results = List.of(first.get(), second.get());
        executor.shutdown();

        assertThat(userToolAccountRepository.count()).isEqualTo(1);
        assertThat(userRepository.count()).isEqualTo(1);
        assertThat(results.get(0).getId()).isEqualTo(results.get(1).getId());
    }
}
