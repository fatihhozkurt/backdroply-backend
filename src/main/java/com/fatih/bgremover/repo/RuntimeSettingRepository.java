package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.RuntimeSetting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RuntimeSettingRepository extends JpaRepository<RuntimeSetting, String> {
}
