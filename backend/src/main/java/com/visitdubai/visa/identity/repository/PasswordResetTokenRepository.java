package com.visitdubai.visa.identity.repository;

import com.visitdubai.visa.identity.domain.PasswordResetToken;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

	@Query("""
			SELECT prt FROM PasswordResetToken prt
			JOIN FETCH prt.user u
			WHERE prt.tokenHash = :tokenHash
			""")
	Optional<PasswordResetToken> findByTokenHashWithUser(@Param("tokenHash") String tokenHash);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			UPDATE PasswordResetToken prt
			SET prt.usedAt = :usedAt
			WHERE prt.user.id = :userId AND prt.usedAt IS NULL
			""")
	int invalidateActiveTokensForUser(@Param("userId") Long userId, @Param("usedAt") Instant usedAt);

}
