package com.minibanco.account.api;

import com.minibanco.account.exception.AccountForbiddenException;
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.exception.IdempotencyKeyConflictException;
import com.minibanco.account.exception.InsufficientFundsException;
import com.minibanco.account.exception.InvalidIdempotencyKeyException;
import com.minibanco.account.exception.InvalidTransferException;
import com.minibanco.account.exception.InvalidTransferKeyException;
import com.minibanco.account.exception.OperationLimitExceededException;
import com.minibanco.account.exception.RecipientNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void shouldMapAccountNotFoundTo404() {
        ProblemDetail problem = handler.handleAccountNotFound(new AccountNotFoundException(99L));

        assertEquals(404, problem.getStatus());
        assertEquals("Account not found", problem.getTitle());
        assertEquals(99L, problem.getProperties().get("accountId"));
    }

    @Test
    void shouldMapAccountForbiddenTo403() {
        ProblemDetail problem = handler.handleAccountForbidden(new AccountForbiddenException(7L));

        assertEquals(403, problem.getStatus());
        assertEquals("Forbidden", problem.getTitle());
        assertEquals(7L, problem.getProperties().get("accountId"));
    }

    @Test
    void shouldMapInsufficientFundsTo422() {
        ProblemDetail problem = handler.handleInsufficientFunds(
                new InsufficientFundsException(1L, new BigDecimal("70.00"), new BigDecimal("1000.00")));

        assertEquals(422, problem.getStatus());
        assertEquals("Insufficient funds", problem.getTitle());
        assertEquals(1L, problem.getProperties().get("accountId"));
        assertEquals(new BigDecimal("70.00"), problem.getProperties().get("balance"));
        assertEquals(new BigDecimal("1000.00"), problem.getProperties().get("requestedAmount"));
    }

    @Test
    void shouldMapOperationLimitExceededTo422() {
        ProblemDetail problem = handler.handleOperationLimitExceeded(
                new OperationLimitExceededException("WITHDRAWAL", "daily",
                        new BigDecimal("10000.00"), new BigDecimal("10000.01")));

        assertEquals(422, problem.getStatus());
        assertEquals("Withdrawal limit exceeded", problem.getTitle());
        assertEquals("Withdrawal daily limit of 10000.00 would be exceeded", problem.getDetail());
        assertEquals("WITHDRAWAL", problem.getProperties().get("operation"));
        assertEquals("daily", problem.getProperties().get("scope"));
        assertEquals(new BigDecimal("10000.00"), problem.getProperties().get("limit"));
        assertEquals(new BigDecimal("10000.01"), problem.getProperties().get("attemptedAmount"));
    }

    @Test
    void shouldMapInvalidIdempotencyKeyTo400() {
        ProblemDetail problem = handler.handleInvalidIdempotencyKey(
                new InvalidIdempotencyKeyException("Idempotency-Key header is required"));

        assertEquals(400, problem.getStatus());
        assertEquals("Invalid idempotency key", problem.getTitle());
        assertEquals("Idempotency-Key header is required", problem.getDetail());
    }

    @Test
    void shouldMapIdempotencyKeyConflictTo409() {
        ProblemDetail problem = handler.handleIdempotencyKeyConflict(new IdempotencyKeyConflictException());

        assertEquals(409, problem.getStatus());
        assertEquals("Idempotency key conflict", problem.getTitle());
        assertEquals("Idempotency-Key was already used with a different request", problem.getDetail());
    }

    @Test
    void shouldMapInvalidTransferTo422() {
        ProblemDetail problem = handler.handleInvalidTransfer(
                new InvalidTransferException("fromAccountId and toAccountId must be different"));

        assertEquals(422, problem.getStatus());
        assertEquals("Invalid transfer", problem.getTitle());
    }

    @Test
    void shouldMapInvalidTransferKeyTo400() {
        ProblemDetail problem = handler.handleInvalidTransferKey(
                new InvalidTransferKeyException("Transfer key is required"));

        assertEquals(400, problem.getStatus());
        assertEquals("Invalid transfer key", problem.getTitle());
        assertEquals("Transfer key is required", problem.getDetail());
    }

    @Test
    void shouldMapRecipientNotFoundTo404() {
        ProblemDetail problem = handler.handleRecipientNotFound(new RecipientNotFoundException());

        assertEquals(404, problem.getStatus());
        assertEquals("Recipient not found", problem.getTitle());
        assertEquals("No account found for the provided transfer key", problem.getDetail());
    }

    @Test
    void shouldMapConcurrencyFailureTo409() {
        ProblemDetail optimistic = handler.handleConcurrencyFailure(
                new OptimisticLockingFailureException("conflict"));
        assertEquals(409, optimistic.getStatus());
        assertEquals("Concurrent modification", optimistic.getTitle());

        // Deadlock/lock timeout tambem e ConcurrencyFailureException: deve ser 409,
        // nao 500, para o cliente poder tentar de novo.
        ProblemDetail deadlock = handler.handleConcurrencyFailure(
                new CannotAcquireLockException("deadlock"));
        assertEquals(409, deadlock.getStatus());
        assertEquals("Concurrent modification", deadlock.getTitle());
    }

    @Test
    void shouldIncludeFieldErrorsOnValidationFailure() {
        BindingResult bindingResult = mock(BindingResult.class);
        when(bindingResult.getFieldErrors()).thenReturn(List.of(
                new FieldError("createTransferRequest", "amount", "amount must be greater than zero")));
        MethodArgumentNotValidException ex =
                new MethodArgumentNotValidException(mock(MethodParameter.class), bindingResult);

        ProblemDetail problem = handler.handleValidation(ex);

        assertEquals(400, problem.getStatus());
        assertEquals("Invalid request", problem.getTitle());
        @SuppressWarnings("unchecked")
        Map<String, String> errors = (Map<String, String>) problem.getProperties().get("errors");
        assertEquals("amount must be greater than zero", errors.get("amount"));
    }
}
