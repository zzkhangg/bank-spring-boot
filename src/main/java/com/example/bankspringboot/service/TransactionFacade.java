package com.example.bankspringboot.service;

import com.example.bankspringboot.security.CurrentUserProvider;
import com.example.bankspringboot.util.HashUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.bankspringboot.domain.transaction.Transaction;
import com.example.bankspringboot.domain.transaction.TransactionType;
import com.example.bankspringboot.domain.transaction.Transaction_;
import com.example.bankspringboot.dto.common.PageResponse;
import com.example.bankspringboot.dto.transaction.DepositRequest;
import com.example.bankspringboot.dto.transaction.TransactionResponse;
import com.example.bankspringboot.dto.transaction.TransferRequest;
import com.example.bankspringboot.dto.transaction.WithdrawalRequest;
import com.example.bankspringboot.exceptions.AppException;
import com.example.bankspringboot.exceptions.ErrorCode;
import com.example.bankspringboot.mapper.TransactionMapper;
import com.example.bankspringboot.repository.AccountRepository;
import com.example.bankspringboot.repository.TransactionRepository;
import com.example.bankspringboot.service.specifications.TransactionSpecs;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class TransactionFacade {

  TransactionRepository transactionRepository;
  AccountRepository accountRepository;
  TransactionMapper transactionMapper;
  TransactionExecutor transactionExecutor;
  IdempotencyService idempotencyService;
  ObjectMapper objectMapper;
  CurrentUserProvider currentUserProvider;

  @PreAuthorize(
      "hasRole('CUSTOMER') &&" + "@accountSecurity.isOwner(#accountId, authentication.name)")
  @Transactional
  public TransactionResponse deposit(UUID accountId, DepositRequest request) {
    return transactionExecutor.executeDeposit(accountId, request);
  }

  @PreAuthorize(
      "hasRole('CUSTOMER') &&" + "@accountSecurity.isOwner(#accountId, authentication.name)")
  @Transactional
  public TransactionResponse withdraw(UUID accountId, WithdrawalRequest request) {
    return transactionExecutor.executeWithdrawal(accountId, request);
  }

  @PreAuthorize("hasRole('CUSTOMER') && @accountSecurity.isOwner(#fromId, authentication.name)")
  public TransactionResponse transferWithIdempotency(UUID fromId, String key, TransferRequest request)
      throws JsonProcessingException {
    String fingerprint = "transfer|" + currentUserProvider.getUserId() + "|" + fromId + "|"
        + objectMapper.writeValueAsString(request);
    return idempotencyService.handleIdempotency(key, HashUtil.sha256(fingerprint),
        TransactionResponse.class, () -> transactionExecutor.executeTransfer(fromId, request));
  }

  @PreAuthorize("hasRole('CUSTOMER') &&" + "@accountSecurity.isOwner(#fromId, authentication.name)")
  public TransactionResponse transfer(UUID fromId, TransferRequest request) {
    return transactionExecutor.executeTransfer(fromId, request);
  }

  @PreAuthorize(
      "hasRole('ADMIN') ||"
          + "hasRole('CUSTOMER') &&"
          + "@accountSecurity.isOwner(#accountId, authentication.name)")
  @Cacheable(
          value = "transactionHistory",
          key = "#accountId + ':v:' + @transactionHistoryVersion.get(#accountId)"
                  + " + ':p:' + #pageNumber"
                  + " + ':min:' + #minPrice"
                  + " + ':max:' + #maxPrice"
                  + " + ':type:' + #type"
                  + " + ':before:' + #createdBefore"
                  + " + ':after:' + #createdAfter"
                  + " + ':sort:' + #sortStr"
  )
  @Transactional(readOnly = true)
  public PageResponse<TransactionResponse> getTransactions(
      UUID accountId,
      int pageNumber,
      BigDecimal minPrice,
      BigDecimal maxPrice,
      TransactionType type,
      LocalDate createdBefore,
      LocalDate createdAfter,
      String sortStr) {
    pageNumber = Math.max(1, pageNumber);
    accountRepository
        .findById(accountId)
        .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Account not found"));

    Specification<Transaction> spec =
        Specification.where(TransactionSpecs.belongsToAccount(accountId));
    if (minPrice != null) {
      spec = spec.and(TransactionSpecs.priceGreaterThanOrEqualTo(minPrice));
    }
    if (maxPrice != null) {
      spec = spec.and(TransactionSpecs.priceLessThanOrEqualTo(maxPrice));
    }
    if (type != null) {
      spec = spec.and(TransactionSpecs.hasTransactionType(type));
    }
    if (createdBefore != null) {
      spec = spec.and(TransactionSpecs.createdDateBefore(createdBefore));
    }
    if (createdAfter != null) {
      spec = spec.and(TransactionSpecs.createdDateAfter(createdAfter));
    }

    // Create sort object
    Sort sort = Sort.unsorted();
    if (sortStr != null) {
      sort =
          switch (sortStr.toUpperCase()) {
            case "ASC" -> Sort.by(Sort.Direction.ASC, Transaction_.AMOUNT);
            case "DESC" -> Sort.by(Sort.Direction.DESC, Transaction_.AMOUNT);
            case "DATE-OLDEST" -> Sort.by(Sort.Direction.ASC, Transaction_.CREATED_AT);
            case "DATE-LATEST" -> Sort.by(Sort.Direction.DESC, Transaction_.CREATED_AT);
            default -> Sort.unsorted();
          };
    }
    Page<Transaction> transactionPage =
        transactionRepository.findAll(spec, PageRequest.of(pageNumber - 1, 10, sort));
    List<TransactionResponse> responses = transactionPage.getContent().stream().map(transactionMapper::toResponse).toList();

    return new PageResponse<>(responses, pageNumber, 10, transactionPage.getTotalElements(), transactionPage.getTotalPages(), transactionPage.hasNext(), transactionPage.hasPrevious());
  }

  @PreAuthorize(
      "hasRole('CUSTOMER') &&"
          + "@accountSecurity.isOwner(#accountId, authentication.name) &&"
          + "@transactionSecurity.isCustomerOf(#transactionId, authentication.name)")
  @Transactional(readOnly = true)
  public TransactionResponse getTransaction(UUID accountId, UUID transactionId) {
    Transaction transaction =
        transactionRepository
            .findById(transactionId)
            .orElseThrow(
                () ->
                    new AppException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Transaction with id " + transactionId + " not found"));
    return transactionMapper.toResponse(transaction);
  }
}
