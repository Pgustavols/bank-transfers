package com.minibanco.account.api;

import com.minibanco.account.exception.AccountForbiddenException;
import com.minibanco.account.exception.AccountFrozenException;
import com.minibanco.account.exception.AccountNotFoundException;
import com.minibanco.account.exception.TransferLimitExceededException;
import com.minibanco.account.exception.IdempotencyKeyConflictException;
import com.minibanco.account.exception.InsufficientFundsException;
import com.minibanco.account.exception.InvalidIdempotencyKeyException;
import com.minibanco.account.exception.InvalidMovementQueryException;
import com.minibanco.account.exception.InvalidTransferException;
import com.minibanco.account.exception.InvalidTransferKeyException;
import com.minibanco.account.exception.OperationLimitExceededException;
import com.minibanco.account.exception.RecipientNotFoundException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Tratamento global de erros no formato ProblemDetail (RFC 7807).
 *
 * <p>Concentra a traducao "excecao de negocio -> status HTTP" em um unico
 * lugar, mantendo controllers e services limpos.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(AccountNotFoundException.class)
    public ProblemDetail handleAccountNotFound(AccountNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Account not found");
        problem.setProperty("accountId", ex.getAccountId());
        return problem;
    }

    @ExceptionHandler(AccountForbiddenException.class)
    public ProblemDetail handleAccountForbidden(AccountForbiddenException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
        problem.setTitle("Forbidden");
        problem.setProperty("accountId", ex.getAccountId());
        return problem;
    }

    @ExceptionHandler(InvalidMovementQueryException.class)
    public ProblemDetail handleInvalidMovementQuery(InvalidMovementQueryException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        problem.setTitle("Invalid movement query");
        return problem;
    }

    @ExceptionHandler(InvalidIdempotencyKeyException.class)
    public ProblemDetail handleInvalidIdempotencyKey(InvalidIdempotencyKeyException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        problem.setTitle("Invalid idempotency key");
        return problem;
    }

    @ExceptionHandler(IdempotencyKeyConflictException.class)
    public ProblemDetail handleIdempotencyKeyConflict(IdempotencyKeyConflictException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Idempotency key conflict");
        return problem;
    }

    @ExceptionHandler(InsufficientFundsException.class)
    public ProblemDetail handleInsufficientFunds(InsufficientFundsException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        problem.setTitle("Insufficient funds");
        problem.setProperty("accountId", ex.getAccountId());
        problem.setProperty("balance", ex.getBalance());
        problem.setProperty("requestedAmount", ex.getRequestedAmount());
        return problem;
    }

    @ExceptionHandler(AccountFrozenException.class)
    public ProblemDetail handleAccountFrozen(AccountFrozenException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        problem.setTitle("Account frozen");
        problem.setProperty("accountId", ex.getAccountId());
        return problem;
    }

    @ExceptionHandler(TransferLimitExceededException.class)
    public ProblemDetail handleTransferLimitExceeded(TransferLimitExceededException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        problem.setTitle("Transfer limit exceeded");
        problem.setProperty("scope", ex.getScope());
        problem.setProperty("limit", ex.getLimit());
        problem.setProperty("attemptedAmount", ex.getAttemptedAmount());
        return problem;
    }

    @ExceptionHandler(OperationLimitExceededException.class)
    public ProblemDetail handleOperationLimitExceeded(OperationLimitExceededException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        problem.setTitle(ex.getTitle());
        problem.setProperty("operation", ex.getOperation());
        problem.setProperty("scope", ex.getScope());
        problem.setProperty("limit", ex.getLimit());
        problem.setProperty("attemptedAmount", ex.getAttemptedAmount());
        return problem;
    }

    @ExceptionHandler(InvalidTransferException.class)
    public ProblemDetail handleInvalidTransfer(InvalidTransferException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        problem.setTitle("Invalid transfer");
        return problem;
    }

    @ExceptionHandler(InvalidTransferKeyException.class)
    public ProblemDetail handleInvalidTransferKey(InvalidTransferKeyException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        problem.setTitle("Invalid transfer key");
        return problem;
    }

    @ExceptionHandler(RecipientNotFoundException.class)
    public ProblemDetail handleRecipientNotFound(RecipientNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Recipient not found");
        return problem;
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        return handleExceptionInternal(ex, handleValidation(ex), headers, HttpStatus.BAD_REQUEST, request);
    }

    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Request validation failed");
        problem.setTitle("Invalid request");

        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> errors.put(error.getField(), error.getDefaultMessage()));
        problem.setProperty("errors", errors);
        return problem;
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Malformed JSON request");
        problem.setTitle("Invalid request");
        return handleExceptionInternal(ex, problem, headers, HttpStatus.BAD_REQUEST, request);
    }

    @ExceptionHandler(ConcurrencyFailureException.class)
    public ProblemDetail handleConcurrencyFailure(ConcurrencyFailureException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                "The account was modified by another operation. Please try again.");
        problem.setTitle("Concurrent modification");
        return problem;
    }
}
