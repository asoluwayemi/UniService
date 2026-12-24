package com.uniservice.teaching.repository;

import com.uniservice.org.entity.OrgUnit;
import com.uniservice.teaching.entity.TeachingCourse;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TeachingCourseRepository extends JpaRepository<TeachingCourse, Long> {
    List<TeachingCourse> findByDepartmentOrderByLevelAscCodeAsc(OrgUnit department);
    Optional<TeachingCourse> findByDepartmentAndCodeIgnoreCase(OrgUnit department, String code);
}
