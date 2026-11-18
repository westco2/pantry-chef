package dev.seomyeongin.pantry.auth;

import dev.seomyeongin.pantry.user.AppUser;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** 세션에 들어가는 로그인 사용자. 비밀번호 해시는 인증 직후 지운다. */
public class AppUserPrincipal implements UserDetails, CredentialsContainer {

    private final Long id;
    private final String email;
    private String passwordHash;

    public AppUserPrincipal(AppUser user) {
        this.id = user.getId();
        this.email = user.getEmail();
        this.passwordHash = user.getPasswordHash();
    }

    public Long id() { return id; }

    @Override public String getUsername() { return email; }
    @Override public String getPassword() { return passwordHash; }
    @Override public Collection<? extends GrantedAuthority> getAuthorities() { return List.of(); }

    @Override public void eraseCredentials() { passwordHash = null; }
}
