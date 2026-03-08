package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.UserAccount;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {
    Optional<UserAccount> findByGoogleSub(String googleSub);

    @Modifying
    @Query("update UserAccount u set u.tokenBalance = u.tokenBalance - :amount where u.id = :userId and u.tokenBalance >= :amount")
    int consumeTokens(@Param("userId") Long userId, @Param("amount") int amount);

    @Modifying
    @Query("update UserAccount u set u.tokenBalance = u.tokenBalance + :amount where u.id = :userId")
    int addTokens(@Param("userId") Long userId, @Param("amount") int amount);
}
