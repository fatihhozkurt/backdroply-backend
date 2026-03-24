package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.UserAccount;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {
    List<UserAccount> findTop500ByGoogleSubHashIsNullAndGoogleSubIsNotNullOrderByIdAsc();
    long countByCreatedAtAfter(java.time.Instant createdAt);
    long countByProUntilAfter(java.time.Instant value);

    @Query(
        value = """
            select date_trunc('day', created_at) as day_bucket, count(*) as total_users
            from users
            where created_at >= :from
            group by day_bucket
            order by day_bucket asc
            """,
        nativeQuery = true
    )
    List<Object[]> dailyUserRegistrationsSince(@Param("from") java.time.Instant from);

    @Query(
        value = """
            select *
            from users
            where email not like concat(:emailPrefix, '%')
               or full_name not like concat(:fullNamePrefix, '%')
            order by id asc
            limit 500
            """,
        nativeQuery = true
    )
    List<UserAccount> findTop500ByEmailNotStartingWithOrFullNameNotStartingWithOrderByIdAsc(
        @Param("emailPrefix") String emailPrefix,
        @Param("fullNamePrefix") String fullNamePrefix
    );
    Optional<UserAccount> findByGoogleSubHash(String googleSubHash);
    Optional<UserAccount> findByGoogleSub(String googleSub);

    @Query("select u.tokenVersion from UserAccount u where u.id = :userId")
    Optional<Integer> findTokenVersionById(@Param("userId") Long userId);

    @Modifying
    @Transactional
    @Query("update UserAccount u set u.tokenBalance = u.tokenBalance - :amount where u.id = :userId and u.tokenBalance >= :amount")
    int consumeTokens(@Param("userId") Long userId, @Param("amount") int amount);

    @Modifying
    @Transactional
    @Query("update UserAccount u set u.tokenBalance = u.tokenBalance + :amount where u.id = :userId")
    int addTokens(@Param("userId") Long userId, @Param("amount") int amount);

    @Modifying
    @Transactional
    @Query("update UserAccount u set u.tokenVersion = u.tokenVersion + 1 where u.id = :userId")
    int incrementTokenVersion(@Param("userId") Long userId);
}
