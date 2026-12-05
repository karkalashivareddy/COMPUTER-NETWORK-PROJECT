package ai.netsentinel.backend.security;

import java.util.List;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import ai.netsentinel.backend.graph.UserGraphRepository;

@Service
public class NetSentinelUserDetailsService implements UserDetailsService {

    private final UserGraphRepository users;

    public NetSentinelUserDetailsService(UserGraphRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        UserGraphRepository.UserRecord user = users.findByEmail(username.trim().toLowerCase())
                .orElseThrow(() -> new UsernameNotFoundException("Unknown user"));
        List<SimpleGrantedAuthority> authorities = user.roles().stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
        return User.withUsername(user.email())
                .password(user.passwordHash())
                .authorities(authorities)
                .disabled(!user.enabled())
                .build();
    }
}
