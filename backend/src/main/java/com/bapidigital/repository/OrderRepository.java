package com.bapidigital.repository;

import com.bapidigital.model.Order;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends MongoRepository<Order, String> {
    List<Order> findByCustomerIdOrderByCreatedAtDesc(String customerId);
    Optional<Order> findByOrderNumber(String orderNumber);
    Optional<Order> findByRazorpayOrderId(String razorpayOrderId);
    Optional<Order> findByRazorpayPaymentId(String razorpayPaymentId);
    Optional<Order> findByCustomerIdAndRequestId(String customerId, String requestId);
    long countByCustomerIdAndStatusInAndPaymentStatusIn(String customerId, List<String> statuses, List<String> paymentStatuses);
    Page<Order> findAllByOrderByCreatedAtDesc(Pageable p);
    Page<Order> findByStatusOrderByCreatedAtDesc(String status, Pageable p);
    List<Order> findByCreatedAtBetween(LocalDateTime from, LocalDateTime to);
    List<Order> findByStatusAndCreatedAtBefore(String status, LocalDateTime before);
    List<Order> findByAnonymisedFalseAndCreatedAtBefore(LocalDateTime before);
    long countByStatus(String status);
    long countByCustomerId(String customerId);
}
