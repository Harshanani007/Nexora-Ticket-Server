package com.nexora.ticketing.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.nexora.ticketing.entity.Ticket;
import com.nexora.ticketing.entity.TicketStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TicketRepository extends JpaRepository<Ticket, java.util.UUID> {
    Optional<Ticket> findByTicketNumber(String ticketNumber);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Ticket t where t.ticketNumber = :ticketNumber")
    Optional<Ticket> findForUpdate(@Param("ticketNumber") String ticketNumber);
    boolean existsByTicketNumber(String ticketNumber);
    List<Ticket> findAllByOrderByTicketNumberAsc();
    List<Ticket> findAllByTicketNumberIn(List<String> ticketNumbers);
    long countByStatus(TicketStatus status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Ticket t set t.status = :redeemed, t.redeemedAt = :redeemedAt, " +
            "t.redeemedBy = :redeemedBy, t.gateId = :gateId " +
            "where t.ticketNumber = :ticketNumber and t.status = :active")
    int redeemIfActive(@Param("ticketNumber") String ticketNumber,
                       @Param("active") TicketStatus active,
                       @Param("redeemed") TicketStatus redeemed,
                       @Param("redeemedAt") Instant redeemedAt,
                       @Param("redeemedBy") String redeemedBy,
                       @Param("gateId") String gateId);
}
