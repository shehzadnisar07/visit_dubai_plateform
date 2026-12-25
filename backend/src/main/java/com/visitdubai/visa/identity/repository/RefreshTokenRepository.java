package com.visitdubai.visa.identity.repository;

import com.visitdubai.visa.identity.domain.RefreshToken;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

	@Query("""
			SELECT rt FROM RefreshToken rt
			JOIN FETCH rt.user u
			WHERE rt.tokenHash = :tokenHash
			""")
	Optional<RefreshToken> findByTokenHashWithUser(@Param("tokenHash") String tokenHash);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			UPDATE RefreshToken rt
			SET rt.revokedAt = :revokedAt, rt.revokedReason = :reason
			WHERE rt.familyId = :familyId AND rt.revokedAt IS NULL
			""")
	int revokeAllActiveByFamilyId(
			@Param("familyId") UUID familyId,
			@Param("revokedAt") Instant revokedAt,
			@Param("reason") String reason);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			UPDATE RefreshToken rt
			SET rt.revokedAt = :revokedAt, rt.revokedReason = :reason
			WHERE rt.user.id = :userId AND rt.revokedAt IS NULL
			""")
	int revokeAllActiveByUserId(
			@Param("userId") Long userId,
			@Param("revokedAt") Instant revokedAt,
			@Param("reason") String reason);

	long countByFamilyIdAndRevokedAtIsNull(UUID familyId);

	long countByUserIdAndRevokedAtIsNull(Long userId);

}
