
package com.beautybooking.beauty_booking.repository;

import com.beautybooking.beauty_booking.entity.ServicePortfolioItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ServicePortfolioItemRepository
        extends JpaRepository<ServicePortfolioItem, Long> {

    List<ServicePortfolioItem> findByServiceIdOrderByCreatedAtDesc(
            Long serviceId
    );
}
