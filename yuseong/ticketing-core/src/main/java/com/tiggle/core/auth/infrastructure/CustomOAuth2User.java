package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.domain.Role;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.user.OAuth2User;

/** OAuth2 인증 완료 후 성공 핸들러로 회원 식별자와 역할을 전달하는 주체 객체입니다. */
@Getter
public class CustomOAuth2User implements OAuth2User {

    private final Long memberId;
    private final Role role;
    private final Map<String, Object> attributes;
    private final List<GrantedAuthority> authorities;

    public CustomOAuth2User(Long memberId, Role role, Map<String, Object> attributes) {
        this.memberId = memberId;
        this.role = role;
        this.attributes = Collections.unmodifiableMap(new LinkedHashMap<>(attributes));
        this.authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public Map<String, Object> getAttributes() {
        return attributes;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getName() {
        return String.valueOf(memberId);
    }
}
