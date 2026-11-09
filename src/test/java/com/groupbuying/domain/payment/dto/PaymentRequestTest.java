package com.groupbuying.domain.payment.dto;

import com.groupbuying.domain.payment.PgProvider;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentRequestTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private Set<String> invalidFields(PaymentRequest request) {
        return validator.validate(request).stream()
                .map(ConstraintViolation::getPropertyPath).map(Object::toString).collect(Collectors.toSet());
    }

    private PaymentRequest.PaymentRequestBuilder valid() {
        return PaymentRequest.builder().oid(10001L).amount(99000).pgProvider(PgProvider.LOSS_PAYMENTS);
    }

    @Test
    @DisplayName("정상 요청은 검증을 통과한다")
    void valid_passes() {
        assertThat(validator.validate(valid().build())).isEmpty();
    }

    @Test
    @DisplayName("경계: oid·amount는 1이면 통과, 0 이하면 실패")
    void oidAndAmount_boundaries() {
        assertThat(validator.validate(valid().oid(1L).amount(1).build())).isEmpty();
        assertThat(invalidFields(valid().oid(0L).build())).containsExactly("oid");
        assertThat(invalidFields(valid().oid(-1L).build())).containsExactly("oid");
        assertThat(invalidFields(valid().amount(0).build())).containsExactly("amount");
        assertThat(invalidFields(valid().amount(-1).build())).containsExactly("amount");
    }

    @Test
    @DisplayName("필수값 누락: oid·amount·pgProvider가 null이면 각각 실패한다")
    void nullFields_fail() {
        assertThat(invalidFields(valid().oid(null).build())).containsExactly("oid");
        assertThat(invalidFields(valid().amount(null).build())).containsExactly("amount");
        assertThat(invalidFields(valid().pgProvider(null).build())).containsExactly("pgProvider");
        assertThat(invalidFields(PaymentRequest.builder().build())).containsExactlyInAnyOrder("oid", "amount", "pgProvider");
    }

    @Test
    @DisplayName("JSON을 읽을 수 있다: 두 PG 값 모두, 그리고 amount를 빼면 null로 읽혀 검증에서 걸린다")
    void json_deserialization() throws Exception {
        PaymentRequest loss = jsonMapper.readValue("{\"oid\":1,\"amount\":99000,\"pgProvider\":\"LOSS_PAYMENTS\"}", PaymentRequest.class);
        PaymentRequest cacao = jsonMapper.readValue("{\"oid\":1,\"amount\":99000,\"pgProvider\":\"CACAO_PAY\"}", PaymentRequest.class);
        PaymentRequest noAmount = jsonMapper.readValue("{\"oid\":1,\"pgProvider\":\"CACAO_PAY\"}", PaymentRequest.class);

        assertThat(loss.getPgProvider()).isEqualTo(PgProvider.LOSS_PAYMENTS);
        assertThat(cacao.getPgProvider()).isEqualTo(PgProvider.CACAO_PAY);
        assertThat(loss.getAmount()).isEqualTo(99000);
        assertThat(noAmount.getAmount()).isNull();
        assertThat(invalidFields(noAmount)).containsExactly("amount");
    }

    @Test
    @DisplayName("허용되지 않은 pgProvider 값은 읽는 단계에서 실패한다 (요청은 400이 된다)")
    void json_unknownProvider_fails() {
        assertThatThrownBy(() -> jsonMapper.readValue(
                "{\"oid\":1,\"amount\":99000,\"pgProvider\":\"TOSS_PAYMENTS\"}", PaymentRequest.class))
                .isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("JSON에 pgProvider가 없으면 null로 읽혀 검증에서 걸린다 (기본값으로 채워지지 않는다)")
    void json_missingProvider_isNullAndInvalid() throws Exception {
        PaymentRequest request = jsonMapper.readValue("{\"oid\":1,\"amount\":99000}", PaymentRequest.class);

        assertThat(request.getPgProvider()).isNull();
        assertThat(invalidFields(request)).containsExactly("pgProvider");
    }
}
