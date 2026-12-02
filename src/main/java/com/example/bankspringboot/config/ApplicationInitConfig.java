package com.example.bankspringboot.config;

import com.example.bankspringboot.common.Role;
import com.example.bankspringboot.domain.admin.Admin;
import com.example.bankspringboot.repository.AdminRespository;
import com.example.bankspringboot.repository.RoleRepository;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

@Configuration
@RequiredArgsConstructor
@Slf4j
public class ApplicationInitConfig {
  @Transactional
  @Bean
  @Profile("dev")
  ApplicationRunner applicationRunner(
      @Value("${app.admin.username}") String username,
      @Value("${app.admin.password}") String password,
      AdminRespository adminRespository,
      PasswordEncoder passwordEncoder,
      RoleRepository roleRepository) {
    return args -> {
      if (adminRespository.findByEmail(username).isEmpty()) {
        com.example.bankspringboot.domain.Role adminRole =
            roleRepository.findById(Role.ADMIN.name()).orElseThrow();

        adminRespository.save(
            Admin.builder()
                .email(username)
                .password(passwordEncoder.encode(password))
                .roles(Set.of(adminRole))
                .build());
        log.warn("Default admin user has been created for dev environment");
      }

      log.info("Application initialization completed .....");
    };
  }
}
