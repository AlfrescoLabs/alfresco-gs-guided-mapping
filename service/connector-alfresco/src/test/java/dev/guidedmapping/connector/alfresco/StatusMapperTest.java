package dev.guidedmapping.connector.alfresco;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.guidedmapping.connector.api.ErrorCode;
import dev.guidedmapping.connector.api.HttpResult;
import dev.guidedmapping.connector.api.RepositoryException;
import org.junit.jupiter.api.Test;

class StatusMapperTest {

    @Test
    void eachStatus() {
        assertThat(StatusMapper.code(401)).isEqualTo(ErrorCode.SIGN_IN_FAILED);
        assertThat(StatusMapper.code(403)).isEqualTo(ErrorCode.SIGN_IN_FAILED);
        assertThat(StatusMapper.code(404)).isEqualTo(ErrorCode.REPOSITORY_ERROR);
        assertThat(StatusMapper.code(500)).isEqualTo(ErrorCode.REPOSITORY_ERROR);
    }

    @Test
    void requireSuccessThrowsForErrors() {
        assertThat(StatusMapper.requireSuccess(new HttpResult(200, null, null), "x")
                        .status())
                .isEqualTo(200);
        assertThatThrownBy(() -> StatusMapper.requireSuccess(new HttpResult(401, null, null), "x"))
                .isInstanceOfSatisfying(
                        RepositoryException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.SIGN_IN_FAILED));
    }
}
