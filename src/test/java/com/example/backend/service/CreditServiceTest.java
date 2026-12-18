package com.example.backend.service;

import com.example.backend.dto.CreditTransactionResponse;
import com.example.backend.entity.CreditTransaction;
import com.example.backend.entity.CreditTransactionType;
import com.example.backend.entity.User;
import com.example.backend.exception.ApiException;
import com.example.backend.repository.CreditTransactionRepository;
import com.example.backend.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CreditServiceTest {

    @Mock
    private CreditTransactionRepository creditTransactionRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private CreditService creditService;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(7L);
        user.setFullName("Test Customer");
        user.setEmail("customer@example.com");
        user.setCredit(new BigDecimal("100.00"));
        user.setReservedCredit(new BigDecimal("20.00"));
    }

    private static void setField(
            Object target,
            String fieldName,
            Object value
    ) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    @Test
    void listMineReturnsCustomerTransactions() throws Exception {
        CreditTransaction transaction = new CreditTransaction(
                user,
                CreditTransactionType.ADDED,
                new BigDecimal("50.00"),
                "Legacy platform-credit record");

        LocalDateTime createdAt = LocalDateTime.now();
        setField(transaction, "id", 1L);
        setField(transaction, "createdAt", createdAt);

        when(userRepository.findByEmail("customer@example.com"))
                .thenReturn(Optional.of(user));
        when(creditTransactionRepository.findByUserIdOrderByCreatedAtDesc(7L))
                .thenReturn(List.of(transaction));

        List<CreditTransactionResponse> result =
                creditService.listMine("customer@example.com");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo("1");
        assertThat(result.get(0).userId()).isEqualTo("7");
        assertThat(result.get(0).userName()).isEqualTo("Test Customer");
        assertThat(result.get(0).type()).isEqualTo("added");
        assertThat(result.get(0).amount()).isEqualByComparingTo("50.00");
        assertThat(result.get(0).createdAt()).isEqualTo(createdAt);

        verify(creditTransactionRepository)
                .findByUserIdOrderByCreatedAtDesc(7L);
    }

    @Test
    void listMineRejectsUnknownUser() {
        when(userRepository.findByEmail("missing@example.com"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                creditService.listMine("missing@example.com"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("User not found");

        verifyNoInteractions(creditTransactionRepository);
    }

    @Test
    void listAllReturnsLegacyLedger() {
        when(creditTransactionRepository.findAllByOrderByCreatedAtDesc())
                .thenReturn(List.of());

        assertThat(creditService.listAll()).isEmpty();

        verify(creditTransactionRepository)
                .findAllByOrderByCreatedAtDesc();
    }
}
