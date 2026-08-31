package com.example.overdraft.repository;

import com.example.overdraft.domain.JourneyStatus;
import com.example.overdraft.domain.OverdraftJourney;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OverdraftJourneyRepository extends JpaRepository<OverdraftJourney, String> {
    Optional<OverdraftJourney> findFirstByMobileNumberAndPanNumberAndStatusOrderByUpdatedAtDesc(
            String mobileNumber,
            String panNumber,
            JourneyStatus status);

    Optional<OverdraftJourney> findFirstByMobileNumberAndPanNumberOrderByUpdatedAtDesc(
            String mobileNumber,
            String panNumber);

    Optional<OverdraftJourney> findByApplicationNumber(String applicationNumber);
}
