package com.parrotalk.backend.repository;

import com.parrotalk.backend.constant.AuthProvider;
import com.parrotalk.backend.entity.User;
import com.parrotalk.backend.entity.UserOAuthAccount;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface UserOAuthAccountRepository extends JpaRepository<UserOAuthAccount, UUID> {

    @Query("SELECT a FROM UserOAuthAccount a JOIN FETCH a.user u WHERE a.provider = :provider AND a.providerId = :providerId")
    Optional<UserOAuthAccount> findByProviderAndProviderId(
            @Param("provider") AuthProvider provider,
            @Param("providerId") String providerId);

    Optional<UserOAuthAccount> findByUserAndProvider(User user, AuthProvider provider);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM UserOAuthAccount a WHERE a.user.id = :userId")
    void deleteByUserId(@Param("userId") UUID userId);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM UserOAuthAccount a WHERE a.provider = :provider AND a.providerId = :providerId")
    void deleteByProviderAndProviderId(
            @Param("provider") AuthProvider provider,
            @Param("providerId") String providerId);
}
