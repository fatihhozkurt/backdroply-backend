package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.SupportRequest;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SupportRequestRepository extends JpaRepository<SupportRequest, Long> {
    @Query(
        value = """
            select *
            from support_requests
            where email not like concat(:emailPrefix, '%')
               or name not like concat(:namePrefix, '%')
               or subject not like concat(:subjectPrefix, '%')
               or message not like concat(:messagePrefix, '%')
            order by id asc
            limit 500
            """,
        nativeQuery = true
    )
    List<SupportRequest> findTop500ByEmailNotStartingWithOrNameNotStartingWithOrSubjectNotStartingWithOrMessageNotStartingWithOrderByIdAsc(
        @Param("emailPrefix") String emailPrefix,
        @Param("namePrefix") String namePrefix,
        @Param("subjectPrefix") String subjectPrefix,
        @Param("messagePrefix") String messagePrefix
    );
}
