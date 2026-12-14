package com.parrotalk.backend.repository;

import com.parrotalk.backend.entity.SystemSetting;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Repository for {@link SystemSetting} key-value entries.
 */
@Repository
public interface SystemSettingRepository extends JpaRepository<SystemSetting, String> {

    List<SystemSetting> findBySettingKeyIn(Collection<String> settingKeys);
}
