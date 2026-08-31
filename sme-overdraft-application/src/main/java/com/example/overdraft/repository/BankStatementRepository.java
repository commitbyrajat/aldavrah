package com.example.overdraft.repository;

import com.example.overdraft.domain.BankStatement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BankStatementRepository extends JpaRepository<BankStatement, String> {
    List<BankStatement> findByJourneyIdOrderByAccountNumber(String journeyId);
}
