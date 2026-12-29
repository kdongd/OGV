package com.ogv.menu.persistence;

import com.ogv.menu.domain.MenuItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MenuRepository extends JpaRepository<MenuItem, Long> {
    List<MenuItem> findByAvailabilityNotOrderById(MenuItem.Availability status);
    List<MenuItem> findAllByOrderById();
}
