package com.visitdubai.visa.identity.repository;

import com.visitdubai.visa.identity.domain.Role;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoleRepository extends JpaRepository<Role, Long> {

	@Query("""
			SELECT DISTINCT r FROM Role r
			LEFT JOIN FETCH r.permissions
			WHERE r.code = :code
			""")
	Optional<Role> findByCodeWithPermissions(@Param("code") String code);

	@Query("""
			SELECT DISTINCT r FROM Role r
			LEFT JOIN FETCH r.permissions
			WHERE r.code IN :codes
			""")
	List<Role> findAllByCodeInWithPermissions(@Param("codes") Collection<String> codes);

}
