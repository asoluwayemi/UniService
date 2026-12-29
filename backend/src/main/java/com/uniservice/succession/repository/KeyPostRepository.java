package com.uniservice.succession.repository;

import com.uniservice.succession.entity.KeyPost;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface KeyPostRepository extends JpaRepository<KeyPost, Long> {
    List<KeyPost> findAllByOrderByTitleAsc();
}
