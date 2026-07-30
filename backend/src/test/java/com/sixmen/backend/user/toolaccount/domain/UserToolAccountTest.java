package com.sixmen.backend.user.toolaccount.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.user.domain.User;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;

class UserToolAccountTest {

    @Test
    void gitLabAccount_keepsNumericIdAsStringAndProfileSnapshot() {
        User user = User.create("강기호", "11kkh19@naver.com");
        UserToolAccount account = UserToolAccount.create(
                user, ToolProvider.GITLAB, "lab.ssafy.com", "30128",
                "11kkh19", "강기호", "11kkh19@naver.com", "https://avatar");

        assertThat(account.getProviderUserId()).isEqualTo("30128");
        assertThat(account.getProvider()).isEqualTo(ToolProvider.GITLAB);
        assertThat(User.class.getDeclaredFields())
                .extracting(Field::getName).doesNotContain("password");
    }
}
