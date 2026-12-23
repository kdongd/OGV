package com.ogv.reservation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static com.ogv.reservation.BookingPolicy.refund;

class BookingPolicyTests {
    @Test
    @DisplayName("방문 24시간과 1시간 경계에서 고지된 유형별 환불액을 계산한다")
    void calculatesRefundAtExactCutoffs() {
        var day=Duration.ofHours(24);
        var hour=Duration.ofHours(1);
        assertThat(refund(80000,true,true,day,false)).isEqualTo(80000);
        assertThat(refund(80000,true,true,day.minusSeconds(1),false)).isEqualTo(40000);
        assertThat(refund(80000,true,true,hour,false)).isEqualTo(40000);
        assertThat(refund(40000,false,true,hour,false)).isEqualTo(40000);
        assertThat(refund(40000,false,true,hour.minusSeconds(1),false)).isEqualTo(10000);
    }

    @Test
    @DisplayName("노쇼 위약금 고지가 없으면 전액을 환급한다")
    void requiresPenaltyDisclosureForNoShow() {
        assertThat(refund(40000,false,false,Duration.ZERO,true)).isEqualTo(40000);
        assertThat(refund(40000,false,true,Duration.ZERO,true)).isZero();
    }
}
