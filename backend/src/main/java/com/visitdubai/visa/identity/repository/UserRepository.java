package com.visitdubai.visa.identity.repository;

import com.visitdubai.visa.identity.domain.User;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

	@Query("""
			SELECT DISTINCT u FROM User u
			LEFT JOIN FETCH u.roles r
			LEFT JOIN FETCH r.permissions
			WHERE LOWER(u.email) = LOWER(:email) AND u.deletedAt IS NULL
			""")
	Optional<User> findActiveByEmailWithRolesAndPermissions(@Param("email") String email);

	@Query("""
			SELECT DISTINCT u FROM User u
			LEFT JOIN FETCH u.roles r
			LEFT JOIN FETCH r.permissions
			WHERE u.publicId = :publicId AND u.deletedAt IS NULL
			""")
	Optional<User> findActiveByPublicIdWithRolesAndPermissions(@Param("publicId") UUID publicId);

	@Query("""
			SELECT DISTINCT u FROM User u
			LEFT JOIN FETCH u.roles r
			LEFT JOIN FETCH r.permissions
			WHERE u.id = :id AND u.deletedAt IS NULL
			""")
	Optional<User> findActiveByIdWithRolesAndPermissions(@Param("id") Long id);

	@Query("SELECT CASE WHEN COUNT(u) > 0 THEN TRUE ELSE FALSE END FROM User u WHERE LOWER(u.email) = LOWER(:email) AND u.deletedAt IS NULL")
	boolean existsActiveByEmail(@Param("email") String email);

	@EntityGraph(attributePaths = {"roles"})
	Page<User> findAllByDeletedAtIsNull(Pageable pageable);

}
