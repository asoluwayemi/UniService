package com.uniservice.teaching.repository;

import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.teaching.entity.CourseOffering;
import com.uniservice.teaching.entity.Semester;
import com.uniservice.teaching.entity.TeachingCourse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface CourseOfferingRepository extends JpaRepository<CourseOffering, Long> {
    @Query("select o from CourseOffering o where o.semester = :semester and o.course.department = :department order by o.course.level, o.course.code")
    List<CourseOffering> findBySemesterAndDepartment(Semester semester, OrgUnit department);

    List<CourseOffering> findBySemester(Semester semester);

    boolean existsBySemesterAndCourse(Semester semester, TeachingCourse course);

    @Query("select distinct o from CourseOffering o join o.lecturers l where o.semester = :semester and l.staffProfile = :staff order by o.id")
    List<CourseOffering> findBySemesterAndLecturer(Semester semester, StaffProfile staff);
}
