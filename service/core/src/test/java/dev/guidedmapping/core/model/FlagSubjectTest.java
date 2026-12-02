package dev.guidedmapping.core.model;

import static dev.guidedmapping.core.model.Fixtures.MAPPER;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FlagSubjectTest {

    @Test
    void equalityIgnoresKeyOrder() {
        AcceptedFlag first = MAPPER.readValue(
                "{\"code\":\"F6\",\"subject\":{\"otherMapping\":\"m-3\",\"order\":\"before\",\"otherSource\":{\"type\":\"contentType\",\"signal\":\"type\",\"contentType\":\"acme:contract\"}},\"acceptedAt\":\"x\"}",
                AcceptedFlag.class);
        AcceptedFlag second = MAPPER.readValue(
                "{\"acceptedAt\":\"x\",\"subject\":{ \"otherSource\" : {\"contentType\":\"acme:contract\",\"type\":\"contentType\"}, \"otherMapping\":\"m-3\",\"order\":\"before\"},\"code\":\"F6\"}",
                AcceptedFlag.class);
        assertThat(first.subject()).isEqualTo(second.subject());
    }

    @Test
    void differentOrderIsNotEqual() {
        Source other = new Source.TypeSource("acme:contract");
        assertThat(new FlagSubject.OverlapSubject("m-3", other, FlagSubject.Order.before))
                .isNotEqualTo(new FlagSubject.OverlapSubject("m-3", other, FlagSubject.Order.after));
    }

    @Test
    void subjectTypeFollowsCode() {
        AcceptedFlag flag = MAPPER.readValue(
                "{\"code\":\"F3\",\"subject\":{\"property\":\"acme:status\"},\"acceptedAt\":\"x\"}",
                AcceptedFlag.class);
        assertThat(flag.subject()).isEqualTo(new FlagSubject.PropertySubject("acme:status"));
    }
}
