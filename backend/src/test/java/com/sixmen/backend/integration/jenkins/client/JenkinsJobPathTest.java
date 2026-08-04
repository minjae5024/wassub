package com.sixmen.backend.integration.jenkins.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 기대값은 전부 Jenkins 2.541.3에서 {@code Job.getUrl()}로 직접 확인한 것이다. 추측한 값이 없다.
 */
class JenkinsJobPathTest {

    @DisplayName("최상위 job은 job/{이름}/ 이 된다")
    @Test
    void of_topLevelJob_returnsSingleSegmentPath() {
        // given
        String jobFullName = "notify-probe";

        // when
        String path = JenkinsJobPath.of(jobFullName);

        // then
        assertThat(path).isEqualTo("job/notify-probe/");
    }

    @DisplayName("폴더 안의 job은 세그먼트마다 job/ 이 끼어든다")
    @Test
    void of_jobInFolder_insertsJobBetweenSegments() {
        // given
        String jobFullName = "my-folder/be-ci";

        // when
        String path = JenkinsJobPath.of(jobFullName);

        // then
        assertThat(path).isEqualTo("job/my-folder/job/be-ci/");
    }

    @DisplayName("job 이름에 쓸 수 있는 특수문자를 Jenkins와 같은 규칙으로 인코딩한다")
    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', value = {
            // 공백은 %20이다. URLEncoder는 +로 바꾸므로 쓸 수 없다.
            "a b            | job/a%20b/",
            // ~ { } 는 인코딩된다. URLEncoder는 ~를 그대로 두므로 쓸 수 없다.
            "fold er~{}     | job/fold%20er%7E%7B%7D/",
            // + 는 인코딩하지 않는다. URLEncoder는 %2B로 바꾸므로 쓸 수 없다.
            "in+ner         | job/in+ner/",
    })
    void of_specialCharacters_matchesJenkinsEncoding(String jobFullName, String expected) {
        // when
        String path = JenkinsJobPath.of(jobFullName);

        // then
        assertThat(path).isEqualTo(expected);
    }

    @DisplayName("rawEncode가 그대로 두는 문자는 인코딩하지 않는다")
    @Test
    void of_unreservedCharacters_leavesThemAsIs() {
        // given — 실측으로 확정한 유지 집합 전체
        String jobFullName = "a!$&'()*+,-.=@_z";

        // when
        String path = JenkinsJobPath.of(jobFullName);

        // then
        assertThat(path).isEqualTo("job/a!$&'()*+,-.=@_z/");
    }

    @DisplayName("한글 job 이름은 UTF-8 바이트 단위로 인코딩한다")
    @Test
    void of_koreanJobName_encodesUtf8Bytes() {
        // given — checkGoodName을 통과하는 이름이다. 팀이 한글 job을 만들 수 있다
        String jobFullName = "한글잡";

        // when
        String path = JenkinsJobPath.of(jobFullName);

        // then
        assertThat(path).isEqualTo("job/%ED%95%9C%EA%B8%80%EC%9E%A1/");
    }

    @DisplayName("3단 중첩 폴더에 공백·특수문자·한글이 섞여도 Jenkins URL과 일치한다")
    @Test
    void of_deeplyNestedJobWithMixedCharacters_matchesJenkinsUrl() {
        // given
        String jobFullName = "fold er~{}/in+ner/잡 \"이름\" (한글)";

        // when
        String path = JenkinsJobPath.of(jobFullName);

        // then
        assertThat(path).isEqualTo("job/fold%20er%7E%7B%7D/job/in+ner/"
                + "job/%EC%9E%A1%20%22%EC%9D%B4%EB%A6%84%22%20(%ED%95%9C%EA%B8%80)/");
    }

    @DisplayName("멀티브랜치 브랜치 job은 이름의 %2F가 경로에서 %252F로 한 번 더 인코딩된다")
    @Test
    void of_multibranchBranchJob_doubleEncodesSlash() {
        // given — 브랜치 feature/foo의 fullName. Jenkins가 이미 한 번 인코딩해 둔 이름이다
        String jobFullName = "probe-mb/feature%2Ffoo";

        // when
        String path = JenkinsJobPath.of(jobFullName);

        // then
        assertThat(path).isEqualTo("job/probe-mb/job/feature%252Ffoo/");
    }

    @DisplayName("멀티브랜치 브랜치 이름의 +는 인코딩하지 않는다")
    @Test
    void of_multibranchBranchNameWithPlus_keepsPlus() {
        // given — 브랜치 plus+br. Jenkins는 +를 인코딩하지 않는다
        String jobFullName = "probe-mb/plus+br";

        // when
        String path = JenkinsJobPath.of(jobFullName);

        // then
        assertThat(path).isEqualTo("job/probe-mb/job/plus+br/");
    }
}
