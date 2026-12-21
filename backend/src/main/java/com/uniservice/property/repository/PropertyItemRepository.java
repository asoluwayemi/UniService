package com.uniservice.property.repository;

import com.uniservice.property.entity.PropertyItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PropertyItemRepository extends JpaRepository<PropertyItem, Long> {
    List<PropertyItem> findAllByOrderByTagNumberAsc();
    boolean existsByTagNumberIgnoreCase(String tagNumber);
    boolean existsByTagNumberIgnoreCaseAndIdNot(String tagNumber, Long id);
}
