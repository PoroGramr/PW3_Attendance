package com.jspark.pw3_attendant.repository.ClassRoom;


import com.jspark.pw3_attendant.domain.ClassRoom.ClassRoom;
import com.jspark.pw3_attendant.domain.ClassRoom.ClassRoom.SchoolType;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface ClassRoomRepository extends JpaRepository<ClassRoom, Long> {

    Optional<ClassRoom> findBySchoolTypeAndGradeAndClassNumber(SchoolType schoolType, Integer grade, Integer classNumber);

    // 진급 처리가 동시에 두 번 실행되지 않도록 반 전체를 잠그고 조회
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ClassRoom c ORDER BY c.id")
    List<ClassRoom> findAllForUpdate();
}
