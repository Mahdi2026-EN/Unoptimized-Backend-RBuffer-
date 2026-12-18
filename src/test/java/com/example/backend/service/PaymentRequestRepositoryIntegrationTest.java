
package com.example.backend.service;

import com.example.backend.entity.PaymentMethod;
import com.example.backend.entity.PaymentRequest;
import com.example.backend.entity.PaymentStatus;
import com.example.backend.entity.Role;
import com.example.backend.entity.User;
import com.example.backend.entity.UserStatus;
import com.example.backend.repository.PaymentRequestRepository;
import com.example.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PaymentRequestRepositoryIntegrationTest {

    @Autowired
    private PaymentRequestRepository paymentRequestRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void findByIdForUpdateShouldFindPendingPaymentRequest() {

        User user = new User();
        user.setFullName("Integration Test User");
        user.setEmail("payment-test@example.com");
        user.setPassword("test-password");
        user.setRole(Role.USER);
        user.setStatus(UserStatus.APPROVED);
        user.setCredit(BigDecimal.ZERO);
        user.setReservedCredit(BigDecimal.ZERO);

        user = userRepository.saveAndFlush(user);

        PaymentRequest request = new PaymentRequest();
        request.setUser(user);
        request.setAmount(new BigDecimal("100.00"));
        request.setMethod(PaymentMethod.BANK);
        request.setReference("INTEGRATION-TEST-001");
        request.setStatus(PaymentStatus.PENDING);

        request = paymentRequestRepository.saveAndFlush(request);

        Long requestId = request.getId();

        PaymentRequest lockedRequest =
                paymentRequestRepository.findByIdForUpdate(requestId)
                        .orElseThrow();

        assertThat(lockedRequest.getId()).isEqualTo(requestId);
        assertThat(lockedRequest.getStatus())
                .isEqualTo(PaymentStatus.PENDING);
        assertThat(lockedRequest.getAmount())
                .isEqualByComparingTo("100.00");
        assertThat(lockedRequest.getUser().getEmail())
                .isEqualTo("payment-test@example.com");
    }

    @Test
    void findByIdForUpdateShouldReturnEmptyForUnknownId() {

        assertThat(paymentRequestRepository.findByIdForUpdate(-999L))
                .isEmpty();
    }
}
