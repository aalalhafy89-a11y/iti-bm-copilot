package com.iti.bmcopilot.identity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Creates the synthetic demo accounts on first start. */
@Component
@Order(1)
public class DemoUserSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoUserSeeder.class);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final SecurityProperties props;

    public DemoUserSeeder(UserRepository users, PasswordEncoder encoder, SecurityProperties props) {
        this.users = users;
        this.encoder = encoder;
        this.props = props;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seed("employee1", "Mona Hassan", "Heliopolis Branch", Role.EMPLOYEE);
        seed("employee2", "Omar Adel", "Heliopolis Branch", Role.EMPLOYEE);
        seed("supervisor1", "Dina Farouk", "Heliopolis Branch", Role.SUPERVISOR);
        seed("supervisor2", "Karim Nabil", "Maadi Branch", Role.SUPERVISOR);
    }

    private void seed(String username, String name, String branch, Role role) {
        if (!users.existsByUsername(username)) {
            users.save(new AppUser(username, encoder.encode(props.demoPassword()), name, branch, role));
            log.info("Seeded demo user {} ({})", username, role);
        }
    }
}
